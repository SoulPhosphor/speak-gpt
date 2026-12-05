package org.teslasoft.assistant.ui.chat.search

/** One found word: the message's row, its permanent ID, and which match it is inside that message. */
data class ChatSearchMatch(val position: Int, val messageId: String, val occurrence: Int) {
    /** Identifies the same match after rows move; a message without an ID is known by its row. */
    val key: String get() = (messageId.ifBlank { "#$position" }) + "/" + occurrence
}

/**
 * The matches of one search, ordered from the top of the chat (oldest) down,
 * and which one the counter points at.
 *
 * Owner design: a new search starts at the oldest match. Previous moves up,
 * toward older matches, and from the oldest wraps to the newest; Next moves
 * down and from the newest wraps to the oldest.
 */
data class ChatSearchResults(val matches: List<ChatSearchMatch>, val index: Int) {

    val current: ChatSearchMatch? get() = matches.getOrNull(index)

    fun previous(): ChatSearchResults =
        if (matches.isEmpty()) this else copy(index = Math.floorMod(index - 1, matches.size))

    fun next(): ChatSearchResults =
        if (matches.isEmpty()) this else copy(index = Math.floorMod(index + 1, matches.size))

    /**
     * The same search read again after the chat changed. The counter stays on
     * the match it pointed at; if that match is gone, on the first match at or
     * below where it was, or the last match when nothing is below.
     */
    fun reconciledWith(updated: List<ChatSearchMatch>): ChatSearchResults {
        val was = current ?: return startingAtOldest(updated)
        if (updated.isEmpty()) return ChatSearchResults(updated, NONE)
        val same = updated.indexOfFirst { it.key == was.key }
        if (same >= 0) return ChatSearchResults(updated, same)
        val below = updated.indexOfFirst { it.position >= was.position }
        return ChatSearchResults(updated, if (below >= 0) below else updated.lastIndex)
    }

    companion object {
        const val NONE = -1

        val EMPTY = ChatSearchResults(emptyList(), NONE)

        fun startingAtOldest(matches: List<ChatSearchMatch>): ChatSearchResults =
            ChatSearchResults(matches, if (matches.isEmpty()) NONE else 0)
    }
}

/** What the bar's second row shows. */
sealed class ChatSearchStatus {
    /** Nothing typed: no count and the arrows are dimmed. */
    object Idle : ChatSearchStatus()

    /** "No Matches" in the count's place; the arrows are dimmed. */
    object NoMatches : ChatSearchStatus()

    /** "[ordinal] of [total]"; the arrows always work, wrapping at either end. */
    data class Counting(val ordinal: Int, val total: Int) : ChatSearchStatus()

    val arrowsEnabled: Boolean get() = this is Counting

    companion object {
        fun of(query: String, results: ChatSearchResults): ChatSearchStatus = when {
            !ChatSearchText.isSearchable(query) -> Idle
            results.current == null -> NoMatches
            else -> Counting(results.index + 1, results.matches.size)
        }
    }
}
