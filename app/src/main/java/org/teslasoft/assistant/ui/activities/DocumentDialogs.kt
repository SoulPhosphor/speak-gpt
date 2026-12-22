package org.teslasoft.assistant.ui.activities

import android.app.Activity
import android.view.View
import android.view.ViewGroup.LayoutParams
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioGroup
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.R

internal fun Activity.documentDialog() =
    MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)

/** Keep the app's action buttons outside scrollable content, even in landscape. */
internal fun MaterialAlertDialogBuilder.showDocumentActions(
    body: View? = null,
    primary: Int = R.string.btn_ok,
    secondary: Int? = R.string.btn_cancel,
    onSecondary: () -> Unit = {},
    onPrimary: () -> Unit = {}
): AlertDialog {
    val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    if (body != null) content.addView(body, LinearLayout.LayoutParams(
        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, 1f
    ))
    val layout = if (secondary == null) R.layout.dialog_single_action else R.layout.dialog_two_actions_cancel_first
    val actions = android.view.LayoutInflater.from(context).inflate(layout, content, false)
    content.addView(actions)
    val dialog = setView(content).create()
    fun bind(id: Int, label: Int, action: () -> Unit) {
        actions.findViewById<Button>(id).apply {
            setText(label)
            setOnClickListener {
                if (!dialog.isShowing) return@setOnClickListener
                dialog.dismiss()
                action()
            }
        }
    }
    if (secondary != null) bind(R.id.btn_dialog_destructive_action, secondary, onSecondary)
    bind(if (secondary == null) R.id.btn_dialog_action else R.id.btn_dialog_primary_action, primary, onPrimary)
    dialog.show()
    return dialog
}

internal fun Activity.showDocumentExport(onExport: (String) -> Unit): AlertDialog {
    val body = layoutInflater.inflate(R.layout.dialog_document_export, null)
    val choices = body.findViewById<RadioGroup>(R.id.doc_export_formats)
    val dialog = documentDialog().setTitle(R.string.doc_export).showDocumentActions(body) {
        val extension = when (choices.checkedRadioButtonId) {
            R.id.doc_export_md -> "md"
            R.id.doc_export_txt -> "txt"
            R.id.doc_export_docx -> "docx"
            else -> return@showDocumentActions
        }
        onExport(extension)
    }
    val okay = checkNotNull(dialog.findViewById<Button>(R.id.btn_dialog_primary_action))
    okay.isEnabled = false
    choices.setOnCheckedChangeListener { _, id -> okay.isEnabled = id != View.NO_ID }
    return dialog
}
