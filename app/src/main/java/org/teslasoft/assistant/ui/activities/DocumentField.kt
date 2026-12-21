package org.teslasoft.assistant.ui.activities

import android.content.Context
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.*
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatEditText
import org.teslasoft.assistant.preferences.documents.*

class DocumentField(context: Context, attrs: AttributeSet) : AppCompatEditText(context, attrs) {
    internal var moved: (() -> Unit)? = null

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        moved?.invoke()
    }
}

internal fun MarkdownView.render(): SpannableStringBuilder {
    val result = SpannableStringBuilder(text)
    fun span(style: Any, from: Int, end: Int) {
        if (visual(from) < visual(end)) result.setSpan(style, visual(from), visual(end), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    for (item in spans) {
        val style = when (item.format) {
            InlineFormat.BOLD -> StyleSpan(Typeface.BOLD)
            InlineFormat.ITALIC -> StyleSpan(Typeface.ITALIC)
            InlineFormat.STRIKE -> StrikethroughSpan()
            InlineFormat.INSERTED -> UnderlineSpan()
            InlineFormat.SUPERSCRIPT -> SuperscriptSpan()
            null -> if (item.code) TypefaceSpan("monospace") else UnderlineSpan()
        }
        span(style, item.content, item.contentEnd)
    }
    for (block in blocks) {
        when (block.kind) {
            BlockKind.BULLET -> span(BulletSpan(12), block.start, block.contentEnd)
            BlockKind.QUOTE -> span(QuoteSpan(), block.start, block.contentEnd)
            BlockKind.NUMBER -> span(NumberMargin(block.prefix.trim()), block.start, block.contentEnd)
            null -> Unit
        }
        if (block.level > 0) {
            // Inclusive boundaries let Android style the very first letter and
            // subsequent insertions without resetting text or the composing region.
            val start = visual(block.start)
            val end = visual(block.contentEnd)
            result.setSpan(RelativeSizeSpan(1.8f - block.level * .12f), start, end, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
            result.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        val alignment = when (block.alignment) {
            DocumentAlignment.CENTER -> Layout.Alignment.ALIGN_CENTER
            DocumentAlignment.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_NORMAL
        }
        span(AlignmentSpan.Standard(alignment), block.start, block.contentEnd)
    }
    return result
}

private class NumberMargin(private val number: String) : LeadingMarginSpan {
    override fun getLeadingMargin(first: Boolean) = 64
    override fun drawLeadingMargin(canvas: android.graphics.Canvas, paint: android.graphics.Paint,
        x: Int, dir: Int, top: Int, baseline: Int, bottom: Int, text: CharSequence,
        start: Int, end: Int, first: Boolean, layout: Layout?) {
        if (first) canvas.drawText(number, x.toFloat(), baseline.toFloat(), paint)
    }
}
