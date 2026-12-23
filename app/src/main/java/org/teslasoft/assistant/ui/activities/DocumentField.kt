package org.teslasoft.assistant.ui.activities

import android.content.Context
import android.graphics.Typeface
import android.text.Layout
import android.text.Spannable
import android.text.TextPaint
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.*
import android.util.AttributeSet
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.updatePadding
import org.teslasoft.assistant.ui.util.KeyboardPositionHold
import androidx.appcompat.widget.AppCompatEditText
import org.teslasoft.assistant.preferences.documents.*

class DocumentField(context: Context, attrs: AttributeSet) : AppCompatEditText(context, attrs) {
    private var keyboardTrace: DocumentKeyboardTrace? = null
    internal fun traceKeyboard(enabled: Boolean) {
        if (enabled) {
            if (keyboardTrace == null) keyboardTrace = DocumentKeyboardTrace(this)
        } else {
            keyboardTrace?.stop()
            keyboardTrace = null
        }
    }

    internal fun bindKeyboard(root: View, header: View) {
        val headerTop = header.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(left = bars.left, right = bars.right)
            header.updatePadding(top = headerTop + bars.top)
            keyboardTrace?.ime(insets.getInsets(WindowInsetsCompat.Type.ime()).bottom)
            // ChatImeInsetLayout alone owns the space below the toolbar.
            insets
        }
        ViewCompat.requestApplyInsets(root)
    }

    // Capture the actual height change. Insets may be dispatched before the
    // field is measured or coalesced across multiple animation frames.
    private var heldBottom: Int? = null
    private var heldCursor = -1
    private var keepCursorVisible = false

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val anchor = heldBottom ?: return
        heldBottom = null
        val cursor = heldCursor
        val visible = keepCursorVisible
        // Register after TextView has scheduled its own scroll-to-focus pass.
        doOnPreDraw {
            val lines = layout ?: return@doOnPreDraw
            val available = height - totalPaddingTop - totalPaddingBottom
            if (available <= 0 || cursor != selectionEnd) return@doOnPreDraw
            var y = KeyboardPositionHold.heldScrollY(anchor, available, 0)
            if (visible && isFocused) {
                val active = lines.getLineForOffset(cursor.coerceIn(0, length()))
                y = KeyboardPositionHold.keepInView(y, lines.getLineTop(active), lines.getLineBottom(active), available)
            }
            scrollTo(scrollX, y.coerceIn(0, (lines.height - available).coerceAtLeast(0)))
            keyboardTrace?.geometry("settled layout")
        }
        keyboardTrace?.geometry("layout")
    }

    private val spacing by lazy { ParagraphSpacing(this) }
    internal fun changed(start: Int, end: Int) = spacing.changed(start, end)
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val lines = layout
        val oldViewport = oldh - totalPaddingTop - totalPaddingBottom
        heldBottom = null
        if (w == oldw && oldViewport > 0 && h > 0 && lines != null) {
            val anchor = KeyboardPositionHold.visibleBottom(scrollY, oldViewport, 0)
            val cursor = selectionEnd
            val line = lines.getLineForOffset(cursor.coerceIn(0, lines.text.length))
            heldBottom = anchor
            heldCursor = cursor
            keepCursorVisible = isFocused && cursor >= 0 &&
                lines.getLineTop(line) < anchor && lines.getLineBottom(line) > scrollY
        }
        super.onSizeChanged(w, h, oldw, oldh)
        keyboardTrace?.size(oldw, oldh, w, h)
        if (w != oldw && w > 0) changed(0, length())
    }

    internal var moved: (() -> Unit)? = null

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        keyboardTrace?.geometry("selection")
        moved?.invoke()
    }

    override fun onDetachedFromWindow() {
        keyboardTrace?.stop()
        super.onDetachedFromWindow()
    }
}

internal fun MarkdownView.render(textColor: Int? = null): SpannableStringBuilder {
    val result = SpannableStringBuilder(text)
    applyStyles(result, 0, text.length, textColor)
    return result
}

