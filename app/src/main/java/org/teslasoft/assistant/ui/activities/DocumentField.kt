package org.teslasoft.assistant.ui.activities

import android.content.Context
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spannable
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
    applyStyles(result)
    return result
}

internal fun MarkdownView.refreshStyles(result: Spannable) {
    if (result.length != text.length) return
    for (style in result.getSpans(0, result.length, Any::class.java)) {
        if (result.getSpanFlags(style) and Spanned.SPAN_COMPOSING != 0) continue
        if (style is RelativeSizeSpan || style is StyleSpan || style is StrikethroughSpan ||
            style is UnderlineSpan || style is SuperscriptSpan || style is TypefaceSpan ||
            style is BulletSpan || style is QuoteSpan || style is NumberMargin ||
            style is AlignmentSpan.Standard) result.removeSpan(style)
    }
    applyStyles(result)
}

private fun MarkdownView.applyStyles(result: Spannable) {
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
            span(RelativeSizeSpan(1.8f - block.level * .12f), block.start, block.contentEnd)
            span(StyleSpan(Typeface.BOLD), block.start, block.contentEnd)
        }
        val alignment = when (block.alignment) {
            DocumentAlignment.CENTER -> Layout.Alignment.ALIGN_CENTER
            DocumentAlignment.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_NORMAL
        }
        span(AlignmentSpan.Standard(alignment), block.start, block.contentEnd)
    }
}

private class NumberMargin(private val number: String) : LeadingMarginSpan {
    override fun getLeadingMargin(first: Boolean) = 64
    override fun drawLeadingMargin(canvas: android.graphics.Canvas, paint: android.graphics.Paint,
        x: Int, dir: Int, top: Int, baseline: Int, bottom: Int, text: CharSequence,
        start: Int, end: Int, first: Boolean, layout: Layout?) {
        if (first) canvas.drawText(number, x.toFloat(), baseline.toFloat(), paint)
    }
}
