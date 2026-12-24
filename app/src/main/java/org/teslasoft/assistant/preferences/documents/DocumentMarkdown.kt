package org.teslasoft.assistant.preferences.documents

import com.vladsch.flexmark.ast.*
import com.vladsch.flexmark.ext.attributes.AttributesExtension
import com.vladsch.flexmark.ext.attributes.AttributesNode
import com.vladsch.flexmark.ext.gfm.strikethrough.Strikethrough
import com.vladsch.flexmark.ext.gfm.strikethrough.StrikethroughExtension
import com.vladsch.flexmark.ext.gfm.tasklist.TaskListExtension
import com.vladsch.flexmark.ext.tables.*
import com.vladsch.flexmark.parser.Parser
import com.vladsch.flexmark.ext.ins.Ins
import com.vladsch.flexmark.ext.ins.InsExtension
import com.vladsch.flexmark.ext.superscript.Superscript
import com.vladsch.flexmark.ext.superscript.SuperscriptExtension

internal enum class DocumentAlignment {
    LEFT, CENTER, RIGHT, JUSTIFY;
    val attribute get() = "{." + name.lowercase() + "}"
}

internal enum class InlineFormat(val marker: String) {
    BOLD("**"), ITALIC("*"), STRIKE("~~"), INSERTED("++"), SUPERSCRIPT("^")
}

/** Offsets are half-open UTF-16 ranges, as in Android's Editable and Flexmark. */
internal data class SourceEdit(val from: Int, val until: Int, val expected: String, val replacement: String)

internal class DocumentAlignmentConflict : IllegalArgumentException()

internal object DocumentMarkdown {
    private val parser by lazy {
        Parser.builder().extensions(listOf(
            AttributesExtension.create(), TablesExtension.create(), TaskListExtension.create(),
            StrikethroughExtension.create(), InsExtension.create(), SuperscriptExtension.create()
        )).build()
    }

    fun apply(source: String, edits: List<SourceEdit>): String = buildString(source.length) {
        var cursor = 0
        var previousStart = -1
        for (edit in edits.sortedBy { it.from }) {
            val (start, end, expected, replacement) = edit
            require(start >= cursor && start > previousStart && end in start..source.length)
            require(expected.length == end - start && source.startsWith(expected, start))
            for (offset in listOf(start, end)) {
                require(offset == 0 || offset == source.length ||
                    !(source[offset].isLowSurrogate() && source[offset - 1].isHighSurrogate()))
            }
            append(source, cursor, start)
            append(replacement)
            previousStart = start
            cursor = end
        }
        append(source, cursor, source.length)
    }

    fun literal(text: String): String = buildString {
        for (c in text) {
            if (c in "\\`*_{}[]<>()#+-.!|~>=^") append('\\')
            append(c)
        }
    }

    /** Context-aware escaping for imported plain text and Word runs: only escape
     *  syntax characters where Markdown/Flexmark would interpret them, avoiding
     *  backslash bloat on ordinary prose punctuation like periods, hyphens,
     *  parentheses, and exclamation marks. */
    fun escapeImport(
        text: String,
        atLineStart: Boolean = true,
        splitRuns: Boolean = false
    ): String = buildString(text.length) {
        var lineStart = atLineStart
        var leadingDigits = 0
        for (i in text.indices) {
            val c = text[i]
            if (c == '\n') {
                append(c)
                lineStart = true
                leadingDigits = 0
                continue
            }
            if (c == '\r') {
                append(c)
                continue
            }
            val next = text.getOrNull(i + 1)
            val prev = text.getOrNull(i - 1)
            val needsEscape = when {
                c in "\\`*_~^[]{}<|" -> true
                c == '!' -> next == '[' || (splitRuns && i == text.lastIndex)
                c == '+' -> lineStart || prev == '+' || next == '+' || (splitRuns && (i == 0 || i == text.lastIndex))
                lineStart && c in "#->=" -> true
                lineStart && leadingDigits in 1..9 && (c == '.' || c == ')') -> true
                // Across split Word runs, a run starting with '.' or ')' right after a
                // digit-only prefix could still form an ordered list marker.
                splitRuns && lineStart && i == 0 && (c == '.' || c == ')') -> true
                else -> false
            }
            if (needsEscape) append('\\')
            append(c)
            if (lineStart) {
                when {
                    leadingDigits == 0 && (c == ' ' || c == '\t') -> Unit
                    c in '0'..'9' && leadingDigits < 10 -> leadingDigits++
                    else -> {
                        lineStart = false
                        leadingDigits = 0
                    }
                }
            }
        }
    }

