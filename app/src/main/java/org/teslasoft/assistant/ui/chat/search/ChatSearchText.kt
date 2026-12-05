package org.teslasoft.assistant.ui.chat.search

/**
 * Finds what the user typed in Chat Search inside a message's displayed text.
 *
 * Capital letters do not matter, and matches never overlap. The chat inserts
 * a few characters into a message's display that are not part of what the
 * message says (the code block Copy icon's placeholder and the direction
 * marks around paragraphs); they are skipped, so the same message finds the
 * same matches whether it is read from storage or from its row on screen.
 * Every range is in the indexes of the text given.
 */
object ChatSearchText {

    /** Object replacement character and the left-to-right, right-to-left and pop isolates. */
    private const val INSERTED = "￼⁦⁧⁩"

    data class Range(val start: Int, val end: Int)

    /** Whether [query] searches anything: blank text finds nothing. */
    fun isSearchable(query: String): Boolean = query.isNotBlank()

    fun find(text: CharSequence, query: String): List<Range> {
        val term = query.filterNot { it in INSERTED }
        if (!isSearchable(term) || text.isEmpty()) return emptyList()
        val source = text.toString()
        if (source.none { it in INSERTED }) return occurrences(source, term) { it }

        // Search the text without the inserted characters, then map each
        // match back to the indexes of the text as given.
        val kept = StringBuilder(source.length)
        val original = IntArray(source.length)
        source.forEachIndexed { index, char ->
            if (char !in INSERTED) {
                original[kept.length] = index
                kept.append(char)
            }
        }
        return occurrences(kept.toString(), term) { original[it] }
    }

    private inline fun occurrences(text: String, term: String, toSource: (Int) -> Int): List<Range> {
        val ranges = ArrayList<Range>()
        var from = 0
        while (from <= text.length - term.length) {
            val at = text.indexOf(term, from, ignoreCase = true)
            if (at < 0) break
            val last = at + term.length - 1
            ranges += Range(toSource(at), toSource(last) + 1)
            from = at + term.length
        }
        return ranges
    }
}
