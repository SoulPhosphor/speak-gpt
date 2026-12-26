package org.teslasoft.assistant.ui.activities

/**
 * One conversation owns one engine. All transitions run on main, including the
 * callbacks (open must post its result). Only a fully configured engine is
 * exposed to playback, Stop and the watchdogs. Superseded callbacks cannot
 * claim another readback, even when initialization finishes out of order.
 */
internal class DeviceSpeech<E : Any, S : Any>(
    private val open: ((Boolean) -> Unit) -> E,
    private val configure: (E, S, (String?) -> Unit) -> Unit,
    private val dispose: (E) -> Unit,
    private val deadline: (() -> Unit) -> (() -> Unit)
) {
    private var engine: E? = null
    private var applied: S? = null
    private class Request(val text: String)
    private var request: Request? = null
    val pendingText get() = request?.text
    private var cancelDeadline: (() -> Unit)? = null
    val pending get() = request != null
    val ready get() = engine.takeUnless { pending }

    fun reset() {
        request = null
        cancelDeadline?.invoke()
        cancelDeadline = null
        applied = null
        val previous = engine
        engine = null
        if (previous != null) dispose(previous)
    }

    fun cancelPending() {
        if (pending) reset()
    }

    fun prepare(
        text: String,
        settings: () -> S?,
        failed: () -> Unit,
        play: (E, String, String?, Boolean) -> Unit
    ) {
        val initial = settings() ?: return
        cancelPending()
        val existing = engine
        if (existing != null && applied == initial) {
            play(existing, text, null, false)
            return
        }

        val ticket = Request(text)
        request = ticket
        fun fail() {
            if (request !== ticket) return
            reset()
            failed()
        }
        fun applySettings(target: E) {
            if (request !== ticket) return
            val snapshot = settings() ?: return reset()
            configure(target, snapshot) { warning ->
                if (request !== ticket) return@configure
                val latest = settings() ?: return@configure reset()
                if (snapshot != latest) {
                    applySettings(target)
                } else {
                    // Retry unavailable catalogs on the next request.
                    applied = snapshot.takeIf { warning == null }
                    request = null
                    cancelDeadline?.invoke()
                    cancelDeadline = null
                    play(target, ticket.text, warning, true)
                }
            }
        }
        cancelDeadline = deadline { fail() }
        if (existing != null) {
            applySettings(existing)
        } else {
            var answered = false
            try {
                engine = open { success ->
                    if (request !== ticket || answered) return@open
                    answered = true
                    val target = engine
                    if (success && target != null) applySettings(target) else fail()
                }
            } catch (_: Exception) {
                fail()
            }
        }
    }
}
