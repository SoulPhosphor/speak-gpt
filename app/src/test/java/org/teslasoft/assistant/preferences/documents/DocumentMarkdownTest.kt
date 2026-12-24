package org.teslasoft.assistant.preferences.documents

import org.junit.Assert.*
import org.junit.Test

class DocumentMarkdownTest {
    private fun parse(s: String) = DocumentMarkdown.parse(s)

    @Test fun keyboardEscapesOnlyOnceAndRespectsInlineCode() {
        fun insert(source: String, at: Int, value: String): MarkdownView {
            val view = parse(source)
            val input = PendingTyping()
            input.change(at, 0, value)
            val edits = input.snapshot(true, view).flatMap { view.typingEdits(it.from, it.until, it.replacement) }
            return parse(DocumentMarkdown.apply(source, edits))
        }
        assertEquals("a*b", insert("`ab`", 1, "*").text)
        val table = "| Name | Size |\n|:---|---:|\n| Wolf | 20 |"
        val view = parse(table)
        val at = view.text.indexOf("Wolf") + 1
        val updated = insert(table, at, "|")
        assertEquals(view.text.replace("Wolf", "W|olf"), updated.text)
        assertEquals(2, updated.rows.last().cells.size)
    }

    @Test fun undoDeletionRestoresTheDeletedStylesWithTypingButtonsOff() {
        val input = PendingTyping()
        val history = TypingHistory()
        input.change(0, 0, "Bold", listOf(InlineFormat.BOLD))
        input.change(4, 0, " plain")
        history.record(0, "Bold plain", "", 1000, pending = input)
        input.change(0, 10, "")
        fun replay(forward: Boolean) = history.replay(forward) { start, count, text, styles ->
            input.change(start, count, text, styles.toList())
        }
        replay(false)
        assertEquals("**Bold** plain", input.snapshot(true).single().replacement)
        replay(true)
        assertTrue(input.empty)
    }

    @Test fun undoAndRedoOperateOnTypingGroupsWithoutRebuildingTheDocument() {
        val edits = TypingHistory()
        val text = StringBuilder("abC")
        edits.record(0, "", "a", 0)
        edits.record(1, "", "b", 10)
        edits.record(2, "", "C", 900)
        fun replay(forward: Boolean) = edits.replay(forward) { start, count, value, _ ->
            text.replace(start, start + count, value)
        }
        replay(false)
        assertEquals("ab", text.toString())
        replay(false)
        assertEquals("", text.toString())
        replay(true)
        assertEquals("ab", text.toString())
        replay(true)
        assertEquals("abC", text.toString())
    }

    @Test fun editsStayLocalAndSurviveCompositionAcrossMultipleRanges() {
        val original = "a".repeat(100000) + " tail"
        val pending = PendingTyping()
        repeat(1000) { pending.change(50000 + it, 0, "x") }
        assertEquals(1, pending.snapshot().size)
        assertEquals(1000, pending.snapshot().single().replacement.length)
        pending.change(50000, 1000, "")
        assertTrue(pending.empty)
        val random = kotlin.random.Random(92)
        val base = original.takeLast(100)
        var expected = base
        repeat(2000) {
            val start = random.nextInt(expected.length + 1)
            val end = (start + random.nextInt(5)).coerceAtMost(expected.length)
            val insert = "wolf".take(random.nextInt(5))
            pending.change(start, end - start, insert)
            expected = expected.replaceRange(start, end, insert)
            assertEquals(expected, pending.visible(base))
        }
    }

    @Test fun editsOnBothSidesOfBoldKeepTheMiddleIntact() {
        val original = parse("first **middle** last")
        val pending = PendingTyping()
        pending.change(0, 5, "beginning")
        pending.change(17, 4, "end")
        val edits = pending.snapshot().flatMap { original.replacement(it.from, it.until, it.replacement) }
        assertEquals("beginning **middle** end", DocumentMarkdown.apply(original.source, edits))
    }

    @Test fun typingModeSurvivesParagraphsButSelectionFormattingStopsAtTheBoundary() {
        for (format in listOf(InlineFormat.BOLD, InlineFormat.ITALIC, InlineFormat.STRIKE)) {
            val marker = format.marker
            val edits = PendingTyping()
            edits.change(0, 0, "One", listOf(format))
            edits.change(3, 0, "\n", listOf(format))
            edits.change(4, 0, "Two", listOf(format))
            edits.change(7, 0, " plain")
            val source = edits.snapshot(true).single().replacement
            assertEquals("${marker}One$marker\n${marker}Two$marker plain", source)
            assertEquals("One\nTwo plain", parse(source).text)
            val selected = parse(parse("One").toggle(0, 3, format))
            assertEquals("${marker}One$marker plain",
                DocumentMarkdown.apply(selected.source, selected.typingEdits(3, 3, " plain")))
            assertEquals("${marker}OneTwo$marker",
                DocumentMarkdown.apply(selected.source, selected.typingEdits(3, 3, "${marker}Two$marker")))
        }
    }

