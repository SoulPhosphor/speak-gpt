package org.teslasoft.assistant.preferences.documents

import android.content.Context
import org.teslasoft.assistant.imagegen.StreamedToolCallAssembler.AssembledToolCall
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
    private val capabilities: DocumentTools,
    private val testExecutor: (suspend (List<AssembledToolCall>) -> List<String>?)? = null
) {
    private val visible = all.filter { it.access != DocumentAccess.DETACHED }.sortedBy { it.id }
    private val metadata = DocumentTools.descriptors(visible)
    private val reads = mutableMapOf<String, DocumentPassages>()
    // Only fixed labels reach diagnostics. Parser errors can include private source.
    var stage = "batch validation"
        private set
    private var callCount = 0
    private var written = false
    var savedDocumentIds: List<String> = emptyList()
        private set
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
        if (testExecutor != null) return !closed && chat == chatId
        if (chat != chatId || written || !approved(context, Preferences.getPreferences(context, ""))) return false
        val current = LocalDocuments.withChat(context, chat) { db, owner -> db.list(owner) }.orEmpty()
        return current == all
    }

    /** Null means all writes committed. Reads return one scoped result per call. */
    suspend fun executeBatch(
        context: Context, chatId: String, batch: List<AssembledToolCall>,
        confirmCreation: suspend (List<String>) -> Boolean, active: () -> Boolean
    ): List<String>? {
        if (testExecutor != null) return testExecutor.invoke(batch)
        stage = "batch validation"
        require(batch.isNotEmpty() && callCount + batch.size <= 10)
        // IDs correlate calls to results within a response. Some endpoints
        // restart numbering on each continuation, including read then edit.
        val calls = mutableSetOf<String>()
        callCount += batch.size
        stage = "check authorization"
        val settings = Preferences.getPreferences(context, "")
        val allowed = { active() && !written && chat == chatId && approved(context, settings) }
        check(allowed())
        val creates = mutableListOf<Pair<String, String>>()
        val fills = linkedMapOf<DocumentSummary, String>()
        val changes = linkedMapOf<DocumentSummary, MutableList<JsonElement>>()
        val requests = mutableListOf<Triple<String, DocumentSummary, JsonObject>>()
        for (call in batch) {
            stage = "duplicate call check"
            require(calls.add(call.id?.takeIf { it.isNotBlank() } ?: call.name + call.arguments))
            stage = "parse arguments"
            val args = documentArguments(call.arguments)
            if (call.name == DocumentTools.CREATE) {
                stage = "creation fields"
                require(capabilities.create && args.keys.all { it == "title" || it == "markdown" })
                val source = DocumentMarkdown.modelSource(args.string("markdown"))
                require(source.isNotBlank())
                stage = "validate Markdown"
                DocumentMarkdown.validateChange("", source)
                val title = if (args["title"] == null || args["title"] == JsonNull) "" else args.string("title")
                creates.add(title to source)
                continue
            }
            stage = "resolve document ID"
            val target = visible.single { it.id == args.string("id") }
            when (call.name) {
                DocumentTools.FILL -> {
                    stage = "fill empty document"
                    require(capabilities.fill && target.empty && target.access == DocumentAccess.AVAILABLE)
                    require(args.keys == setOf("id", "markdown") && target !in fills)
                    val source = DocumentMarkdown.modelSource(args.string("markdown"))
                    require(source.isNotBlank())
                    DocumentMarkdown.validateChange("", source)
                    fills[target] = source
                }
                DocumentTools.EDIT -> {
                    stage = "edit permission"
                    require(capabilities.edit && !target.empty && target.access == DocumentAccess.AVAILABLE)
                    stage = "edit fields and prior read"
                    require(args.keys == setOf("id", "changes") && target.id in reads)
                    val edits = args.getValue("changes").jsonArray
                    require(edits.isNotEmpty())
                    changes.getOrPut(target) { mutableListOf() }.addAll(edits)
                }
                DocumentTools.OUTLINE, DocumentTools.READ -> requests.add(Triple(call.name, target, args))
                else -> error("Unknown document operation")
            }
        }
        val writing = creates.isNotEmpty() || changes.isNotEmpty() || fills.isNotEmpty()
        if (creates.size + all.size > DocumentPolicy.LIMIT && creates.isNotEmpty()) throw DocumentLimitReached()
        if (creates.isNotEmpty() && !capabilities.autoCreate) {
            val existing = all.map { it.title }.toMutableList()
            val titles = creates.map { (title, _) ->
                checkNotNull(DocumentPolicy.nextTitle(existing, title)).also { existing.add(it) }
            }
            // No database, transaction or chat lock is held across the decision.
            stage = "creation approval"
            if (!confirmCreation(titles)) throw CreationDeclined()
            check(allowed())
        }
        // A new read cannot authorize a simultaneous write. Only passages issued
        // on a previous request are valid edit targets.
        stage = "open chat storage"
        val results = LocalDocuments.modelBatch(context, chat, creates.isNotEmpty()) { db, owner ->
            stage = "recheck revision and access"
            check(allowed() && db.list(owner) == all)
            val bodies = mutableMapOf<String, String>()
            fun body(target: DocumentSummary) = bodies.getOrPut(target.id) { checkNotNull(db.read(owner, target.id)) }
            fun acquire(target: DocumentSummary) {
                check(DocumentEditing.acquire(DocumentEditing.Key(chat, target.id), lease))
                if (closed) {
                    DocumentEditing.release(lease)
                    error("Reply ended")
                }
            }
            val revisions = linkedMapOf<DocumentSummary, String>()
            for ((target, source) in fills) {
                stage = "verify empty document"
                check(body(target).isEmpty())
                acquire(target)
                revisions[target] = source
            }
            for ((target, edits) in changes) {
                stage = "read edit target"
                val source = body(target)
                stage = "apply passage edits"
                revisions[target] = reads.getValue(target.id).apply(source, JsonArray(edits)).also { check(it != source) }
            }
            stage = "read requested passages"
            val answers = requests.map { (name, target, args) ->
                if (name == DocumentTools.OUTLINE) {
                    require(args.keys == setOf("id"))
                    DocumentPassages.outline(body(target))
                } else {
                    require(args.keys.all { it in setOf("id", "start", "count") })
                    if (target.access == DocumentAccess.AVAILABLE) acquire(target)
                    reads.getOrPut(target.id) { DocumentPassages() }.read(body(target),
                        args["start"]?.jsonPrimitive?.int ?: 1, args["count"]?.jsonPrimitive?.int ?: Int.MAX_VALUE)
                }
            }
            if (writing) {
                fun writable() = allowed() && revisions.keys.all {
                    DocumentEditing.canWrite(DocumentEditing.Key(chat, it.id), lease)
                }
                stage = "commit changes"
                val createdIds = mutableListOf<String>()
                db.atomic {
                    check(writable() && db.list(owner) == all)
                    for ((target, next) in revisions) {
                        check(db.save(owner, target.id, target.revision, next, target.accessGeneration, ::writable))
                    }
                    for ((title, source) in creates) {
                        val created = db.create(owner, source, DocumentAuthor.MODEL, title, ::writable)
                        check(created is DocumentCreation.Saved)
                        createdIds.add(created.document.id)
                    }
                    check(writable())
                }
                savedDocumentIds = (revisions.keys.map { it.id } + createdIds).distinct()
                written = true
            }
            answers
        }
        return if (written) null else results
    }

    companion object {
        fun prepare(context: Context, chat: String, settings: Preferences): DocumentTurn? {
            if (chat.isBlank() || !settings.getDocumentsEnabled()) return null
            val gen = ChatSetSourceGeneration.current(context)
            val epoch = settings.documentSettingsGeneration()
            val rows = LocalDocuments.withChat(context, chat) { db, owner -> db.list(owner) }.orEmpty()
            val tools = DocumentTools(rows.size < DocumentPolicy.LIMIT,
                rows.any { it.access != DocumentAccess.DETACHED },
                rows.any { it.access == DocumentAccess.AVAILABLE && !it.empty },
                settings.getAutomaticDocumentCreation(), settings.getAutomaticDocumentEditing(),
                fill = rows.any { it.access == DocumentAccess.AVAILABLE && it.empty })
            if (!tools.read && !tools.create) return null
            return DocumentTurn(chat, gen, epoch, rows, tools)
        }

        internal fun forTest(
            chat: String,
            executor: suspend (List<AssembledToolCall>) -> List<String>?
        ): DocumentTurn = DocumentTurn(
            chat = chat,
            generation = 0L,
            settingsGeneration = 0L,
            all = emptyList(),
            capabilities = DocumentTools(
                create = false,
                read = true,
                edit = false,
                autoCreate = false,
                autoEdit = false,
                fill = false
            ),
            testExecutor = executor
        )
    }
}

