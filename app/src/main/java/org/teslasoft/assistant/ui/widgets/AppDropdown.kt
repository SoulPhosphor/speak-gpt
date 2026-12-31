/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 **************************************************************************/

package org.teslasoft.assistant.ui.widgets

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.LayoutInflater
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

    /** Reserve space for both the bold open selection and the padded menu rows.
     * A weighted label beside this wrap-content field absorbs the remaining width. */
    fun fitEndAlignedOptions(anchor: TextView, labels: List<String>) {
        val option = LayoutInflater.from(anchor.context)
            .inflate(R.layout.view_dropdown_option, null, false) as TextView
        val bold = android.text.TextPaint(anchor.paint).apply {
            typeface = Typeface.create(anchor.typeface, Typeface.BOLD)
        }
        val icon = anchor.compoundDrawablesRelative[2]?.intrinsicWidth ?: 0
        val fieldInsets = anchor.paddingStart + anchor.paddingEnd + icon + anchor.compoundDrawablePadding
        val menuInsets = option.paddingStart + option.paddingEnd
        anchor.minWidth = labels.maxOfOrNull { label ->
            maxOf(ceil(bold.measureText(label)).toInt() + fieldInsets,
                ceil(option.paint.measureText(label)).toInt() + menuInsets)
        } ?: 0
    }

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
    ) = showMenu(anchor, labels, selectedIndex, isOptionEnabled, optionTypeface, outlineAnchor, false, onPick)

    fun showEndAligned(anchor: TextView, labels: List<String>, selectedIndex: Int, onPick: (Int) -> Unit) =
        showMenu(anchor, labels, selectedIndex, { true }, null, true, true, onPick)

    private fun showMenu(
        anchor: TextView,
        labels: List<String>,
        selectedIndex: Int,
        isOptionEnabled: (Int) -> Boolean,
        optionTypeface: ((Int) -> Typeface?)?,
        outlineAnchor: Boolean,
        alignEnd: Boolean,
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
                    textView.setTypeface(textView.typeface, Typeface.NORMAL)
                }
                if (alignEnd) {
                    textView.gravity = Gravity.END or Gravity.CENTER_VERTICAL
                    if (popup.width < anchor.minWidth) {
                        // At large accessibility sizes let the full label wrap.
                        textView.minHeight = context.resources.getDimensionPixelSize(R.dimen.dropdown_control_height)
                        textView.maxLines = Int.MAX_VALUE
                        textView.ellipsize = null
                        textView.layoutParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
                    }
                }
                textView.isEnabled = isEnabled(position)
                textView.alpha = if (textView.isEnabled) 1f else 0.38f
                return textView
            }
        }

        val closedTypeface = anchor.typeface
        if (outlineAnchor) {
            anchor.background = AppCompatResources.getDrawable(context, R.drawable.bg_dropdown_open_anchor)
        }
        if (selectedIndex in labels.indices) {
            anchor.setTypeface(closedTypeface, Typeface.BOLD)
        }
        popup.anchorView = anchor
        popup.isModal = true
        if (alignEnd) {
            popup.setDropDownGravity(Gravity.END)
            // A narrow window can constrain the closed field. Let the menu
            // extend toward the label before truncating any option.
            val frame = android.graphics.Rect()
            anchor.getWindowVisibleDisplayFrame(frame)
            val location = IntArray(2)
            anchor.getLocationOnScreen(location)
            val available = if (anchor.layoutDirection == View.LAYOUT_DIRECTION_RTL)
                frame.right - location[0] else location[0] + anchor.width - frame.left
            popup.width = maxOf(anchor.width, min(anchor.minWidth, available))
        } else {
            popup.width = anchor.width
        }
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
            selector = ColorDrawable(Color.TRANSPARENT)
            divider = null
            dividerHeight = 0
        }
    }
}
