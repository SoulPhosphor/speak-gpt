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
    private var expandedBodySource: android.widget.EditText? = null
    private var syncingExpandedBody = false
    private var restoredDateInput: String? = null
    private val pendingId get()=intent.getStringExtra("pendingId").orEmpty()
    private val memberId get()=intent.getStringExtra("memberId").orEmpty()
    private fun repo()=PendingReviewStorage(MemoryStore.getInstance(this))
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        restoredDateInput = savedInstanceState?.getString("rawDateInput")
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_pending_review_draft_editor)
        val header=findViewById<View>(R.id.action_bar);val back=findViewById<View>(R.id.btn_back)
        ScreenChrome.apply(this,header,back)
        ScreenChrome.fitSystemBarsAndKeyboard(findViewById(R.id.root),header,findViewById(R.id.scroll))
        back.setOnClickListener { if (isBodyExpanded()) closeExpandedBody() else done() }
        findViewById<View>(R.id.review_editor_done).setOnClickListener { done() }
        val expandedField = findViewById<android.widget.EditText>(R.id.field_pending_expanded)
        expandedField.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                val source = expandedBodySource ?: return
                if (syncingExpandedBody) return
                syncingExpandedBody = true
                if (source.text.toString() != s.toString()) source.setText(s)
                syncingExpandedBody = false
            }
        })
        findViewById<View>(R.id.btn_collapse_pending_expanded).setOnClickListener { closeExpandedBody() }
        onBackPressedDispatcher.addCallback(this,object:androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (isBodyExpanded()) closeExpandedBody() else done() }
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
                        Preferences.getPreferences(this,intent.getStringExtra("chatId").orEmpty()).getUseImportanceRatings(),
                        supportFragmentManager, "draftDate_${pendingId}_$memberId",
                        onExpandBody = { source -> openExpandedBody(source) }) { record ->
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
                    form?.restoreImportantDateInput(restoredDateInput)
                    restoredDateInput = null
                    ready=true
                }
            } catch (_:Exception) { runOnUiThread { PendingReviewApproval.failure(this,::finish) } }
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        val raw = if (ready) form?.rawImportantDateInput() else restoredDateInput
        if (raw != null) outState.putString("rawDateInput", raw)
        super.onSaveInstanceState(outState)
    }
    private fun isBodyExpanded(): Boolean =
        findViewById<View>(R.id.panel_pending_expanded).visibility == View.VISIBLE

    private fun openExpandedBody(source: android.widget.EditText) {
        val panel = findViewById<View>(R.id.panel_pending_expanded)
        val expanded = findViewById<android.widget.EditText>(R.id.field_pending_expanded)
        val start = source.selectionStart
        val end = source.selectionEnd
        expandedBodySource = source
        syncingExpandedBody = true
        expanded.setText(source.text)
        val length = expanded.text?.length ?: 0
        if (start in 0..length && end in 0..length) expanded.setSelection(start, end)
        syncingExpandedBody = false
        panel.visibility = View.VISIBLE
        findViewById<View>(R.id.scroll).visibility = View.INVISIBLE
        expanded.requestFocus()
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.showSoftInput(expanded, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeExpandedBody() {
        val panel = findViewById<View>(R.id.panel_pending_expanded)
        val expanded = findViewById<android.widget.EditText>(R.id.field_pending_expanded)
        val source = expandedBodySource
        if (source != null) {
            val start = expanded.selectionStart
            val end = expanded.selectionEnd
            val length = source.text?.length ?: 0
            if (start in 0..length && end in 0..length) source.setSelection(start, end)
            source.requestFocus()
        }
        expandedBodySource = null
        panel.visibility = View.GONE
        findViewById<View>(R.id.scroll).visibility = View.VISIBLE
    }

    private fun done() {
        if(!ready)return
        if (form?.validateImportantDate() == false) {
            Toast.makeText(this, R.string.md_invalid, Toast.LENGTH_SHORT).show()
            return
        }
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
