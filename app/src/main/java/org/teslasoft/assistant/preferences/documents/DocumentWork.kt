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
