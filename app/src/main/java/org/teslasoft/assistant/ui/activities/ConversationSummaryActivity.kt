/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.ui.activities

import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.teslasoft.assistant.preferences.includes.IncludeTextPolicy
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.FragmentActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.ui.adapters.chat.ChatAdapter
import org.teslasoft.assistant.ui.fragments.dialogs.ConversationPreviewSheet
import org.teslasoft.assistant.ui.util.SummarySectionsPanel
import org.teslasoft.assistant.util.summarizer.SummarySectionStore
import org.teslasoft.assistant.util.summarizer.SummarySections
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.util.DiscardChangesDialog
import org.teslasoft.assistant.ui.util.HintConfirmDialog
import org.teslasoft.assistant.ui.util.SaveIconFlash
import org.teslasoft.assistant.ui.util.ScreenChrome
import org.teslasoft.assistant.util.summarizer.SummarizerController
import org.teslasoft.assistant.util.summarizer.SummarizerControllerRegistry
import org.teslasoft.assistant.util.summarizer.SummarizerOperationMessages
import org.teslasoft.assistant.util.summarizer.SummarizerReviewGate
import androidx.activity.result.contract.ActivityResultContracts
import org.teslasoft.assistant.preferences.dto.CompanionPromptVariant
import org.teslasoft.assistant.ui.widgets.AppDropdown
import org.teslasoft.assistant.util.summarizer.CompactionVersions
import org.teslasoft.assistant.util.summarizer.SummarizerPromptSession
import org.teslasoft.assistant.util.summarizer.SummarizerPromptSets
import org.teslasoft.assistant.ui.util.PromptTabBackground
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.text.method.KeyListener
import android.widget.PopupMenu

/**
 * Summary / Compaction review (owner ruling, Oct 3 2026), opened from the
 * chat's top bar once the chat has a saved summary or a completed
 * compaction. One screen serves both, in summarizer or compaction wording.
 * It shows the condensed text the AI receives in place of the condensed
 * messages, lets the user edit and save it, and switches the chat between
 * its condensed and full form without deleting the condensed text. While
 * the summarizer or compactor runs for this chat, the text is read only.
 */
class ConversationSummaryActivity : FragmentActivity(), ConversationPreviewSheet.Host {

    /** The wording set: summarizer and summaries, or compactor and compaction. */
    enum class Mode(
        val titleRes: Int,
        val introRes: Int,
        val turnOffDescRes: Int,
        val turnOnDescRes: Int,
        val turnOffTitleRes: Int,
        val turnOffBodyRes: Int,
        val turnOffHideRes: Int,
        val turnOnTitleRes: Int,
        val turnOnBodyRes: Int,
        val turnOnHideRes: Int
    ) {
        SUMMARY(
            R.string.title_conversation_summary,
            R.string.summary_review_intro,
            R.string.summary_unsummarize_desc,
            R.string.summary_resummarize_desc,
            R.string.summary_unsummarize_title,
            R.string.summary_unsummarize_body,
            R.string.compaction_uncompact_hide,
            R.string.summary_resummarize_title,
            R.string.summary_resummarize_body,
            R.string.compaction_recompact_hide
        ),
        COMPACTION(
            R.string.title_compaction_summary,
            R.string.compaction_summary_intro,
            R.string.compaction_uncompact_desc,
            R.string.compaction_recompact_desc,
            R.string.compaction_uncompact_title,
            R.string.compaction_uncompact_body,
            R.string.compaction_uncompact_hide,
            R.string.compaction_recompact_title,
            R.string.compaction_recompact_body,
            R.string.compaction_recompact_hide
        )
    }

    private var mode = Mode.COMPACTION

    private var preferences: Preferences? = null
    private var chatId = ""

    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null
    private var btnToggle: ImageButton? = null
    private var switchCompact: com.google.android.material.materialswitch.MaterialSwitch? = null
    private var btnSettings: ImageButton? = null
    private var btnSave: ImageButton? = null
    private var rowStatus: View? = null
    private var spinner: View? = null
    private var textStatus: TextView? = null
    private var textReadOnly: TextView? = null
    private var field: TextInputEditText? = null
    private var btnRevert: MaterialButton? = null
    private var sectionsPanel: SummarySectionsPanel? = null

