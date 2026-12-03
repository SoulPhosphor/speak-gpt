package org.teslasoft.assistant.ui.chat

import org.teslasoft.assistant.preferences.MessageBookmarks

/** The chat's bookmarks as Chat Bookmarks shows them, and how its edits are written. */
object ChatBookmarkList {
    /** One bookmark, in chat order. [message] is the live record, matched by identity. */
    class Entry(val message: HashMap<String, Any>, val number: Int, val title: String, val notes: String)

    class Edit(val entry: Entry, title: String, val notes: String) {
        val title: String = title.trim()
        val changed: Boolean get() = title != entry.title || notes != entry.notes
    }

    /** Every bookmark in the order it appears in the chat, whatever its number. */
    fun entries(messages: List<HashMap<String, Any>>): List<Entry> =
        MessageBookmarks.displayNumbers(messages).map { (index, number) ->
            val message = messages[index]
            Entry(message, number, MessageBookmarks.title(message), MessageBookmarks.notes(message))
        }

    /** The record still in the chat and still bookmarked, or null. */
    fun live(messages: List<Map<String, Any>>, entry: Entry): HashMap<String, Any>? =
        entry.message.takeIf { message ->
            messages.any { it === message } && MessageBookmarks.isBookmarked(message)
        }

    /**
     * Writes every edit whose bookmark is still in the chat. Saving also keeps
     * each bookmark's number, so an unnumbered bookmark keeps the title it was
     * shown with. Returns what is needed to put the records back.
     */
    fun apply(messages: List<HashMap<String, Any>>, edits: List<Edit>): List<Pair<HashMap<String, Any>, Map<String, Any?>>> =
        edits.mapNotNull { edit ->
            val message = live(messages, edit.entry) ?: return@mapNotNull null
            val previous = MessageBookmarks.snapshot(message)
            MessageBookmarks.setDetails(message, edit.title, edit.notes, edit.entry.number)
            message to previous
        }

    fun rollBack(applied: List<Pair<HashMap<String, Any>, Map<String, Any?>>>) {
        applied.forEach { (message, previous) -> MessageBookmarks.restore(message, previous) }
    }
}
