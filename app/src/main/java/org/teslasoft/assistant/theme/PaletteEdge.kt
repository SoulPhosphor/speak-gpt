package org.teslasoft.assistant.theme

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import com.google.android.material.color.MaterialColors
import org.teslasoft.assistant.R

/** The fill, edge and exterior halo are separate. No blur bitmap for long messages. */
internal class PaletteEdge private constructor(
    context: Context, radiusId: Int, spreadId: Int, strengthId: Int,
    private val haloOnly: Boolean = false
) : Drawable() {
    private val radius = context.resources.getDimension(radiusId)
    private val width = context.resources.getDimension(R.dimen.palette_edge_width)
    private val spread = context.resources.getDimension(spreadId)
    private val strength = if (vivid(context)) context.resources.getInteger(strengthId) else 0
    private val colors = intArrayOf(R.attr.paletteEdgeStart, R.attr.paletteEdgeMiddle, R.attr.paletteEdgeEnd)
        .map { MaterialColors.getColor(context, it, 0) }.toIntArray()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private var edgeAlpha = 255

    override fun onBoundsChange(bounds: Rect) {
        if (bounds.isEmpty) return
        paint.shader = LinearGradient(bounds.left.toFloat(), bounds.top.toFloat(),
            bounds.right.toFloat(), bounds.bottom.toFloat(), colors, null, Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        rect.set(bounds)
        if (strength > 0) {
            // Concentric thin strokes keep the glow outside the opaque reading area.
            val step = spread / RINGS
            paint.strokeWidth = step + 0.5f
            for (i in 0 until RINGS) {
                val offset = (i + 0.5f) * step
                val fade = 1f - i.toFloat() / RINGS
                paint.alpha = (edgeAlpha * strength / 100f * fade * fade).toInt().coerceIn(0, 255)
                rect.set(bounds)
                rect.inset(-offset, -offset)
                canvas.drawRoundRect(rect, radius + offset, radius + offset, paint)
            }
        }
        if (haloOnly) return
        rect.set(bounds)
        rect.inset(width / 2, width / 2)
        paint.strokeWidth = width
        paint.alpha = edgeAlpha
        canvas.drawRoundRect(rect, radius - width / 2, radius - width / 2, paint)
    }

    override fun setAlpha(alpha: Int) { edgeAlpha = alpha; invalidateSelf() }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter; invalidateSelf() }
    @Deprecated("Legacy drawable contract")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    companion object {
        private const val RINGS = 8

        fun vivid(context: Context): Boolean {
            val value = android.util.TypedValue()
            return context.theme.resolveAttribute(R.attr.paletteVivid, value, true) && value.data != 0
        }

        fun decorate(context: Context, fill: Drawable, input: Boolean = false): Drawable {
            val edge = PaletteEdge(context, R.dimen.chat_reading_surface_corner_radius,
                if (input) R.dimen.palette_input_halo else R.dimen.palette_bubble_halo,
                if (input) R.integer.palette_input_strength else R.integer.palette_bubble_strength)
            return LayerDrawable(arrayOf(fill, edge))
        }

        fun markModel(card: View, active: Boolean) {
            // Keep the existing ripple, identical fills and activated dashed stroke intact.
            card.foreground = if (active && vivid(card.context))
                PaletteEdge(card.context, R.dimen.model_picker_card_radius,
                    R.dimen.palette_model_halo, R.integer.palette_model_strength, haloOnly = true)
            else null
        }
    }
}