/** Reuse the live Editable and selection when a command changes only style. */
internal fun MarkdownView.restyle(field: DocumentField, start: Int, end: Int) {
    val result = field.text ?: return
    if (result.length != text.length) return
    val left = text.lastIndexOf('\n', start - 1) + 1
    val right = text.indexOf('\n', end).let { if (it < 0) text.length else it }
    for (span in result.getSpans(left, right, Any::class.java)) {
        if (result.getSpanFlags(span) and Spanned.SPAN_COMPOSING != 0) continue
        if (span is StyleSpan || span is RelativeSizeSpan || span is StrikethroughSpan ||
            span is UnderlineSpan || span is SuperscriptSpan || span is TypefaceSpan ||
            span is BulletSpan || span is QuoteSpan || span is NumberMargin ||
            span is AlignmentSpan.Standard || span is TypedStyle || span is JustifiedParagraph)
            result.removeSpan(span)
    }
    applyStyles(result, left, right, field.currentTextColor)
    field.changed(left, right)
}

private fun MarkdownView.applyStyles(result: Spannable, left: Int, right: Int, textColor: Int?) {
    fun intersects(a: Int, b: Int): Boolean {
        val from = visual(a)
        val end = visual(b)
        return if (from == end || left == right) from <= right && end >= left
               else from < right && end > left
    }
    fun span(style: Any, from: Int, end: Int) {
        if (visual(from) < visual(end)) result.setSpan(style, visual(from), visual(end), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    for (item in spans) {
        if (!intersects(item.content, item.contentEnd)) continue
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
        if (!intersects(block.start, block.contentEnd)) continue
        when (block.kind) {
            BlockKind.BULLET -> span(BulletSpan(12), block.start, block.contentEnd)
            BlockKind.QUOTE -> textColor?.let { span(QuoteSpan(it), block.start, block.contentEnd) }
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
        if (block.alignment == DocumentAlignment.JUSTIFY) {
            result.setSpan(JustifiedParagraph(), visual(block.start), visual(block.contentEnd),
                Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        } else if (block.alignment != null) {
            result.setSpan(AlignmentSpan.Standard(alignment), visual(block.start), visual(block.contentEnd),
                Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
    }
}

internal class TypedStyle(val formats: Set<InlineFormat>) : MetricAffectingSpan() {
    override fun updateDrawState(tp: TextPaint) = updateMeasureState(tp)
    override fun updateMeasureState(tp: TextPaint) {
        if (InlineFormat.BOLD in formats) StyleSpan(Typeface.BOLD).updateMeasureState(tp)
        if (InlineFormat.ITALIC in formats) StyleSpan(Typeface.ITALIC).updateMeasureState(tp)
        if (InlineFormat.STRIKE in formats) tp.isStrikeThruText = true
    }
}

internal fun DocumentField.styleInsertion(start: Int, end: Int, formats: Set<InlineFormat>) {
    val value = text ?: return
    if (formats.isEmpty() || start == end) return
    val existing = value.getSpans(start, start, TypedStyle::class.java).firstOrNull {
        it.formats == formats && value.getSpanEnd(it) >= start
    }
    val first = existing?.let { value.getSpanStart(it) } ?: start
    val last = existing?.let { maxOf(end, value.getSpanEnd(it)) } ?: end
    value.setSpan(existing ?: TypedStyle(formats.toSet()), first, last, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
}

private class NumberMargin(private val number: String) : LeadingMarginSpan {
    override fun getLeadingMargin(first: Boolean) = 64
    override fun drawLeadingMargin(canvas: android.graphics.Canvas, paint: android.graphics.Paint,
        x: Int, dir: Int, top: Int, baseline: Int, bottom: Int, text: CharSequence,
        start: Int, end: Int, first: Boolean, layout: Layout?) {
        if (first) canvas.drawText(number, x.toFloat(), baseline.toFloat(), paint)
    }
}
