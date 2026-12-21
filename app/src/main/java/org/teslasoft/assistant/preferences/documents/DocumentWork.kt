package org.teslasoft.assistant.preferences.documents

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/** The screen and detached receiver await one job. A cancelled waiter has no
 * authority to abort another receiver or repeat an already committed call. */
internal class DocumentWork {
    @Volatile private var job: Deferred<Unit>? = null
    private var stopped = false
    val started get() = job != null

    suspend fun await(owner: CoroutineScope, context: CoroutineContext, action: suspend () -> Unit) {
        val work = synchronized(this) {
            job ?: owner.async(context, start = CoroutineStart.LAZY) { action() }.also {
                job = it
                if (stopped) it.cancel()
            }
        }
        work.await()
    }

    @Synchronized fun cancel() {
        stopped = true
        job?.cancel()
    }
}

/** Keep provider messages phase-local while showing a single continuous reply. */
internal class DocumentReply {
    private var start = 0
    fun reset() { start = 0 }
    fun nextPhase(reply: String) { start = reply.length }
    fun current(reply: String): String? = reply.substring(start).ifEmpty { null }
    fun whole(reply: String, content: String?): String = reply.take(start) + content.orEmpty()
    fun status(reply: String, fallback: String): String = reply.ifBlank { fallback }
}
