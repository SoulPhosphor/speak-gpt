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
    val source get() = buffer.toString()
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
