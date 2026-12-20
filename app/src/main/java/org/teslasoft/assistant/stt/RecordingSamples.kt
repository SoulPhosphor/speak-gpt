package org.teslasoft.assistant.stt

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** One writer per capture. Only the winner of normal close may drain, after joining that writer. */
internal class RecordingSamples {
    private val blocks = ArrayList<ShortArray>()
    @Volatile var count = 0
        private set

    fun append(buffer: ShortArray, read: Int) {
        val block = buffer.copyOf(read)
        synchronized(blocks) {
            blocks.add(block)
            count += read
        }
    }

    // Blocks never change after publication. Copy references under lock,
    // then do the expensive PCM work without holding up a microphone read.
    fun range(start: Int, end: Int): ShortArray {
        require(start in 0..end && end <= count)
        val snapshot = synchronized(blocks) { blocks.toTypedArray() }
        val result = ShortArray(end - start)
        var offset = 0
        for (block in snapshot) {
            val next = offset + block.size
            if (next > start) {
                val from = maxOf(start - offset, 0)
                block.copyInto(result, offset + from - start, from, minOf(block.size, end - offset))
            }
            offset = next
            if (offset >= end) break
        }
        return result
    }

    suspend fun consolidate(): ShortArray = withContext(Dispatchers.Default) {
        ensureActive()
        // If the allocation itself fails the original blocks still belong to the turn.
        val samples = ShortArray(count)
        try {
            var offset = 0
            for (block in blocks) {
                ensureActive()
                block.copyInto(samples, offset)
                offset += block.size
            }
            samples
        } finally {
            // Don't retain two full recordings during model preparation or decode.
            blocks.clear()
            count = 0
        }
    }
}

/**
 * Only PCM and turn metadata can survive a failed attempt. Never hold a recorder,
 * activity, decoder job or model. Only the serialized transcription owner reads it.
 */
internal class StoppedRecording(
    private val blocks: RecordingSamples,
    val turn: Int,
    val silenceMs: Long
) {
    private var contiguous: ShortArray? = null
    val count: Int get() = contiguous?.size ?: blocks.count

    // Transfer ownership once. A retry after decode uses exactly the same array.
    suspend fun samples(): ShortArray =
        contiguous ?: blocks.consolidate().also { contiguous = it }
}
