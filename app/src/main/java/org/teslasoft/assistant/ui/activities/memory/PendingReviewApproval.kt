package org.teslasoft.assistant.ui.activities.memory

import android.app.Activity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.*
import org.teslasoft.assistant.preferences.memory.librarian.EmbeddingTokenCounter
import org.teslasoft.assistant.preferences.memory.librarian.Librarian
import org.teslasoft.assistant.preferences.memory.librarian.MemoryTokenBudget

/** The confirmation is tied to a frozen comparison, draft revision and library version. */
internal object PendingReviewApproval {
    fun save(activity: Activity, id: String, lock: (Boolean) -> Unit, refresh: () -> Unit, pair: PendingPairSnapshot? = null,
             success: () -> Unit) {
        lock(true)
        PendingReviewIo.run {
            try {
                val store = MemoryStore.getInstance(activity)
                val drafts = PendingReviewStorage(store)
                val review = drafts.read(id)
                if (review == null) { activity.runOnUiThread { lock(false); refresh() }; return@run }
                if ((listOf(review.edited) + review.members.filter { it.decision != ReviewDecision.DELETE }.map { it.edited }).any {
                        it.scope == "companion" && it.companionIds.isEmpty()
                    }) {
                    activity.runOnUiThread {
                        lock(false)
                        android.widget.Toast.makeText(activity, R.string.sharing_required, android.widget.Toast.LENGTH_LONG).show()
                    }
                    return@run
                }
                if (!drafts.sourcesHold(review) || pair != null && (!pair.holds(store::getMemory) { key -> store.relationshipHintsForDraft(key).map { it.memoryId }.toSet() } || !pair.holdsDrafts(drafts::read))) {
                    activity.runOnUiThread { lock(false); stale(activity, id, refresh) }; return@run
                }
                val version = drafts.libraryVersion()
                val found = PossibleMatchFinder.find(activity, review.comparison)
                val ids = found.matches.map { it.memoryId }.toSet()
                if (drafts.libraryVersion() != version) {
                    activity.runOnUiThread { lock(false); stale(activity,id,refresh) }; return@run
                }
                val sources = ids.mapNotNull(store::getMemory)
                // Changed exclusions cannot silently become a different unreviewed
                // decision. The user must explicitly inspect the changed records.
                if (sources.any { it.memoryId in review.excluded && review.excluded[it.memoryId] != PendingReview.fingerprint(it) }) {
                    activity.runOnUiThread { lock(false); stale(activity,id,refresh) }; return@run
                }
                val next = drafts.includeSuggestions(id, sources)
                if (next.revision != review.revision) {
                    activity.runOnUiThread { lock(false); refresh() }; return@run
                }
                val prepared = (listOf(review.original to review.edited) + review.members
                    .filter { it.decision != ReviewDecision.DELETE }.map { it.original to it.edited }).map { (original,edited) ->
                        val current=store.getMemory(original.memoryId) ?: original
                        current to edited.copy(embeddingText=current.embeddingText)
                    }
                if (prepared.any { it.second.content.isBlank() }) {
                    activity.runOnUiThread { lock(false); android.widget.Toast.makeText(activity,R.string.mem_edit_required,android.widget.Toast.LENGTH_LONG).show() }; return@run
                }
                val reader = EmbeddingTokenCounter.reader(activity)
                if (reader != null && prepared.any { !reader.measure(MemoryTokenBudget.Input.forEdit(it.first,it.second)).fits }) {
                    activity.runOnUiThread { lock(false); MemoryLengthDialog.show(activity) }; return@run
                }
                val deletes = review.members.filter { it.decision == ReviewDecision.DELETE }.map { it.id }.toSet()
                activity.runOnUiThread {
                    if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                    fun commit() {
                        PendingReviewIo.run {
                            try {
                                val result = store.resolvePendingReview(review, version, ids, deletes,
                                    fits = { m ->
                                        // An embedding model switch during confirmation invalidates the measured allowance.
                                        check(EmbeddingTokenCounter.reader(activity)?.modelKey == reader?.modelKey)
                                        // Derived hints may change without a source edit.
                                        // Measure the exact commit document inside this transaction.
                                        reader?.measure(MemoryTokenBudget.Input.forEdit(store.getMemory(m.memoryId),m))?.fits != false
                                    }, expectedPair = pair)
                                activity.runOnUiThread {
                                    lock(false)
                                    when(result) {
                                        is MemoryStore.ResolutionResult.Applied -> success()
                                        else -> stale(activity,id,refresh)
                                    }
                                }
                                if (result is MemoryStore.ResolutionResult.Applied) {
                                    // These are now committed. Index work must never be reported as a
                                    // failed/rolled-back save if the model is temporarily unavailable.
                                    result.reindexMemoryIds.forEach { key -> runCatching { Librarian.getInstance(activity).reindexMemory(key) } }
                                }
                            } catch (_: Exception) { activity.runOnUiThread { lock(false); failure(activity,refresh) } }
                        }
                    }
                    fun confirmDeletes() {
                        if (deletes.isEmpty()) commit()
                        else MaterialAlertDialogBuilder(activity,R.style.App_MaterialAlertDialog)
                            .setTitle(R.string.pending_review_delete_confirm)
                            .setMessage(activity.getString(R.string.pending_review_delete_message,deletes.size))
                            .setPositiveButton(R.string.btn_delete) { _,_ -> commit() }
                            .setNegativeButton(R.string.btn_cancel) { _,_ -> lock(false) }
                            .setOnCancelListener { lock(false) }.show()
                    }
                    if (found.matches.isEmpty()) confirmDeletes()
                    else MaterialAlertDialogBuilder(activity,R.style.App_MaterialAlertDialog)
                        .setTitle(R.string.pending_review_save_confirm)
                        .setMessage(R.string.pending_review_save_message)
                        .setPositiveButton(R.string.btn_save) { _,_ -> confirmDeletes() }
                        .setNegativeButton(R.string.btn_cancel) { _,_ -> lock(false) }
                        .setOnCancelListener { lock(false) }.show()
                }
            } catch (_: Exception) {
                activity.runOnUiThread { lock(false); failure(activity,refresh) }
            }
        }
    }
    fun stale(activity: Activity, id: String, refresh: () -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        MaterialAlertDialogBuilder(activity,R.style.App_MaterialAlertDialog)
            .setTitle(R.string.pending_review_stale).setMessage(R.string.pending_review_stale_message)
            .setPositiveButton(R.string.pending_review_refresh) { _,_ -> PendingReviewIo.run {
                try { PendingReviewStorage(MemoryStore.getInstance(activity)).refreshChanged(id)
                    activity.runOnUiThread { refresh() }
                } catch (_:Exception) { activity.runOnUiThread { failure(activity,refresh) } }
            } }.setNegativeButton(R.string.btn_cancel,null).show()
    }
    fun failure(activity: Activity, refresh: () -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return
        MaterialAlertDialogBuilder(activity,R.style.App_MaterialAlertDialog).setTitle(R.string.pending_review_title)
            .setMessage(R.string.pending_review_error).setPositiveButton(R.string.pending_review_retry) { _,_ -> refresh() }
            .setNegativeButton(R.string.btn_cancel,null).show()
    }
}
