package org.teslasoft.assistant.ui.chat

import android.content.Context
import android.view.LayoutInflater
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.R

/** The pop-ups of bookmark titles and notes. Wording is owner-approved. */
object ChatBookmarkDialogs {
    fun defaultTitle(context: Context, number: Int): String =
        context.getString(R.string.bookmark_default_title, number)

    /** What a bookmark shows as its title: the typed title, or "Bookmark N". */
    fun displayTitle(context: Context, title: String, number: Int): String =
        title.ifBlank { defaultTitle(context, number) }

    /** New bookmark: Title (dimmed default), Notes, Cancel and Okay. Cancel adds no bookmark. */
    fun showNewBookmark(context: Context, number: Int, onOkay: (title: String, notes: String) -> Unit): AlertDialog {
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_bookmark_details, null)
        val title = view.findViewById<EditText>(R.id.bookmark_details_title)
        val notes = view.findViewById<EditText>(R.id.bookmark_details_notes)
        title.hint = defaultTitle(context, number)
        val dialog = MaterialAlertDialogBuilder(context, R.style.App_MaterialAlertDialog)
            .setView(view)
            .create()
        view.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dialog.dismiss() }
        }
        view.findViewById<MaterialButton>(R.id.btn_dialog_primary_action).apply {
            setText(R.string.btn_ok)
            setOnClickListener {
                dialog.dismiss()
                onOkay(title.text.toString(), notes.text.toString())
            }
        }
        dialog.show()
        return dialog
    }

    /** Read-only title and notes. Tapping outside or Back closes it; Edit opens Chat Bookmarks. */
    fun showDetails(context: Context, title: String, notes: String, onEdit: () -> Unit): AlertDialog {
        val actions = LayoutInflater.from(context).inflate(R.layout.dialog_single_action, null)
        val builder = MaterialAlertDialogBuilder(context, R.style.App_MaterialAlertDialog)
            .setTitle(title)
            .setView(actions)
        if (notes.isNotBlank()) builder.setMessage(notes)
        val dialog = builder.create()
        actions.findViewById<MaterialButton>(R.id.btn_dialog_action).apply {
            setText(R.string.btn_msg_edit)
            setOnClickListener {
                dialog.dismiss()
                onEdit()
            }
        }
        dialog.show()
        return dialog
    }

    fun confirmRemove(context: Context, onOkay: () -> Unit): AlertDialog {
        val actions = LayoutInflater.from(context).inflate(R.layout.dialog_two_actions_cancel_first, null)
        val dialog = MaterialAlertDialogBuilder(context, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.bookmark_remove_title)
            .setMessage(R.string.bookmark_remove_message)
            .setView(actions)
            .create()
        actions.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dialog.dismiss() }
        }
        actions.findViewById<MaterialButton>(R.id.btn_dialog_primary_action).apply {
            setText(R.string.btn_ok)
            setOnClickListener {
                dialog.dismiss()
                onOkay()
            }
        }
        dialog.show()
        return dialog
    }

    /** Cancel stays on the page; No leaves without saving; Yes saves and leaves. */
    fun askSaveBeforeLeaving(context: Context, onNo: () -> Unit, onYes: () -> Unit): AlertDialog {
        val actions = LayoutInflater.from(context).inflate(R.layout.dialog_cancel_discard_save_row, null)
        val dialog = MaterialAlertDialogBuilder(context, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.chat_bookmarks_save_before_leaving)
            .setView(actions)
            .create()
        actions.findViewById<MaterialButton>(R.id.btn_dialog_cancel_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dialog.dismiss() }
        }
        actions.findViewById<MaterialButton>(R.id.btn_dialog_discard_action).apply {
            setText(R.string.no)
            setOnClickListener {
                dialog.dismiss()
                onNo()
            }
        }
        actions.findViewById<MaterialButton>(R.id.btn_dialog_save_action).apply {
            setText(R.string.yes)
            setOnClickListener {
                dialog.dismiss()
                onYes()
            }
        }
        dialog.show()
        return dialog
    }
}