internal class CreationDeclined : Exception()

// Some compatible endpoints quote the entire argument object or emit null for
// omitted optional fields. Never coerce a null required value to document text.
internal fun documentArguments(raw: String): JsonObject {
    val value = Json.parseToJsonElement(raw)
    val args = if (value is JsonPrimitive && value.isString)
        Json.parseToJsonElement(value.content).jsonObject else value.jsonObject
    return JsonObject(args.filterNot { (key, v) -> v == JsonNull && key in setOf("start", "count") })
}

internal class DocumentLimitReached : IllegalStateException()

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
            val change = JsonObject(entry.jsonObject.filterNot { (key, value) ->
                value == JsonNull && (key == "replacement" || key == "alignment")
            })
            require(change.keys.all { it in setOf("passage","expected","replacement","alignment") })
            require(("replacement" in change) xor ("alignment" in change))
            val line = issued.getValue(change.string("passage"))
            require(source.startsWith(line.value, line.start))
            val expected = change.string("expected")
            // Empty text is an unambiguous insertion point only on an empty line.
            val index = if (expected.isEmpty()) {
                require(line.value.isEmpty())
                0
            } else {
                line.value.indexOf(expected).also { require(it >= 0 && it == line.value.lastIndexOf(expected)) }
            }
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
                val owner = view.blocks.singleOrNull { start >= it.start && it.end == end }
                if (owner != null && start == owner.start) replacement = DocumentMarkdown.modelSource(replacement)
                val block = owner?.takeIf { it.alignment != null }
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
