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

package org.teslasoft.assistant.ui.activities.memory

import org.teslasoft.assistant.ui.util.ScreenChrome

import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.ChipGroup
import com.google.android.material.elevation.SurfaceColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.ui.widgets.AppRemovableChip
import org.teslasoft.assistant.ui.activities.SettingsPageActivity
import org.teslasoft.assistant.R
import org.teslasoft.assistant.ui.util.SaveIconFlash
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.memory.ModelRuleRecord
import org.teslasoft.assistant.preferences.memory.RulePolicy
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.models.ModelCleanupReportStore
import org.teslasoft.assistant.preferences.models.ModelIdentity
import org.teslasoft.assistant.preferences.models.ModelIdentityCodec
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.fragments.dialogs.AdvancedModelSelectorDialogFragment
import org.teslasoft.assistant.ui.util.DiscardChangesDialog

/**
 * The full-screen model-rule add/edit form (§11 Revision 6). The rule
 * TEXT is the focus (a large box on top); below it the exact endpoint/model
 * targets this rule applies to (removable rows + the shared favorites-first
 * model picker) and the organizing tags (a separate-pool chip input). A live
 * character count gives the honest size readout §11 asks for, warning softly
 * when the rule gets long but never blocking a save.
 *
 */
class ModelRuleEditorActivity : SettingsPageActivity() {

    private var preferences: Preferences? = null
    private var chatId: String = ""

    private var ruleId: String? = null
    private var existing: ModelRuleRecord? = null
    private val saving by lazy {
        androidx.lifecycle.ViewModelProvider(this)[RuleEditorSave::class.java]
    }
    private var ready = false
    private var restoredEditor: Bundle? = null
    private var pendingTarget: ModelIdentity? = null

    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null
    private var titleView: TextView? = null
    private var fieldText: EditText? = null
    private var textSize: TextView? = null
    private var modelTargets: LinearLayout? = null
    private var btnUseCurrentModel: MaterialButton? = null
    private var btnChooseModel: MaterialButton? = null
    private var chipsTags: ChipGroup? = null
    private var fieldTagInput: AutoCompleteTextView? = null
    private var btnAddTag: MaterialButton? = null
    private var btnSave: ImageButton? = null
    private val bookId by lazy { intent.getStringExtra("bookId") }
    private val metadata by lazy { intent.getBooleanExtra("metadata", false) }
    private val assignments by lazy { intent.getBooleanExtra("assignments", false) }
    private val bookTags = linkedSetOf<String>()
    private var inBook = false

    private var tagChips: ModelRuleTagChips? = null

    /** Exact endpoint/model targets shown by the editor. */
    private val targets = ArrayList<ModelIdentity>()
    private var unavailableTargets: Set<ModelIdentity> = emptySet()
    private var initialSnapshot: String = ""

    companion object {
        /** Soft warning threshold for one rule's length (§11 — a nudge, never a
         *  block). Rules are short patches; past this they eat real context. */
        private const val SIZE_WARN_CHARS = 600
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restoredEditor = savedInstanceState?.getBundle("ruleEditor")
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_model_rule_editor)

        chatId = intent.extras?.getString("chatId", "") ?: ""
        ruleId = intent.extras?.getString("ruleId")?.takeIf { it.isNotEmpty() }
        preferences = Preferences.getPreferences(this, chatId)

        actionBar = findViewById(R.id.action_bar)
        btnBack = findViewById(R.id.btn_back)
        titleView = findViewById(R.id.activity_title)
        fieldText = findViewById(R.id.field_rule_text)
        textSize = findViewById(R.id.text_rule_size)
        modelTargets = findViewById(R.id.model_rule_targets)
        btnUseCurrentModel = findViewById(R.id.btn_use_current_model)
        btnChooseModel = findViewById(R.id.btn_choose_model)
        chipsTags = findViewById(R.id.chips_tags)
        fieldTagInput = findViewById(R.id.field_tag_input)
        btnAddTag = findViewById(R.id.btn_add_tag)
        btnSave = findViewById(R.id.btn_rule_save)
        btnSave?.isEnabled = false

        titleView?.setText(if (ruleId == null) R.string.model_rule_edit_title_new else R.string.model_rule_edit_title_edit)

