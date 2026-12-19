package org.teslasoft.assistant.ui.chat

import org.teslasoft.assistant.preferences.MessageBookmarks
import org.teslasoft.assistant.preferences.ModelBookmarks

/** The chat's bookmarks as Chat Bookmarks shows them, and how its edits are written. */
object ChatBookmarkList {
    /** One bookmark, in chat order. [message] is the live record, matched by identity. */
    class Entry(val message: HashMap<String, Any>, val number: Int, val title: String, val notes: String,
        val slot: String? = null, val model: String? = null)

    class Edit(val entry: Entry, title: String, val notes: String) {
        val title: String = title.trim()
        val changed: Boolean get() = title != entry.title || notes != entry.notes
    }

    /** Every bookmark in the order it appears in the chat, whatever its number. */
    fun entries(messages: List<HashMap<String, Any>>): List<Entry> =
        buildList {
            for (message in messages) {
                if (!MessageBookmarks.isBookmarked(message)) continue
                val group = ModelBookmarks.group(message)
                if (group == null) {
                    add(Entry(message, MessageBookmarks.number(message) ?: size + 1,
                        MessageBookmarks.title(message), MessageBookmarks.notes(message)))
                } else {
                    val marks = ModelBookmarks.read(message, group)
                    for (slot in group.slots) {
                        val details = marks[slot.slotId] ?: continue
                        add(Entry(message, MessageBookmarks.number(details) ?: size + 1,
                            MessageBookmarks.title(details), MessageBookmarks.notes(details), slot.slotId, slot.assignment.label))
                    }
                }
            }
        }

    fun nextNumber(messages: List<HashMap<String, Any>>): Int {
        val all = entries(messages)
        return maxOf(all.size, all.maxOfOrNull { it.number } ?: 0) + 1
    }

    /** The record still in the chat and still bookmarked, or null. */
    fun live(messages: List<Map<String, Any>>, entry: Entry): HashMap<String, Any>? =
        entry.message.takeIf { message ->
            messages.any { it === message } && MessageBookmarks.isBookmarked(message) &&
                (entry.slot == null || ModelBookmarks.group(message)?.let { entry.slot in ModelBookmarks.read(message, it) } == true)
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
            val details = hashMapOf<String, Any>()
            MessageBookmarks.setDetails(details, edit.title, edit.notes, edit.entry.number)
            ModelBookmarks.update(message, edit.entry.slot, details)
            message to previous
        }

    fun rollBack(applied: List<Pair<HashMap<String, Any>, Map<String, Any?>>>) {
        applied.asReversed().forEach { (message, previous) -> MessageBookmarks.restore(message, previous) }
    }
}
