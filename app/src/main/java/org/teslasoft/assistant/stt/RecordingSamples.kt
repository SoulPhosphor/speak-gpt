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
        blocks.add(buffer.copyOf(read))
        count += read
    }

    suspend fun consolidate(): ShortArray = withContext(Dispatchers.Default) {
        try {
            ensureActive()
            val samples = ShortArray(count)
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
