package org.teslasoft.assistant.ui.activities.memory

import android.app.Activity
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import org.teslasoft.assistant.R

/** Pending memory discard confirmation following ModelCleanupRemovalDialog.
 *  The suppression toggle defaults off and lasts only for this app session
 *  (closing the task or restarting the process resets it). */
internal object PendingDiscardDialog {
    private var hiddenForSession = false
    private var sessionTaskId: Int? = null

    fun show(activity: Activity, message: CharSequence, onConfirm: () -> Unit) {
        if (sessionTaskId != activity.taskId) {
            hiddenForSession = false
            sessionTaskId = activity.taskId
        }
        if (hiddenForSession) {
            onConfirm()
            return
        }
        val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val actions = activity.layoutInflater.inflate(R.layout.dialog_two_actions_cancel_first, content, false)
        val toggleRow = activity.layoutInflater.inflate(R.layout.view_dialog_hint_toggle, content, false)
        content.addView(actions)
        content.addView(toggleRow)
        val toggle = toggleRow.findViewById<MaterialSwitch>(R.id.switch_hint_toggle).apply { isChecked = false }
        toggleRow.findViewById<TextView>(R.id.text_hint_toggle).apply {
            setText(R.string.model_cleanup_hide_removal_session)
            setOnClickListener { toggle.toggle() }
        }
        val dialog = MaterialAlertDialogBuilder(activity, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.memory_discard_confirm_title)
            .setMessage(message)
            .setView(content)
            .create()
        actions.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dialog.dismiss() }
        }
        actions.findViewById<MaterialButton>(R.id.btn_dialog_primary_action).apply {
            setText(R.string.memory_discard_confirm_button)
            setOnClickListener {
                hiddenForSession = toggle.isChecked
                dialog.dismiss()
                onConfirm()
            }
        }
        dialog.show()
    }
}