    // Only inspect parsed attribute nodes. Code and escaped examples are data.
    // Existing unsupported syntax can still round-trip on unrelated edits.
    fun validateChange(before: String, after: String) {
        // Without two alignment tokens no paragraph can have a conflict.
        // Do not invoke the renderer to authorize a plain document write.
        if (alignmentToken.findAll(after).take(2).count() < 2) return
        val invalid = parse(after).conflicts.toMutableList()
        if (invalid.isEmpty()) return
        if (before.isNotEmpty()) for (existing in parse(before).conflicts) invalid.remove(existing)
        if (invalid.isNotEmpty()) throw DocumentAlignmentConflict()
    }

    fun validateParsed(before: MarkdownView, after: MarkdownView) {
        if (after.conflicts.isEmpty()) return
        val invalid = after.conflicts.toMutableList()
        for (existing in before.conflicts) invalid.remove(existing)
        if (invalid.isNotEmpty()) throw DocumentAlignmentConflict()
    }

    // Accept a missing pair of braces only in model output, at the end of
    // ordinary text. Never process code blocks, links, escapes or inline code.
    private val bareAlignment = Regex(""" \.(center|right|left|justify)(?=[ \t]*\r?$)""", RegexOption.MULTILINE)

    fun modelSource(source: String): String {
        if (!bareAlignment.containsMatchIn(source) && "&nbsp;" !in source) return source
        val edits = mutableListOf<SourceEdit>()
        for (node in parser.parse(source).descendants) {
            // Flexmark recognizes entities outside code as their own nodes.
            // Models sometimes emit HTML spacing into an otherwise Markdown
            // document; store a real space instead of displaying the entity.
            if (node.javaClass.simpleName == "HtmlEntity" && node.chars.toString() == "&nbsp;") {
                edits.add(SourceEdit(node.startOffset, node.endOffset, "&nbsp;", " "))
                continue
            }
            if (node !is Text || (node.parent !is Paragraph && node.parent !is Heading)) continue
            val text = node.chars.toString()
            for (match in bareAlignment.findAll(text)) {
                val from = node.startOffset + match.range.first
                val end = from + match.value.length
                if (!source.startsWith(match.value, from)) continue
                var until = end
                while (until < source.length && source[until] in " \t") until++
                if (until < source.length && source[until] !in "\r\n") continue
                val alignment = DocumentAlignment.entries.single { it.name.lowercase() == match.groupValues[1] }
                edits.add(SourceEdit(from, until, source.substring(from, until), " " + alignment.attribute))
            }
        }
        return if (edits.isEmpty()) source else apply(source, edits)
    }

    private val alignmentToken = Regex("""(?:^|[ {])\.(left|center|right|justify)(?=[ }])""")

    // A newly styled, still-empty block can lack a Flexmark paragraph.
    // Keep its prefix and alignment around the insertion point, outside the text.
    private val emptyBlock = Regex("""(- |1\. |> )?(#{1,6} )?( \{\.(left|right|center|justify)\})?""")

    private val orderedList = Regex("""^[0-9]{1,9}[.)](?: |$)""")

