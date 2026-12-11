package org.teslasoft.assistant.ui.util

import android.app.Activity
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import org.teslasoft.assistant.R

/** Shared by individual removals and a last-provider removal. Deliberately
 *  temporary: screen changes and backgrounding keep it; closing the app's
 *  task or restarting its process ends the session. */
object ModelCleanupRemovalDialog {
    private var hiddenForSession = false
    private var sessionTaskId: Int? = null

    fun show(activity: Activity, modelName: String, onConfirm: () -> Unit) {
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
            .setTitle(activity.getString(R.string.model_cleanup_remove_one_title, modelName))
            .setView(content).create()
        actions.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dialog.dismiss() }
        }
        actions.findViewById<MaterialButton>(R.id.btn_dialog_primary_action).apply {
            setText(R.string.btn_ok)
            setOnClickListener {
                hiddenForSession = toggle.isChecked
                dialog.dismiss()
                onConfirm()
            }
        }
        dialog.show()
    }
}
