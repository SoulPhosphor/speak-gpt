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
            null -> if (item.code) TypefaceSpan("monospace") else UnderlineSpan()
        }
        span(style, item.content, item.contentEnd)
    }
    for (block in blocks) {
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
    return result
}
