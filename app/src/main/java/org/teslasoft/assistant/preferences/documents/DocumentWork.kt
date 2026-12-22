package org.teslasoft.assistant.preferences.documents

import kotlin.coroutines.CoroutineContext
import org.teslasoft.assistant.preferences.ResponseLifecycle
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
    fun whole(reply: String, content: String?): String =
        if (content.isNullOrEmpty()) reply else reply.take(start) + content
    fun completed(reason: String?, whole: Boolean): Boolean {
        // Use the same provider evidence as the response lifecycle. An absent
        // reason on a whole response is different from a truncated stream.
        val result = if (whole) ResponseLifecycle.classifyNonStreamingCompletion(reason, 0)
            else ResponseLifecycle.classifyNormalCompletion(reason, 0)
        return result.outcome == ResponseLifecycle.Outcome.COMPLETE ||
            result.outcome == ResponseLifecycle.Outcome.EMPTY
    }
}
