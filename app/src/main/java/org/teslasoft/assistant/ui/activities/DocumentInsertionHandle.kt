package org.teslasoft.assistant.ui.activities

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.Paint
import android.graphics.Path
import com.google.android.material.color.MaterialColors
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.os.Build
import android.widget.TextView
import androidx.annotation.RequiresApi

/** Chat paints the themed selection handles at intrinsic size. The center
 * drawable can have different transparent margins. Compare the painted part
 * once at inflation and leave the Editor's bounds and touch geometry intact. */
@RequiresApi(Build.VERSION_CODES.Q)
internal fun TextView.matchChatHandleSize() {
    val original = textSelectHandle ?: return
    val reference = textSelectHandleLeft ?: textSelectHandleRight ?: return
    val target = reference.paintedBounds() ?: return
    val dot = original.paintedBounds() ?: return
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MaterialColors.getColor(this@matchChatHandleSize, androidx.appcompat.R.attr.colorPrimary)
    }
    val w = target.width().toFloat()
    val h = target.height().toFloat()
    // Scaling platform drawables also scales their optical insets and shadows.
    // Draw the visible tip and bulb directly, keeping the platform hit area.
    val shape = Path().apply {
        moveTo(0f, 0f)
        lineTo(w * 0.36f, h * 0.32f)
        cubicTo(w * 0.45f, h * 0.41f, w / 2, h * 0.5f, w / 2, h * 0.6f)
        cubicTo(w / 2, h * 0.82f, w * 0.28f, h, 0f, h)
        cubicTo(-w * 0.28f, h, -w / 2, h * 0.82f, -w / 2, h * 0.6f)
        cubicTo(-w / 2, h * 0.5f, -w * 0.45f, h * 0.41f, -w * 0.36f, h * 0.32f)
        close()
    }
    setTextSelectHandle(object : DrawableWrapper(original) {
        override fun getIntrinsicWidth() = maxOf(original.intrinsicWidth, target.width())
        override fun getIntrinsicHeight() = maxOf(original.intrinsicHeight, dot.top + target.height())

        override fun draw(canvas: Canvas) {
            if (bounds.isEmpty) return
            val saved = canvas.save()
            try {
                canvas.translate(bounds.exactCenterX(), (bounds.top + dot.top).toFloat())
                canvas.drawPath(shape, paint)
            } finally {
                canvas.restoreToCount(saved)
            }
        }
    })
}

internal fun Drawable.paintedBounds(): Rect? {
    val w = intrinsicWidth
    val h = intrinsicHeight
    if (w <= 0 || h <= 0) return null
    val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val prior = copyBounds()
    val pixels = IntArray(w * h)
    try {
        setBounds(0, 0, w, h)
        draw(Canvas(image))
        image.getPixels(pixels, 0, w, 0, 0, w, h)
    } finally {
        bounds = prior
        image.recycle()
    }
    val result = Rect()
    for (i in pixels.indices) {
        if (pixels[i] ushr 24 == 0) continue
        val x = i % w
        val y = i / w
        result.union(x, y, x + 1, y + 1)
    }
    return result.takeUnless { it.isEmpty }
}