    @Test fun addingItalicsInsideBoldKeepsTheOuterRunOpen() {
        val input = PendingTyping()
        input.change(0, 0, "One", listOf(InlineFormat.BOLD))
        input.change(3, 0, "Two", listOf(InlineFormat.BOLD, InlineFormat.ITALIC))
        input.change(6, 0, "Three", listOf(InlineFormat.BOLD))
        val source = input.snapshot(true).single().replacement
        assertEquals("**One*Two*Three**", source)
        assertEquals("OneTwoThree", parse(source).text)
    }

    @Test fun togglingSeveralParagraphsWrapsOnlyTheirWords() {
        val original = "One\n\nTwo"
        for (format in listOf(InlineFormat.BOLD, InlineFormat.ITALIC, InlineFormat.STRIKE)) {
            val styled = parse(original).toggle(0, original.length, format)
            assertEquals(original, parse(styled).text)
            assertEquals(original, parse(styled).toggle(0, original.length, format))
        }
    }

    @Test fun typingBreakDoesNotDependOnKeyboardBatchSize() {
        val view = parse("Left")
        for (parts in listOf(listOf("\n", "Right"), listOf("\nRight"))) {
            val input = PendingTyping()
            var at = 4
            for (part in parts) {
                input.change(at, 0, part)
                at += part.length
            }
            val edits = input.snapshot().flatMap { view.typingEdits(it.from, it.until, it.replacement) }
            assertEquals("Left\nRight", DocumentMarkdown.apply(view.source, edits))
        }
        assertEquals("Left\n", DocumentMarkdown.apply("Left", view.typingEdits(4, 4, "\n")))
    }

    @Test fun typingPausesAndChangingHeadingKeepEveryWord() {
        val draft = DocumentDraft("")
        for (word in listOf("First", " words", " here", ".")) {
            val view = draft.view()
            val end = view.text.length
            val source = view.replace(end, end, word)
            draft.commit(draft.generation, source, end, end + word.length, parse(source))
        }
        val words = "First words here."
        for (level in listOf(1, 6, 2, 0)) {
            val marker = if (level == 0) "" else "#".repeat(level) + " "
            val next = draft.view().prefix(0, words.length, marker, true)
            draft.commit(draft.generation, next, 0, words.length, parse(next))
            assertEquals(words, draft.view().text)
            assertEquals(level, draft.view().blocks.single().level)
            assertEquals(marker + words, draft.source)
        }
        assertTrue(runCatching { draft.commit(draft.generation, "", 0, 0, parse("wrong")) }.isFailure)
        assertEquals(words, draft.source)
    }

    @Test fun changeOnlyVisibleWordInsideFormatting() {
        val s = "## **Wolf** {.center}\r\n\r\n- nested\r\n  - next\r\n\r\n" +
            "| a | b |\n|:---|---:|\n| 🎵 | c |\n\n~~~md\n# code {.left}\n~~~\n\n\\* {x=y}"
        val view = parse(s)
        assertTrue(view.text.startsWith("Wolf\r\n"))
        assertEquals(s.replace("Wolf", "Raven"), view.replace(0, 4, "Raven"))
        assertEquals(s, view.replace(0, view.text.length, view.text))
        assertEquals(s.replace("center", "right"), view.align(0, 0, DocumentAlignment.RIGHT))
    }

    @Test fun modelAlignmentOnAdjacentLinesSurvivesEditingWithoutExtraBlankLines() {
        val lines = "The last sentence. .center\n— Signed .right"
        val source = DocumentMarkdown.modelSource(lines)
        assertEquals("The last sentence. {.center}\n— Signed {.right}", source)
        DocumentMarkdown.validateChange("", source)
        val view = parse(source)
        assertEquals("The last sentence.\n— Signed", view.text)
        assertEquals(listOf(DocumentAlignment.CENTER, DocumentAlignment.RIGHT), view.blocks.map { it.alignment })
        assertEquals(source.replace("right", "left"), view.align(view.text.length, view.text.length, DocumentAlignment.LEFT))
        assertEquals(source, DocumentMarkdown.modelSource(source))
        assertEquals(lines, parse(lines).text)
        val code = "~~~\nLiteral .center\n~~~\n\n" + "`Example .right`"
        assertEquals(code, DocumentMarkdown.modelSource(code))
        assertTrue(runCatching { DocumentMarkdown.validateChange("", "Bad {.center} {.right}") }.isFailure)
    }

