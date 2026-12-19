package org.teslasoft.assistant.ui.chat

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.FragmentActivity
import org.teslasoft.assistant.R
import org.teslasoft.assistant.ui.util.DiscardChangesDialog
import org.teslasoft.assistant.ui.util.SaveIconFlash
import org.teslasoft.assistant.ui.util.ScreenChrome

/**
 * Chat Bookmarks: every bookmark of the open chat, in chat order, with its
 * title and notes editable. It is a page laid over the chat inside the chat
 * screen, so its edits change the chat's own records and are saved with the
 * chat's own save, never a second copy of the chat.
 */
class ChatBookmarksScreen(
    private val activity: FragmentActivity,
    private val readEntries: () -> List<ChatBookmarkList.Entry>,
    /** Writes the edits and saves the chat; false when the save failed and nothing changed. */
    private val save: (List<ChatBookmarkList.Edit>) -> Boolean,
    /** Shows the bookmarked message in the chat. */
    private val goTo: (ChatBookmarkList.Entry) -> Unit
) {
    private class Row(val entry: ChatBookmarkList.Entry, val view: View, val title: EditText, val notes: EditText) {
        fun edit() = ChatBookmarkList.Edit(entry, title.text.toString(), notes.text.toString())
    }

    private var page: View? = null
    private var rows: List<Row> = emptyList()
    private var dialog: androidx.appcompat.app.AlertDialog? = null
    private val back = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = leave()
    }

    init {
        activity.onBackPressedDispatcher.addCallback(activity, back)
    }

    val isOpen: Boolean get() = page != null

    /** Opens the page with [focus]'s bookmark at the top. */
    fun open(focus: Map<String, Any>?) {
        if (page == null) {
            val host = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
            val view = LayoutInflater.from(activity).inflate(R.layout.view_chat_bookmarks, host, false)
            host.addView(view)
            page = view
            val header = view.findViewById<View>(R.id.chat_bookmarks_header)
            val backButton = view.findViewById<ImageButton>(R.id.btn_back)
            val saveButton = view.findViewById<ImageButton>(R.id.btn_save)
            ScreenChrome.applyHeader(activity, header, backButton, saveButton)
            backButton.setOnClickListener { leave() }
            saveButton.setOnClickListener { saveNow() }
            fitInsets(view, header, view.findViewById(R.id.chat_bookmarks_scroll))
            back.isEnabled = true
        }
        render(focus)
    }

    fun close() {
        val view = page ?: return
        dialog?.dismiss()
        dialog = null
        hideKeyboard(view)
        (view.parent as? ViewGroup)?.removeView(view)
        page = null
        rows = emptyList()
        back.isEnabled = false
    }

    private fun dirty(): Boolean = rows.any { it.edit().changed }

    private fun leave() {
        if (dirty()) DiscardChangesDialog.show(activity) { close() } else close()
    }

    private fun goToBookmark(row: Row) {
        if (!dirty()) {
            close()
            goTo(row.entry)
            return
        }
        dialog = ChatBookmarkDialogs.askSaveBeforeLeaving(activity,
            onNo = {
                close()
                goTo(row.entry)
            },
            onYes = {
                if (saveNow()) {
                    close()
                    goTo(row.entry)
                }
            })
    }

    /** Saves every bookmark on the page. On success the Save disc flashes and "Saved" shows. */
    private fun saveNow(): Boolean {
        val view = page ?: return false
        val saveButton = view.findViewById<ImageButton>(R.id.btn_save)
        val saved = save(rows.map(Row::edit))
        if (saved) {
            SaveIconFlash.flash(saveButton)
            Toast.makeText(activity, R.string.message_saved, Toast.LENGTH_SHORT).show()
            val scroll = view.findViewById<ScrollView>(R.id.chat_bookmarks_scroll)
            val offset = scroll.scrollY
            render(null)
            scroll.post { scroll.scrollTo(0, offset) }
        } else {
            SaveIconFlash.flashError(saveButton)
            Toast.makeText(activity, R.string.message_save_failed, Toast.LENGTH_LONG).show()
        }
        return saved
    }

    private fun render(focus: Map<String, Any>?) {
        val view = page ?: return
        val list = view.findViewById<LinearLayout>(R.id.chat_bookmarks_list)
        list.removeAllViews()
        val inflater = LayoutInflater.from(activity)
        rows = readEntries().map { entry ->
            val item = inflater.inflate(R.layout.view_chat_bookmark_entry, list, false)
            val title = item.findViewById<EditText>(R.id.chat_bookmark_title)
            val notes = item.findViewById<EditText>(R.id.chat_bookmark_notes)
            title.hint = ChatBookmarkDialogs.defaultTitle(activity, entry.number)
            entry.model?.let { model ->
                (item as LinearLayout).addView(android.widget.TextView(activity).apply {
                    text = model
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                }, 0)
            }
            title.setText(entry.title)
            notes.setText(entry.notes)
            list.addView(item)
            Row(entry, item, title, notes).also { row ->
                item.findViewById<View>(R.id.chat_bookmark_go).setOnClickListener { goToBookmark(row) }
            }
        }
        val slot = focus?.let { org.teslasoft.assistant.preferences.ModelBookmarks.group(it)?.foregroundSlotId }
        val target = rows.firstOrNull { it.entry.message === focus && it.entry.slot == slot }
            ?: rows.firstOrNull { it.entry.message === focus } ?: return
        val scroll = view.findViewById<ScrollView>(R.id.chat_bookmarks_scroll)
        scroll.post { if (page === view) scroll.scrollTo(0, target.view.top) }
    }

    /** The chat draws behind the system bars; the page's header starts below the
     *  status bar and its list ends above the navigation bar or keyboard. */
    private fun fitInsets(root: View, header: View, scroll: View) {
        val headerTop = header.paddingTop
        val scrollBottom = scroll.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { target, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            target.updatePadding(left = bars.left, right = bars.right)
            header.updatePadding(top = headerTop + bars.top)
            scroll.updatePadding(bottom = scrollBottom + maxOf(bars.bottom, keyboard))
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    private fun hideKeyboard(view: View) {
        val focused = view.findFocus() ?: return
        (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(focused.windowToken, 0)
        focused.clearFocus()
    }
}
