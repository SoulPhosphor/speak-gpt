package org.teslasoft.assistant.ui.activities

import android.text.Layout
import android.text.Spanned
import android.text.TextPaint
import android.text.style.MetricAffectingSpan

/** Android's TextView justification switch affects every paragraph. Keep
 * mixed alignment local by expanding only spaces in wrapped, non-final lines.
 * Measuring the gaps as spans also keeps selection and hit testing aligned. */
internal class JustifiedParagraph

private class WordGap(private val extra: Float) : MetricAffectingSpan() {
    override fun updateDrawState(tp: TextPaint) = updateMeasureState(tp)
    override fun updateMeasureState(tp: TextPaint) {
        val width = tp.measureText(" ")
        if (width > 0f) tp.textScaleX *= 1f + extra / width
    }
}

internal class ParagraphSpacing(private val field: DocumentField) {
    private val dirty = mutableSetOf<JustifiedParagraph>()
    private var posted = false

    fun changed(start: Int, end: Int) {
        val text = field.text ?: return
        val blocks = text.getSpans(start, end, JustifiedParagraph::class.java)
        for (gap in text.getSpans(start, end, WordGap::class.java)) text.removeSpan(gap)
        if (blocks.isEmpty()) return
        for (block in blocks) {
            val from = text.getSpanStart(block)
            val until = text.getSpanEnd(block)
            if (dirty.add(block)) {
                for (gap in text.getSpans(from, until, WordGap::class.java)) text.removeSpan(gap)
            }
        }
        if (posted) return
        posted = true
        field.postOnAnimation {
            posted = false
            val layout = field.layout
            if (layout != null && layout.width > 0) for (block in dirty) justify(layout, block)
            dirty.clear()
        }
    }

    private fun justify(layout: Layout, block: JustifiedParagraph) {
        val text = field.text ?: return
        val from = text.getSpanStart(block)
        val until = text.getSpanEnd(block)
        if (from < 0 || from >= until || until > layout.text.length) return
        for (line in layout.getLineForOffset(from)..layout.getLineForOffset(until - 1)) {
            val start = layout.getLineStart(line)
            val end = layout.getLineEnd(line)
            if (start < from || end >= until || end <= start || text[end - 1] == '\n') continue
            val extra = layout.width - layout.getLineMax(line) - 1f
            if (extra <= 0f) continue
            val gaps = (start + 1 until end - 1).filter { i ->
                text[i] == ' ' && !text[i - 1].isWhitespace() && !text[i + 1].isWhitespace()
            }
            for (gap in gaps) text.setSpan(WordGap(extra / gaps.size), gap, gap + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}
