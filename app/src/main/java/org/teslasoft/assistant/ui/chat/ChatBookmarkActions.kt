package org.teslasoft.assistant.ui.chat

import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.FragmentActivity
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.MessageBookmarks

/**
 * Adding, removing and reading bookmark titles and notes in the chat, and
 * the Chat Bookmarks page. The chat screen only connects these to its menu,
 * its bookmark star and its save.
 *
 * Bookmark Titles and Notes only changes how a bookmark is added or removed:
 * with it off, both work exactly as before. Existing titles and notes are
 * shown and editable either way.
 */
class ChatBookmarkActions(private val activity: FragmentActivity, private val host: Host) {
    companion object {
        /** Intent extra: open the chat with Chat Bookmarks showing. */
        const val EXTRA_OPEN_BOOKMARKS = "openChatBookmarks"
    }

    interface Host {
        val messages: List<HashMap<String, Any>>
        /** False while the chat cannot be written (storage unavailable, being deleted). */
        fun canChangeBookmarks(): Boolean
        /** Saves the chat now; false when the save failed. */
        fun saveBookmarks(): Boolean
        /** The bookmarks changed in memory: redraw [message], or every row when null. */
        fun onBookmarksChanged(message: Map<String, Any>?)
        fun showMessage(message: HashMap<String, Any>)
        fun asksForDetails(): Boolean
    }

    private var dialog: AlertDialog? = null
    private val screen = ChatBookmarksScreen(
        activity,
        readEntries = { ChatBookmarkList.entries(host.messages) },
        save = ::saveEdits,
        goTo = host::showMessage
    )

    val isScreenOpen: Boolean get() = screen.isOpen

    /** The message menu's Bookmark / Remove Bookmark. */
    fun onBookmarkMenu(message: HashMap<String, Any>) {
        if (!host.canChangeBookmarks()) return
        val bookmarked = MessageBookmarks.isBookmarked(message)
        when {
            !host.asksForDetails() -> toggle(message)
            bookmarked -> dialog = ChatBookmarkDialogs.confirmRemove(activity) {
                // The chat may have changed while the pop-up was open.
                if (live(message) && MessageBookmarks.isBookmarked(message)) toggle(message)
            }
            else -> {
                val number = MessageBookmarks.nextNumber(host.messages)
                dialog = ChatBookmarkDialogs.showNewBookmark(activity, number) { title, notes ->
                    if (live(message) && !MessageBookmarks.isBookmarked(message)) add(message, title, notes)
                }
            }
        }
    }

    /** The bookmark star beside the speaker name: shows the title and notes when there are any. */
    fun onBookmarkTapped(message: HashMap<String, Any>) {
        if (!MessageBookmarks.hasDetails(message)) return
        val number = MessageBookmarks.displayNumbers(host.messages)[host.messages.indexOfFirst { it === message }]
            ?: return
        dialog = ChatBookmarkDialogs.showDetails(
            activity,
            ChatBookmarkDialogs.displayTitle(activity, MessageBookmarks.title(message), number),
            MessageBookmarks.notes(message)
        ) { openScreen(message) }
    }

    /** Opens Chat Bookmarks with [focus]'s bookmark in view. */
    fun openScreen(focus: Map<String, Any>?) {
        if (ChatBookmarkList.entries(host.messages).isEmpty()) return
        dialog?.dismiss()
        screen.open(focus)
    }

    fun dispose() {
        dialog?.dismiss()
        dialog = null
        screen.close()
    }

    private fun live(message: Map<String, Any>) = host.messages.any { it === message }

    private fun toggle(message: HashMap<String, Any>) {
        if (!host.canChangeBookmarks()) return
        val saved = MessageBookmarks.toggleAndSave(message) { host.saveBookmarks() }
        finish(message, saved)
    }

    private fun add(message: HashMap<String, Any>, title: String, notes: String) {
        if (!host.canChangeBookmarks()) return
        val previous = MessageBookmarks.snapshot(message)
        // Numbered when saved, so a bookmark added meanwhile is never given the same number.
        MessageBookmarks.setDetails(message, title, notes, MessageBookmarks.nextNumber(host.messages.filter { it !== message }))
        val saved = host.saveBookmarks()
        if (!saved) MessageBookmarks.restore(message, previous)
        finish(message, saved)
    }

    private fun saveEdits(edits: List<ChatBookmarkList.Edit>): Boolean {
        if (!host.canChangeBookmarks()) return false
        val applied = ChatBookmarkList.apply(host.messages, edits)
        val saved = host.saveBookmarks()
        if (!saved) ChatBookmarkList.rollBack(applied)
        host.onBookmarksChanged(null)
        return saved
    }

    private fun finish(message: Map<String, Any>, saved: Boolean) {
        if (!saved) Toast.makeText(activity, R.string.message_save_failed, Toast.LENGTH_LONG).show()
        host.onBookmarksChanged(message)
    }
}
