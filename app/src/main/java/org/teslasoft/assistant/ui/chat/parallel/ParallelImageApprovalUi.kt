package org.teslasoft.assistant.ui.chat.parallel

import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.FragmentActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.R
import org.teslasoft.assistant.conversation.parallel.ParallelImageApprovals

/** Presentation only. Dismissing a screen never answers a model's request. */
internal class ParallelImageApprovalUi(private val activity: FragmentActivity) {
    private var dialog: AlertDialog? = null
    private var showing: ParallelImageApprovals.Pending? = null

    fun review(item: ParallelImageApprovals.Pending, decide: (Boolean) -> Unit) {
        if (dialog?.isShowing == true) return
        showing = item
        dialog = MaterialAlertDialogBuilder(activity, R.style.App_MaterialAlertDialog)
            .setTitle(activity.getString(R.string.parallel_image_requested_title, item.request.assignment.label))
            .setMessage(item.prompt)
            .setNegativeButton(R.string.btn_cancel) { _, _ -> decide(false) }
            .setPositiveButton(R.string.image_gen_action_create) { _, _ -> decide(true) }
            .create().also { current ->
                current.setOnDismissListener { if (dialog === current) { dialog = null; showing = null } }
                current.show()
            }
    }

    fun remind(models: List<String>) {
        if (models.isEmpty() || dialog?.isShowing == true) return
        dialog = MaterialAlertDialogBuilder(activity, R.style.App_MaterialAlertDialog)
            .setTitle(activity.getString(R.string.parallel_image_requested_title,
                if (models.size == 1) models.single() else activity.getString(R.string.parallel_image_multiple_models)))
            .setMessage(activity.resources.getQuantityString(R.plurals.parallel_image_before_send, models.size))
            .setPositiveButton(R.string.okay, null)
            .create().also { current ->
                current.setOnDismissListener { if (dialog === current) dialog = null }
                current.show()
            }
    }

    fun refresh(pending: List<ParallelImageApprovals.Pending>) {
        val item = showing ?: return
        if (pending.none { it === item }) close()
    }

    fun close() { dialog?.dismiss(); dialog = null; showing = null }
}
