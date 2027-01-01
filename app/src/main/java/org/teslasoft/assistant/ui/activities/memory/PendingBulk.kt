package org.teslasoft.assistant.ui.activities.memory

import android.view.View
import android.widget.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.*
import org.teslasoft.assistant.preferences.memory.librarian.EmbeddingTokenCounter
import org.teslasoft.assistant.preferences.memory.librarian.Librarian
import org.teslasoft.assistant.preferences.memory.librarian.MemoryTokenBudget
import org.teslasoft.assistant.ui.adapters.memory.MemoryRow
import org.teslasoft.assistant.ui.widgets.AppDropdown

internal fun bindBulkPolicy(value: TextView, description: TextView, initial: Int, changed: (Int)->Unit) {
    val labels = value.resources.getStringArray(R.array.import_policies).toList()
    val explanations = value.resources.getStringArray(R.array.import_descriptions)
    var selected = initial.coerceIn(labels.indices)
    fun render() {
        value.text = labels[selected]
        description.text = explanations[selected]
    }
    render()
    value.isEnabled = true
    value.setOnClickListener {
        AppDropdown.show(value,labels,selected) {
            selected = it
            render()
            changed(it)
        }
    }
}

internal class PendingBulk(private val host: MemoryBrowserActivity, private val reload: ()->Unit) {
    private fun dialog() = MaterialAlertDialogBuilder(host,R.style.App_MaterialAlertDialog)
    private fun store() = MemoryStore.getInstance(host)

    fun menu(anchor: View, rows: List<MemoryRow>, hasImports: Boolean, onImport: () -> Unit) {
        val popup = PopupMenu(host,anchor)
        fun action(delete: Boolean, imported: Boolean) {
            if (imported && !hasImports) return
            val title = (if (delete) "Delete All " else "Accept All ") + if (imported) "Imported" else "Regular"
            val ids = rows.filter { it.pendingImported == imported }.map { it.id }
            val item = popup.menu.add(title)
            item.isEnabled = ids.isNotEmpty()
            item.setOnMenuItemClickListener {
                PendingReviewIo.run {
                    val policy = runCatching { store().getMeta(MemoryTransfer.POLICY)?.toIntOrNull() }.getOrNull() ?: 0
                    host.runOnUiThread {
                        if (!host.isDestroyed && !host.isFinishing) confirm(title,ids,delete,imported,policy)
                    }
                }
                true
            }
        }
        action(false,false)
        action(false,true)
        action(true,false)
        action(true,true)
        popup.menu.add(R.string.memory_browser_import).setOnMenuItemClickListener {
            onImport()
            true
        }
        popup.show()
    }

    private fun confirm(title: String, ids: List<String>, delete: Boolean, imported: Boolean, initial: Int) {
        val message = "${ids.size} memories in the current results. " +
            if (delete) "Permanently discard these pending entries and their edits? This cannot be undone." +
                (if (imported) "" else " The scanner will remember deleted scan results as rejected and may skip the same text on a rescan.")
            else "Accept only these filtered entries? Unfinished changes to related memories stay pending."
        val builder = dialog().setTitle(title).setMessage(message).setNegativeButton("Cancel",null)
        var policy = initial.coerceIn(0,2)
        if (!delete) {
            val content = LinearLayout(host).apply { orientation = LinearLayout.VERTICAL }
            val choice = TextView(host,null,0,R.style.Widget_App_Dropdown_CanonicalValue)
            val help = TextView(host,null,0,R.style.Widget_App_Row_Subtitle)
            content.addView(choice)
            content.addView(help)
            bindBulkPolicy(choice,help,policy) { policy = it }
            builder.setView(content)
        }
        builder.setPositiveButton(if (delete) "Delete" else "Accept") { _,_ ->
            if (!delete && policy == 2) checkMatches(ids) else process(ids,delete,policy,emptyMap())
        }.show()
    }

