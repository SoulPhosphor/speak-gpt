package org.teslasoft.assistant.preferences.documents

import android.content.Context
import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.Tool
import kotlinx.serialization.json.*
import org.teslasoft.assistant.preferences.ChatSetSourceGeneration
import org.teslasoft.assistant.preferences.Preferences

/** Short lived authorization for one reply, including its read continuations.
 * Never persist this object or copy tool results into the transcript. */
internal class DocumentTurn private constructor(
    private val chat: String,
    private val generation: Long,
    private val settingsGeneration: Long,
    private val all: List<DocumentSummary>,
    private val capabilities: DocumentTools
) {
    private val visible = all.filter { it.access != DocumentAccess.DETACHED }.sortedBy { it.id }
    private val metadata = DocumentTools.descriptors(visible)
    private val reads = mutableMapOf<String, DocumentPassages>()
    private val calls = mutableSetOf<String>()
    private var written = false
    private val lease = Any()
    @Volatile private var closed = false

    fun close() {
        closed = true
        DocumentEditing.release(lease)
    }

    fun append(images: List<Tool>?, messages: MutableList<ChatMessage>): List<Tool>? {
        if (messages.isEmpty()) return images
        metadata?.let { messages.add(messages.lastIndex, it) }
        return (images.orEmpty() + capabilities.definitions).ifEmpty { null }
    }

    fun withoutMetadata(messages: List<ChatMessage>) = messages.filterNot { it === metadata }

    private fun approved(context: Context, settings: Preferences) =
        !closed && settings.getDocumentsEnabled() && settingsGeneration == settings.documentSettingsGeneration() &&
            generation == ChatSetSourceGeneration.current(context)

    fun valid(context: Context, chatId: String): Boolean {
        if (chat != chatId || written || !approved(context, Preferences.getPreferences(context, ""))) return false
        val current = LocalDocuments.withChat(context, chat) { db, owner -> db.list(owner) }.orEmpty()
        return current == all
    }

    /** A null result is a completed write. Reads return only scoped Markdown. */
    @Synchronized
    fun execute(context: Context, chatId: String, callId: String?, name: String, arguments: String,
                active: () -> Boolean): String? {
        check(calls.size < 10 && calls.add(callId ?: name + arguments))
        check(active() && valid(context, chatId))
        val args = Json.parseToJsonElement(arguments).jsonObject
        val settings = Preferences.getPreferences(context, "")
        val allowed = { active() && approved(context, settings) }
        if (name == DocumentTools.CREATE) {
            require(capabilities.create && args.keys.all { it == "title" || it == "markdown" })
            val source = args.string("markdown")
            require(source.isNotBlank())
            DocumentMarkdown.validateChange("", source)
            val title = if ("title" in args) args.string("title") else ""
            check(LocalDocuments.create(context, settings, chat, generation, source, DocumentAuthor.MODEL,
                title, allowed) is DocumentCreation.Saved)
            written = true
            return null
        }
        val target = visible.single { it.id == args.string("id") }
        val key = DocumentEditing.Key(chat, target.id)
        if (name == DocumentTools.READ && target.access == DocumentAccess.AVAILABLE) {
            check(DocumentEditing.acquire(key, lease))
            if (closed) {
                DocumentEditing.release(lease)
                error("Reply ended")
            }
        }
        val result = LocalDocuments.withChat(context, chat) { db, owner ->
            check(db.list(owner).single { it.id == target.id } == target && allowed())
            val source = checkNotNull(db.read(owner, target.id))
            when (name) {
                DocumentTools.OUTLINE -> {
                    require(args.keys == setOf("id"))
                    DocumentPassages.outline(source)
                }
                DocumentTools.READ -> {
                    require(args.keys.all { it in setOf("id","start","count") })
                    val start = args["start"]?.jsonPrimitive?.int ?: 1
                    val count = args["count"]?.jsonPrimitive?.int ?: Int.MAX_VALUE
                    reads.getOrPut(target.id) { DocumentPassages() }.read(source, start, count)
                }
                DocumentTools.EDIT -> {
                    require(capabilities.edit && target.access == DocumentAccess.AVAILABLE)
                    require(args.keys == setOf("id","changes"))
                    val next = checkNotNull(reads[target.id]).apply(source, args.getValue("changes").jsonArray)
                    check(next != source)
                    check(db.save(owner, target.id, target.revision, next, target.accessGeneration) {
                        allowed() && DocumentEditing.canWrite(key, lease)
                    })
                    written = true
                    ""
                }
                else -> error("Unknown document operation")
            }
        }
        return if (written) null else checkNotNull(result)
    }

    companion object {
        fun prepare(context: Context, chat: String, settings: Preferences): DocumentTurn? {
            if (chat.isBlank() || !settings.getDocumentsEnabled()) return null
            val gen = ChatSetSourceGeneration.current(context)
            val epoch = settings.documentSettingsGeneration()
            val rows = LocalDocuments.withChat(context, chat) { db, owner -> db.list(owner) }.orEmpty()
            val tools = DocumentTools(rows.size < DocumentPolicy.LIMIT,
                rows.any { it.access != DocumentAccess.DETACHED }, rows.any { it.access == DocumentAccess.AVAILABLE },
                settings.getAutomaticDocumentCreation(), settings.getAutomaticDocumentEditing())
            if (!tools.read && !tools.create) return null
            return DocumentTurn(chat, gen, epoch, rows, tools)
        }
    }
}

