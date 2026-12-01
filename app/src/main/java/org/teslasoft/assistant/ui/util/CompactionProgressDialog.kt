package org.teslasoft.assistant.ui.util

import android.app.Activity
import android.view.View
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.R
import org.teslasoft.assistant.util.summarizer.SummarizerController
import org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState

/** The compaction dialog's existing actions, kept out of the chat screen. */
class CompactionProgressDialog(
    private val activity: Activity,
    private val chatId: () -> String,
    private val cancel: () -> Unit,
    private val discard: () -> Unit,
    private val keep: () -> Unit,
    private val failure: (OperationState.Failed) -> Unit
) {
    private var dialog: AlertDialog? = null
    private var content: SummarizerProgressView? = null
    private var operationId: Long? = null

    fun render(state: OperationState): Boolean {
        if (SummarizerController.kindOf(state) != SummarizerController.OperationKind.COMPACTING) return false
        if (activity.isFinishing || activity.isDestroyed) return true
        when (state) {
            is OperationState.Running -> {
                if (operationId != state.progress?.operationId) dismiss()
                operationId = state.progress?.operationId
                ensureDialog()
                content?.running(state)
            }
            is OperationState.Succeeded -> {
                val shown = ensureDialog()
                content?.complete(state, R.string.compaction_dialog_complete)
                (shown.findViewById<View>(R.id.btn_dialog_action)?.parent as? View)?.visibility = View.GONE
                (shown.findViewById<View>(R.id.btn_dialog_primary_action)?.parent as? View)?.visibility = View.VISIBLE
                shown.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action)?.apply {
                    setText(R.string.btn_cancel)
                    setOnClickListener { dismiss(); discard() }
                }
                shown.findViewById<MaterialButton>(R.id.btn_dialog_primary_action)?.apply {
                    setText(R.string.okay)
                    setOnClickListener { dismiss(); keep() }
                }
            }
            is OperationState.Failed -> {
                val watching = dialog?.isShowing == true
                dismiss()
                if (watching) failure(state)
            }
            else -> dismiss()
        }
        return true
    }

    private fun ensureDialog(): AlertDialog {
        dialog?.takeIf { it.isShowing }?.let { return it }
        val view = activity.layoutInflater.inflate(R.layout.dialog_compaction_progress, null)
        val renderer = SummarizerProgressView(view, chatId())
        val created = MaterialAlertDialogBuilder(activity, R.style.App_MaterialAlertDialog)
            .setView(view).setCancelable(false).create()
        created.setOnDismissListener {
            renderer.stop()
            if (dialog === created) { dialog = null; content = null }
        }
        (view.findViewById<View>(R.id.btn_dialog_primary_action)?.parent as? View)?.visibility = View.GONE
        view.findViewById<MaterialButton>(R.id.btn_dialog_action)?.apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dismiss(); cancel() }
        }
        dialog = created
        content = renderer
        created.show()
        return created
    }

    fun dismiss() {
        content?.stop()
        dialog?.dismiss()
        dialog = null
        content = null
    }
}
