package org.teslasoft.assistant.ui.activities.memory

import android.os.Bundle
import android.view.View
import android.widget.Toast
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.memory.PendingReviewStorage
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.activities.SettingsPageActivity
import org.teslasoft.assistant.ui.util.ScreenChrome

/** Full standard fields, backed exclusively by the parent's encrypted review draft. */
class PendingReviewDraftEditorActivity : SettingsPageActivity() {
    private var failed=false
    private var ready=false
    private var form:PendingReviewForm?=null
    private var latest:org.teslasoft.assistant.preferences.memory.MemoryRecord?=null
    private val pendingId get()=intent.getStringExtra("pendingId").orEmpty()
    private val memberId get()=intent.getStringExtra("memberId").orEmpty()
    private fun repo()=PendingReviewStorage(MemoryStore.getInstance(this))
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_pending_review_draft_editor)
        val header=findViewById<View>(R.id.action_bar);val back=findViewById<View>(R.id.btn_back)
        ScreenChrome.apply(this,header,back)
        ScreenChrome.fitSystemBarsAndKeyboard(findViewById(R.id.root),header,findViewById(R.id.scroll))
        back.setOnClickListener { done() }
        findViewById<View>(R.id.review_editor_done).setOnClickListener { done() }
        onBackPressedDispatcher.addCallback(this,object:androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { done() }
        })
        PendingReviewIo.run {
            try {
                val member=repo().read(pendingId)?.members?.firstOrNull { it.id==memberId }
                val options=ReviewFormOptions.load(MemoryStore.getInstance(this))
                runOnUiThread {
                    if(isFinishing || isDestroyed)return@runOnUiThread
                    if(member==null) { finish();return@runOnUiThread }
                    latest=member.edited
                    form = PendingReviewForm(findViewById(R.id.review_fields),member.edited,options,
                        Preferences.getPreferences(this,intent.getStringExtra("chatId").orEmpty()).getUseImportanceRatings()) { record ->
                        latest=record
                        PendingReviewIo.run {
                            try {
                                repo().mutate(pendingId) { review ->
                                    check(review.members.any { it.id==memberId })
                                    review.copy(members=review.members.map { if(it.id==memberId)it.copy(edited=record) else it })
                                }
                                runOnUiThread { failed=false }
                            } catch (_:Exception) { runOnUiThread {
                                failed=true;Toast.makeText(this,R.string.pending_review_draft_error,Toast.LENGTH_LONG).show()
                            } }
                        }
                    }
                    MemoryDateFields(findViewById(R.id.md_root), member.edited.importantDate) {
                        form?.changeDate(it)
                    }
                    ready=true
                }
            } catch (_:Exception) { runOnUiThread { PendingReviewApproval.failure(this,::finish) } }
        }
    }
    private fun done() {
        if(!ready)return
        if (form?.isTargetChoiceMissing == true) {
            Toast.makeText(this, R.string.mem_roleplay_target_required, Toast.LENGTH_LONG).show()
            return
        }
        PendingReviewIo.run {
            // Queued after the last keystroke, never before its durable write.
            runOnUiThread {
                if(failed) PendingReviewApproval.failure(this) { retry() } else finish()
            }
        }
    }
    private fun retry() {
        val record=latest ?: return
        PendingReviewIo.run {
            try {
                repo().mutate(pendingId) { review ->
                    check(review.members.any { it.id==memberId })
                    review.copy(members=review.members.map { if(it.id==memberId)it.copy(edited=record) else it })
                }
                runOnUiThread { failed=false;finish() }
            } catch (_:Exception) { runOnUiThread { PendingReviewApproval.failure(this,::retry) } }
        }
    }
}