private fun JsonObject.string(name: String) = getValue(name).jsonPrimitive.let {
    require(it.isString)
    it.content
}

internal class DocumentPassages {
    private data class Passage(val start: Int, val value: String)
    private val issued = mutableMapOf<String, Passage>()

    fun read(source: String, start: Int, count: Int): String {
        require(start >= 1 && count >= 1)
        var offset = 0
        val lines = buildJsonArray {
            var line = 1
            while (offset <= source.length && line.toLong() < start.toLong() + count) {
                val end = source.indexOf('\n',offset).let { if (it == -1) source.length else it }
                if (line >= start) {
                    val text = source.substring(offset,end).removeSuffix("\r")
                    val key = "p$line"
                    issued[key] = Passage(offset, text)
                    addJsonObject { put("passage",key); put("text",text) }
                }
                line++
                offset = end + 1
            }
        }
        require(lines.isNotEmpty())
        return lines.toString()
    }

    fun apply(source: String, changes: JsonArray): String {
        require(changes.isNotEmpty())
        val view by lazy { DocumentMarkdown.parse(source) }
        val edits = changes.map { entry ->
            val change = entry.jsonObject
            require(change.keys.all { it in setOf("passage","expected","replacement","alignment") })
            require(("replacement" in change) xor ("alignment" in change))
            val line = issued.getValue(change.string("passage"))
            require(source.startsWith(line.value, line.start))
            val expected = change.string("expected")
            val index = line.value.indexOf(expected)
            require(index >= 0 && index == line.value.lastIndexOf(expected))
            val start = line.start + index
            if ("alignment" in change) {
                val block = view.blocks.single { start in it.start..it.contentEnd }
                val value = change.string("alignment")
                val marker = if (value == "default") "" else
                    " " + DocumentAlignment.entries.single { it.name.lowercase() == value }.attribute
                SourceEdit(block.contentEnd, block.end, source.substring(block.contentEnd, block.end), marker)
            } else {
                var replacement = change.string("replacement")
                val end = start + expected.length
                val block = view.blocks.singleOrNull { it.end == end && it.alignment != null }
                if (block != null && start <= block.contentEnd && replacement.isNotEmpty() &&
                    DocumentAlignment.entries.none { replacement.endsWith(" " + it.attribute) }) {
                    replacement += source.substring(block.contentEnd, block.end)
                }
                SourceEdit(start, end, expected, replacement)
            }
        }
        return DocumentMarkdown.apply(source, edits).also { DocumentMarkdown.validateChange(source, it) }
    }

    companion object {
        fun outline(source: String): String {
            val view = DocumentMarkdown.parse(source)
            var cursor = 0
            var line = 1
            return buildJsonArray {
                for (block in view.blocks) if (block.level > 0) {
                    while (cursor < block.start) if (source[cursor++] == '\n') line++
                    addJsonObject {
                        put("start",line)
                        put("heading",source.substring(block.start,block.end))
                    }
                }
            }.toString()
        }
    }
}
