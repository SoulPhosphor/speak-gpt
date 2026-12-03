package org.teslasoft.assistant.util

import android.content.Context
import org.teslasoft.assistant.preferences.Logger

/** Off-thread lifecycle checkpoints reuse the existing sample, retention, and process-exit record. */
object EmbeddingMemoryCheckpoint {
    private var lastReadNanos = Long.MIN_VALUE

    /** At most one inference checkpoint pair per minute; these update the kill record only.
     * Model lifecycle checkpoints also append to the existing log while its switch is on. */
    @Synchronized fun maySampleRead(): Boolean {
        val now = System.nanoTime()
        if (lastReadNanos != Long.MIN_VALUE && now - lastReadNanos < 60_000_000_000L) return false
        lastReadNanos = now
        return true
    }

    fun capture(context: Context, event: String) {
        try {
            // A settings-triggered close can run on the UI thread. Its counters
            // still update; leave the expensive footprint to the regular sampler.
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return
            val app = context.applicationContext
            val sample = "activity=embedding:$event | ${MemoryDiagnostics.snapshotFull(app)} | ${ResourceDiagnostics.fields()}"
            Logger.saveMemoryCheckpointAsync(app, sample, logLine = !event.startsWith("read-"))
        } catch (_: Throwable) { /* diagnostics must never disturb model work */ }
    }
}
