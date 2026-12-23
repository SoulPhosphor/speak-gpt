package org.teslasoft.assistant.ui.activities

import android.os.Handler
import android.os.Looper
import org.teslasoft.assistant.preferences.Logger

/** Geometry only: never record the document, its title, or typed characters. */
internal class DocumentKeyboardTrace(private val field: DocumentField) {
    private val handler = Handler(Looper.getMainLooper())
    private val lines = ArrayList<String>()
    private var started = 0L
    private var lastIme: Int? = null
    private var imeChanged = false
    private var dropped = 0
    private val settle = Runnable { finish() }

    fun ime(bottom: Int) {
        val previous = lastIme
        lastIme = bottom
        if (previous == null || previous == bottom) return
        imeChanged = true
        step("IME bottom $previous -> $bottom")
        geometry("inset")
    }

    fun size(oldWidth: Int, oldHeight: Int, width: Int, height: Int) {
        if (oldWidth == width && oldHeight == height) return
        step("field size ${oldWidth}x$oldHeight -> ${width}x$height")
        geometry("size")
    }

    fun geometry(event: String) {
        if (started == 0L) return
        val layout = field.layout
        val cursor = field.selectionEnd.coerceIn(0, field.length())
        val line = layout?.getLineForOffset(cursor)
        val cursorTop = line?.let { layout?.getLineTop(it)?.minus(field.scrollY) }
        val cursorBottom = line?.let { layout?.getLineBottom(it)?.minus(field.scrollY) }
        step("$event viewport=${field.height - field.totalPaddingTop - field.totalPaddingBottom}" +
            " scroll=${field.scrollY} cursorLine=$line cursorY=$cursorTop..$cursorBottom" +
            " focused=${field.isFocused}")
    }

    fun stop() {
        handler.removeCallbacks(settle)
        if (started != 0L && imeChanged) finish() else clear()
    }

    private fun step(value: String) {
        if (started == 0L) started = System.currentTimeMillis()
        if (lines.size < 100) lines.add("+${System.currentTimeMillis() - started}ms $value") else dropped++
        handler.removeCallbacks(settle)
        if (System.currentTimeMillis() - started >= 5_000) finish()
        else handler.postDelayed(settle, 600)
    }

    private fun finish() {
        handler.removeCallbacks(settle)
        if (imeChanged) Logger.logErrorLogKeepingNewest(field.context.applicationContext,
            "DocumentKeyboardTrace", "info",
            buildString {
                append("Document keyboard sequence; geometry in pixels, no document content\n")
                lines.forEach { append(it).append('\n') }
                if (dropped > 0) append("$dropped additional events omitted")
            }.trimEnd(), 5)
        clear()
    }

    private fun clear() {
        started = 0L
        imeChanged = false
        dropped = 0
        lines.clear()
    }
}