    /* Compaction version tabs (compaction-versions-plan.md). */
    private var versionTabs: ChipGroup? = null
    private var versionFrame: View? = null
    private var btnVersionMenu: ImageButton? = null
    private var btnRecompactFromScratch: MaterialButton? = null
    private var textPrompt: TextView? = null
    private var promptVariants: List<CompanionPromptVariant> = emptyList()
    private val promptsLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            reloadPrompts()
            val savedId = result.data?.getStringExtra(SummarizerPromptsActivity.RESULT_PROMPT_ID)
                ?.takeIf { id -> result.resultCode == RESULT_OK && promptVariants.any { it.id == id } }
            if (savedId != null) {
                SummarizerPromptSession.choose(chatId, promptKind(), savedId)
            }
            refreshPromptDropdown()
        }
    private var versionState = CompactionVersions.EMPTY
    /** The tab on screen; the version in use is versionState.activeIndex. */
    private val refinement by viewModels<SummaryRefinement>()
    private var shownIndex = -1
    /** Unsaved text of the version in use while another tab is shown. */
    private var activeDraft: String? = null
    private var editableKeyListener: KeyListener? = null

    /** The text as last saved — the Revert target and unsaved-changes baseline. */
    private var savedText = ""
    /** True while the summarizer or compactor runs for this chat. */
    private var locked = false
    private var lastRunKind = SummarizerController.OperationKind.COMPACTING

    private val operationListener = SummarizerControllerRegistry.AppListener { changedChatId, state ->
        if (changedChatId != chatId) return@AppListener
        runOnUiThread { renderOperation(state) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.settings_slide_in, R.anim.settings_hold)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.settings_hold, R.anim.settings_slide_out)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.settings_slide_in, R.anim.settings_hold)
        }
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_conversation_summary)

        chatId = intent.getStringExtra(EXTRA_CHAT_ID).orEmpty()
        if (chatId.isBlank()) {
            finish()
            return
        }
        preferences = Preferences.getPreferences(this, chatId)
        mode = intent.getStringExtra(EXTRA_MODE)
            ?.let { name -> Mode.entries.firstOrNull { it.name == name } }
            ?: Mode.COMPACTION
        // No summary update starts while this screen is open; the chat runs
        // any held-back update when it resumes.
        SummarizerReviewGate.open(chatId, SummarizerReviewGate.CONVERSATION_SUMMARY)

        actionBar = findViewById(R.id.action_bar)
        btnBack = findViewById(R.id.btn_back)
        btnToggle = findViewById(R.id.btn_toggle_condensed)
        switchCompact = findViewById(R.id.switch_compact_conversation)
        btnSettings = findViewById(R.id.btn_summarizer_settings)
        btnSave = findViewById(R.id.btn_save)
        rowStatus = findViewById(R.id.row_condensed_status)
        spinner = findViewById(R.id.spinner_condensed)
        textStatus = findViewById(R.id.text_condensed_status)
        textReadOnly = findViewById(R.id.text_condensed_read_only)
        field = findViewById(R.id.field_condensed_text)
        btnRevert = findViewById(R.id.btn_revert_condensed)
        versionTabs = findViewById(R.id.compaction_version_tabs)
        versionFrame = findViewById(R.id.compaction_version_frame)
        btnVersionMenu = findViewById(R.id.btn_compaction_version_menu)
        btnRecompactFromScratch = findViewById(R.id.btn_recompact_from_scratch)
        editableKeyListener = field?.keyListener
        // The field shows whichever version tab is open, so Android must not
        // restore its text by itself after the screen is recreated: the
        // version in use's draft is saved and restored explicitly
        // (STATE_DRAFT), and the screen reopens on that version.
        field?.isSaveEnabled = false
        findViewById<TextView>(R.id.activity_title)?.setText(mode.titleRes)
        findViewById<TextView>(R.id.text_condensed_intro)?.setText(mode.introRes)
        ScreenChrome.apply(this, actionBar, btnBack, btnSettings, btnToggle, btnSave)
        ScreenChrome.fitSystemBarsAndKeyboard(findViewById(R.id.root), actionBar, findViewById(R.id.scroll))
        if (mode == Mode.COMPACTION) {
            btnSettings?.visibility = View.VISIBLE
            // The toggle at the top of the page replaces the header button
            // and its confirmations (owner ruling, Dec 6 2026).
            btnToggle?.visibility = View.GONE
            findViewById<View>(R.id.row_compact_conversation)?.visibility = View.VISIBLE
        }

        if (mode == Mode.SUMMARY) {
            // The Summarizer's sections replace the single text box.
            versionTabs?.visibility = View.GONE
            versionFrame?.visibility = View.GONE
            btnRevert?.visibility = View.GONE
            val container = findViewById<android.widget.LinearLayout>(R.id.summary_sections)
            container.visibility = View.VISIBLE
            sectionsPanel = SummarySectionsPanel(
                this,
                container,
                onEdited = {},
                onHeaderTapped = { sectionId -> openConversationPreview(sectionId) },
                onRewrite = { sectionId -> confirmRewrite(sectionId) }
            )
            bindSections(savedInstanceState?.getString(STATE_DRAFT)?.let { decodeDrafts(it) }.orEmpty())
            if (savedInstanceState == null) {
                intent.getStringExtra(EXTRA_SECTION_ID)?.let { target ->
                    sectionsPanel?.target(target, findViewById(R.id.scroll))
                }
            }
        } else {
            val compatible = preferences?.ensureSummarizerProjectionCompatibility() == true
            savedText = if (compatible) preferences?.getSummarizerSummary().orEmpty() else ""
            loadVersions()
            field?.setText(savedInstanceState?.getString(STATE_DRAFT) ?: savedText)
            field?.addTextChangedListener {
                refreshRevert()
                refreshTokens()
            }
            refreshTokens()
            btnRecompactFromScratch?.visibility =
                if ((preferences?.getManualCompactionBoundary() ?: 0) > 0) View.VISIBLE else View.GONE
            btnRecompactFromScratch?.setOnClickListener { confirmRecompactFromScratch() }
            btnVersionMenu?.setOnClickListener { showVersionMenu(it) }
            renderVersionTabs()
            findViewById<View>(R.id.text_compaction_stale)?.visibility =
                if (preferences?.getCompactionStale() == true) View.VISIBLE else View.GONE
        }

        btnBack?.setOnClickListener { attemptLeave() }
        btnSave?.setOnClickListener { save() }
        btnRevert?.setOnClickListener { if (showingActive()) field?.setText(savedText) }
        btnToggle?.setOnClickListener { onToggleCondensed() }
        switchCompact?.setOnCheckedChangeListener { _, checked ->
            if (checked == usingCompacted()) return@setOnCheckedChangeListener
            if (checked) recompact() else uncompact()
        }
        btnSettings?.setOnClickListener {
            startActivity(Intent(this, SummarizerSettingsActivity::class.java))
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                attemptLeave()
            }
        })

        textPrompt = findViewById(R.id.text_condensed_prompt)
        findViewById<TextView>(R.id.label_condensed_prompt)?.setText(
            if (mode == Mode.COMPACTION) R.string.summarizer_prompt_kind_compaction
            else R.string.summarizer_prompt_kind_summary
        )
        textPrompt?.setOnClickListener { view -> (view as? TextView)?.let { showPromptPicker(it) } }
        findViewById<View>(R.id.btn_condensed_prompt_gear)?.setOnClickListener {
            promptsLauncher.launch(
                SummarizerPromptsActivity.createPickerIntent(this, promptKind(), selectedPromptId())
            )
        }
        reloadPrompts()
        refreshPromptDropdown()

        refreshToggle()
        renderOperation(SummarizerControllerRegistry.operationState(chatId))
        SummarizerControllerRegistry.addAppListener(operationListener)
        refinement.request?.let { presentRefinement(it) }
    }

    override fun onResume() {
        super.onResume()
        reloadPrompts()
        refreshPromptDropdown()
    }

    private fun promptKind(): SummarizerPromptSets.Kind =
        if (mode == Mode.COMPACTION) SummarizerPromptSets.Kind.COMPACTION
        else SummarizerPromptSets.Kind.SUMMARY

    private fun reloadPrompts() {
        val prefs = preferences ?: return
        promptVariants = SummarizerPromptSets.load(prefs, promptKind())
    }

    private fun selectedPromptId(): String? = promptVariants.getOrNull(
        SummarizerPromptSets.selectedIndex(
            promptVariants,
            SummarizerPromptSession.chosenId(chatId, promptKind())
        )
    )?.id

    private fun refreshPromptDropdown() {
        val id = selectedPromptId()
        val selected = promptVariants.firstOrNull { it.id == id } ?: promptVariants.firstOrNull()
        textPrompt?.text = selected?.name.orEmpty()
    }

    private fun showPromptPicker(anchor: TextView) {
        reloadPrompts()
        val labels = promptVariants.map { it.name } + getString(R.string.chat_outline_new_prompt)
        val currentId = selectedPromptId()
        val currentIndex = promptVariants.indexOfFirst { it.id == currentId }.let {
            if (it >= 0) it else 0
        }
        AppDropdown.show(anchor, labels, currentIndex) { picked ->
            val variant = promptVariants.getOrNull(picked)
            if (variant != null) {
                SummarizerPromptSession.choose(chatId, promptKind(), variant.id)
                refreshPromptDropdown()
            } else {
                promptsLauncher.launch(
                    SummarizerPromptsActivity.createPickerIntent(this, promptKind(), null)
                )
            }
        }
    }

    /** Closing here, not only in onDestroy, lets the chat screen's onResume
     *  (which runs before this screen is destroyed) see the gate closed. */
    override fun onPause() {
        super.onPause()
        if (isFinishing) SummarizerReviewGate.close(chatId, SummarizerReviewGate.CONVERSATION_SUMMARY)
    }

    override fun finish() {
        super.finish()
        if (Build.VERSION.SDK_INT < 34) {
            @Suppress("DEPRECATION")
            overridePendingTransition(R.anim.settings_hold, R.anim.settings_slide_out)
        }
    }

    override fun onDestroy() {
        if (isFinishing) SummarizerReviewGate.close(chatId, SummarizerReviewGate.CONVERSATION_SUMMARY)
        SummarizerControllerRegistry.removeAppListener(operationListener)
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val panel = sectionsPanel
        outState.putString(
            STATE_DRAFT,
            if (panel != null) encodeDrafts(panel.drafts()) else activeText()
        )
    }

    /* ------------------------------ run status ------------------------------ */

    /** While the summarizer or compactor runs for this chat the text is read
     *  only; when the run ends the newest saved text is loaded for editing. */
    private fun renderOperation(state: SummarizerController.OperationState) {
        // A Chat Outline run does not touch the summary or compacted text.
        val work = SummarizerControllerRegistry.reviewWorkKind(chatId)
        if (work == null && SummarizerController.kindOf(state) == SummarizerController.OperationKind.OUTLINING) return
        val kind = work ?: (state as? SummarizerController.OperationState.Running)?.kind
        val wasLocked = locked
        locked = kind != null

        when {
            kind != null -> {
                lastRunKind = kind
                rowStatus?.visibility = View.VISIBLE
                spinner?.visibility = View.VISIBLE
                textStatus?.setText(SummarizerOperationMessages.inProgressRes(kind))
                textReadOnly?.setText(SummarizerOperationMessages.readOnlyRes(kind))
                textReadOnly?.visibility = View.VISIBLE
            }
            state is SummarizerController.OperationState.Succeeded -> {
                rowStatus?.visibility = View.VISIBLE
                spinner?.visibility = View.GONE
                textStatus?.setText(SummarizerOperationMessages.successRes(state.kind))
                textReadOnly?.visibility = View.GONE
            }
            state is SummarizerController.OperationState.PartiallyUpdated -> {
                // The saved sections stay; the explanation uses the read-only line beneath the status.
                rowStatus?.visibility = View.VISIBLE
                spinner?.visibility = View.GONE
                textStatus?.setText(R.string.summary_partially_updated)
                textReadOnly?.setText(R.string.summary_partially_updated_detail)
                textReadOnly?.visibility = View.VISIBLE
            }
            state is SummarizerController.OperationState.Idle && wasLocked -> {
                // The run's own ending was not seen here, so nothing is claimed about how it went.
                rowStatus?.visibility = View.GONE
                textReadOnly?.visibility = View.GONE
            }
            state is SummarizerController.OperationState.Idle -> {
                // Keep a success or partial line already showing; nothing else to say.
                if (spinner?.visibility == View.VISIBLE) {
                    rowStatus?.visibility = View.GONE
                    textReadOnly?.visibility = View.GONE
                }
            }
            else -> {
                // Failed or cancelled: the error belongs to Summarizer Errors.
                rowStatus?.visibility = View.GONE
                textReadOnly?.visibility = View.GONE
            }
        }

        if (wasLocked && !locked) {
            if (sectionsPanel != null) {
                bindSections()
            } else {
                reloadCompactionEditor()
            }
        } else if (state is SummarizerController.OperationState.Idle && !locked && sectionsPanel == null) {
            val prefs = preferences
            val persistedText = prefs?.getSummarizerSummary().orEmpty()
            val persistedVersions = prefs?.let {
                CompactionVersions.current(
                    it.getCompactionVersions(), persistedText, it.getManualCompactionBoundary()
                )
            } ?: CompactionVersions.EMPTY
            if (persistedText != savedText || persistedVersions != versionState) {
                rowStatus?.visibility = View.GONE
                textReadOnly?.visibility = View.GONE
                reloadCompactionEditor()
                refreshToggle()
            }
        }
        sectionsPanel?.setLocked(locked)

        applyFieldMode()
        renderVersionTabs()
        btnRecompactFromScratch?.isEnabled = !locked
        btnSave?.isEnabled = !locked
        refreshRevert()
    }

    private fun reloadCompactionEditor() {
        savedText = preferences?.getSummarizerSummary().orEmpty()
        activeDraft = null
        loadVersions()
        field?.setText(savedText)
        btnRecompactFromScratch?.visibility =
            if ((preferences?.getManualCompactionBoundary() ?: 0) > 0) View.VISIBLE else View.GONE
        findViewById<View>(R.id.text_compaction_stale)?.visibility =
            if (preferences?.getCompactionStale() == true) View.VISIBLE else View.GONE
    }

    /* ------------------------------ edit / save ------------------------------ */

    private fun isDirty(): Boolean = sectionsPanel?.isDirty()
        ?: (activeText() != savedText)

    private fun refreshRevert() {
        if (sectionsPanel != null) return
        btnRevert?.visibility =
            if (isDirty() && !locked && showingActive()) View.VISIBLE else View.GONE
    }

    /* ------------------------------ compaction version tabs ------------------------------ */

    /** True while the tab on screen is the version in use (or there are no tabs). */
    private fun showingActive(): Boolean =
        versionState.versions.isEmpty() || shownIndex == versionState.activeIndex

    /** The text of the version in use, including unsaved edits. */
    private fun activeText(): String =
        if (showingActive()) field?.text?.toString() ?: savedText else activeDraft ?: savedText

    private fun loadVersions() {
        val prefs = preferences ?: return
        versionState = CompactionVersions.current(
            prefs.getCompactionVersions(), savedText, prefs.getManualCompactionBoundary()
        )
        shownIndex = versionState.activeIndex
    }

    private fun loadVersionsKeepingShown() {
        val shown = shownIndex
        loadVersions()
        if (shown in versionState.versions.indices) shownIndex = shown
        renderVersionTabs()
    }

    /** Only the version in use is editable; other tabs can be read and
     *  their text selected and copied. Nothing is editable while the
     *  compactor runs. */
    private fun applyFieldMode() {
        val f = field ?: return
        val editable = !locked && showingActive()
        f.keyListener = if (editable) editableKeyListener else null
        f.isFocusable = !locked
        f.isFocusableInTouchMode = !locked
        if (locked) f.clearFocus()
        btnVersionMenu?.visibility =
            if (!locked && (!showingActive() || CompactionVersions.canRedo(versionState, shownIndex) ||
                    CompactionVersions.canRefine(versionState, shownIndex) ||
                    versionState.active?.slot?.let { it > 0 } == true)) {
                View.VISIBLE
            } else View.INVISIBLE
    }

    private fun refreshTokens() {
        val text = field?.text?.toString().orEmpty()
        findViewById<TextView>(R.id.compaction_tokens).text =
            getString(R.string.refine_tokens, IncludeTextPolicy.estimateTokens(text))
    }

    private fun renderVersionTabs() {
        val row = versionTabs ?: return
        row.removeAllViews()
        if (mode != Mode.COMPACTION || versionState.versions.isEmpty()) {
            row.visibility = View.GONE
            return
        }
        row.visibility = View.VISIBLE
        val outline = MaterialColors.getColor(row, com.google.android.material.R.attr.colorOutline)
        val error = MaterialColors.getColor(row, androidx.appcompat.R.attr.colorError)
        val surface = MaterialColors.getColor(row, com.google.android.material.R.attr.colorSurfaceContainerHigh)
        val transparent = android.graphics.Color.TRANSPARENT
        val strokeWidth = resources.getDimension(R.dimen.prompt_tab_stroke_width)
        val slant = resources.getDimension(R.dimen.prompt_tab_slant_width)
        versionState.versions.forEachIndexed { index, version ->
            val shown = index == shownIndex
            val unused = versionState.isUnused(index)
            val style = when {
                shown -> R.style.Widget_App_PromptTab_Active
                unused -> R.style.Widget_App_PromptTab_Unused
                else -> R.style.Widget_App_PromptTab
            }
            val tab = TextView(this, null, 0, style)
            tab.text = if (version.slot != 0) {
                getString(if (unused) R.string.refine_unused else R.string.refine_tab, version.slot)
            } else if (unused) {
                getString(R.string.compaction_version_unused, version.count)
            } else {
                version.count.toString()
            }
            tab.background = PromptTabBackground(
                if (shown) surface else transparent,
                if (unused) error else outline,
                strokeWidth,
                slant
            )
            tab.setOnClickListener { showVersion(index) }
            row.addView(tab)
        }
    }

    private fun showVersion(index: Int) {
        if (index == shownIndex || index !in versionState.versions.indices) return
        if (showingActive()) activeDraft = field?.text?.toString()
        shownIndex = index
        field?.setText(
            if (showingActive()) activeDraft ?: savedText
            else versionState.versions[index].text
        )
        if (showingActive()) activeDraft = null
        applyFieldMode()
        renderVersionTabs()
        refreshRevert()
    }

    /** Three-dot menu: Use This Summary on a tab that is not in use; Redo
     *  This Summary on the newest tab while it is in use. */
    private fun showVersionMenu(anchor: View) {
        if (locked) return
        val index = shownIndex
        val canRedo = CompactionVersions.canRedo(versionState, index)
        val version = versionState.versions.getOrNull(index) ?: return
        val popup = PopupMenu(this, anchor)
        if (!showingActive()) popup.menu.add(0, MENU_USE_VERSION, 0, R.string.compaction_version_use)
        if (canRedo) popup.menu.add(0, MENU_REDO_VERSION, 1, R.string.compaction_version_redo)
        if (CompactionVersions.canRetry(versionState, index)) {
            popup.menu.add(0, MENU_RETRY, 1, R.string.refine_redo)
        }
        if (CompactionVersions.canRefine(versionState, index)) {
            popup.menu.add(0, MENU_REFINE, 2, R.string.refine_summary)
        }
        if (version.slot != 0) popup.menu.add(0, MENU_DELETE, 3, R.string.refine_delete)
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_REFINE, MENU_RETRY, MENU_DELETE -> {
                    if (locked || versionState.versions.getOrNull(index) != version) return@setOnMenuItemClickListener true
                    val expected = versionState
                    val action = {
                        if (expected != versionState || !stillCurrent(expected)) {
                            Toast.makeText(this, R.string.label_sorry_action_failed, Toast.LENGTH_LONG).show()
                        } else if (item.itemId == MENU_DELETE) {
                            commitVersions(CompactionVersions.deleteRefinement(versionState, index))
                        } else {
                            val request = SummaryRefinement.Request(versionState, index, item.itemId == MENU_RETRY)
                            refinement.request = request
                            presentRefinement(request)
                        }
                    }
                    if (isDirty()) DiscardChangesDialog.show(this) { action() } else action()
                    true
                }
                MENU_USE_VERSION -> {
                    if (isDirty()) DiscardChangesDialog.show(this) { useVersion(index) } else useVersion(index)
                    true
                }
                MENU_REDO_VERSION -> {
                    // No confirmation, even over unsaved edits (owner ruling,
                    // Nov 2 2026). The chat runs it with the compacting
                    // progress pop-up, so this screen closes.
                    setResult(RESULT_OK, Intent().putExtra(RESULT_REDO_NEWEST, true))
                    finish()
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    /**
     * Use This Summary: the chosen version becomes the text sent to the main
     * AI and the one the next compaction builds on, and the chat's Compacted
     * marker moves to just after its last message. Versions after it show as
     * Unused until a new compaction deletes them.
     */
    private fun useVersion(index: Int) {
        val prefs = preferences ?: return
        if (locked) return
        val withSavedActive = CompactionVersions.current(
            prefs.getCompactionVersions(), prefs.getSummarizerSummary(), prefs.getManualCompactionBoundary()
        )
        val next = CompactionVersions.use(withSavedActive, index)
        commitVersions(next)
    }

    private fun stillCurrent(expected: CompactionVersions.State): Boolean {
        val prefs = Preferences.getPreferences(this, chatId)
        return !locked && SummarizerControllerRegistry.reviewWorkKind(chatId) == null &&
            prefs.getManualCompactionBoundary() == expected.active?.count &&
            CompactionVersions.current(
                prefs.getCompactionVersions(), prefs.getSummarizerSummary(), prefs.getManualCompactionBoundary()
            ) == expected
    }

    private fun presentRefinement(request: SummaryRefinement.Request) {
        val prefs = preferences ?: return
        val pending = refinement.pending
        if (pending == null) {
            refineDialog(chatId, prefs, request.redo, { refinement.request = null }) { prompt ->
                if (stillCurrent(request.versions)) {
                    refinement.start(chatId, request, prompt)
                    presentRefinement(request)
                } else {
                    refinement.request = null
                    Toast.makeText(this, R.string.label_sorry_action_failed, Toast.LENGTH_LONG).show()
                }
            }
            return
        }

        val actions = layoutInflater.inflate(R.layout.dialog_two_actions_cancel_first, null)
        val progress = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.refine_running)
            .setView(actions)
            .setOnCancelListener {
                refinement.pending = null
                refinement.request = null
                pending.cancel()
            }.create()
        actions.findViewById<View>(R.id.btn_dialog_primary_action).visibility = View.GONE
        actions.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { progress.cancel() }
        }
        progress.show()
        lifecycleScope.launch {
            try {
                val next = try {
                    pending.await()
                } catch (_: CancellationException) {
                    null
                }
                // A stopped screen may already have saved the previous active draft.
                // Only the resumed owner can consume this result, including after rotation.
                lifecycle.withResumed {
                    if (isFinishing || isChangingConfigurations || refinement.pending !== pending) return@withResumed
                    refinement.pending = null
                    refinement.request = null
                    if (next != null && request.versions == versionState) {
                        commitVersions(next)
                    } else {
                        Toast.makeText(this@ConversationSummaryActivity,
                            R.string.label_sorry_action_failed, Toast.LENGTH_LONG).show()
                    }
                }
            } finally {
                progress.dismiss()
            }
        }
    }

    private fun commitVersions(next: CompactionVersions.State) {
        val prefs = preferences ?: return
        if (!stillCurrent(versionState)) {
            Toast.makeText(this, R.string.label_sorry_action_failed, Toast.LENGTH_LONG).show()
            return
        }
        val chosen = next.active ?: return
        val lock = maxOf(prefs.getCompactionRegenerationLockBoundary(), CompactionVersions.furthestCount(next))
        if (!prefs.commitCompactionVersionSwitch(chosen.text, chosen.count, CompactionVersions.toJson(next), lock)) {
            Toast.makeText(this, R.string.label_sorry_action_failed, Toast.LENGTH_LONG).show()
            return
        }
        savedText = chosen.text
        activeDraft = null
        loadVersions()
        field?.setText(savedText)
        applyFieldMode()
        renderVersionTabs()
        refreshRevert()
    }

    /** Recompact Messages from Scratch, after its confirmation. The chat runs
     *  it with the compacting progress pop-up, so this screen closes. */
    private fun confirmRecompactFromScratch() {
        if (locked) return
        val actions = layoutInflater.inflate(R.layout.dialog_two_actions_cancel_first, null)
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.compaction_recompact_from_scratch_title)
            .setMessage(R.string.compaction_recompact_from_scratch_body)
            .setView(actions)
            .create()
        actions.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dialog.dismiss() }
        }
        actions.findViewById<MaterialButton>(R.id.btn_dialog_primary_action).apply {
            setText(R.string.btn_ok)
            setOnClickListener {
                dialog.dismiss()
                setResult(RESULT_OK, Intent().putExtra(RESULT_RECOMPACT_FROM_SCRATCH, true))
                finish()
            }
        }
        dialog.show()
    }

    /* ------------------------------ summary sections ------------------------------ */

    /** The chat's stored messages as the panel needs them: identity, role,
     *  and time (for the date/time headers). */
    private fun storedMessages(): List<SummarySections.SourceMessage> =
        ChatPreferences.getChatPreferences().getChatById(this, chatId, DamagedChatOperation.CONVERSATION_SUMMARY).map {
            SummarySections.SourceMessage(
                MessageIdentity.idOf(it),
                it["isBot"] == true,
                "",
                it[ChatAdapter.KEY_MESSAGE_TIME]?.toString()?.toLongOrNull()
            )
        }

    private fun storedSections(): List<SummarySections.Section> =
        SummarySections.fromJson(preferences?.getSummarySections().orEmpty())

    private fun bindSections(drafts: Map<String, String> = emptyMap()) {
        sectionsPanel?.bind(storedSections(), storedMessages(), drafts)
        sectionsPanel?.setLocked(locked)
    }

    /** Saves each changed section by its stable ID: the user's text becomes
     *  that section's summary and is never silently replaced. */
    private fun saveSections(panel: SummarySectionsPanel): Boolean {
        val prefs = preferences ?: return false
        val changes = panel.changedTexts()
        if (changes.isEmpty()) return true
        val updated = storedSections().map { section ->
            changes[section.id]?.let { section.copy(text = it, edited = true, needsUpdate = false, kept = false) } ?: section
        }
        return SummarySectionStore.save(prefs, updated)
    }

    private fun encodeDrafts(drafts: Map<String, String>): String =
        org.json.JSONObject(drafts as Map<*, *>).toString()

    private fun decodeDrafts(json: String): Map<String, String> = try {
        val o = org.json.JSONObject(json)
        o.keys().asSequence().associateWith { o.optString(it) }
    } catch (_: Exception) {
        emptyMap()
    }

    /** From the preview: go to that exact message in the chat, where editing
     *  and deleting stay. Unsaved summary edits are confirmed first. */
    override fun onPreviewMessageChosen(messageId: String) {
        val go = {
            setResult(RESULT_OK, Intent().putExtra(RESULT_MESSAGE_ID, messageId))
            finish()
        }
        if (isDirty() && !locked) DiscardChangesDialog.show(this) { go() } else go()
    }

    /** A kept section (the user's edit or an older summary) whose messages
     *  changed: on confirmation it is queued to be rewritten from its current
     *  messages, which happens once this screen closes. */
    private fun confirmRewrite(sectionId: String) {
        val actions = layoutInflater.inflate(R.layout.dialog_two_actions_cancel_first, null)
        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.summary_section_rewrite_title)
            .setView(actions)
            .create()
        actions.findViewById<MaterialButton>(R.id.btn_dialog_primary_action).apply {
            setText(R.string.btn_ok)
            setOnClickListener {
                dialog.dismiss()
                val prefs = preferences ?: return@setOnClickListener
                val updated = storedSections().map {
                    if (it.id == sectionId) it.copy(edited = false, legacy = false, kept = false, needsUpdate = true) else it
                }
                if (SummarySectionStore.save(prefs, updated)) {
                    prefs.setSummarizerCatchUpPending(true)
                    bindSections(sectionsPanel?.drafts().orEmpty().filterKeys { it != sectionId })
                }
            }
        }
        actions.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dialog.dismiss() }
        }
        dialog.show()
    }

    private fun openConversationPreview(sectionId: String) {
        ConversationPreviewSheet.newInstance(chatId, sectionId)
            .show(supportFragmentManager, ConversationPreviewSheet.TAG)
    }

    private fun save() {
        if (locked) return
        sectionsPanel?.let { panel ->
            if (!saveSections(panel)) {
                btnSave?.let { SaveIconFlash.flashError(it) }
                Toast.makeText(this, R.string.label_sorry_action_failed, Toast.LENGTH_LONG).show()
                return
            }
            panel.markSaved()
            btnSave?.let { SaveIconFlash.flash(it) }
            Toast.makeText(this, R.string.companion_editor_saved_toast, Toast.LENGTH_SHORT).show()
            return
        }
        val text = activeText()
        if (preferences?.commitSummarizerSummaryEdit(text) != true) {
            btnSave?.let { SaveIconFlash.flashError(it) }
            Toast.makeText(this, R.string.label_sorry_action_failed, Toast.LENGTH_LONG).show()
            return
        }
        savedText = text
        activeDraft = null
        loadVersionsKeepingShown()
        // Saving the user's own wording answers the "messages changed" note.
        preferences?.setCompactionStale(false)
        findViewById<View>(R.id.text_compaction_stale)?.visibility = View.GONE
        refreshRevert()
        btnSave?.let { SaveIconFlash.flash(it) }
        Toast.makeText(this, R.string.companion_editor_saved_toast, Toast.LENGTH_SHORT).show()
    }

    private fun attemptLeave() {
        if (isDirty() && !locked) {
            DiscardChangesDialog.show(this) { finish() }
        } else {
            finish()
        }
    }

    /* ------------------------------ uncompact / recompact ------------------------------ */

    private fun usingCompacted(): Boolean =
        preferences?.getUseSummarizedConversationProjection() != false

    /** The icon names the action: Uncompact while the compacted form is in
     *  use, Recompact while the full conversation is being sent. */
    private fun refreshToggle() {
        val compacted = usingCompacted()
        // Shown as stored; the listener ignores a value that is already saved.
        switchCompact?.isChecked = compacted
        btnToggle?.setImageResource(if (compacted) R.drawable.ic_docs_add_on else R.drawable.ic_topic)
        val desc = getString(if (compacted) mode.turnOffDescRes else mode.turnOnDescRes)
        btnToggle?.contentDescription = desc
        btnToggle?.tooltipText = desc
    }

    private fun onToggleCondensed() {
        val prefs = preferences ?: return
        val summary = mode == Mode.SUMMARY
        if (usingCompacted()) {
            val hidden = if (summary) prefs.getHideUnsummarizeHint() else prefs.getHideUncompactHint()
            if (hidden) {
                uncompact()
            } else {
                HintConfirmDialog.show(this, mode.turnOffTitleRes, mode.turnOffBodyRes, mode.turnOffHideRes) { hide ->
                    if (summary) prefs.setHideUnsummarizeHint(hide) else prefs.setHideUncompactHint(hide)
                    uncompact()
                }
            }
        } else {
            val hidden = if (summary) prefs.getHideResummarizeHint() else prefs.getHideRecompactHint()
            if (hidden) {
                recompact()
            } else {
                HintConfirmDialog.show(this, mode.turnOnTitleRes, mode.turnOnBodyRes, mode.turnOnHideRes) { hide ->
                    if (summary) prefs.setHideResummarizeHint(hide) else prefs.setHideRecompactHint(hide)
                    recompact()
                }
            }
        }
    }

    /** Sends the full conversation again. The compacted text, bookmark, and
     *  marker are kept; automatic summarizing pauses and catches up later,
     *  matching the summary view's Send Entire Chat. */
    private fun uncompact() {
        val prefs = preferences ?: return
        prefs.setUseSummarizedConversationProjection(false)
        prefs.setSummarizerCatchUpPending(true)
        if (SummarizerControllerRegistry.reviewWorkKind(chatId) == SummarizerController.OperationKind.SUMMARIZING) {
            SummarizerControllerRegistry.cancel(chatId)
        }
        refreshToggle()
        if (mode == Mode.COMPACTION) {
            Toast.makeText(this, R.string.compaction_toast_uncompacted, Toast.LENGTH_SHORT).show()
        }
    }

    private fun recompact() {
        preferences?.setUseSummarizedConversationProjection(true)
        refreshToggle()
        if (mode == Mode.COMPACTION) {
            Toast.makeText(this, R.string.compaction_toast_compacted, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val EXTRA_CHAT_ID = "chatId"
        private const val EXTRA_MODE = "mode"
        private const val EXTRA_SECTION_ID = "sectionId"

        /** Result extra: the chat message the user chose in the preview. */
        const val RESULT_MESSAGE_ID = "goToMessageId"

        /** Result extra: the user confirmed Recompact Messages from Scratch. */
        const val RESULT_RECOMPACT_FROM_SCRATCH = "recompactFromScratch"

        /** Result extra: the user chose Redo This Summary on the newest tab. */
        const val RESULT_REDO_NEWEST = "redoNewestCompaction"

        private const val MENU_USE_VERSION = 1
        private const val MENU_REDO_VERSION = 2
        private const val MENU_REFINE = 3
        private const val MENU_RETRY = 4
        private const val MENU_DELETE = 5
        private const val STATE_DRAFT = "state_condensed_draft"

        /** [sectionId], when given, is scrolled to, flagged, and highlighted. */
        fun createIntent(context: Context, chatId: String, mode: Mode, sectionId: String? = null): Intent =
            Intent(context, ConversationSummaryActivity::class.java)
                .putExtra(EXTRA_CHAT_ID, chatId)
                .putExtra(EXTRA_MODE, mode.name)
                .putExtra(EXTRA_SECTION_ID, sectionId)
    }
}