    private fun <T> runWork(title: String, block: ((Int,Int)->Boolean)->T, done: (T)->Unit) {
        val stop = java.util.concurrent.atomic.AtomicBoolean()
        val progress = dialog().setTitle(title).setView(ProgressBar(host)).setCancelable(false)
            .setNegativeButton("Stop",null).show()
        val button = progress.getButton(android.content.DialogInterface.BUTTON_NEGATIVE)
        button.setOnClickListener {
            stop.set(true)
            button.isEnabled = false
            progress.setTitle("Stopping After Current Memory")
        }
        PendingReviewIo.run {
            var last = 0L
            val result = runCatching {
                block { index,total ->
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now-last >= 250) {
                        last = now
                        host.runOnUiThread { if (!stop.get() && progress.isShowing) progress.setTitle("$title · $index of $total") }
                    }
                    !stop.get() && !host.isFinishing && !host.isDestroyed
                }
            }
            host.runOnUiThread {
                if (host.isDestroyed || host.isFinishing) return@runOnUiThread
                progress.dismiss()
                result.onSuccess(done).onFailure {
                    reload()
                    dialog().setTitle("Processing Stopped").setMessage("Check the remaining pending memories before trying again.")
                        .setPositiveButton("Close",null).show()
                }
            }
        }
    }

    private data class Match(val review: PendingReview, val related: Map<String,String>)
    private fun checkMatches(ids: List<String>) {
        runWork<List<Match>?>("Checking Possible Matches",{ advance ->
            val drafts = PendingReviewStorage(store())
            ids.mapIndexedNotNull { index,id ->
                if (!advance(index+1,ids.size)) return@runWork null
                val review = drafts.open(id) ?: return@mapIndexedNotNull null
                val found = PossibleMatchFinder.find(host,review.comparison).matches
                if (found.isEmpty()) null else Match(review,found.associate {
                    it.memoryId to requireNotNull(store().getMemory(it.memoryId)).content
                })
            }
        }) done@{ matches ->
            if (matches == null) return@done
            val matchedIds = matches.mapTo(hashSetOf()) { it.review.id }
            val selected = mutableMapOf<String,Match>()
            fun next(index: Int) {
                if (index == matches.size) {
                    dialog().setTitle("Accept Reviewed Memories?")
                        .setMessage("Accept up to ${ids.size - matches.size + selected.size} memories. New matches stay pending.")
                        .setPositiveButton("Accept") { _,_ -> process(ids.filterNot { id -> id !in selected && id in matchedIds },false,2,selected) }
                        .setNegativeButton("Cancel",null).show()
                    return
                }
                val match = matches[index]
                dialog().setTitle("Possible Matches · ${index+1} of ${matches.size}")
                    .setMessage(match.review.edited.content + "\n\nRelated memories\n\n" + match.related.values.joinToString("\n\n"))
                    .setPositiveButton("Accept Separately") { _,_ ->
                        selected[match.review.id] = match
                        next(index+1)
                    }.setNegativeButton("Keep Pending") { _,_ -> next(index+1) }
                    .setNeutralButton("Cancel All",null).show()
            }
            next(0)
        }
    }

    private fun process(ids: List<String>, delete: Boolean, policy: Int, approved: Map<String,Match>) {
        runWork(if (delete) "Deleting Memories" else "Accepting Memories",{ advance ->
            val db = store()
            val drafts = PendingReviewStorage(db)
            val reader = if (delete) null else EmbeddingTokenCounter.reader(host)
            var completed = 0
            var failed = 0
            val reindex = mutableSetOf<String>()
            for ((index,id) in ids.withIndex()) {
                if (!advance(index+1,ids.size)) break
                try {
                    val review = drafts.open(id) ?: continue
                    if (delete) {
                        if (db.discardPendingReview(review)) completed++ else failed++
                        continue
                    }
                    if (review.members.any { it.decision != ReviewDecision.KEEP || it.original != it.edited }) continue
                    val version = drafts.libraryVersion()
                    val matches = PossibleMatchFinder.find(host,review.comparison).matches.map { it.memoryId }.toSet()
                    if (matches.isNotEmpty() && policy != 1) {
                        val choice = approved[id] ?: continue
                        if (choice.review != review || matches != choice.related.keys ||
                            choice.related.any { db.getMemory(it.key)?.content != it.value }) continue
                    }
                    val result = db.resolvePendingReview(review,version,matches,emptySet(),fits = { m ->
                        check(EmbeddingTokenCounter.reader(host)?.modelKey == reader?.modelKey)
                        reader?.measure(MemoryTokenBudget.Input.forEdit(db.getMemory(m.memoryId),m))?.fits != false
                    })
                    if (result is MemoryStore.ResolutionResult.Applied) {
                        completed++
                        reindex.addAll(result.reindexMemoryIds)
                    } else failed++
                } catch (_: Exception) { failed++ }
            }
            if (reindex.isNotEmpty()) Thread {
                val app = host.applicationContext
                for (id in reindex) runCatching { Librarian.getInstance(app).reindexMemory(id) }
            }.start()
            completed to failed
        }) { (completed,failed) ->
            reload()
            val verb = if (delete) "deleted" else "accepted"
            dialog().setTitle("Bulk Action Summary").setMessage(
                "$completed $verb\n${ids.size-completed-failed} skipped or unchanged\n$failed could not be processed")
                .setPositiveButton("Close",null).show()
        }
    }
}
