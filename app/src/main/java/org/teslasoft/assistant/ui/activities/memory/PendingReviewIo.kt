package org.teslasoft.assistant.ui.activities.memory

import java.util.concurrent.Executors
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.memory.PendingReview
import org.teslasoft.assistant.preferences.memory.PendingReviewStorage

/** Ordered writes, with keystrokes composed into the next transaction instead
 * of serializing a long review once for every waiting text event. */
internal object PendingReviewIo {
    private val queue=Executors.newSingleThreadExecutor { r -> Thread(r,"pending-review").apply { isDaemon=true } }
    private data class Edit(val change:(PendingReview)->PendingReview,val saved:(PendingReview)->Unit,val failed:()->Unit)
    private val edits=HashMap<String,MutableList<Edit>>()
    fun run(block:()->Unit) { queue.execute(block) }
    fun mutate(id:String,store:()->MemoryStore,change:(PendingReview)->PendingReview,saved:(PendingReview)->Unit,failed:()->Unit) {
        val start=synchronized(edits) {
            val existing=edits[id]
            if(existing!=null) { existing.add(Edit(change,saved,failed));false }
            else { edits[id]=mutableListOf(Edit(change,saved,failed));true }
        }
        if(!start)return
        run {
            while(true) {
                val batch=synchronized(edits) {
                    val pending=edits.getValue(id)
                    if(pending.isEmpty()) { edits.remove(id);null }
                    else pending.toList().also { pending.clear() }
                } ?: break
                try {
                    val result=PendingReviewStorage(store()).mutate(id) { original -> batch.fold(original) { value,edit -> edit.change(value) } }
                    batch.forEach { it.saved(result) }
                } catch(_:Exception) { batch.forEach { it.failed() } }
            }
        }
    }
}
