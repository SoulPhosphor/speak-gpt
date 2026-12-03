package org.teslasoft.assistant.ui.chat

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.widget.TextView

/**
 * A tap on the icon drawn on the physical left of a TextView's text (the
 * speaker line's bookmark star). Touches anywhere else on the view pass
 * through unchanged, so the name keeps its existing behavior.
 */
object LeadingMarkerTap {
    @SuppressLint("ClickableViewAccessibility")
    fun attach(view: TextView, onTap: () -> Unit) {
        var pressed = false
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pressed = onMarker(view, event.x)
                    pressed
                }
                MotionEvent.ACTION_UP -> {
                    val tapped = pressed && onMarker(view, event.x)
                    pressed = false
                    if (tapped) onTap()
                    tapped
                }
                MotionEvent.ACTION_CANCEL -> {
                    pressed = false
                    false
                }
                else -> pressed
            }
        }
    }

    /** Whether [x] falls on the left icon, including the gap after it. */
    fun onMarker(view: TextView, x: Float): Boolean {
        val marker = view.compoundDrawables[0] ?: return false
        val end = view.paddingLeft + marker.bounds.width() + view.compoundDrawablePadding
        return x >= 0f && x <= end
    }
}
