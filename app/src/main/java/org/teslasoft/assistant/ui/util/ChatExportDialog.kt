/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 **************************************************************************/

package org.teslasoft.assistant.ui.util

import org.teslasoft.assistant.ui.style.UiAppearance

import android.content.Context
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.ui.chat.ChatExportFormat
import org.teslasoft.assistant.ui.chat.ChatExportOptions
import org.teslasoft.assistant.ui.widgets.AppDropdown

object ChatExportDialog {

    /** [initialFormat] is the format preselected when the pop-up opens. */
    fun show(
        context: Context,
        initialFormat: ChatExportFormat = ChatExportFormat.values().first(),
        onExport: (ChatExportOptions) -> Unit
    ) {
        val body = LayoutInflater.from(context).inflate(R.layout.dialog_chat_export, null)
        val formatValue = body.findViewById<TextView>(R.id.chat_export_format_value)
        val formats = ChatExportFormat.values()
        var selectedFormat = initialFormat

        formatValue.text = selectedFormat.label
        formatValue.setOnClickListener {
            AppDropdown.show(
                anchor = formatValue,
                labels = formats.map { it.label },
                selectedIndex = formats.indexOf(selectedFormat)
            ) { index ->
                selectedFormat = formats[index]
                formatValue.text = selectedFormat.label
            }
        }

        val preferences = Preferences.getPreferences(context, "")
        val includeThinking = body.findViewById<MaterialSwitch>(R.id.chat_export_include_thinking)
        includeThinking.isChecked = preferences.getChatExportIncludeThinking()
        includeThinking.setOnCheckedChangeListener { _, include ->
            preferences.setChatExportIncludeThinking(include)
        }

        val actions = LayoutInflater.from(context)
            .inflate(R.layout.dialog_two_actions_cancel_first, null)
        val cancel = actions.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action)
        val export = actions.findViewById<MaterialButton>(R.id.btn_dialog_primary_action)
        cancel.setText(R.string.chat_export_cancel)
        export.setText(R.string.chat_export_action)

        val container = LinearLayout(context).apply {
            orientation = UiAppearance.integer(context, R.attr.appChatExportDialogPreservedAppearance1)
            addView(body)
            addView(actions)
        }
        val dialog = MaterialAlertDialogBuilder(context, R.style.App_MaterialAlertDialog)
            .setView(container)
            .setCancelable(true)
            .create()

        cancel.setOnClickListener { dialog.dismiss() }
        export.setOnClickListener {
            val options = ChatExportOptions(
                format = selectedFormat,
                includeThinking = includeThinking.isChecked,
                includeUserTokenCount = body.findViewById<MaterialSwitch>(R.id.chat_export_include_user_tokens).isChecked,
                includeCompanionTokenCount =
                    body.findViewById<MaterialSwitch>(R.id.chat_export_include_companion_tokens).isChecked
            )
            dialog.dismiss()
            onExport(options)
        }

        dialog.show()
        AppDropdown.sizeToOptions(formatValue, formats.map { it.label }) {
            context.resources.displayMetrics.widthPixels -
                (UiAppearance.dimension(context.resources, R.dimen.preserved_runtime_chat_export_dialog_dimension_1)).toInt()
        }
    }
}
