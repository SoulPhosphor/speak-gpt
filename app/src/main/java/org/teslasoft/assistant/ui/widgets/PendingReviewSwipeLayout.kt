package org.teslasoft.assistant.ui.widgets

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.ColorUtils
import com.google.android.material.chip.Chip
import org.teslasoft.assistant.R
import kotlin.math.abs

/** A horizontal gesture on a Pending card. Vertical movement belongs to the
 * list; text fields keep their own cursor, selection and scrolling gestures.
 * Actions still go through the card's visible buttons and their safety gates.
 * While swiping, draws a large theme-colored checkmark (right / Accept) or X
 * (left / Reject) in the revealed gap and tints the card and its contents. */
class PendingReviewSwipeLayout @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    var onSwipe: ((right: Boolean) -> Unit)? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val density = resources.displayMetrics.density
    private val iconSize = (56 * density).toInt()
    private val iconMargin = (20 * density).toInt()
    private val borderWidth = 2f * density
    private val cardRadius = resources.getDimension(R.dimen.dropdown_corner_radius)
    private var downX = 0f
    private var downY = 0f
    private var swipeOffset = 0f
    private var tracking = false
    private var dragging = false
    private var activeTintColor: Int? = null
    private val lanePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val washPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = borderWidth
    }
    private val visibleRect = Rect()
    private val cardRect = RectF()
    private val savedTints = ArrayList<() -> Unit>()
    private val acceptIcon by lazy { AppCompatResources.getDrawable(context, R.drawable.ic_check)?.mutate() }
    private val rejectIcon by lazy { AppCompatResources.getDrawable(context, R.drawable.ic_close)?.mutate() }

    init {
        setWillNotDraw(false)
    }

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
                if (dragging) {
                    val offset = (event.rawX - downX).coerceIn(-width * .35f, width * .35f)
                    swipeOffset = offset
                    updateActiveTint(offset)
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                val distance = event.rawX - downX
                val complete = dragging && abs(distance) >= threshold()
                reset()
                if (complete) onSwipe?.invoke(distance > 0)
                else performClick()
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> reset()
        }
        return true
    }

    override fun draw(canvas: Canvas) {
        val offset = swipeOffset
        val color = activeTintColor
        if (offset == 0f || !dragging) {
            super.draw(canvas)
            return
        }
        val progress = (abs(offset) / threshold()).coerceIn(0f, 1f)
        if (color != null) {
            // Draw revealed accept/reject gap inside our own stationary bounds
            // so ListView never clips the checkmark or X icon.
            val laneAlpha = (42 * progress).toInt()
            lanePaint.color = ColorUtils.setAlphaComponent(color, laneAlpha)
            if (offset > 0f) {
                canvas.drawRect(0f, 0f, offset, height.toFloat(), lanePaint)
            } else {
                canvas.drawRect(width + offset, 0f, width.toFloat(), height.toFloat(), lanePaint)
            }
            val icon = if (offset > 0f) acceptIcon else rejectIcon
            if (icon != null) {
                val visible = getLocalVisibleRect(visibleRect)
                val centerY = if (visible) visibleRect.exactCenterY() else height / 2f
                val gapWidth = abs(offset)
                val centerX = if (offset > 0f) {
                    (gapWidth / 2f).coerceAtMost(iconMargin + iconSize / 2f)
                } else {
                    (width - gapWidth / 2f).coerceAtLeast(width - iconMargin - iconSize / 2f)
                }
                val half = (iconSize * (0.75f + 0.25f * progress)) / 2f
                icon.setTint(color)
                icon.alpha = (110 + 145 * progress).toInt().coerceIn(0, 255)
                icon.setBounds(
                    (centerX - half).toInt(),
                    (centerY - half).toInt(),
                    (centerX + half).toInt(),
                    (centerY + half).toInt()
                )
                icon.draw(canvas)
            }
        }
        canvas.save()
        canvas.translate(offset, 0f)
        super.draw(canvas)
        if (color != null) {
            val halfStroke = borderWidth / 2f
            cardRect.set(halfStroke, halfStroke, width - halfStroke, height - halfStroke)
            washPaint.color = ColorUtils.setAlphaComponent(color, (26 * progress).toInt())
            canvas.drawRoundRect(cardRect, cardRadius, cardRadius, washPaint)
            borderPaint.color = ColorUtils.setAlphaComponent(color, (160 + 95 * progress).toInt())
            canvas.drawRoundRect(cardRect, cardRadius, cardRadius, borderPaint)
        }
        canvas.restore()
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onDetachedFromWindow() {
        reset()
        super.onDetachedFromWindow()
    }

    private fun threshold(): Float = maxOf(width * .22f, 72 * density)

    private fun resolveThemeColor(attr: Int): Int? {
        val value = TypedValue()
        return if (context.theme.resolveAttribute(attr, value, true)) {
            if (value.resourceId != 0) context.getColor(value.resourceId) else value.data
        } else null
    }

    private fun updateActiveTint(offset: Float) {
        if (offset == 0f) {
            restoreTints()
            activeTintColor = null
            return
        }
        val attr = if (offset > 0f) R.attr.appPendingSwipeAcceptColor else R.attr.appPendingSwipeRejectColor
        val color = resolveThemeColor(attr)
        if (color == activeTintColor) return
        restoreTints()
        activeTintColor = color
        if (color != null) applyTintTree(this, color)
    }

    private fun applyTintTree(view: View, color: Int) {
        val colorList = ColorStateList.valueOf(color)
        when (view) {
            is Chip -> {
                val oldText = view.textColors
                val oldClose = view.closeIconTint
                val oldStroke = view.chipStrokeColor
                savedTints.add {
                    view.setTextColor(oldText)
                    view.closeIconTint = oldClose
                    view.chipStrokeColor = oldStroke
                }
                view.setTextColor(colorList)
                view.closeIconTint = colorList
                view.chipStrokeColor = colorList
            }
            is TextView -> {
                val oldText = view.textColors
                val oldHint = view.hintTextColors
                val oldDrawableTint = view.compoundDrawableTintList
                savedTints.add {
                    view.setTextColor(oldText)
                    view.setHintTextColor(oldHint)
                    view.compoundDrawableTintList = oldDrawableTint
                }
                view.setTextColor(colorList)
                view.setHintTextColor(ColorUtils.setAlphaComponent(color, 180))
                if (view.compoundDrawablesRelative.any { it != null } || view.compoundDrawables.any { it != null }) {
                    view.compoundDrawableTintList = colorList
                }
            }
            is ImageView -> {
                val oldTint = view.imageTintList
                savedTints.add { view.imageTintList = oldTint }
                view.imageTintList = colorList
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) applyTintTree(view.getChildAt(i), color)
        }
    }

    private fun restoreTints() {
        for (i in savedTints.size - 1 downTo 0) savedTints[i].invoke()
        savedTints.clear()
    }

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
        val hadVisual = swipeOffset != 0f || activeTintColor != null
        swipeOffset = 0f
        activeTintColor = null
        restoreTints()
        tracking = false; dragging = false
        parent?.requestDisallowInterceptTouchEvent(false)
        if (hadVisual) invalidate()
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
