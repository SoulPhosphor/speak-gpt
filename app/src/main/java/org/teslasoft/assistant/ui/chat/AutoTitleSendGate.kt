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
        val requestOwner = checkNotNull(owner)
        val work = async(start = CoroutineStart.LAZY) { block() }
        if (!attachRequest(work)) {
            work.cancel()
            return@coroutineScope null
        }
        try {
            val result = work.await()
            currentCoroutineContext().ensureActive()
            if (owner !== requestOwner) throw CancellationException("Title owner retired")
            result
        } catch (cancel: CancellationException) {
            currentCoroutineContext().ensureActive()
            if (owner !== requestOwner || !sendQueued) throw cancel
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
        val activeOwner = owner ?: return false
        if (!activeOwner.isActive) {
            retire(activeOwner)
            return false
        }
        val firstSend = !sendQueued
        // A second explicit tap may be for edited text; replace the callback,
        // but do not start another cancellation or duplicate a send.
        pending = action
        if (firstSend) request?.cancel()
        return true
    }

    /** Retirement discards the old turn's queued action before new sends are enabled. */
    fun retire(owner: Job) {
        if (this.owner !== owner) return
        val retiredRequest = request
        finish(owner)
        retiredRequest?.cancel()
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