        applyTheme()

        if (metadata) {
            titleView?.setText(R.string.rule_book)
            findViewById<TextView>(R.id.rule_label).setText(R.string.book_title)
            fieldText?.setSingleLine(true)
            textSize?.visibility = View.GONE
            findViewById<View>(R.id.rule_models_group).visibility = View.GONE
        } else if (assignments) {
            titleView?.setText(R.string.model_rule_edit_label_models)
            findViewById<View>(R.id.rule_label).visibility = View.GONE
            fieldText?.visibility = View.GONE
            textSize?.visibility = View.GONE
            findViewById<View>(R.id.rule_tags_group).visibility = View.GONE
        } else tagChips = ModelRuleTagChips(this, chipsTags!!, fieldTagInput!!)
        unavailableTargets = ModelCleanupReportStore.get(this).load().unavailable
        currentChatTarget()?.let { current ->
            findViewById<View>(R.id.current_model_section).visibility = View.VISIBLE
            findViewById<TextView>(R.id.current_model_name).text = current.modelId
            findViewById<TextView>(R.id.current_model_endpoint).text = endpointLabel(current.endpointId)
        }
        btnChooseModel?.isEnabled = endpointProfiles().isNotEmpty()
        supportFragmentManager.setFragmentResultListener(
            AdvancedModelSelectorDialogFragment.MODEL_RULE_SELECTION_RESULT, this
        ) { _, result ->
            addTarget(
                result.getString(AdvancedModelSelectorDialogFragment.SELECTED_ENDPOINT).orEmpty(),
                result.getString(AdvancedModelSelectorDialogFragment.SELECTED_MODEL).orEmpty()
            )
        }

        onBackPressedDispatcher.addCallback(this) { attemptExit() }
        btnBack?.setOnClickListener { attemptExit() }
        btnUseCurrentModel?.setOnClickListener {
            currentChatTarget()?.let { addTarget(it.endpointId, it.modelId) }
        }
        btnChooseModel?.setOnClickListener { openModelPicker() }
        btnAddTag?.setOnClickListener { if (metadata) confirmBookTag() else tagChips?.confirmText() }
        btnSave?.setOnClickListener { save() }

        fieldText?.doAfterTextChanged { refreshSize() }
        refreshSize()
        renderModelTargets()