    @Test fun blockAttributesHaveExactOwners() {
        val source = "# Meeting Notes {.center}\n\n**December** {.right}\n\n[Hello](https://test.invalid) {.justify}\n\nNext! {.left}"
        val view = parse(source)
        assertEquals("Meeting Notes\n\nDecember\n\nHello\n\nNext!", view.text)
        assertEquals(listOf("CENTER","RIGHT","JUSTIFY","LEFT"), view.blocks.map { it.alignment?.name })
        assertEquals(source.replace(" {.right}", ""), view.align(16, 16, null))
        assertEquals(source.replace("justify", "left"), view.align(26, 26, DocumentAlignment.LEFT))
    }

    @Test fun unsupportedSyntaxAndCodeStayInert() {
        val source = "~~~\ncode {.right}\n~~~\n\nLiteral {.other}\n\n`{.justify}`\n\n| A | B |\n|:---|---:|\n| a {.left} | b |"
        assertTrue(parse(source).blocks.none { it.alignment != null })
        assertEquals(source, parse(source).align(2, 2, DocumentAlignment.CENTER))
    }

    @Test fun toggleOnlyRequestedCharacters() {
        for (format in InlineFormat.entries) {
            val s = "A word here."
            val result = parse(s).toggle(2, 6, format)
            assertEquals(s, parse(result).text)
            assertEquals(s, parse(result).toggle(2, 6, format))
        }
    }

    @Test fun rejectStaleOverlappingAndBrokenUnicodeEdits() {
        val source = "🐺abc"
        val valid = SourceEdit(2, 4, "ab", "cd")
        for (bad in listOf(SourceEdit(1,1,"","!"), SourceEdit(4,5,"x","!"), SourceEdit(3,4,"b","!"))) {
            assertTrue(runCatching { DocumentMarkdown.apply(source, listOf(valid,bad)) }.isFailure)
        }
        assertEquals("🐺cdc", DocumentMarkdown.apply(source, listOf(valid)))
    }

    @Test fun splitJoinAndUndoPreserveNeighbor() {
        val draft = DocumentDraft("abcd {.right}\n\nNext {.center}")
        val split = draft.view().replace(2, 2, "\n")
        assertEquals("ab {.right}\n\ncd {.right}\n\nNext {.center}", split)
        draft.commit(0, split, 2, 4)
        val left = draft.view().align(4, 4, DocumentAlignment.LEFT)
        draft.commit(1, left, 4, 4)
        assertEquals("abcd {.right}\n\nNext {.center}", draft.view().replace(2, 4, ""))
        assertEquals(4, draft.undo())
        assertEquals(split, draft.source)
        assertEquals(4, draft.redo())
        assertEquals(left, draft.source)
        assertTrue(runCatching { draft.commit(0, "stale", 0, 0) }.isFailure)
    }

    @Test fun emptyParagraphCanCarryAlignment() {
        val empty = parse("").align(0, 0, DocumentAlignment.JUSTIFY)
        assertEquals("", parse(empty).text)
        assertEquals("word {.justify}", parse(empty).replace(0, 0, "word"))
    }

    @Test fun textRemainsLiteralAndMarkdownExportsExactly() {
        val text = "# hello\n\n*hi* {.left} [a](b) 🐺"
        val source = DocumentMarkdown.literal(text)
        assertEquals(text, parse(source).text)
        for (ext in listOf("md","txt")) {
            val output = java.io.ByteArrayOutputStream()
            DocumentExport.write(source, ext, output)
            assertEquals(if (ext == "md") source else text, output.toString("UTF-8"))
        }
    }

    @Test fun listsAndQuotesHaveVisibleTextAndReversibleControls() {
        val source = "1. One\n2. **Two**\n\n> Quote\n\n- Item"
        val view = parse(source)
        assertEquals("One\nTwo\n\nQuote\n\nItem", view.text)
        assertEquals(listOf(BlockKind.NUMBER, BlockKind.NUMBER, BlockKind.QUOTE, BlockKind.BULLET),
            view.blocks.map { it.kind })
        assertEquals("One\n**Two**\n\n> Quote\n\n- Item", view.prefix(0, 7, "1. ", false))
        assertEquals(source.replace("One","First"), view.replace(0,3,"First"))
        val bytes = java.io.ByteArrayOutputStream()
        DocumentExport.write(source, "txt", bytes)
        assertEquals(source.replace("**",""), bytes.toString("UTF-8"))
    }

    @Test fun multilineQuoteHidesEverySourceMarkerWithoutChangingItsWords() {
        val source = "> Here is what nobody tells you:\n> it does not fade. It *crystallizes*.\n" +
            "> The lives we lived blur like watercolor.\n> The ones we didn't harden into glass."
        val view = parse(source)
        assertEquals("Here is what nobody tells you:\nit does not fade. It crystallizes.\n" +
            "The lives we lived blur like watercolor.\nThe ones we didn't harden into glass.", view.text)
        assertEquals(source.replace("crystallizes", "settles"),
            view.replace(view.text.indexOf("crystallizes"), view.text.indexOf("crystallizes") + 12, "settles"))
    }

