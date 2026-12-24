package org.teslasoft.assistant.preferences.documents

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.teslasoft.assistant.conversation.reply.ReplyPiece
import org.teslasoft.assistant.imagegen.StreamedToolCallAssembler
import kotlinx.serialization.json.*
import com.aallam.openai.api.chat.*
import com.aallam.openai.api.model.ModelId
import org.junit.Assert.*
import org.junit.Test

class DocumentToolsTest {
    @Test fun streamedDocumentCallSurvivesSplitArgumentsAndUsageTrailer() {
        val json = Json { ignoreUnknownKeys = true }
        val assembler = StreamedToolCallAssembler()
        val reply = DocumentReply()
        var completed = false
        fun receive(choices: String) {
            val wire = """{"id":"fixture","object":"chat.completion.chunk","created":1,"model":"fixture","choices":$choices}"""
            val piece = ReplyPiece.of(json.decodeFromString<ChatCompletionChunk>(wire))
            if (!piece.finishReason.isNullOrBlank()) completed = reply.completed(piece.finishReason, piece.whole)
            piece.toolCalls.forEach { assembler.accept(it.index, it.id, it.name, it.arguments) }
        }
        receive("""[{"index":0,"delta":{"role":"assistant","tool_calls":[{"index":0,"id":"a","type":"function","function":{"name":"create_document","arguments":""}}]},"finish_reason":null}]""")
        receive("""[{"index":0,"delta":{"tool_calls":[{"index":0,"function":{"arguments":"{\"markdown\":\"# First"}}]},"finish_reason":null}]""")
        assertFalse(completed)
        receive("""[{"index":0,"delta":{"tool_calls":[{"index":0,"function":{"arguments":" line\\n\\n**Second**\"}"}}]},"finish_reason":null}]""")
        receive("""[{"index":0,"delta":{},"finish_reason":"tool_calls"}]""")
        receive("[]")
        assertTrue(completed)
        val call = assembler.assembled().single()
        assertEquals(DocumentTools.CREATE, call.name)
        assertEquals("# First line\n\n**Second**", documentArguments(call.arguments).getValue("markdown").jsonPrimitive.content)
    }

    @Test fun nullableArgumentsAndBlankDocumentInsertion() {
        val args = documentArguments(JsonPrimitive("""{"id":"abc","start":null,"count":null}""").toString())
        assertEquals(setOf("id"), args.keys)
        val passages = DocumentPassages()
        passages.read("", 1, 1)
        val edits = Json.parseToJsonElement(
            """[{"passage":"p1","expected":"","replacement":"First words","alignment":null}]"""
        ).jsonArray
        assertEquals("First words", passages.apply("", edits))
        passages.read("Existing", 1, 1)
        assertTrue(runCatching { passages.apply("Existing", edits) }.isFailure)
        assertTrue(runCatching { documentArguments("""{"markdown":"cut""") }.isFailure)
    }

    @Test fun aBlankHasAnExplicitWriteToolWithoutAReadOrTitleGuess() {
        val blank = DocumentSummary("id1", "Document 1", 1, DocumentAccess.AVAILABLE, 0, DocumentAuthor.USER, empty = true)
        val data = checkNotNull(DocumentTools.descriptors(listOf(blank))).content.orEmpty()
        assertTrue(data.contains("\"empty\":true"))
        assertTrue(data.contains("\"write_tool\":\"fill_document\""))
        val locked = checkNotNull(DocumentTools.descriptors(listOf(blank.copy(access = DocumentAccess.LOCKED))))
        assertFalse(locked.content.orEmpty().contains("write_tool"))
        val body = checkNotNull(DocumentTools.descriptors(listOf(blank.copy(empty = false))))
        assertTrue(body.content.orEmpty().contains("\"write_tool\":\"edit_document\""))
        val tools = DocumentTools(true, true, false, false, false, fill = true)
        val schema = Json.encodeToString(tools.definitions)
        assertTrue(schema.contains("fill_document"))
        assertTrue(schema.contains("If the user asks to create an artifact, call create_document"))
        assertFalse(schema.contains("edit_document"))
        assertFalse(schema.contains(blank.title))
        assertFalse(Json.encodeToString(tools.copy(fill = false).definitions).contains("fill_document"))
    }

