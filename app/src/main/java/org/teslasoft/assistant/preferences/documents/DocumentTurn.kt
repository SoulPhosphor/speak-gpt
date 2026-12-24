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
        confirmCreation: suspend (List<String>) -> Boolean,
        maxReadChars: Int = DocumentPassages.DEFAULT_READ_CHAR_CAP,
        active: () -> Boolean
    ): List<String>? {
        if (testExecutor != null) return testExecutor.invoke(batch)
        stage = "batch validation"
        require(batch.isNotEmpty() && callCount + batch.size <= MAX_CALLS_PER_TURN)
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
        val rewrites = linkedMapOf<DocumentSummary, String>()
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
                    require(target.id in reads)
                    val hasChanges = "changes" in args
                    val hasReplace = "replace_markdown" in args
                    require(hasChanges xor hasReplace)
                    if (hasReplace) {
                        require(args.keys == setOf("id", "replace_markdown") && target !in rewrites && target !in changes)
                        val replacement = DocumentMarkdown.modelSource(args.string("replace_markdown"))
                        require(replacement.isNotBlank())
                        rewrites[target] = replacement
                    } else {
                        require(args.keys == setOf("id", "changes") && target !in rewrites)
                        val edits = args.getValue("changes").jsonArray
                        require(edits.isNotEmpty())
                        changes.getOrPut(target) { mutableListOf() }.addAll(edits)
                    }
                }
                DocumentTools.OUTLINE, DocumentTools.SEARCH, DocumentTools.READ ->
                    requests.add(Triple(call.name, target, args))
                else -> error("Unknown document operation")
            }
        }
        val writing = creates.isNotEmpty() || changes.isNotEmpty() || rewrites.isNotEmpty() || fills.isNotEmpty()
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
            for ((target, replacement) in rewrites) {
                stage = "verify full read for rewrite"
                val source = body(target)
                check(reads.getValue(target.id).hasReadAll(source))
                stage = "validate rewrite Markdown"
                DocumentMarkdown.validateChange(source, replacement)
                check(replacement != source)
                revisions[target] = replacement
            }
            stage = "read requested passages"
            val perCallCap = maxReadChars.coerceAtLeast(DocumentPassages.MIN_READ_CHAR_CAP)
            val answers = requests.map { (name, target, args) ->
                when (name) {
                    DocumentTools.OUTLINE -> {
                        require(args.keys == setOf("id"))
                        DocumentPassages.outline(body(target))
                    }
                    DocumentTools.SEARCH -> {
                        require(args.keys.all { it in setOf("id", "query", "start", "limit") })
                        val query = args.string("query").trim()
                        require(query.isNotEmpty())
                        DocumentPassages.search(
                            body(target),
                            query,
                            args["start"]?.jsonPrimitive?.int ?: 1,
                            args["limit"]?.jsonPrimitive?.int ?: DocumentPassages.DEFAULT_SEARCH_LIMIT
                        )
                    }
                    else -> {
                        require(args.keys.all { it in setOf("id", "start", "count") })
                        if (target.access == DocumentAccess.AVAILABLE) acquire(target)
                        reads.getOrPut(target.id) { DocumentPassages() }.read(
                            body(target),
                            args["start"]?.jsonPrimitive?.int ?: 1,
                            args["count"]?.jsonPrimitive?.int ?: Int.MAX_VALUE,
                            perCallCap
                        )
                    }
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
        const val MAX_CALLS_PER_TURN = 16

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
    return JsonObject(args.filterNot { (key, v) ->
        v == JsonNull && key in setOf("start", "count", "limit", "changes", "replace_markdown")
    })
}

internal class DocumentLimitReached : IllegalStateException()

private fun JsonObject.string(name: String) = getValue(name).jsonPrimitive.let {
    require(it.isString)
    it.content
}

internal class DocumentPassages {
    private data class Passage(val start: Int, val value: String)
    private val issued = mutableMapOf<String, Passage>()

    fun hasReadAll(source: String): Boolean {
        val total = totalLines(source)
        for (line in 1..total) {
            val entry = issued["p$line"] ?: return false
            if (!source.startsWith(entry.value, entry.start)) return false
        }
        return true
    }

    /** Compact line-numbered read that avoids per-line JSON wrapper bloat, enforces a
     *  generous per-call character cap for pagination, and deduplicates lines already
     *  delivered earlier in the same turn so the document is never sent twice. */
    fun read(
        source: String,
        start: Int,
        count: Int,
        maxChars: Int = DEFAULT_READ_CHAR_CAP
    ): String {
        require(start >= 1 && count >= 1)
        val cap = maxChars.coerceAtLeast(MIN_READ_CHAR_CAP)
        val total = totalLines(source)
        if (start > total) {
            return "[no lines at start=$start; document has $total lines]"
        }
        val body = StringBuilder()
        var offset = 0
        var line = 1
        var firstEmitted = -1
        var lastEmitted = -1
        var truncated = false
        var skippedStart = -1
        var skippedEnd = -1
        var emittedFresh = false

        fun flushSkipped() {
            if (skippedStart > 0) {
                if (body.isNotEmpty()) body.append('\n')
                if (skippedStart == skippedEnd) {
                    body.append("[p").append(skippedStart).append(" already returned earlier in this turn]")
                } else {
                    body.append("[p").append(skippedStart).append("-p").append(skippedEnd)
                        .append(" already returned earlier in this turn]")
                }
                skippedStart = -1
                skippedEnd = -1
            }
        }

        while (offset <= source.length && line.toLong() < start.toLong() + count) {
            val end = source.indexOf('\n', offset).let { if (it == -1) source.length else it }
            if (line >= start) {
                val text = source.substring(offset, end).removeSuffix("\r")
                val key = "p$line"
                val previous = issued[key]
                val alreadyDelivered = previous != null && previous.start == offset && previous.value == text
                if (alreadyDelivered) {
                    if (firstEmitted < 0) firstEmitted = line
                    lastEmitted = line
                    if (skippedStart < 0) skippedStart = line
                    skippedEnd = line
                } else {
                    val lineLen = key.length + (if (text.isEmpty()) 1 else 2 + text.length) + 1
                    if (emittedFresh && body.length + lineLen > cap) {
                        truncated = true
                        break
                    }
                    flushSkipped()
                    issued[key] = Passage(offset, text)
                    if (firstEmitted < 0) firstEmitted = line
                    lastEmitted = line
                    if (body.isNotEmpty()) body.append('\n')
                    body.append(key).append(':')
                    if (text.isNotEmpty()) body.append(' ').append(text)
                    emittedFresh = true
                }
            }
            line++
            offset = end + 1
        }
        flushSkipped()
        if (firstEmitted < 0) {
            return "[no lines at start=$start; document has $total lines]"
        }
        val header = buildString {
            append("[lines ").append(firstEmitted).append('-').append(lastEmitted)
                .append(" of ").append(total)
            if (truncated) {
                append(" | truncated at page limit; next_start=").append(lastEmitted + 1)
            } else if (!emittedFresh) {
                append(" | already returned earlier in this turn; reuse those passage IDs")
            }
            append(']')
        }
        return if (!emittedFresh) header else "$header\n$body"
    }

    fun apply(source: String, changes: JsonArray): String {
        require(changes.isNotEmpty())
        val view by lazy { DocumentMarkdown.parse(source) }
        val edits = changes.map { entry ->
            val change = JsonObject(entry.jsonObject.filterNot { (key, value) ->
                value == JsonNull && key in setOf("expected", "replacement", "alignment", "end_passage")
            })
            require(change.keys.all { it in setOf("passage", "end_passage", "expected", "replacement", "alignment") })
            val line = issued.getValue(change.string("passage"))
            require(source.startsWith(line.value, line.start))
            if ("end_passage" in change) {
                require("replacement" in change && "alignment" !in change)
                val endLine = issued.getValue(change.string("end_passage"))
                require(source.startsWith(endLine.value, endLine.start))
                require(endLine.start >= line.start)
                val end = endLine.start + endLine.value.length
                val spanText = source.substring(line.start, end)
                if ("expected" in change) {
                    val expected = change.string("expected")
                    require(expected.isEmpty() || expected == spanText || expected == line.value)
                }
                val replacement = DocumentMarkdown.modelSource(change.string("replacement"))
                SourceEdit(line.start, end, spanText, replacement)
            } else {
                require(("replacement" in change) xor ("alignment" in change))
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
        }
        return DocumentMarkdown.apply(source, edits).also { DocumentMarkdown.validateChange(source, it) }
    }

    companion object {
        // Generous default (~20k tokens) so an ~11k-token artifact still reads in
        // one fast round-trip, while truly huge files paginate safely.
        const val DEFAULT_READ_CHAR_CAP = 80_000
        const val MIN_READ_CHAR_CAP = 4_000
        const val DEFAULT_SEARCH_LIMIT = 25
        const val MAX_SEARCH_LIMIT = 50
        private const val SEARCH_SNIPPET_MAX = 200

        fun totalLines(source: String): Int =
            if (source.isEmpty()) 1 else 1 + source.count { it == '\n' }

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

        fun search(source: String, query: String, start: Int = 1, limit: Int = DEFAULT_SEARCH_LIMIT): String {
            require(start >= 1 && limit >= 1 && query.isNotBlank())
            val maxMatches = limit.coerceAtMost(MAX_SEARCH_LIMIT)
            val total = totalLines(source)
            if (start > total) {
                return "[0 matches for \"$query\" from line $start in $total lines]"
            }
            val matches = StringBuilder()
            var found = 0
            var more = false
            var offset = 0
            var line = 1
            while (offset <= source.length) {
                val end = source.indexOf('\n', offset).let { if (it == -1) source.length else it }
                if (line >= start) {
                    val text = source.substring(offset, end).removeSuffix("\r")
                    val hit = text.indexOf(query, ignoreCase = true)
                    if (hit >= 0) {
                        if (found >= maxMatches) {
                            more = true
                            break
                        }
                        if (matches.isNotEmpty()) matches.append('\n')
                        matches.append('p').append(line).append(": ").append(snippet(text, hit, query.length))
                        found++
                    }
                }
                line++
                offset = end + 1
            }
            val header = buildString {
                append('[').append(found).append(if (found == 1) " match" else " matches")
                    .append(" in ").append(total).append(" lines")
                if (more) append(" | more matches exist; pass start=").append(line)
                append(']')
            }
            return if (found == 0) header else "$header\n$matches"
        }

        private fun snippet(text: String, hit: Int, queryLen: Int): String {
            if (text.length <= SEARCH_SNIPPET_MAX) return text
            val half = ((SEARCH_SNIPPET_MAX - queryLen) / 2).coerceAtLeast(24)
            val from = (hit - half).coerceAtLeast(0)
            val until = (from + SEARCH_SNIPPET_MAX).coerceAtMost(text.length)
            val prefix = if (from > 0) "…" else ""
            val suffix = if (until < text.length) "…" else ""
            return prefix + text.substring(from, until) + suffix
        }
    }
}
