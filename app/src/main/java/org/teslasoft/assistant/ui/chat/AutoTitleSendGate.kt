package org.teslasoft.assistant.ui.chat

import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Main-thread ownership of the optional title request after a completed reply.
 * A send may interrupt network work, never a local rename or reply settlement.
 * Only the original reply's finalizer may release a queued send. */
internal class AutoTitleSendGate {
    private var owner: Job? = null
    private var request: Job? = null
    private var pending: (() -> Unit)? = null
    val sendQueued get() = pending != null

    fun begin(owner: Job) {
        check(this.owner == null)
        this.owner = owner
    }

    suspend fun runRequest(block: suspend () -> String?): String? = coroutineScope {
        val work = async(start = CoroutineStart.LAZY) { block() }
        if (!attachRequest(work)) {
            work.cancel()
            return@coroutineScope null
        }
        try {
            work.await()
        } catch (cancel: CancellationException) {
            currentCoroutineContext().ensureActive()
            if (!sendQueued) throw cancel
            null
        } finally {
            detachRequest(work)
        }
    }

    fun attachRequest(work: Job): Boolean {
        if (owner == null || sendQueued) return false
        check(request == null)
        request = work
        return true
    }

    fun detachRequest(work: Job) {
        if (request === work) request = null
    }

    fun deferSend(action: () -> Unit): Boolean {
        if (owner == null) return false
        if (!sendQueued) {
            pending = action
            request?.cancel()
        }
        return true
    }

    fun finish(owner: Job): (() -> Unit)? {
        if (this.owner !== owner) return null
        val action = pending
        pending = null
        request = null
        this.owner = null
        return action
    }
}
