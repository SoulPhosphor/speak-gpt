package org.teslasoft.assistant.preferences.documents

/** Confine one draft to a serial worker. Reparse on demand after a batch,
 * never while updating selection or recording each character in a batch. */
internal class DocumentDraft(initial: String) {
    private data class Step(val edit: SourceEdit, val before: Int, val after: Int)
    private val undo = ArrayDeque<Step>()
    private val redo = ArrayDeque<Step>()
    var source: String = initial
        private set
    private var projection: MarkdownView? = null
    var generation = 0L
        private set
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()
    fun view(): MarkdownView = projection ?: DocumentMarkdown.parse(source).also { projection = it }

    private fun apply(edit: SourceEdit) {
        check(source.startsWith(edit.expected, edit.from))
        source = source.replaceRange(edit.from, edit.until, edit.replacement)
        projection = null
        generation++
    }

    class Prepared(val old: String, val view: MarkdownView) {
        val edit: SourceEdit? = difference(old, view.source)
    }

    companion object {
        private fun difference(old: String, next: String): SourceEdit? {
            if (old == next) return null
            var start = 0
            val limit = minOf(old.length, next.length)
            while (start < limit && old[start] == next[start]) start++
            if (start > 0 && old[start - 1].isHighSurrogate()) start--
            var suffix = 0
            while (suffix < limit - start && old[old.lastIndex - suffix] == next[next.lastIndex - suffix]) suffix++
            if (suffix > 0 && old[old.length - suffix].isLowSurrogate()) suffix--
            val end = old.length - suffix
            return SourceEdit(start, end, old.substring(start, end), next.substring(start, next.length - suffix))
        }
    }

    fun commit(prepared: Prepared, before: Int, after: Int) {
        check(source == prepared.old)
        val edit = prepared.edit ?: return
        source = prepared.view.source
        projection = prepared.view
        generation++
        undo.addLast(Step(edit, before, after))
        redo.clear()
    }

    fun commit(expectedGeneration: Long, next: String, before: Int, after: Int, parsed: MarkdownView? = null) {
        require(parsed == null || parsed.source == next)
        check(expectedGeneration == generation)
        commit(Prepared(source, parsed ?: DocumentMarkdown.parse(next)), before, after)
    }

    fun undo(): Int? {
        val step = undo.removeLastOrNull() ?: return null
        val e = step.edit
        apply(SourceEdit(e.from, e.from + e.replacement.length, e.replacement, e.expected))
        redo.addLast(step)
        return step.before
    }

    fun redo(): Int? {
        val step = redo.removeLastOrNull() ?: return null
        apply(step.edit)
        undo.addLast(step)
        return step.after
    }
}

/** Ranges are relative to the last formatted view. Ordinary typing extends
 * one small buffer. The EditText remains responsible for layout and IME spans. */
internal class PendingTyping {
    private class Range(val from: Int, val until: Int, val value: StringBuilder)
    private val ranges = mutableListOf<Range>()
    private data class Styled(val start: Int, val end: Int, val formats: List<InlineFormat>)
    private var styles = mutableListOf<Styled>()

    private fun moveStyles(start: Int, end: Int, added: Int, formats: List<InlineFormat>) {
        if (styles.isEmpty() && formats.isEmpty()) return
        val delta = start + added - end
        val tail = styles.lastOrNull()
        if (tail != null && start >= tail.end) {
            if (added == 0 || formats.isEmpty()) return
            if (start == tail.end && tail.formats == formats)
                styles[styles.lastIndex] = tail.copy(end = start + added)
            else styles.add(Styled(start, start + added, formats))
            return
        }
        val next = mutableListOf<Styled>()
        fun add(a: Int, b: Int, style: List<InlineFormat>) {
            if (a >= b || style.isEmpty()) return
            val last = next.lastOrNull()
            if (last != null && last.end == a && last.formats == style)
                next[next.lastIndex] = last.copy(end = b)
            else next.add(Styled(a, b, style))
        }
        for (s in styles) add(s.start, minOf(s.end, start), s.formats)
        add(start, start + added, formats)
        for (s in styles) add(maxOf(s.start, end) + delta, s.end + delta, s.formats)
        styles = next
    }

    var version = 0L
        private set
    val empty get() = ranges.isEmpty()

    fun change(start: Int, removed: Int, inserted: String, formats: List<InlineFormat> = emptyList()) {
        val end = start + removed
        moveStyles(start, end, inserted.length, formats)
        var shift = 0
        var index = 0
        while (index < ranges.size) {
            val r = ranges[index]
            val left = r.from + shift
            val right = left + r.value.length
            if (right < start) {
                shift = right - r.until
                index++
                continue
            }
            if (start >= left && end <= right) {
                r.value.replace(start - left, end - left, inserted)
                if (r.value.isEmpty() && r.from == r.until) ranges.removeAt(index)
                version++
                return
            }
            break
        }
        var from = start - shift
        var until = end - shift
        val value = StringBuilder()
        while (index < ranges.size) {
            val r = ranges[index]
            val left = r.from + shift
            if (left > end) break
            val right = left + r.value.length
            if (left < start) value.append(r.value, 0, start - left)
            from = minOf(from, r.from)
            shift = right - r.until
            until = maxOf(r.until, end - shift)
            ranges.removeAt(index)
            if (right > end) {
                value.append(inserted).append(r.value, end - left, r.value.length)
                ranges.add(index, Range(from, until, value))
                version++
                return
            }
        }
        value.append(inserted)
        if (from != until || value.isNotEmpty()) ranges.add(index, Range(from, until, value))
        version++
    }

