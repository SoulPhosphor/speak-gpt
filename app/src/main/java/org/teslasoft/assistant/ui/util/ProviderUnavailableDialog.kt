package org.teslasoft.assistant.ui.util

import android.content.Context
import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.R

/** Explicit routing actions, with a separate Cancel below the shared wrapping row. */
object ProviderUnavailableDialog {
    fun show(context: Context, model: String, provider: String,
             changeProvider: () -> Unit, useAutomatic: () -> Unit): AlertDialog {
        val actions = LayoutInflater.from(context).inflate(R.layout.dialog_provider_unavailable_actions, null)
        val dialog = MaterialAlertDialogBuilder(context, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.provider_unavailable_dialog_title)
            .setMessage(context.getString(R.string.provider_unavailable_dialog_message, provider, model))
            .setView(actions).setCancelable(false).create()
        actions.findViewById<MaterialButton>(R.id.btn_provider_change).setOnClickListener {
            dialog.dismiss()
            changeProvider()
        }
        actions.findViewById<MaterialButton>(R.id.btn_provider_automatic).setOnClickListener {
            dialog.dismiss()
            useAutomatic()
        }
        actions.findViewById<MaterialButton>(R.id.btn_provider_change_model).setOnClickListener { dialog.dismiss() }
        actions.findViewById<MaterialButton>(R.id.btn_provider_cancel).setOnClickListener { dialog.dismiss() }
        dialog.setCanceledOnTouchOutside(false)
        dialog.show()
        return dialog
    }
}