    @Test fun schemasRemainStableAndDetachedDataIsAbsent() {
        val first = DocumentSummary("id1","title-one",1,DocumentAccess.AVAILABLE,0,DocumentAuthor.USER)
        val hidden = first.copy(id="id0",title="private",access=DocumentAccess.DETACHED)
        val tools = DocumentTools(true,true,true,false,false)
        val before = Json.encodeToString(tools.definitions)
        val after = Json.encodeToString(tools.copy().definitions)
        assertEquals(before, after)
        assertFalse(before.contains(first.title))
        assertEquals(1, Regex("Use Markdown").findAll(before).count())
        val data = Json.encodeToString(DocumentTools.descriptors(listOf(first,hidden)))
        assertFalse(data.contains("private"))
        assertFalse(data.contains("id0"))
        assertNull(DocumentTools.descriptors(listOf(hidden)))
        assertFalse(Json.encodeToString(DocumentTools(false,true,false,false,false).definitions).contains("Use Markdown"))
    }

    @Test fun stableSerializedPrefixAndScopedEdits() {
        val original = DocumentSummary("a", "first", 1, DocumentAccess.AVAILABLE, 0, DocumentAuthor.USER)
        val tools = DocumentTools(true,true,true,false,false)
        fun request(item: DocumentSummary) = ChatCompletionRequest(
            model = ModelId("fixture"),
            messages = listOf(ChatMessage(ChatRole.System, "persona"), ChatMessage(ChatRole.User,"history"),
                ChatMessage(ChatRole.Assistant, "answer"), checkNotNull(DocumentTools.descriptors(listOf(item))),
                ChatMessage(ChatRole.User, "latest")), tools = tools.definitions
        )
        val a = request(original)
        val b = request(original.copy(title = "second", revision = 2))
        val before = Json.encodeToString(a)
        val after = Json.encodeToString(b)
        assertTrue(before.commonPrefixWith(after).length > before.indexOf("Document data"))
        assertEquals(Json.encodeToString(a.tools), Json.encodeToString(b.tools))
        assertTrue(before.indexOf("answer") < before.indexOf("Document data"))
        assertTrue(before.indexOf("Document data") < before.indexOf("latest"))
        val scoped = DocumentPassages()
        val source = "private\n\nWolf {.center}\n\nFooter"
        val read = scoped.read(source, 3, 1)
        assertFalse(read.contains("private"))
        assertFalse(read.contains("Footer"))
        val changes = Json.parseToJsonElement("""[{"passage":"p3","expected":"Wolf {.center}","replacement":"Owl"}]""").jsonArray
        assertEquals(source.replace("Wolf", "Owl"), scoped.apply(source, changes))
        assertTrue(runCatching { DocumentPassages().apply(source, changes) }.isFailure)
        assertTrue(runCatching { scoped.apply(source.replace("Wolf","Dog"),changes) }.isFailure)
        assertTrue(runCatching { scoped.apply(source,JsonArray(changes + changes)) }.isFailure)
    }

    @Test fun changeOnlyAlignmentWhilePreservingOtherBlocksAndCode() {
        val source = "# Meeting Notes {.center}\n\nDecember 20, 2026 {.right}\n\n" +
            "The committee met to review the proposal. {.justify}\n\nNext Steps {.left}"
        val target = DocumentPassages()
        target.read(source, 5, 1)
        val alignment = Json.parseToJsonElement(
            """[{"passage":"p5","expected":"committee","alignment":"right"}]"""
        ).jsonArray
        assertEquals(source.replace("justify", "right"), target.apply(source, alignment))
        val broken = Json.parseToJsonElement(
            """[{"passage":"p5","expected":"proposal.","replacement":"proposal. {.center}"}]"""
        ).jsonArray
        assertTrue(runCatching { target.apply(source, broken) }.isFailure)
        DocumentMarkdown.validateChange("", "~~~\nExample {.center} {.right}\n~~~")
        DocumentMarkdown.validateChange("", "Literal `{.left} {.center}`")
    }

