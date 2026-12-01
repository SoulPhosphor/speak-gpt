package org.teslasoft.assistant.util

/** A monotonic, process-local grace period. Merely reading logs never renews it. */
internal class MemorySamplingWindow {
    private var lastChatActivityMs: Long? = null

    @Synchronized fun chatUsed(nowMs: Long) {
        lastChatActivityMs = nowMs
    }

    @Synchronized fun shouldLog(nowMs: Long, chatActive: Boolean): Boolean {
        if (chatActive) chatUsed(nowMs)
        val last = lastChatActivityMs ?: return false
        return nowMs - last < IDLE_GRACE_MS
    }

    companion object {
        const val IDLE_GRACE_MS = 5 * 60_000L
    }
}