        saving.completion.observe(this) { outcome ->
            if (outcome == null || isFinishing || isDestroyed || isChangingConfigurations) return@observe
            if (outcome.error != null) {
                saving.allowRetry()
                btnSave?.isEnabled = ready
                btnSave?.let { SaveIconFlash.flashError(it) }
                notice(getString(R.string.mem_edit_op_failed, outcome.error))
            } else {
                btnSave?.let { SaveIconFlash.flash(it) }
                if (metadata && bookId == null) startActivity(android.content.Intent(this,
                    ModelRulesActivity::class.java).putExtra("bookId", outcome.id).putExtra("chatId", chatId))
                finish()
            }
        }
        loadEverything()
    }

    private fun loadEverything() {
        runOffThread {
            if (!MemoryStore.isProvisioned(this)) {
                // A fresh store hasn't been created yet; a new rule provisions it
                // on save. Nothing to load for a new rule.
                if (ruleId == null) {
                    runOnUiThread {
                        finishLoading()
                    }
                    return@runOffThread
                }
                runOnUiThread {
                    Toast.makeText(this, R.string.memory_not_provisioned_toast, Toast.LENGTH_SHORT).show()
                    ready = true
                    initialSnapshot = snapshot()
                }
                return@runOffThread
            }
            val store = MemoryStore.getInstance(this)
            val books = store.ruleBooks.all()
            val book = books.find { it.id == bookId }
            val record = ruleId?.let { store.getModelRule(it) }
            val tags = ruleId?.let { store.getTagsForRule(it) } ?: emptyList()
            val restoredTags = restoredEditor?.getStringArrayList("ruleTags")?.let { ids ->
                val pool = store.getModelRuleTags().associateBy { it.tagId }
                ids.mapNotNull { pool[it] }
            }
            runOnUiThread {
                if ((bookId != null && book == null) || (ruleId != null && record == null)) {
                    finish()
                    return@runOnUiThread
                }
                inBook = book != null || books.any { it.members.contains(ruleId.orEmpty()) }
                if (metadata) {
                    fieldText?.setText(book?.title.orEmpty())
                    fieldTagInput?.setAdapter(android.widget.ArrayAdapter(this,
                        android.R.layout.simple_dropdown_item_1line, books.flatMap { it.tags }.distinct()))
                    bookTags.addAll(book?.tags.orEmpty())
                    renderBookTags()
                } else if (assignments) {
                    targets.addAll(book?.models.orEmpty())
                    renderModelTargets()
                }
                existing = record
                if (record != null) {
                    fieldText?.setText(record.text)
                    targets.clear()
                    targets.addAll(ModelIdentityCodec.decode(record.modelTargetsJson))
                    renderModelTargets()
                    tagChips?.setInitial(tags)
                    refreshSize()
                }
                finishLoading()
                restoredTags?.let { tagChips?.setInitial(it) }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val editor = if (ready) Bundle().apply {
            putString("text", fieldText?.text?.toString())
            putString("pendingTag", fieldTagInput?.text?.toString())
            putString("models", ModelIdentityCodec.encode(targets))
            putStringArrayList("bookTags", ArrayList(bookTags))
            putStringArrayList("newRuleTags", ArrayList(tagChips?.pendingNames().orEmpty()))
            putStringArrayList("ruleTags", ArrayList(tagChips?.selectedTagIds().orEmpty()))
        } else restoredEditor
        outState.putBundle("ruleEditor", editor)
    }

    private fun finishLoading() {
        initialSnapshot = snapshot()
        ready = true
        btnSave?.isEnabled = !saving.pending
        restoredEditor?.let { state ->
            fieldText?.setText(state.getString("text"))
            fieldTagInput?.setText(state.getString("pendingTag"), false)
            tagChips?.restorePending(state.getStringArrayList("newRuleTags").orEmpty())
            targets.clear()
            targets.addAll(ModelIdentityCodec.decode(state.getString("models")))
            renderModelTargets()
            if (metadata) {
                bookTags.clear()
                bookTags.addAll(state.getStringArrayList("bookTags").orEmpty())
                renderBookTags()
            }
        }
        restoredEditor = null
        pendingTarget?.let { addTarget(it.endpointId, it.modelId) }
        pendingTarget = null
    }

    /* ------------------------------ model targets ------------------------------ */

    private fun addTarget(endpointId: String, modelId: String) {
        val target = ModelIdentity(endpointId, modelId)
        if (target.endpointId.isBlank() || target.modelId.isBlank()) return
        if (!ready) {
            pendingTarget = target
            return
        }
        if (target in targets) return
        targets.add(target)
        renderModelTargets()
    }

    private fun renderModelTargets() {
        val group = modelTargets ?: return
        group.removeAllViews()
        btnChooseModel?.setText(
            if (targets.isEmpty()) R.string.model_rule_choose_ai_model
            else R.string.model_rule_add_another_ai
        )
        // Add stays available until the current chat model is on the rule.
        btnUseCurrentModel?.isEnabled = currentChatTarget()?.let { it !in targets } ?: false
        for (target in targets.toList()) {
            val row = layoutInflater.inflate(R.layout.view_model_rule_target_row, group, false)
            row.findViewById<TextView>(R.id.model_rule_target_name).text = target.modelId
            row.findViewById<TextView>(R.id.model_rule_target_endpoint).text = endpointLabel(target.endpointId)
            row.findViewById<ImageView>(R.id.model_rule_target_warning).apply {
                visibility = if (target in unavailableTargets) View.VISIBLE else View.GONE
                contentDescription = getString(R.string.model_cleanup_unavailable)
            }
            row.findViewById<ImageButton>(R.id.removable_list_remove).apply {
                contentDescription = getString(
                    R.string.include_remove_desc,
                    getString(R.string.model_rule_target_label, endpointLabel(target.endpointId), target.modelId)
                )
                setOnClickListener {
                    targets.remove(target)
                    renderModelTargets()
                }
            }
            group.addView(row)
        }
    }

    private fun currentChatTarget(): ModelIdentity? {
        val endpointId = preferences?.getApiEndpointId().orEmpty()
        val modelId = preferences?.getModel().orEmpty()
        return ModelIdentity(endpointId, modelId).takeIf {
            endpointId.isNotBlank() && modelId.isNotBlank() && endpointProfiles().any { it.id == endpointId }
        }
    }

    private fun openModelPicker() {
        val dialog = AdvancedModelSelectorDialogFragment.newModelRuleTargetInstance(chatId)
        dialog.show(supportFragmentManager, "ModelRuleModelSelector")
    }

    private fun endpointProfiles(): List<ApiEndpointObject> =
        ApiEndpointPreferences.getApiEndpointPreferences(this)
            .getApiEndpointsList(this)
            .filter { it.id.isNotBlank() && endpointDisplayLabel(it).isNotBlank() }
            .distinctBy { it.id }
            .sortedBy { endpointDisplayLabel(it).lowercase() }

    private fun endpointDisplayLabel(endpoint: ApiEndpointObject): String = when {
        endpoint.provider.isNotBlank() &&
            !endpoint.provider.equals(endpoint.label, ignoreCase = true) ->
            "${endpoint.provider} — ${endpoint.label}"
        endpoint.label.isNotBlank() -> endpoint.label
        else -> endpoint.provider
    }

    private fun endpointLabel(endpointId: String): String = try {
        endpointProfiles().firstOrNull { it.id == endpointId }
            ?.let(::endpointDisplayLabel)
            ?: getString(R.string.model_rule_missing_endpoint)
    } catch (_: Exception) {
        getString(R.string.model_rule_missing_endpoint)
    }

    /* ------------------------------ size readout ------------------------------ */

    private fun refreshSize() {
        val len = fieldText?.text?.toString()?.length ?: 0
        val tv = textSize ?: return
        val warn = len >= SIZE_WARN_CHARS
        tv.text = getString(if (warn) R.string.model_rule_size_warn else R.string.model_rule_size_count, len)
        tv.isActivated = warn
    }

    /* ------------------------------ save ------------------------------ */

    private fun snapshot(): String = listOf(
        fieldText?.text?.toString().orEmpty(),
        ModelIdentityCodec.encode(targets),
        bookTags.joinToString("\u0002"),
        tagChips?.pendingNames()?.joinToString("\u0002").orEmpty(),
        tagChips?.selectedTagIds()?.sorted()?.joinToString("\u0002").orEmpty(),
        fieldTagInput?.text?.toString().orEmpty()
    ).joinToString("\u0001")

    private fun attemptExit() {
        if (saving.pending) return
        if (ready && snapshot() != initialSnapshot) {
            DiscardChangesDialog.show(this) { finish() }
        } else {
            finish()
        }
    }

    private fun confirmBookTag() {
        val tag = fieldTagInput?.text?.toString().orEmpty().trim()
        if (tag.isNotEmpty()) bookTags.add(tag)
        fieldTagInput?.setText("")
        renderBookTags()
    }

    private fun renderBookTags() {
        chipsTags?.removeAllViews()
        for (tag in bookTags) {
            chipsTags?.addView(AppRemovableChip.create(this, requireNotNull(chipsTags)).apply {
                text = tag
                isCloseIconVisible = true
                setOnCloseIconClickListener { bookTags.remove(tag); renderBookTags() }
            })
        }
    }

    private fun notice(message: Int) = notice(getString(message))

    private fun notice(message: String) {
        val actions = layoutInflater.inflate(R.layout.dialog_single_action, null)
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setMessage(message).setView(actions).create()
        actions.findViewById<MaterialButton>(R.id.btn_dialog_action).apply {
            setText(R.string.okay)
            setOnClickListener { dialog.dismiss() }
        }
        dialog.show()
    }

    private fun validateRule(): Boolean {
        val short = !RulePolicy.hasThreeWords(fieldText?.text?.toString().orEmpty())
        val unassigned = existing == null && RulePolicy.empty(inBook, targets.isNotEmpty())
        when {
            short && unassigned -> notice(R.string.rule_need_both)
            short -> notice(R.string.rule_need_words)
            unassigned -> notice(R.string.rule_need_model)
            else -> return true
        }
        return false
    }

    private fun save() {
        if (saving.pending) return
        if (!ready) return notice(R.string.mem_edit_still_loading)
        if (metadata || assignments) {
            val title = fieldText?.text.toString().trim()
            if (metadata && title.isBlank()) return notice(R.string.book_need_title)
            if (metadata) confirmBookTag()
            val tags = bookTags.toList()
            val models = targets.toList()
            btnSave?.isEnabled = false
            val app = applicationContext
            val key = bookId
            val editingTitle = metadata
            saving.submit {
                val books = MemoryStore.getInstance(app).ruleBooks
                if (editingTitle) books.save(key, title, tags)
                else requireNotNull(key).also { books.assign(it, models) }
            }
            return
        }
        if (!validateRule()) return
        tagChips?.confirmText()
        val newTags = tagChips?.pendingNames().orEmpty()
        btnSave?.isEnabled = false
        val text = fieldText?.text.toString().trim()
        val targetsJson = ModelIdentityCodec.encode(targets)
        val tagIds = tagChips?.selectedTagIds() ?: emptyList()

        val app = applicationContext
        val parentBook = bookId
        val prior = existing
        saving.submit {
            val store = MemoryStore.getInstance(app)
            val id = prior?.ruleId ?: MemoryStore.newId("mr_")
            val record = if (prior == null) {
                ModelRuleRecord(
                    ruleId = id,
                    text = text,
                    modelStringsJson = "[]",
                    status = "active",
                    sourceModelString = null,
                    createdAt = MemoryStore.nowIso(),
                    updatedAt = null,
                    modelTargetsJson = targetsJson
                )
            } else {
                prior.copy(
                    text = text,
                    // Editing a rule replaces the obsolete fuzzy target list
                    // with the exact endpoint/model chips shown on this screen.
                    modelStringsJson = "[]",
                    modelTargetsJson = targetsJson,
                    status = "active",
                    updatedAt = MemoryStore.nowIso()
                )
            }
            store.ruleBooks.saveRule(record, tagIds, parentBook, newTags)
            id
        }
    }

    private fun runOffThread(work: () -> Unit) {
        Thread {
            try {
                work()
            } catch (e: Exception) {
                runOnUiThread {
                    if (!isDestroyed && !isFinishing)
                        notice(getString(R.string.mem_edit_op_failed, e.message ?: e.javaClass.simpleName))
                }
            }
        }.start()
    }

    /* ------------------------------ theme + insets ------------------------------ */

    @Suppress("DEPRECATION")
    private fun applyTheme() {
        val amoled = isDarkThemeEnabled() && preferences?.getAmoledPitchBlack() == true
        ThemeManager.getThemeManager().applyTheme(this, amoled)

        if (amoled) {
            window.setBackgroundDrawableResource(R.color.amoled_window_background)
            if (Build.VERSION.SDK_INT <= 34) {
                window.navigationBarColor = ResourcesCompat.getColor(resources, R.color.amoled_window_background, theme)
                window.statusBarColor = ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme)
            }
            actionBar?.setBackgroundColor(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
            val barTint = ColorStateList.valueOf(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
            btnBack?.backgroundTintList = barTint
        } else {
            window.setBackgroundDrawable(SurfaceColors.SURFACE_0.getColor(this).toDrawable())
            if (Build.VERSION.SDK_INT <= 34) {
                window.navigationBarColor = SurfaceColors.SURFACE_0.getColor(this)
                window.statusBarColor = SurfaceColors.SURFACE_4.getColor(this)
            }
            actionBar?.setBackgroundColor(SurfaceColors.SURFACE_4.getColor(this))
            val barTint = ColorStateList.valueOf(SurfaceColors.SURFACE_4.getColor(this))
            btnBack?.backgroundTintList = barTint
        }
    }

    private fun isDarkThemeEnabled(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ScreenChrome.fitSystemBarsAndKeyboard(
            findViewById<android.view.ViewGroup>(android.R.id.content)?.getChildAt(0),
            actionBar,
            findViewById<android.view.View>(R.id.scroll)
        )
    }

    private fun pxToDp(px: Int): Int = (px * resources.displayMetrics.density).toInt()
}
