package org.teslasoft.assistant.ui.activities

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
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
    setTextSelectHandle(object : DrawableWrapper(original) {
        override fun draw(canvas: Canvas) {
            val box = bounds
            if (box.isEmpty) return
            val sx = box.width().toFloat() / intrinsicWidth
            val sy = box.height().toFloat() / intrinsicHeight
            val saved = canvas.save()
            try {
                // Keep the top center fixed at the insertion point.
                canvas.scale(target.width() / (dot.width() * sx), target.height() / (dot.height() * sy),
                    box.exactCenterX(), box.top + dot.top * sy)
                super.draw(canvas)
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
