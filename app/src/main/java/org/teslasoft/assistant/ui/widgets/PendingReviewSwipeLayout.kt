package org.teslasoft.assistant.ui.widgets

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import kotlin.math.abs

/** A horizontal gesture on a Pending card. Vertical movement belongs to the
 * list; text fields keep their own cursor, selection and scrolling gestures.
 * Actions still go through the card's visible buttons and their safety gates. */
class PendingReviewSwipeLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    var onSwipe: ((right: Boolean) -> Unit)? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var tracking = false
    private var dragging = false

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                reset()
                downX = event.rawX; downY = event.rawY
                tracking = isEnabled && !overTextField(this, event.x, event.y)
            }
            MotionEvent.ACTION_MOVE -> {
                trackMovement(event)
                if (dragging) return true
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> reset()
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!tracking && !dragging) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                // A blank part of the card owns DOWN itself, so ViewGroup no
                // longer calls onInterceptTouchEvent for its later events.
                trackMovement(event)
                if (dragging) translationX = (event.rawX - downX).coerceIn(-width * .35f, width * .35f)
            }
            MotionEvent.ACTION_UP -> {
                val distance = event.rawX - downX
                val complete = dragging && abs(distance) >= maxOf(width * .22f, 72 * resources.displayMetrics.density)
                reset()
                if (complete) onSwipe?.invoke(distance > 0)
                else performClick()
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> reset()
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    private fun trackMovement(event: MotionEvent) {
        if (!tracking || dragging) return
        val dx = abs(event.rawX - downX); val dy = abs(event.rawY - downY)
        if (dy > slop && dy >= dx) tracking = false
        else if (dx > slop && dx > dy * 2) {
            dragging = true
            parent?.requestDisallowInterceptTouchEvent(true)
        }
    }

    private fun reset() {
        translationX = 0f
        tracking = false; dragging = false
        parent?.requestDisallowInterceptTouchEvent(false)
    }

    private fun overTextField(view: View, x: Float, y: Float): Boolean {
        if (view is EditText) return true
        if (view is ViewGroup) for (index in view.childCount - 1 downTo 0) {
            val child = view.getChildAt(index)
            val localX = x + view.scrollX - child.left
            val localY = y + view.scrollY - child.top
            if (child.visibility == View.VISIBLE && localX >= 0 && localY >= 0 &&
                localX < child.width && localY < child.height && overTextField(child, localX, localY)) return true
        }
        return false
    }
}
