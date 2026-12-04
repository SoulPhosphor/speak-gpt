/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 **************************************************************************/

package org.teslasoft.assistant.ui.widgets

import org.teslasoft.assistant.ui.style.UiAppearance

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.ListPopupWindow
import org.teslasoft.assistant.R
import kotlin.math.ceil
import kotlin.math.min

/**
 * Shared behavior for the app's canonical dropdown control.
 *
 * Visual properties live in Widget.App.Dropdown.* and its theme roles. This
 * helper owns the behavior styles cannot express: measuring standalone controls,
 * joining the open anchor to its menu, keeping the selected value in the anchor,
 * and removing all list/pressed feedback.
 */
object AppDropdown {

    /** Size [anchor] to its longest option, capped by the caller's live layout. */
    fun sizeToOptions(anchor: TextView, labels: List<String>, maxWidth: () -> Int) {
        anchor.post {
            if (!anchor.isAttachedToWindow) return@post
            // Include the displayed value as well as available choices. This
            // matters for read-only linked values and deleted-reference labels
            // that may not appear in the active option list.
            val candidateLabels = labels + anchor.text.toString()
            val textWidth = candidateLabels.maxOfOrNull { anchor.paint.measureText(it) } ?: 0f
            val chevronWidth = anchor.compoundDrawablesRelative[2]?.intrinsicWidth ?: 0
            val desired = ceil(textWidth).toInt() + anchor.paddingStart + anchor.paddingEnd +
                chevronWidth + anchor.compoundDrawablePadding
            val cap = maxWidth().coerceAtLeast(anchor.minimumWidth)
            val width = min(desired, cap)
            if (width > 0 && anchor.layoutParams.width != width) {
                anchor.layoutParams = anchor.layoutParams.apply { this.width = width }
            }
        }
    }

    /**
     * Open a border-continuous, feedback-free menu under [anchor].
     *
     * [optionTypeface], when given, renders each option in its own typeface
     * (keyed by the caller's original index) - used by font pickers so every
     * font previews itself. Omitted, every option keeps the shared typography.
     */
    fun show(
        anchor: TextView,
        labels: List<String>,
        selectedIndex: Int = labels.indexOf(anchor.text.toString()),
        isOptionEnabled: (Int) -> Boolean = { true },
        optionTypeface: ((Int) -> Typeface?)? = null,
        /** False for a compact anchor with no box of its own (the model
         *  picker's provider dropdown): its background is left untouched. */
        outlineAnchor: Boolean = true,
        onPick: (Int) -> Unit
    ) {
        if (labels.isEmpty() || !anchor.isEnabled) return

        // The anchor is the selected top option while the control is open. Do
        // not repeat that value immediately below it as though the anchor were
        // a field label. Keep original indices so callbacks still address the
        // caller's unfiltered value/id lists.
        val menuOptions = labels.mapIndexed { index, label -> index to label }
            .filterNot { (index, _) -> index == selectedIndex }
        if (menuOptions.isEmpty()) return

        val context = anchor.context
        val popup = ListPopupWindow(context)
        val adapter = object : ArrayAdapter<String>(
            context,
            R.layout.view_dropdown_option,
            menuOptions.map { it.second }
        ) {
            override fun areAllItemsEnabled(): Boolean =
                menuOptions.all { (originalIndex, _) -> isOptionEnabled(originalIndex) }

            override fun isEnabled(position: Int): Boolean =
                isOptionEnabled(menuOptions[position].first)

            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val textView = super.getView(position, convertView, parent) as TextView
                if (optionTypeface != null) {
                    // Set every time: recycled rows keep the previous option's font.
                    textView.typeface = optionTypeface(menuOptions[position].first) ?: Typeface.DEFAULT
                } else {
                    textView.setTypeface(textView.typeface, UiAppearance.integer(context, R.attr.appAppDropdownNormalTextStyle))
                }
                textView.isEnabled = isEnabled(position)
                textView.alpha = if (textView.isEnabled) UiAppearance.opacity(context, R.attr.appPreservedAppDropdownTextViewAlphaOpacity1) else UiAppearance.opacity(context, R.attr.appPreservedAppDropdownTextViewAlphaOpacity0p38)
                return textView
            }
        }

        val closedTypeface = anchor.typeface
        if (outlineAnchor) {
            anchor.background = AppCompatResources.getDrawable(context, R.drawable.bg_dropdown_open_anchor)
        }
        if (selectedIndex in labels.indices) {
            anchor.setTypeface(closedTypeface, UiAppearance.integer(context, R.attr.appAppDropdownBoldTextStyle))
        }
        popup.anchorView = anchor
        popup.isModal = true
        popup.width = anchor.width
        popup.height = ListPopupWindow.WRAP_CONTENT
        popup.setBackgroundDrawable(AppCompatResources.getDrawable(context, R.drawable.bg_dropdown_menu))
        popup.setAdapter(adapter)
        popup.setOnItemClickListener { _, _, position, _ ->
            val originalIndex = menuOptions[position].first
            if (!isOptionEnabled(originalIndex)) return@setOnItemClickListener
            popup.dismiss()
            onPick(originalIndex)
        }
        popup.setOnDismissListener {
            if (outlineAnchor) {
                anchor.background = AppCompatResources.getDrawable(context, R.drawable.bg_dropdown_closed)
            }
            anchor.typeface = closedTypeface
        }
        popup.show()

        // ListPopupWindow otherwise supplies a state selector even when each
        // option has a static background. The owner explicitly wants no touch,
        // pressed, or selection flash at all.
        popup.listView?.apply {
            selector = ColorDrawable(UiAppearance.color(context, R.attr.appTransparentColor))
            divider = null
            dividerHeight = UiAppearance.pixels(context.resources, R.dimen.preserved_runtime_app_dropdown_appearance_1)
        }
    }
}
