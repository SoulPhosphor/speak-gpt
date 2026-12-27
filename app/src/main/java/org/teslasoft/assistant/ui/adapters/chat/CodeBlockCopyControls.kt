package org.teslasoft.assistant.ui.adapters.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.Layout
import android.text.NoCopySpan
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.AlignmentSpan
import android.text.style.ClickableSpan
import android.text.style.ImageSpan
import android.text.style.TtsSpan
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import io.noties.markwon.core.spans.CodeBlockSpan
import org.teslasoft.assistant.R

internal class CopyCodeSpan(val code: String) : ClickableSpan() {
    override fun onClick(widget: View) {
        val clipboard = widget.context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("code", code))
        Toast.makeText(widget.context, R.string.label_code_copied, Toast.LENGTH_SHORT).show()
    }

    override fun updateDrawState(ds: TextPaint) = Unit
}

private const val CONTROL = "\uFFFC\n"
private data class Block(val span: CodeBlockSpan, val start: Int, val code: String)

/** Finish all text edits before attaching spans. Inserting into styled text repeatedly
 * makes Android move existing ranges and notify span watchers for every block. */
internal fun withCodeBlockControls(view: TextView, rendered: Spanned): Spanned {
    val spans = rendered.getSpans(0, rendered.length, CodeBlockSpan::class.java)
    if (spans.isEmpty()) return rendered
    val icon = ContextCompat.getDrawable(view.context, R.drawable.ic_copy) ?: return rendered
    val size = (view.textSize * 1.15f).toInt().coerceAtLeast(1)
    icon.setBounds(0, 0, size, size)
    val label = view.context.getString(R.string.copy_code_block)
    val original = rendered.toString()
    val blocks = spans.mapNotNull { span ->
        val start = rendered.getSpanStart(span)
        val end = rendered.getSpanEnd(span)
        if (start < 0 || end <= start || end > original.length) return@mapNotNull null
        val code = original.substring(start, end).trim('\n')
        if (code.isEmpty()) null else Block(span, start, code)
    }.sortedBy { it.start }
    if (blocks.isEmpty()) return rendered

    val starts = IntArray(blocks.size) { blocks[it].start }
    val content = buildString(original.length + CONTROL.length * blocks.size) {
        var cursor = 0
        for (block in blocks) {
            append(original, cursor, block.start)
            append(CONTROL)
            cursor = block.start
        }
        append(original, cursor, original.length)
    }
    val result = SpannableStringBuilder(content)
    // Android MARK endpoints stay before inserted text, POINT endpoints follow it.
    // PARAGRAPH behaves like MARK here since every insertion precedes nonempty code.
    fun offset(index: Int, point: Boolean): Int {
        val hit = starts.binarySearch(index)
        val count = if (hit < 0) hit.inv() else if (point) hit + 1 else hit
        return index + count * CONTROL.length
    }

    val controls = blocks.associateBy { it.span }
    for (span in rendered.getSpans(0, rendered.length, Any::class.java)) {
        if (span is NoCopySpan) continue
        val flags = if (span is CodeBlockSpan && span in controls) Spanned.SPAN_INCLUSIVE_EXCLUSIVE
            else rendered.getSpanFlags(span)
        val start = offset(rendered.getSpanStart(span), flags and 0xF0 == 0x20)
        val end = offset(rendered.getSpanEnd(span), flags and 0x0F == 0x02)
        result.setSpan(span, start, end, flags)
    }

    blocks.forEachIndexed { index, block ->
        val start = block.start + index * CONTROL.length
        if (start == 0 || content[start - 1] == '\n') {
            result.setSpan(AlignmentSpan.Standard(Layout.Alignment.ALIGN_OPPOSITE),
                start, start + CONTROL.length, Spanned.SPAN_PARAGRAPH)
        }
        result.setSpan(ImageSpan(icon, ImageSpan.ALIGN_BASELINE), start, start + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        result.setSpan(CopyCodeSpan(block.code), start, start + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        result.setSpan(TtsSpan.TextBuilder(label).build(), start, start + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    return result
}
