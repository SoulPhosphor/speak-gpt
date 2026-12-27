package org.teslasoft.assistant.util.summarizer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex

/** One FIFO for complete summary cycles and manual compactions. Main thread only. */
internal object SummaryWorkQueue {
    private val gate = Mutex()
    private val waiting = MutableStateFlow(0)
    val queued = waiting.asStateFlow()

    class Ticket {
        suspend fun enter(): Boolean {
            if (gate.tryLock(this)) return false
            waiting.value++
            try {
                gate.lock(this)
            } finally {
                waiting.value--
            }
            return true
        }

        fun release() {
            if (gate.holdsLock(this)) gate.unlock(this)
        }
    }
}