    @Test fun descriptorsIncludeSizeAndSchemasOfferSearchAndRewriteGuidance() {
        val doc = DocumentSummary(
            id = "doc-1", title = "Long Letter", revision = 2, access = DocumentAccess.AVAILABLE,
            editedAt = 0L, author = DocumentAuthor.USER, empty = false, lines = 450, chars = 44_000
        )
        val descriptor = checkNotNull(DocumentTools.descriptors(listOf(doc))).content.orEmpty()
        assertTrue(descriptor.contains("\"lines\":450"))
        assertTrue(descriptor.contains("\"approx_tokens\":11000"))

        val tools = DocumentTools(create = true, read = true, edit = true, autoCreate = false, autoEdit = false)
        val schema = Json.encodeToString(tools.definitions)
        assertTrue(schema.contains(DocumentTools.SEARCH))
        assertTrue(schema.contains("replace_markdown"))
        assertTrue(schema.contains("end_passage"))
        assertTrue(schema.contains("separate artifact"))
        assertFalse(schema.contains("Long Letter"))
        assertEquals(1, Regex("Use Markdown").findAll(schema).count())
    }

    @Test fun compactReadPagesLargeDocumentsDeduplicatesRepeatsAndHandlesOutOfRange() {
        val source = (1..40).joinToString("\n") { i -> "Line $i: " + "word ".repeat(40) }
        val passages = DocumentPassages()

        // Page 1 hits the cap and reports next_start cleanly.
        val page1 = passages.read(source, 1, Int.MAX_VALUE, maxChars = DocumentPassages.MIN_READ_CHAR_CAP)
        assertTrue(page1.startsWith("[lines 1-"))
        assertTrue(page1.contains("truncated at page limit; next_start="))
        assertFalse(page1.contains("\"passage\""))
        assertFalse(passages.hasReadAll(source))

        // Re-reading the first 5 lines must NOT re-emit their text.
        val repeat = passages.read(source, 1, 5, maxChars = DocumentPassages.MIN_READ_CHAR_CAP)
        assertTrue(repeat.contains("already returned earlier in this turn"))
        assertFalse(repeat.contains("Line 1: word"))

        // Paginate until the entire document has been read; overlapping start=1 still skips already-sent lines.
        var nextStart = Regex("""next_start=(\d+)""").find(page1)!!.groupValues[1].toInt()
        var guard = 0
        while (guard++ < 20) {
            val page = passages.read(source, nextStart, Int.MAX_VALUE, maxChars = DocumentPassages.MIN_READ_CHAR_CAP)
            val match = Regex("""next_start=(\d+)""").find(page) ?: break
            nextStart = match.groupValues[1].toInt()
        }
        assertTrue(passages.hasReadAll(source))

        // Out-of-range start returns a clean message instead of throwing.
        val pastEnd = passages.read(source, 999, 10)
        assertTrue(pastEnd.contains("no lines at start=999"))
        assertTrue(pastEnd.contains("40 lines"))
    }

    @Test fun searchDocumentFindsCaseInsensitiveMatchesClipsLongLinesAndPaginates() {
        val longLine = "prefix ".repeat(30) + "IMPORTANT BUDGET TARGET" + " suffix".repeat(30)
        val source = listOf("Opening line", "Budget overview", longLine, "Closing budget note").joinToString("\n")

        val firstPage = DocumentPassages.search(source, "budget", start = 1, limit = 2)
        assertTrue(firstPage.contains("[2 matches in 4 lines | more matches exist; pass start=4]"))
        assertTrue(firstPage.contains("p2: Budget overview"))
        assertTrue(firstPage.contains("p3: …"))
        assertTrue(firstPage.contains("IMPORTANT BUDGET TARGET"))
        assertFalse(firstPage.contains("p4:"))

        val secondPage = DocumentPassages.search(source, "budget", start = 4, limit = 2)
        assertTrue(secondPage.contains("[1 match in 4 lines]"))
        assertTrue(secondPage.contains("p4: Closing budget note"))

        val none = DocumentPassages.search(source, "nonexistent")
        assertEquals("[0 matches in 4 lines]", none)
    }

    @Test fun rangeEditReplacesContiguousLinesWithoutRepeatingOldText() {
        val source = "Header\n\nOld paragraph one.\nOld paragraph two.\nOld paragraph three.\n\nFooter"
        val passages = DocumentPassages()
        passages.read(source, 1, 10)

        val rangeEdit = Json.parseToJsonElement(
            """[{"passage":"p3","end_passage":"p5","replacement":"Brand new concise section."}]"""
        ).jsonArray
        assertEquals("Header\n\nBrand new concise section.\n\nFooter", passages.apply(source, rangeEdit))

        // Unread end_passage is rejected.
        val partial = DocumentPassages()
        partial.read(source, 1, 3)
        assertTrue(runCatching { partial.apply(source, rangeEdit) }.isFailure)
    }
}