    @Test fun modelSpacingEntityBecomesSpaceOnlyOutsideCode() {
        val source = "Before&nbsp;after\n\n&nbsp;\n\n`&nbsp;`\n\n~~~\n&nbsp;\n~~~"
        assertEquals("Before after\n\n \n\n`&nbsp;`\n\n~~~\n&nbsp;\n~~~",
            DocumentMarkdown.modelSource(source))
    }

    @Test fun insertionAndSuperscriptStayDistinctFromLiteralPunctuation() {
        val view = parse("++word++ and x^2^")
        assertEquals("word and x2", view.text)
        assertEquals(listOf(InlineFormat.INSERTED, InlineFormat.SUPERSCRIPT), view.spans.map { it.format })
        assertEquals("x^2^", parse(DocumentMarkdown.literal("x^2^")).text)
    }

    @Test fun editOneTableCellWithoutChangingColumnsOrCaption() {
        val source = "| Name | Size | Other |\n|:---|---:|:---:|\n| **Wolf** | 20 ||\n[Caption]"
        val view = parse(source)
        assertEquals("Name\tSize\tOther\nWolf\t20\nCaption", view.text)
        val start = view.text.indexOf("Wolf")
        assertEquals(source.replace("Wolf", "Fox"), view.replace(start, start + 4, "Fox"))
        assertEquals(2, view.rows.last().cells.last().span)
        assertEquals("right", view.rows.last().cells.last().alignment)
        assertTrue(runCatching { view.replace(start, start + 6, "bad") }.isFailure)
    }

    @Test fun escapedPunctuationMovesWithItsVisibleCharacter() {
        val view = parse("\\*abc")
        assertEquals("abc", view.replace(0, 1, ""))
        assertEquals("x\\*abc", view.replace(0, 0, "x"))
        assertEquals("xabc", view.replace(0, 1, "x"))
        val multiple = parse(DocumentMarkdown.literal("a*b.c!"))
        assertEquals("aX\\!", multiple.replace(1, 5, "X"))
        assertEquals("# abc", parse("# \\*abc").replace(0, 1, ""))
        assertEquals("x", parse("a**b**c").replace(0, 3, "x"))
        assertEquals("**ab**X*gh*", parse("**abcd** to *efgh*").replace(2, 10, "X"))
        assertEquals("X after", parse("before **bold** after").replace(0, 11, "X"))
    }

    @Test fun styleBeforeFirstKeystrokeKeepsMarkersOutsideTheText() {
        for (marker in listOf("# ", "###### ", "- ", "1. ", "> ")) {
            val heading = marker.startsWith("#")
            val source = parse("").prefix(0, 0, marker, heading)
            assertEquals(marker, source)
            assertEquals("", parse(source).text)
            val aligned = parse(source).align(0, 0, DocumentAlignment.CENTER)
            val typed = parse(aligned).replace(0, 0, "Wolf")
            assertEquals(marker + "Wolf {.center}", typed)
            assertEquals("Wolf", parse(typed).text)
            assertEquals("", parse(source).prefix(0, 0, if (heading) "" else marker, heading))
        }
    }

    @Test fun escapeImportKeepsOrdinaryProseCleanAndProtectsMarkdownSyntax() {
        val prose = "Dear friend, hello! (See section 2-3.) It's well-known: a + b = c > 0 and item #5."
        val escapedProse = DocumentMarkdown.escapeImport(prose)
        assertEquals(prose, escapedProse)
        assertEquals(prose, parse(escapedProse).text)

        val syntaxHeavy = listOf(
            "# Not a heading",
            "  - Not a bullet",
            "1. Not an ordered list",
            "2) Not a paren list",
            "> Not a quote",
            "---",
            "===",
            "*italic* **bold** _under_ ~~strike~~ ++ins++ x^2^ `code`",
            "[link](https://example.com) ![img](https://example.com/a.png)",
            "Center text {.center}",
            "| col1 | col2 |",
            "backslash \\ stays literal"
        ).joinToString("\n\n")
        val escapedSyntax = DocumentMarkdown.escapeImport(syntaxHeavy)
        val parsed = parse(escapedSyntax)
        assertEquals(syntaxHeavy, parsed.text)
        assertTrue(parsed.spans.isEmpty())
        assertTrue(parsed.rows.isEmpty())
        assertTrue(parsed.blocks.all { it.level == 0 && it.kind == null && it.alignment == null })
    }
}