    fun parse(source: String): MarkdownView {
        emptyBlock.matchEntire(source)?.let { match ->
            val prefix = match.groupValues[1]
            val heading = match.groupValues[2]
            val kind = when (prefix) {
                "- " -> BlockKind.BULLET
                "1. " -> BlockKind.NUMBER
                "> " -> BlockKind.QUOTE
                else -> null
            }
            val alignment = DocumentAlignment.entries.find { it.name.lowercase() == match.groupValues[4] }
            val block = MarkdownBlock(prefix.length, prefix.length + heading.length, source.length,
                heading.trim().length, alignment, kind, prefix, 0)
            return MarkdownView(source, listOf(source.indices), emptyList(), listOf(block),
                emptyList(), emptySet(), emptyList(), java.util.BitSet())
        }
        // The editor frequently reparses a single ordinary paragraph or heading.
        // Avoid constructing a syntax tree when there is no other Markdown syntax.
        val level = source.takeWhile { it == '#' }.length
        val body = if (level in 1..6 && source.getOrNull(level) == ' ') level + 1 else 0
        if (body < source.length && source[body].isLetterOrDigit() &&
            (body until source.length).all { source[it].isLetterOrDigit() || source[it] in " .,!?;:’'()-" } &&
            !orderedList.containsMatchIn(source)) {
            val block = MarkdownBlock(0, source.length, source.length, level, null, null, "", 0)
            return MarkdownView(source, listOf(0 until body), emptyList(), listOf(block),
                emptyList(), emptySet(), emptyList(), java.util.BitSet())
        }
        val root = parser.parse(source)
        val hidden = mutableListOf<IntRange>()
        val spans = mutableListOf<MarkdownSpan>()
        val blocks = mutableListOf<MarkdownBlock>()
        val rows = mutableListOf<MarkdownRow>()
        val conflicts = mutableListOf<String>()
        val tabs = mutableSetOf<Int>()
        val escapes = java.util.BitSet()
        fun hide(start: Int, end: Int) {
            if (end > start) hidden.add(start until end)
        }
        for (node in root.descendants) {
            if (node is TableSeparator) {
                val newline = source.indexOf('\n', node.endOffset)
                hide(node.startOffset, if (newline < 0) node.endOffset else newline + 1)
            }
            if (node is TableCaption) {
                hide(node.startOffset, node.startOffset + 1)
                hide(node.endOffset - 1, node.endOffset)
            }
            if (node is TableRow && node.parent !is TableSeparator) {
                val cells = node.children.filterIsInstance<TableCell>().map {
                    MarkdownCell(it.text.startOffset, it.text.endOffset, it.span,
                        it.alignment?.name?.lowercase())
                }
                if (cells.isNotEmpty() && cells.all { it.start >= node.startOffset && it.end <= node.endOffset }) {
                    var cursor = node.startOffset
                    for ((index, cell) in cells.withIndex()) {
                        if (index > 0 && cursor < cell.start) tabs.add(cursor++)
                        hide(cursor, cell.start)
                        cursor = cell.end
                    }
                    hide(cursor, node.endOffset)
                    rows.add(MarkdownRow(node.startOffset, node.endOffset,
                        checkNotNull(node.parent?.parent).startOffset, node.parent is TableHead, cells))
                }
            }
            if (node is Heading || node is Paragraph) {
                val heading = node as? Heading
                val start = node.startOffset
                val line = source.lastIndexOf('\n', start - 1) + 1
                val prefix = source.substring(line, start)
                val kind = when {
                    node.parent is BulletListItem && prefix.trim() in listOf("-", "*", "+") -> BlockKind.BULLET
                    node.parent is OrderedListItem && prefix.trim().matches(Regex("[0-9]+[.)]")) -> BlockKind.NUMBER
                    node.parent is BlockQuote && prefix.trim() == ">" -> BlockKind.QUOTE
                    else -> null
                }
                if (kind != null) hide(line, start)
                if (kind == BlockKind.QUOTE) {
                    // Flexmark makes one Paragraph for several quoted lines.
                    // Its first marker is in `prefix`; subsequent markers sit
                    // inside the paragraph's character range.
                    var nextLine = source.indexOf('\n', start)
                    while (nextLine >= 0 && nextLine + 1 < node.endOffset) {
                        val marker = nextLine + 1
                        if (source.startsWith("> ", marker)) hide(marker, marker + 2)
                        else if (source[marker] == '>') hide(marker, marker + 1)
                        nextLine = source.indexOf('\n', marker)
                    }
                }
                val hasTitle = heading != null && heading.text.isNotEmpty()
                var end = if (hasTitle) checkNotNull(heading).text.endOffset else node.endOffset
                while (end > start && source[end - 1] in "\r\n") end--
                if (heading != null) {
                    hide(start, if (hasTitle) heading.text.startOffset else end)
                    hide(end, node.endOffset)
                }
                val attrs = node.children.filterIsInstance<AttributesNode>()
                // A soft line break normally stays in one Markdown paragraph.
                // An explicit alignment at a line end closes its own block
                // without adding a second newline to the user's document.
                var first = start
                var markers = 0
                for (attr in attrs) {
                    markers += alignmentToken.findAll(attr.chars.toString()).count()
                    val after = attr.endOffset
                    if (heading != null || kind != null || after >= end || source[after] !in "\r\n" ||
                        attr.startOffset <= first || source[attr.startOffset - 1] != ' ') continue
                    val align = DocumentAlignment.entries.find { it.attribute == attr.chars.toString() } ?: continue
                    if (markers > 1) conflicts.add(source.substring(first, after))
                    val stop = attr.startOffset - 1
                    hide(stop, after)
                    blocks.add(MarkdownBlock(first, stop, after, 0, align, null, "", 0))
                    first = after + if (source.startsWith("\r\n", after)) 2 else 1
                    markers = 0
                }
                if (markers > 1) conflicts.add(source.substring(first, end))
                val last = node.lastChild as? AttributesNode
                val alignment = last?.takeIf {
                    it.endOffset == end && it.startOffset > first && source[it.startOffset - 1] == ' '
                }?.let { attr -> DocumentAlignment.entries.find { it.attribute == attr.chars.toString() } }
                val contentEnd = if (alignment == null) end else checkNotNull(last).startOffset - 1
                hide(contentEnd, end)
                blocks.add(MarkdownBlock(minOf(first, contentEnd), contentEnd, end, heading?.level ?: 0, alignment,
                    kind, if (kind == null) "" else prefix, node.parent?.parent?.startOffset ?: 0))
            }
            if (node is Text && node.parent !is Code) {
                var i = node.startOffset
                while (i + 1 < node.endOffset) {
                    if (source[i] == '\\' && source[i + 1] in "\\`*_{}[]<>()#+-.!|~>=^") {
                        escapes.set(i)
                        hide(i, i + 1)
                        i++
                    }
                    i++
                }
            }
            val format = when (node) {
                is StrongEmphasis -> InlineFormat.BOLD
                is Emphasis -> InlineFormat.ITALIC
                is Strikethrough -> InlineFormat.STRIKE
                is Ins -> InlineFormat.INSERTED
                is Superscript -> InlineFormat.SUPERSCRIPT
                else -> null
            }
            val text = when (node) {
                is StrongEmphasis -> node.text
                is Emphasis -> node.text
                is Strikethrough -> node.text
                is Ins -> node.text
                is Superscript -> node.text
                is Link -> node.text
                is Code -> node.text
                else -> continue
            }
            if (text.isEmpty()) continue
            hide(node.startOffset, text.startOffset)
            hide(text.endOffset, node.endOffset)
            spans.add(MarkdownSpan(node.startOffset, text.startOffset, text.endOffset, node.endOffset,
                format, (node as? Link)?.url?.toString(), node is Code))
        }
        return MarkdownView(source, hidden, spans, blocks, rows, tabs, conflicts, escapes)
    }
}