    fun forEachStyle(start: Int, end: Int, apply: (Int, Int, List<InlineFormat>) -> Unit) {
        for (s in styles.asReversed()) {
            if (s.end <= start) break
            if (s.start < end) apply(maxOf(start, s.start), minOf(end, s.end), s.formats)
        }
    }

    fun original(position: Int): Int {
        var shift = 0
        for (r in ranges) {
            val left = r.from + shift
            if (position < left) break
            val right = left + r.value.length
            if (position <= right) return if (position == right) r.until else r.from
            shift = right - r.until
        }
        return position - shift
    }

    data class Change(val from: Int, val until: Int, val replacement: String, val visibleRange: IntRange)

    fun snapshot(literal: Boolean = false, view: MarkdownView? = null): List<Change> {
        var shift = 0
        return ranges.map { range ->
            val start = range.from + shift
            val end = start + range.value.length
            shift = end - range.until
            val code = view?.insideCode(range.from, range.until) == true
            val escape = literal && !code
            fun encode(value: String) = if (escape && value.any { it in "\\`*_{}[]<>#+-=|~^" } ||
                escape && value.any { it == '.' || it == ')' } && value.any { it.isDigit() })
                DocumentMarkdown.literal(value) else value
            val styled = if (code || styles.isEmpty()) encode(range.value.toString()) else buildString {
                var p = 0
                var previous = emptyList<InlineFormat>()
                for (s in styles) {
                    if (s.end <= start || s.start >= end) continue
                    val a = maxOf(s.start, start) - start
                    val b = minOf(s.end, end) - start
                    append(encode(range.value.substring(p, a)))
                    val run = range.value.substring(a, b)
                    // Keep shared outer styles open when another button is
                    // pressed mid-word. Adjacent closing and opening stars
                    // otherwise become one ambiguous Markdown delimiter.
                    if (a != p) previous = emptyList()
                    val marker = s.formats.joinToString("") { it.marker }
                    run.split('\n').forEachIndexed { index, line ->
                        if (index > 0) { append('\n'); previous = emptyList() }
                        val word = line.trim()
                        if (word.isEmpty()) {
                            append(line)
                            previous = emptyList()
                        } else {
                            var shared = 0
                            if (!line.first().isWhitespace()) {
                                for ((i, format) in previous.withIndex()) {
                                    if (s.formats.getOrNull(i) != format) break
                                    shared += format.marker.length
                                }
                            }
                            if (shared > 0) delete(length - shared, length)
                            val wrapped = marker.drop(shared) + encode(word) + marker.reversed()
                            append(line.replaceFirst(word, wrapped))
                            previous = if (line.last().isWhitespace()) emptyList() else s.formats
                        }
                    }
                    p = b
                }
                append(encode(range.value.substring(p)))
            }
            Change(range.from, range.until, styled, start..end)
        }
    }

    fun visible(original: String): String = StringBuilder(original).apply {
        for (r in ranges.asReversed()) replace(r.from, r.until, r.value.toString())
    }.toString()
}

/** Keep undo local while typing. A pause groups edits only when another
 * keystroke arrives. No scheduled work, full strings or editor references. */
internal class TypingHistory {
    private data class Part(val text: String, val formats: Set<InlineFormat>)
    private data class Edit(val start: Int, val old: String, val newText: String, val time: Long,
                            val formats: Set<InlineFormat>, val removed: List<Part>)
    private val undo = ArrayDeque<Edit>()
    private val redo = ArrayDeque<Edit>()
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    fun record(start: Int, old: String, newText: String, time: Long, formats: Set<InlineFormat> = emptySet(),
               pending: PendingTyping? = null) {
        if (old == newText) return
        // The typing buttons describe incoming text only. Capture the old
        // runs before change() shifts or removes them, including plain gaps.
        val parts: List<Part> = if (old.isEmpty()) emptyList() else buildList {
            var right = start + old.length
            pending?.forEachStyle(start, right) { a, b, styles ->
                if (b < right) add(Part(old.substring(b - start, right - start), emptySet()))
                add(Part(old.substring(a - start, b - start), styles.toSet()))
                right = a
            }
            if (start < right) add(Part(old.substring(0, right - start), emptySet()))
        }
        undo.addLast(Edit(start, old, newText, time, formats.toSet(), parts))
        redo.clear()
    }

    fun clear() {
        undo.clear()
        redo.clear()
    }

    fun replay(forward: Boolean, replace: (Int, Int, String, Set<InlineFormat>) -> Unit) {
        val from = if (forward) redo else undo
        val to = if (forward) undo else redo
        while (from.isNotEmpty()) {
            val step = from.removeLast()
            if (forward) replace(step.start, step.old.length, step.newText, step.formats)
            else if (step.removed.isEmpty()) replace(step.start, step.newText.length, "", emptySet())
            else {
                // Insert right to left at one offset, replacing the new text only once.
                step.removed.forEachIndexed { i, part ->
                    replace(step.start, if (i == 0) step.newText.length else 0, part.text, part.formats)
                }
            }
            to.addLast(step)
            val next = from.lastOrNull() ?: break
            val earlier = if (forward) step else next
            val later = if (forward) next else step
            if (earlier.formats != later.formats || later.time - earlier.time > 350 ||
                later.start !in earlier.start..(earlier.start + earlier.newText.length)) break
        }
    }
}
