package org.teslasoft.assistant.ui.activities.memory

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.memory.*
import org.teslasoft.assistant.ui.adapters.memory.PendingMatchText
import org.teslasoft.assistant.ui.widgets.SegmentedPill

/** Owns one editable Pending list item; matching never rebinds its text fields. */
internal class PendingReviewCard(
    private val activity: MemoryBrowserActivity,
    private val id: String,
    private val chatId: String,
    parent: ViewGroup?,
    private val resolved: () -> Unit
) {
    val view: View = activity.layoutInflater.inflate(R.layout.view_pending_review_card,parent,false)
    private var review: PendingReview? = null
    private var form: PendingReviewForm? = null
    private var matches: List<PendingMatchPresentation.Presented> = emptyList()
    private var matchedRecords: Map<String,MemoryRecord> = emptyMap()
    private var busy = false
    private var failedWrite = false
    private var dead = false
    private var checking = true
    private var comparisonFailed = false
    private var generation = 0
    private val handler = Handler(Looper.getMainLooper())
    private val checkLater = Runnable { checkMatches() }
    private fun <T:View> v(key:Int):T = view.findViewById(key)
    private fun store() = MemoryStore.getInstance(activity)
    private fun storage() = PendingReviewStorage(store())
    init {
        view.tag=id
        enable(view,false)
        v<View>(R.id.review_more).setOnClickListener { anchor ->
            if (!busy && !failedWrite && review != null) {
                val canReset = review?.let { it.edited != it.original } == true
                activity.pendingMenu(anchor, id, v(R.id.review_save), v(R.id.review_discard),
                    canReset = canReset, onReset = ::showResetConfirm, beforeMove = ::barrier)
            }
        }
        v<View>(R.id.review_info).setOnClickListener {
            review?.let { MemoryInfoDialog.show(activity,it.original, beforeOpen = { open -> barrier(open) }) }
        }
        v<View>(R.id.review_discard).setOnClickListener {
            if (busy || failedWrite) return@setOnClickListener
            PendingDiscardDialog.show(activity, activity.getString(R.string.pending_review_discard_message)) {
                lock(true)
                PendingReviewIo.run {
                    try {
                        val current = storage().read(id)
                        if (current != null && store().discardPendingReview(current)) {
                            // Related records are never written by Discard.
                            activity.runOnUiThread { lock(false); resolved() }
                        } else activity.runOnUiThread { lock(false); PendingReviewApproval.stale(activity,id,::refresh) }
                    } catch (_: Exception) { activity.runOnUiThread { lock(false); PendingReviewApproval.failure(activity,::refresh) } }
                }
            }
        }
        v<View>(R.id.review_save).setOnClickListener {
            if (form?.validateImportantDate() == false) {
                Toast.makeText(activity, R.string.md_invalid, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (form?.isTargetChoiceMissing == true) {
                Toast.makeText(activity, R.string.mem_roleplay_target_required, Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            PendingReviewApproval.save(activity,id,::lock,::refresh) {
                Toast.makeText(activity,R.string.pending_review_saved,Toast.LENGTH_SHORT).show(); resolved()
            }
        }
        v<View>(R.id.review_add).setOnClickListener {
            if (!busy && !failedWrite) barrier {
                activity.startActivity(Intent(activity,PendingReviewPickerActivity::class.java).putExtra("pendingId",id).putExtra("chatId",chatId))
            }
        }
        v<View>(R.id.review_expand).setOnClickListener {
            val current = review ?: return@setOnClickListener
            val expanded=!current.expanded
            update(current.copy(expanded=expanded)) { it.copy(expanded=expanded) }
            renderSection()
        }
        v<View>(R.id.review_match_action).setOnClickListener {
            if (failedWrite) retryWrite()
            else if (review==null) refresh()
            else if (comparisonFailed) checkMatches()
            else if (checking) Unit
            else if (matches.isEmpty()) checkMatches()
            else showEvidence()
        }
        (view as org.teslasoft.assistant.ui.widgets.PendingReviewSwipeLayout).onSwipe = { right ->
            val button = v<View>(if (right) R.id.review_save else R.id.review_discard)
            if (!busy && !failedWrite && review != null && button.isEnabled) button.performClick()
        }
        refresh()
    }
    fun dispose() { dead=true; generation++; handler.removeCallbacks(checkLater) }
    internal fun saveRawDateInto(bundle: android.os.Bundle) {
        val current = form ?: return
        if (!current.isImportantDateInputValid()) bundle.putString(id, current.rawImportantDateInput())
        else bundle.remove(id)
    }
    fun refresh() {
        if (dead || busy || failedWrite) return
        val currentGeneration=++generation
        enable(view,false)
        PendingReviewIo.run {
            try {
                val saved=storage().open(id)
                val options=ReviewFormOptions.load(store())
                activity.runOnUiThread {
                    if (dead || generation != currentGeneration) return@runOnUiThread
                    if (saved == null) { resolved(); return@runOnUiThread }
                    review=saved
                    val fields=v<View>(R.id.review_fields)
                    val importance=Preferences.getPreferences(activity,chatId).getUseImportanceRatings()
                    if (form == null) {
                        form=PendingReviewForm(fields,saved.edited,options,importance,
                            activity.supportFragmentManager, "pendingDate_$id",
                            onExpandBody = { source -> activity.openExpandedPendingBody(source) }) { edited ->
                            val old=review ?: return@PendingReviewForm
                            update(old.copy(edited=edited)) { it.copy(edited=edited) }
                            scheduleCheck()
                        }
                        activity.consumePendingRawDate(id)?.let { form?.restoreImportantDateInput(it) }
                    } else { form?.setOptions(options);form?.setRecord(saved.edited, preserveInvalidDate = true); form?.setImportanceVisible(importance) }
                    v<LinearLayout>(R.id.review_members).removeAllViews()
                    enable(view,true); form?.refreshButtonStates(); renderSection(); checkMatches()
                }
            } catch (_: Exception) { activity.runOnUiThread {
                if (!dead) { enable(view,true); form?.refreshButtonStates(); checking=false; renderMatchState(failed=true) }
            } }
        }
    }
    private fun update(next:PendingReview, change:(PendingReview)->PendingReview) {
        review=next
        PendingReviewIo.mutate(id,::store,change,
            saved = { saved -> activity.runOnUiThread { if(!dead) review=review?.copy(revision=saved.revision) } },
            failed = { activity.runOnUiThread {
                if(!dead) {
                    failedWrite=true; v<View>(R.id.review_save).isEnabled=false; renderMatchState(failed=true)
                    Toast.makeText(activity,R.string.pending_review_draft_error,Toast.LENGTH_LONG).show()
                }
            } })
    }

    private fun retryWrite() {
        val local=review ?: return
        PendingReviewIo.run {
            try {
                val saved=storage().write(local)
                activity.runOnUiThread { if(!dead) { review=saved; failedWrite=false; checkMatches() } }
            } catch (_:Exception) { activity.runOnUiThread { if(!dead) PendingReviewApproval.failure(activity,::retryWrite) } }
        }
    }
    private fun barrier(action:()->Unit) {
        lock(true)
        PendingReviewIo.run { activity.runOnUiThread { if(!dead) { lock(false); if(!failedWrite) action() } } }
    }
    private fun scheduleCheck() {
        checking=true; renderMatchState(failed=false)
        generation++; handler.removeCallbacks(checkLater); handler.postDelayed(checkLater,450)
    }
    private fun checkMatches() {
        if(dead || busy || failedWrite || review==null) return
        checking=true; renderMatchState(failed=false)
        val g=++generation
        PendingReviewIo.run {
            try {
                val saved=storage().read(id) ?: return@run
                val version=storage().libraryVersion()
                val found=PossibleMatchFinder.find(activity,saved.comparison)
                val records=found.matches.mapNotNull { store().getMemory(it.memoryId) }.associateBy { it.memoryId }
                check(version == storage().libraryVersion())
                val ordered=PendingMatchPresentation.order(found.matches,{ records[it]?.status }) { key ->
                    records[key]?.status == "draft" && store().relationshipHintsForDraft(key).any { it.memoryId == id }
                }
                val next=storage().includeSuggestions(id,ordered.mapNotNull { records[it.memoryId] })
                activity.runOnUiThread {
                    if(dead || g!=generation) return@runOnUiThread
                    review=next; matches=ordered; matchedRecords=records; checking=false
                    renderSection(); renderMatchState(failed=false)
                }
            } catch (_:Exception) { activity.runOnUiThread {
                if(!dead && g==generation) { checking=false; renderMatchState(failed=true) }
            } }
        }
    }
    private fun showResetConfirm() {
        confirm(R.string.pending_review_restore_title,R.string.pending_review_restore_message,R.string.action_restore) {
            val current = review ?: return@confirm
            val next = current.copy(edited = current.original)
            activity.clearPendingRawDate(id)
            update(next) { it.copy(edited = it.original) }
            form?.setRecord(next.edited); scheduleCheck()
        }
    }
    private fun renderMatchState(failed:Boolean=comparisonFailed) {
        comparisonFailed=failed
        val status=v<TextView>(R.id.review_match_status)
        val action=v<TextView>(R.id.review_match_action)
        status.visibility=if(checking || failed || failedWrite || matches.isNotEmpty()) View.VISIBLE else View.GONE
        status.setText(when {
            failedWrite -> R.string.pending_review_draft_error
            failed -> R.string.pending_review_failed
            checking -> R.string.pending_review_loading
            else -> R.string.pending_review_match_warning
        })
        action.visibility=if(checking) View.GONE else if(failed || failedWrite || matches.isNotEmpty()) View.VISIBLE else View.GONE
        action.text=if(failed || failedWrite) activity.getString(R.string.pending_review_retry) else activity.getString(R.string.pending_review_matches,matches.size)
        v<View>(R.id.review_save).isEnabled = !busy && !checking && !failed && !failedWrite && review!=null
    }
    private fun renderSection() {
        val current=review ?: return
        val any=current.members.isNotEmpty()
        v<TextView>(R.id.review_section_heading).text=if(any) activity.getString(R.string.pending_review_heading,current.members.size) else activity.getString(R.string.pending_review_compare)
        v<View>(R.id.review_expand).visibility=if(any) View.VISIBLE else View.GONE
        v<ImageButton>(R.id.review_expand).setImageResource(if(current.expanded) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down)
        v<TextView>(R.id.review_add).setText(if(any) R.string.pending_review_add_more else R.string.pending_review_add)
        v<View>(R.id.review_save_hint).visibility=if(any) View.VISIBLE else View.GONE
        val container=v<LinearLayout>(R.id.review_members)
        container.visibility=if(any && current.expanded) View.VISIBLE else View.GONE
        // Reconcile by ID; existing editable views and their cursors survive match refreshes.
        val ids=current.members.map { it.id }.toSet()
        for(i in container.childCount-1 downTo 0) if(container.getChildAt(i).tag !in ids) container.removeViewAt(i)
        current.members.forEach { member ->
            val existing=(0 until container.childCount).map { container.getChildAt(it) }.firstOrNull { it.tag == member.id }
            if(existing == null) container.addView(memberView(member,container))
        }
    }
    private fun memberView(member:ReviewMember,parent:ViewGroup):View {
        val card=activity.layoutInflater.inflate(R.layout.view_pending_review_member,parent,false)
        card.tag=member.id
        fun <T:View> f(key:Int):T=card.findViewById(key)
        f<TextView>(R.id.review_member_status).setText(PendingReviewPresentation.status(member.original.status))
        val title=f<EditText>(R.id.review_member_title); title.setText(member.edited.title)
        val body=f<EditText>(R.id.review_member_body); body.setText(member.edited.content)
        listOf(title, body).forEach { edit ->
            edit.isFocusable = true
            edit.isFocusableInTouchMode = true
            edit.isCursorVisible = true
            edit.setOnClickListener {
                if (!edit.isEnabled) return@setOnClickListener
                if (!edit.hasFocus()) edit.requestFocus()
                edit.context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                    ?.showSoftInput(edit, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            }
        }
        val pill=f<SegmentedPill>(R.id.review_decisions)
        fun current()=review!!.members.first { it.id == member.id }
        fun render() {
            val value=current()
            f<View>(R.id.review_restore_member).visibility=if(value.textChanged) View.VISIBLE else View.GONE
            f<TextView>(R.id.review_middle).setText(PendingReviewPresentation.middle(value.original.status))
            val selected=when(value.decision) { ReviewDecision.KEEP -> R.id.review_keep; ReviewDecision.DELETE -> R.id.review_delete; else -> R.id.review_middle }
            pill.select(f(selected),true)
            f<TextView>(R.id.review_decision_help).setText(PendingReviewPresentation.help(value.original.status,value.decision))
        }
        fun change(edit:(ReviewMember)->ReviewMember) {
            val old=review ?: return
            update(old.copy(members=old.members.map { if(it.id==member.id) edit(it) else it })) { r ->
                r.copy(members=r.members.map { if(it.id==member.id) edit(it) else it })
            }
            render()
        }
        title.doAfterTextChanged { change { m -> m.copy(edited=m.edited.copy(title=it.toString())) } }
        body.doAfterTextChanged { change { m -> m.copy(edited=m.edited.copy(content=it.toString())) } }
        f<View>(R.id.review_keep).setOnClickListener { change { it.copy(decision=ReviewDecision.KEEP) } }
        f<View>(R.id.review_middle).setOnClickListener { change { it.copy(decision=it.middleDecision) } }
        f<View>(R.id.review_delete).setOnClickListener { change { it.copy(decision=ReviewDecision.DELETE) } }
        f<View>(R.id.review_restore_member).setOnClickListener {
            confirm(R.string.pending_review_restore_title,R.string.pending_review_restore_text_message,R.string.action_restore) {
                change { it.restoreText() }; title.setText(current().edited.title); body.setText(current().edited.content)
            }
        }
        f<View>(R.id.review_remove_member).setOnClickListener {
            confirm(R.string.pending_review_remove,R.string.pending_review_remove_message,R.string.pending_review_remove) {
                val old=review ?: return@confirm
                val ids=old.members.filter { it.id!=member.id }.map { it.id }.toSet()
                update(old.withSelection(ids,emptyMap())) { r ->
                    r.withSelection(r.members.filter { it.id!=member.id }.map { it.id }.toSet(),emptyMap())
                }; renderSection()
            }
        }
        f<View>(R.id.review_edit_member).setOnClickListener { barrier {
            activity.startActivity(Intent(activity,PendingReviewDraftEditorActivity::class.java)
                .putExtra("pendingId",id).putExtra("memberId",member.id).putExtra("chatId",chatId))
        } }
        render(); return card
    }
    private fun showEvidence() {
        val details=matches.joinToString("\n\n") { match ->
            val record=matchedRecords[match.memoryId]
            val status=if(match.status=="superseded") activity.getString(R.string.pending_review_status_retired) else PendingMatchText.statusLabel(activity,match.status)
            val method=PendingMatchText.methodLabel(activity,match.method)
            val score=match.score?.let { " · "+activity.getString(R.string.mem_match_score,it) }.orEmpty()
            "$status · $method$score\n${record?.content.orEmpty()}"
        }
        val pair=matches.firstOrNull { it.reviewOnly }
        val builder=MaterialAlertDialogBuilder(activity,R.style.App_MaterialAlertDialog)
            .setTitle(R.string.mem_review_title).setMessage(details).setNegativeButton(R.string.btn_cancel,null)
        if(pair!=null) builder.setPositiveButton(R.string.pending_review_pair) { _,_ -> barrier {
            activity.startActivity(Intent(activity,MemoryPossibleMatchReviewActivity::class.java).putExtra("draftId",id)
                .putExtra("chatId",chatId).putExtra(MemoryPossibleMatchReviewActivity.EXTRA_RELATED_ID,pair.memoryId))
        } } else builder.setPositiveButton(R.string.btn_ok,null)
        builder.show()
    }
    private fun lock(value:Boolean) { busy=value; enable(view,!value); if(!value) { form?.refreshButtonStates(); renderMatchState() } }
    private fun enable(v:View,enabled:Boolean) { v.isEnabled=enabled; if(v is ViewGroup) for(i in 0 until v.childCount) enable(v.getChildAt(i),enabled) }
    private fun confirm(title:Int,message:Int,positive:Int,action:()->Unit) {
        if(busy || failedWrite) return
        MaterialAlertDialogBuilder(activity,R.style.App_MaterialAlertDialog).setTitle(title).setMessage(message)
            .setPositiveButton(positive) { _,_ -> action() }.setNegativeButton(R.string.btn_cancel,null).show()
    }
}