internal data class MarkdownSpan(
    val start: Int, val content: Int, val contentEnd: Int, val end: Int,
    val format: InlineFormat?, val link: String?, val code: Boolean
)

internal enum class BlockKind { BULLET, NUMBER, QUOTE }

internal data class MarkdownCell(val start: Int, val end: Int, val span: Int, val alignment: String?)
internal data class MarkdownRow(val start: Int, val end: Int, val group: Int, val header: Boolean, val cells: List<MarkdownCell>)

internal data class MarkdownBlock(
    val start: Int, val contentEnd: Int, val end: Int, val level: Int, val alignment: DocumentAlignment?,
    val kind: BlockKind?, val prefix: String, val group: Int
)

/** One immutable visual projection. Hidden punctuation always belongs to the
 * original source, including the exact delimiter chosen by the writer. */
internal class MarkdownView(
    val source: String, hidden: List<IntRange>, val spans: List<MarkdownSpan>, val blocks: List<MarkdownBlock>,
    val rows: List<MarkdownRow>, tabs: Set<Int>, val conflicts: List<String>, private val escapes: java.util.BitSet
) {
    private val offsets = IntArray(source.length + 1)
    val text = buildString {
        val ranges = hidden.sortedBy { it.first }
        var index = 0
        var skipTo = 0
        for (i in source.indices) {
            while (index < ranges.size && ranges[index].first <= i) {
                skipTo = maxOf(skipTo, ranges[index++].last + 1)
            }
            if (i >= skipTo) append(if (tabs.isNotEmpty() && i in tabs) '\t' else source[i])
            offsets[i + 1] = length
        }
    }

    fun visual(offset: Int) = offsets[offset]

    fun original(position: Int, afterMarkers: Boolean): Int {
        require(position in 0..text.length)
        var low = 0
        var high = offsets.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (offsets[mid] < position || (afterMarkers && offsets[mid] == position)) low = mid + 1
            else high = mid
        }
        if (!afterMarkers) return low
        // Keep the leading slash with its visible character, even when it
        // immediately follows a hidden heading or emphasis delimiter.
        return if (low >= 2 && escapes[low - 2]) low - 2 else low - 1
    }

    private fun editableRange(start: Int, end: Int, visibleLength: Int): Boolean {
        if (end < start) return false
        val hidden = end - start - visibleLength
        if (hidden == 0) return true
        return hidden > 0 && escapes.get(start, end).cardinality() == hidden
    }

    private fun change(start: Int, end: Int, value: String) =
        SourceEdit(start, end, source.substring(start, end), value)

    fun replace(from: Int, until: Int, value: String): String =
        DocumentMarkdown.apply(source, replacement(from, until, value))

    fun insideCode(from: Int, until: Int): Boolean = spans.any {
        it.code && from >= visual(it.content) && until <= visual(it.contentEnd) &&
            (from != until || from > visual(it.content) && until < visual(it.contentEnd))
    }

    /** Android supplies the actual line breaks. Never infer an extra break
     * from the size of a keyboard event or from how soon Save was tapped. */
    fun typingEdits(from: Int, until: Int, value: String): List<SourceEdit> {
        if (from == until && rows.none { from in visual(it.start)..visual(it.end) }) {
            if (text.isEmpty() && blocks.size == 1) {
                val at = blocks.single().contentEnd
                return listOf(change(at, at, value))
            }
            // Inserting beside a selected run must not extend the selection's
            // formatting. Remain inside the paragraph, before its attributes.
            val ending = spans.filter { visual(it.contentEnd) == from }
            val left = ending.maxOfOrNull { it.end }
            if (left != null && ending.all { it.format != null }) {
                val opening = ending.joinToString("") { source.substring(it.start, it.content) }
                val closing = ending.asReversed().joinToString("") { source.substring(it.contentEnd, it.end) }
                if (opening.isNotEmpty() && value.startsWith(opening) && value.endsWith(closing) &&
                    value.length > opening.length + closing.length) {
                    val at = ending.minOf { it.contentEnd }
                    return listOf(change(at, left, value.removePrefix(opening)))
                }
            }
            val right = spans.filter { visual(it.content) == from }.minOfOrNull { it.start }
            val at = left ?: right ?: blocks.firstOrNull { visual(it.contentEnd) == from }?.contentEnd
                ?: original(from, true)
            return listOf(change(at, at, value))
        }
        return replacement(from, until, value, encoded = true)
    }

    fun replacement(from: Int, until: Int, value: String, encoded: Boolean = false): List<SourceEdit> {
        require(from <= until)
        if (text.substring(from, until) == value) return emptyList()
        if (text.isEmpty() && blocks.size == 1 && value != "\n") {
            val at = blocks.single().contentEnd
            return listOf(change(at, at, value))
        }
        val row = rows.firstOrNull { from in visual(it.start)..visual(it.end) }
        if (row != null) {
            val cell = row.cells.single { from >= visual(it.start) && until <= visual(it.end) }
            require('\n' !in value && '\r' !in value && '\t' !in value)
            val start = if (from == visual(cell.end)) original(from, false).coerceAtLeast(cell.start)
                else original(from, true).coerceAtMost(cell.end)
            val end = if (from == until) start else original(until, false)
            require(editableRange(start, end, until - from))
            return listOf(change(start, end, if (encoded) value else value.replace("|", "\\|")))
        }
        val owner = blocks.singleOrNull { from in visual(it.start)..visual(it.contentEnd) }
        if (owner != null && from == until && value == "\n") {
            val lineBreak = if ("\r\n" in source) "\r\n" else "\n"
            val at = if (from == visual(owner.contentEnd)) owner.contentEnd else original(from, true)
            val suffix = source.substring(owner.contentEnd, owner.end)
            val active = spans.filter { at > it.content && at < it.contentEnd }
            require(active.all { it.format != null })
            val close = active.asReversed().joinToString("") { source.substring(it.contentEnd, it.end) }
            val open = active.joinToString("") { source.substring(it.start, it.content) }
            return listOf(change(at, at, close + suffix + lineBreak + lineBreak + open))
        }
        if (owner != null && value.isEmpty() && from == visual(owner.contentEnd) &&
            text.substring(from, until) in listOf("\n", "\r\n", "\n\n", "\r\n\r\n")) {
            val next = blocks.singleOrNull { visual(it.start) == until && it.level == 0 }
            if (next != null) {
                val suffix = source.substring(owner.contentEnd, owner.end)
                return listOf(change(owner.contentEnd, next.start, ""), change(next.contentEnd, next.end, suffix))
            }
        }
        val start = if (from == until && blocks.any { visual(it.contentEnd) == from })
            original(from, false) else original(from, true)
        val end = if (from == until) start else original(until, false)
        if (editableRange(start, end, until - from) && !(value.isEmpty() && spans.any {
            visual(it.content) == from && visual(it.contentEnd) == until
        })) return listOf(change(start, end, value))
        return replaceAcrossRuns(from, until, value)
    }

    /** Only remove delimiters belonging to selected content. Close any run
     * continuing on the left and reopen the runs continuing on the right. */
    private fun replaceAcrossRuns(from: Int, until: Int, value: String): List<SourceEdit> {
        require(rows.none { visual(it.start) < until && visual(it.end) > from })
        var start = original(from, true)
        var end = original(until, false)
        val close = StringBuilder()
        val open = StringBuilder()
        for (span in spans) {
            val a = visual(span.content)
            val b = visual(span.contentEnd)
            if (a >= until || b <= from || (a < from && b > until)) continue
            if (a >= from) start = minOf(start, span.start)
            if (b <= until) end = maxOf(end, span.end)
            if (a < from) close.insert(0, source.substring(span.contentEnd, span.end))
            if (b > until) open.append(source, span.start, span.content)
        }
        return listOf(change(start, end, close.toString() + value + open))
    }

    fun selected(from: Int, until: Int) = blocks.filter {
        if (from == until) from in visual(it.start)..visual(it.contentEnd)
        else visual(it.start) < until && visual(it.contentEnd) >= from
    }

    fun align(from: Int, until: Int, alignment: DocumentAlignment?): String {
        val targets = selected(from, until)
        val suffix = alignment?.let { " " + it.attribute }.orEmpty()
        if (targets.isEmpty() && from == until && text.isEmpty()) return suffix
        return DocumentMarkdown.apply(source, targets.map { change(it.contentEnd, it.end, suffix) })
    }

    fun toggle(from: Int, until: Int, format: InlineFormat): String {
        require(from < until)
        val lines = mutableListOf<IntRange>()
        var offset = from
        while (offset < until) {
            val newline = text.indexOf('\n', offset).let { if (it < 0) until else minOf(it, until) }
            var a = offset
            var b = newline
            while (a < b && text[a].isWhitespace()) a++
            while (b > a && text[b - 1].isWhitespace()) b--
            if (a < b) lines.add(a until b)
            offset = newline + 1
        }
        val runs = spans.filter { it.format == format }
        fun covering(line: IntRange) = runs.firstOrNull {
            visual(it.content) <= line.first && visual(it.contentEnd) > line.last
        }
        val remove = lines.all { covering(it) != null }
        val edits = mutableListOf<SourceEdit>()
        for (line in lines) {
            val found = covering(line)
            val a = original(line.first, true)
            val b = original(line.last + 1, false)
            if (found != null) {
                if (!remove) continue
                if (line.first == visual(found.content)) edits.add(change(found.start, found.content, ""))
                else edits.add(change(a, a, format.marker))
                if (line.last + 1 == visual(found.contentEnd)) edits.add(change(found.contentEnd, found.end, ""))
                else edits.add(change(b, b, format.marker))
            } else {
                var start = a
                var end = b
                for (span in spans) {
                    if (visual(span.content) < line.first || visual(span.contentEnd) > line.last + 1) continue
                    start = minOf(start, span.start)
                    end = maxOf(end, span.end)
                }
                val inner = StringBuilder(source.substring(start, end))
                val contained = runs.filter { it.start >= start && it.end <= end }
                val markers = contained.flatMap { listOf(it.start to it.content, it.contentEnd to it.end) }
                for ((first, last) in markers.sortedByDescending { it.first }) inner.delete(first - start, last - start)
                edits.add(change(start, end, format.marker + inner + format.marker))
            }
        }
        return DocumentMarkdown.apply(source, edits)
    }
}

internal fun MarkdownView.prefix(from: Int, until: Int, marker: String, heading: Boolean): String {
    val targets = selected(from, until)
    if (!heading) {
        val requested = when (marker) {
            "> " -> BlockKind.QUOTE
            "1. " -> BlockKind.NUMBER
            else -> BlockKind.BULLET
        }
        val remove = targets.all { it.kind == requested }
        return DocumentMarkdown.apply(source, targets.mapIndexed { index, block ->
            val start = block.start - block.prefix.length
            val new = if (remove) "" else if (requested == BlockKind.NUMBER) "${index + 1}. " else marker
            SourceEdit(start, block.start, block.prefix, block.prefix.takeWhile { it.isWhitespace() } + new)
        })
    }
    val lines = targets.map { it.start }.distinct()
    val edits = lines.map { start ->
        val old = if (heading) Regex("^#{1,6} ").find(source.substring(start, minOf(start + 7, source.length)))?.value.orEmpty()
            else if (source.startsWith(marker, start)) marker else ""
        SourceEdit(start, start + old.length, old, if (!heading && old == marker) "" else marker)
    }
    return DocumentMarkdown.apply(source, edits)
}
