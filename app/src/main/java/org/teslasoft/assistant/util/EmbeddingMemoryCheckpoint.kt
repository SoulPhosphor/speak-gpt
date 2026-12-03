package org.teslasoft.assistant.util

import android.content.Context
import org.teslasoft.assistant.preferences.Logger

/** Off-thread lifecycle checkpoints reuse the existing sample, retention, and process-exit record. */
object EmbeddingMemoryCheckpoint {
    private var lastReadNanos = Long.MIN_VALUE

    /** At most one inference checkpoint per minute; model lifecycle checkpoints are always saved. */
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
            Logger.saveMemoryCheckpointAsync(app, sample)
        } catch (_: Throwable) { /* diagnostics must never disturb model work */ }
    }
}
