package org.teslasoft.assistant.preferences.chatstore

import java.io.Reader

/** Gson emits escaped JSON. A raw record separator cannot occur in a JSON
 * string or in JSON whitespace. Only a whole, dedicated part can be a link.
 * The includes value is itself serialized JSON. Keep its exact wire spelling,
 * including unknown fields, original escapes, PDF fallback and item order. */
internal const val INCLUDE_WIRE = "\u001eincludes:"

internal class MessagePieces(
    private val save: (part: Int, text: String) -> Unit,
    private val saveAttachment: (part: Int, text: String) -> Unit
) : Appendable {
    private val buffer = StringBuilder()
    private var part = 0
    private var attachment = 0
    private var inAttachment = false

    fun attachment(write: () -> Unit) {
        check(!inAttachment && attachment == 0)
        flush()
        inAttachment = true
        write()
        flush()
        inAttachment = false
        save(part++, INCLUDE_WIRE + attachment)
    }

    private fun flush() {
        if (buffer.isEmpty()) return
        val text = buffer.toString()
        if (inAttachment) saveAttachment(attachment++, text) else save(part++, text)
        buffer.setLength(0)
    }

    /** Small messages stay inline. No second full-size copy for long replies. */
    fun finish(): String? {
        if (part == 0) return buffer.toString()
        flush()
        return null
    }

    override fun append(c: Char): Appendable = append(c.toString())
    override fun append(value: CharSequence?): Appendable =
        append(value, 0, value?.length ?: 4)

    override fun append(value: CharSequence?, start: Int, end: Int): Appendable {
        val text = value ?: "null"
        var pos = start
        while (pos < end) {
            if (buffer.length == ChatStore.PART_CHARS) {
                if (buffer.last().isHighSurrogate()) {
                    val high = buffer.last()
                    buffer.setLength(buffer.length - 1)
                    flush()
                    buffer.append(high)
                } else flush()
            }
            val next = pos + minOf(end - pos, ChatStore.PART_CHARS - buffer.length)
            buffer.append(text, pos, next)
            pos = next
        }
        return this
    }
}

/** Feed the same reconstruction to Gson, backup and exact comparison. */
internal class PieceReader(private val pieces: Iterator<String>) : Reader() {
    private var piece = ""
    private var offset = 0

    override fun read(dst: CharArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (offset == piece.length) {
            if (!pieces.hasNext()) return -1
            piece = pieces.next()
            offset = 0
        }
        val count = minOf(piece.length - offset, len)
        piece.toCharArray(dst, off, offset, offset + count)
        offset += count
        return count
    }
    override fun close() = Unit
}

internal class PayloadComparison(private val pieces: Iterator<String>) : Appendable {
    private var piece = ""
    private var offset = 0

    override fun append(c: Char): Appendable = append(c.toString())
    override fun append(value: CharSequence?): Appendable = append(value, 0, value?.length ?: 4)
    override fun append(value: CharSequence?, start: Int, end: Int): Appendable {
        val text = value ?: "null"
        for (i in start until end) {
            while (offset == piece.length) {
                check(pieces.hasNext())
                piece = pieces.next()
                offset = 0
            }
            check(piece[offset++] == text[i])
        }
        return this
    }

    fun finish() = check(offset == piece.length && !pieces.hasNext())
}
