package org.teslasoft.assistant.conversation.parallel

import kotlinx.coroutines.CompletableDeferred
import org.teslasoft.assistant.conversation.responsegroups.ResponseGroup
import org.teslasoft.assistant.conversation.responsegroups.ResponseGroupTarget

/** A decision belongs to one exact request, even while its chat screen is closed. */
internal class ParallelImageApprovals(private val changed: (ResponseGroupTarget) -> Unit) {
    class Pending internal constructor(val request: ParallelRequest, val prompt: String) {
        internal val answer = CompletableDeferred<Boolean>()
    }
    private val pending = LinkedHashMap<String, Pending>()

    suspend fun request(request: ParallelRequest, prompt: String): Boolean {
        val item = Pending(request, prompt)
        synchronized(pending) { check(pending.putIfAbsent(request.requestId, item) == null) }
        changed(request.target)
        try { return item.answer.await() }
        finally {
            synchronized(pending) { pending.remove(request.requestId, item) }
            changed(request.target)
        }
    }

    fun snapshot(): List<Pending> = synchronized(pending) { pending.values.filter { !it.answer.isCompleted } }

    fun forGroup(group: ResponseGroup): List<Pending> = snapshot().filter { item ->
        item.request.target.groupId == group.groupId && item.request.target.assistantMessageId == group.assistantMessageId
    }.sortedBy { item -> group.slots.indexOfFirst { it.slotId == item.request.slotId } }

    /** A late click on a dismissed/replaced dialog cannot approve a different request. */
    fun decide(item: Pending, allow: Boolean): Boolean {
        val decided = synchronized(pending) {
            pending[item.request.requestId] === item && item.answer.complete(allow)
        }
        if (decided) changed(item.request.target)
        return decided
    }
}
