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

/** The reply owns the decision. A screen can display it, never replay it. */
internal class DocumentApproval(val titles: List<String>) {
    private val decision = kotlinx.coroutines.CompletableDeferred<Boolean>()
    fun answer(allow: Boolean) = decision.complete(allow)
    suspend fun await() = decision.await()
}

internal fun logDocumentFailure(context: android.content.Context, stage: String, error: Exception? = null) {
    // Exception messages can contain arguments, document text, titles or IDs.
    val site = error?.stackTrace?.firstOrNull { it.className.startsWith("org.teslasoft.assistant.") }
    val detail = if (error == null) "" else
        " cause=${error.javaClass.simpleName} at=${site?.fileName}:${site?.lineNumber}"
    org.teslasoft.assistant.preferences.Logger.logAsync(
        context, "crash", "Documents", "error", "stage=$stage$detail"
    )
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
        if (reason?.trim().equals("tool_use", ignoreCase = true)) return true
        val result = if (whole) ResponseLifecycle.classifyNonStreamingCompletion(reason, 0)
            else ResponseLifecycle.classifyNormalCompletion(reason, 0)
        return result.outcome == ResponseLifecycle.Outcome.COMPLETE ||
            result.outcome == ResponseLifecycle.Outcome.EMPTY
    }
}
