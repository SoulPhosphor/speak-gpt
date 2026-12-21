package org.teslasoft.assistant.preferences.documents

/** Confine one draft to a serial worker. Reparse on demand after a batch,
 * never while updating selection or recording each character in a batch. */
internal class DocumentDraft(initial: String) {
    private data class Step(val edit: SourceEdit, val before: Int, val after: Int)
    private val undo = ArrayDeque<Step>()
    private val redo = ArrayDeque<Step>()
    private val buffer = StringBuilder(initial)
    private var projection: MarkdownView? = null
    var generation = 0L
        private set
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()
    val source get() = projection?.source ?: buffer.toString()
    fun view(): MarkdownView = projection ?: DocumentMarkdown.parse(source).also { projection = it }

    private fun apply(edit: SourceEdit) {
        check(buffer.substring(edit.from, edit.until) == edit.expected)
        buffer.replace(edit.from, edit.until, edit.replacement)
        projection = null
        generation++
    }

    fun commit(expectedGeneration: Long, next: String, before: Int, after: Int, parsed: MarkdownView? = null) {
        require(parsed == null || parsed.source == next)
        check(expectedGeneration == generation)
        var start = 0
        while (start < minOf(buffer.length, next.length) && buffer[start] == next[start]) start++
        if (start == buffer.length && start == next.length) return
        if (start > 0 && buffer[start - 1].isHighSurrogate()) start--
        var suffix = 0
        while (suffix < minOf(buffer.length, next.length) - start &&
            buffer[buffer.length - suffix - 1] == next[next.length - suffix - 1]) suffix++
        if (suffix > 0 && buffer[buffer.length - suffix].isLowSurrogate()) suffix--
        val end = buffer.length - suffix
        val edit = SourceEdit(start, end, buffer.substring(start, end), next.substring(start, next.length - suffix))
        apply(edit)
        projection = parsed
        undo.addLast(Step(edit, before, after))
        redo.clear()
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
    var version = 0L
        private set
    val empty get() = ranges.isEmpty()

    fun change(start: Int, removed: Int, inserted: String) {
        val end = start + removed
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

    fun snapshot(): List<SourceEdit> = ranges.map { SourceEdit(it.from, it.until, "", it.value.toString()) }

    fun visible(original: String): String = StringBuilder(original).apply {
        for (r in ranges.asReversed()) replace(r.from, r.until, r.value.toString())
    }.toString()
}

/** Keep undo local while typing. A pause groups edits only when another
 * keystroke arrives. No scheduled work, full strings or editor references. */
internal class TypingHistory {
    private data class Edit(val start: Int, val old: String, val newText: String, val time: Long)
    private val undo = ArrayDeque<Edit>()
    private val redo = ArrayDeque<Edit>()
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    fun record(start: Int, old: String, newText: String, time: Long) {
        if (old == newText) return
        undo.addLast(Edit(start, old, newText, time))
        redo.clear()
    }

    fun clear() {
        undo.clear()
        redo.clear()
    }

    fun replay(forward: Boolean, replace: (Int, Int, String) -> Unit) {
        val from = if (forward) redo else undo
        val to = if (forward) undo else redo
        while (from.isNotEmpty()) {
            val step = from.removeLast()
            if (forward) replace(step.start, step.old.length, step.newText)
            else replace(step.start, step.newText.length, step.old)
            to.addLast(step)
            val next = from.lastOrNull() ?: break
            val earlier = if (forward) step else next
            val later = if (forward) next else step
            if (later.time - earlier.time > 350 ||
                later.start !in earlier.start..(earlier.start + earlier.newText.length)) break
        }
    }
}
