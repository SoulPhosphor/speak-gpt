package org.teslasoft.assistant.ui.activities.memory

import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.FragmentManager
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.CompanionSharing
import org.teslasoft.assistant.preferences.memory.CompanionSharingDefaults
import org.teslasoft.assistant.preferences.memory.MemoryDate
import org.teslasoft.assistant.preferences.memory.MemoryRecord
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.memory.MemoryTargetRules
import org.teslasoft.assistant.preferences.memory.MemoryTypeRecord
import org.teslasoft.assistant.preferences.memory.ProjectRecord
import org.teslasoft.assistant.ui.util.ParameterInfoDialog
import org.teslasoft.assistant.ui.widgets.AppDropdown
import org.teslasoft.assistant.ui.widgets.AppRemovableChip

internal data class ReviewFormOptions(
    val types: List<MemoryTypeRecord>,
    val targets: Map<String, MutableMap<String, String>>,
    val unavailableCompanions: Set<String> = emptySet(),
    val tags: List<String> = emptyList()
) {
    companion object {
        val scopes = listOf("global", "real_life", "companion", "project", "world", "campaign", "rp_character")
        fun load(store: MemoryStore) = ReviewFormOptions(store.getMemoryTypes(), mapOf(
            "companion" to store.getCompanions().associate { it.companionId to it.currentName }.toMutableMap(),
            "project" to store.getProjects().associate { it.projectId to it.name }.toMutableMap(),
            "world" to store.getAllWorlds().associate { it.worldId to it.name }.toMutableMap(),
            "campaign" to store.getCampaigns().associate { it.campaignId to it.name }.toMutableMap(),
            "rp_character" to store.getAllRoleplayCharacters().associate { it.roleplayCharacterId to it.name }.toMutableMap()
        ), store.getCompanions().filter { it.status == "draft" }.map { it.companionId }.toSet(),
            MemoryTagEntry.loadExistingTags(store))
        fun scopeLabel(scope: String): Int = when (scope) {
            "global" -> R.string.mem_scope_global
            "real_life" -> R.string.mem_scope_real_life
            "companion" -> R.string.mem_scope_companion
            "project" -> R.string.mem_scope_project
            "world" -> R.string.mem_scope_world
            "campaign" -> R.string.mem_scope_campaign
            else -> R.string.mem_scope_rp_character
        }
    }
}

/** One native form shared by the Pending card and its staged full editor. */
internal class PendingReviewForm(
    private val view: View,
    initial: MemoryRecord,
    private var options: ReviewFormOptions,
    importanceOn: Boolean,
    fragmentManager: FragmentManager,
    datePickerTag: String,
    private val onExpandBody: ((EditText) -> Unit)? = null,
    private val changed: (MemoryRecord) -> Unit
) {
    private var record = initial
    private var binding = false
    private var roleplayUnlinked = MemoryTargetRules.isUnlinkedRoleplay(initial)
    private var stagedTargetKey: String? = null
    private var stagedTargetUnlinked = false
    val isTargetChoiceMissing: Boolean
        get() = MemoryTargetRules.isRoleplayScope(record.scope) &&
            targets().isEmpty() && !roleplayUnlinked
    private val context get() = view.context
    private fun <T: View> field(id: Int): T = view.findViewById(id)
    private val title = field<EditText>(R.id.review_title)
    private val body = field<EditText>(R.id.review_body)
    private val vibe = field<EditText>(R.id.review_vibe)
    private val scope = field<TextView>(R.id.review_scope)
    private val type = field<TextView>(R.id.review_type)
    private val importance = field<TextView>(R.id.review_importance)
    private val targetPicker = field<TextView>(R.id.review_targets)
    private val addTarget = field<View>(R.id.review_add_target)
    private val dateFields = MemoryDateFields(
        field(R.id.md_root), initial.importantDate, fragmentManager, datePickerTag
    ) { date ->
        if (!binding) update(record.copy(importantDate = date))
    }
    private val tagEntry = MemoryTagEntry(
        field(R.id.tag_entry_section), options.tags, MemoryTagEntry.parseJson(initial.tagsJson)
    ) { tags ->
        if (!binding) update(record.copy(tagsJson = org.json.JSONArray(tags).toString()))
    }

    init {
        field<View>(R.id.review_importance_row).visibility = if (importanceOn) View.VISIBLE else View.GONE
        field<View>(R.id.review_importance_info).setOnClickListener {
            ParameterInfoDialog.show(
                context,
                context.getString(R.string.mem_info_importance_title),
                context.getString(R.string.mem_info_importance_body)
            )
        }
        fun focusEditable(edit: EditText) {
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
        focusEditable(body)
        focusEditable(title)
        focusEditable(vibe)
        focusEditable(field(R.id.tag_query))
        focusEditable(field(R.id.md_input))
        field<View>(R.id.review_expand_body).apply {
            visibility = if (onExpandBody != null) View.VISIBLE else View.GONE
            setOnClickListener { if (body.isEnabled) onExpandBody?.invoke(body) }
        }
        title.doAfterTextChanged { if (!binding) update(record.copy(title = it.toString())) }
        body.doAfterTextChanged { if (!binding) update(record.copy(content = it.toString())) }
        vibe.doAfterTextChanged { if (!binding) update(record.copy(vibe = it.toString())) }
        // Allow the Vibe's own scrolling after five lines, while the full
        // memory content always grows with the surrounding Pending card.
        vibe.setOnTouchListener { v, event ->
            if (v.canScrollVertically(1) || v.canScrollVertically(-1))
                v.parent.requestDisallowInterceptTouchEvent(event.action != android.view.MotionEvent.ACTION_UP)
            false
        }
        scope.setOnClickListener {
            AppDropdown.show(scope, ReviewFormOptions.scopes.map { context.getString(ReviewFormOptions.scopeLabel(it)) },
                ReviewFormOptions.scopes.indexOf(record.scope)) { i ->
                val next = ReviewFormOptions.scopes[i]
                if (next != record.scope) {
                    roleplayUnlinked = false
                    clearStagedTarget()
                    update(withTargets(record.copy(scope = next,
                        sharing = if (next == "companion") CompanionSharingDefaults.read(context) else CompanionSharing()), emptyList()))
                }
                refreshControls()
            }
        }
        type.setOnClickListener {
            val labels = listOf(context.getString(R.string.mem_type_none)) + options.types.map { it.name }
            AppDropdown.show(type, labels, options.types.indexOfFirst { it.typeId == record.typeId } + 1) { i ->
                update(record.copy(typeId = if (i == 0) null else options.types[i-1].typeId)); refreshControls()
            }
        }
        importance.setOnClickListener {
            AppDropdown.show(importance, (-2..3).map(::signed), record.importance + 2) { i ->
                update(record.copy(importance = i - 2)); refreshControls()
            }
        }
        targetPicker.setOnClickListener { pickTarget() }
        addTarget.setOnClickListener { commitStagedTarget() }
        setRecord(initial)
    }

    fun changeDate(date: MemoryDate?) {
        dateFields.setValue(date)
        update(record.copy(importantDate = date))
    }

    fun setRecord(value: MemoryRecord, preserveInvalidDate: Boolean = false) {
        record = value
        roleplayUnlinked = MemoryTargetRules.isUnlinkedRoleplay(value)
        clearStagedTarget()
        val invalidDate = if (preserveInvalidDate && !dateFields.isInputValid) dateFields.rawInput else null
        binding = true
        title.setText(value.title); body.setText(value.content); vibe.setText(value.vibe)
        dateFields.setValue(value.importantDate)
        if (invalidDate != null) dateFields.restoreRawInput(invalidDate)
        tagEntry.setTags(MemoryTagEntry.parseJson(value.tagsJson))
        binding = false; refreshControls()
    }
    fun setOptions(value: ReviewFormOptions) {
        options = value
        tagEntry.setAvailableTags(value.tags)
        refreshControls()
    }
    fun setImportanceVisible(enabled: Boolean) {
        field<View>(R.id.review_importance_row).visibility = if (enabled) View.VISIBLE else View.GONE
    }
    fun refreshButtonStates() {
        refreshControls()
        tagEntry.refreshAddEnabled()
    }
    fun validateImportantDate(): Boolean = dateFields.validate()
    fun isImportantDateInputValid(): Boolean = dateFields.isInputValid
    fun rawImportantDateInput(): String = dateFields.rawInput
    fun restoreImportantDateInput(raw: String?) = dateFields.restoreRawInput(raw)
    private fun update(value: MemoryRecord) { record = value; changed(value) }
    private fun signed(i: Int) = if (i > 0) "+$i" else i.toString()
    private fun clearStagedTarget() {
        stagedTargetKey = null
        stagedTargetUnlinked = false
    }
    private fun refreshControls() {
        scope.setText(ReviewFormOptions.scopeLabel(record.scope))
        type.text = options.types.firstOrNull { it.typeId == record.typeId }?.name ?: context.getString(R.string.mem_type_none)
        importance.text = signed(record.importance)
        field<View>(R.id.review_targets_section).visibility = if (record.scope in options.targets) View.VISIBLE else View.GONE
        val section = field<View>(R.id.sharing_section)
        val owned = record.scope == "companion"
        field<TextView>(R.id.review_owner_heading).setText(if (owned) R.string.sharing_belongs else R.string.pending_review_associated)
        val available = availableTargets()
        val offerUnlinked = offerUnlinkedTarget()
        if (stagedTargetKey != null && available.none { it.key == stagedTargetKey }) stagedTargetKey = null
        if (stagedTargetUnlinked && !offerUnlinked) stagedTargetUnlinked = false
        targetPicker.isEnabled = available.isNotEmpty() || offerUnlinked || record.scope == "project"
        targetPicker.text = when {
            stagedTargetUnlinked -> context.getString(R.string.mem_target_unlinked)
            stagedTargetKey != null -> options.targets[record.scope]?.get(stagedTargetKey).orEmpty()
            else -> context.getString(R.string.mem_dropdown_select)
        }
        addTarget.isEnabled = stagedTargetUnlinked || stagedTargetKey != null
        if (owned) CompanionSharingForm.bind(section, record.sharing,
            options.targets["companion"].orEmpty().filterKeys { it !in options.unavailableCompanions },
            record.companionIds) { update(record.copy(sharing = it)) }
        else section.visibility = View.GONE
        val group = field<ChipGroup>(R.id.review_target_chips)
        group.removeAllViews()
        val selected = targets()
        if (selected.isEmpty() && roleplayUnlinked && MemoryTargetRules.isRoleplayScope(record.scope)) {
            group.addView(AppRemovableChip.create(context, group).apply {
                text = context.getString(R.string.mem_target_unlinked)
                isCloseIconVisible = true
                setOnCloseIconClickListener { roleplayUnlinked = false; refreshControls() }
            })
        } else selected.forEach { id ->
            group.addView(AppRemovableChip.create(context, group).apply {
                text = options.targets[record.scope]?.get(id) ?: context.getString(R.string.pending_review_missing_target)
                isCloseIconVisible = true
                setOnCloseIconClickListener {
                    roleplayUnlinked = false
                    update(withTargets(record, targets() - id)); refreshControls()
                }
            })
        }
    }
    private fun targets(): List<String> = when(record.scope) {
        "companion" -> record.companionIds; "project" -> record.projectIds; "world" -> record.worldIds
        "campaign" -> record.campaignIds; "rp_character" -> record.roleplayCharacterIds; else -> emptyList()
    }
    private fun availableTargets(): List<Map.Entry<String, String>> =
        options.targets[record.scope].orEmpty()
            .filterKeys { it !in targets() && (record.scope != "companion" || it !in options.unavailableCompanions) }
            .entries.toList()
    private fun offerUnlinkedTarget(): Boolean =
        MemoryTargetRules.isRoleplayScope(record.scope) && targets().isEmpty() && !roleplayUnlinked
    private fun withTargets(m: MemoryRecord, ids: List<String>) = m.copy(
        sharing = m.sharing.copy(readers = m.sharing.readers - ids.toSet()),
        companionIds = if (m.scope == "companion") ids else emptyList(),
        projectIds = if (m.scope == "project") ids else emptyList(),
        worldIds = if (m.scope == "world") ids else emptyList(),
        campaignIds = if (m.scope == "campaign") ids else emptyList(),
        roleplayCharacterIds = if (m.scope == "rp_character") ids else emptyList())

    private fun commitStagedTarget() {
        when {
            stagedTargetUnlinked -> {
                roleplayUnlinked = true
                clearStagedTarget()
                refreshControls()
            }
            stagedTargetKey != null -> {
                val id = stagedTargetKey ?: return
                roleplayUnlinked = false
                clearStagedTarget()
                update(withTargets(record, targets() + id))
                refreshControls()
            }
        }
    }

    private fun pickTarget() {
        val available = availableTargets()
        val offerUnlinked = offerUnlinkedTarget()
        val labels = (if (offerUnlinked) listOf(context.getString(R.string.mem_target_unlinked)) else emptyList()) +
            available.map { it.value } +
            if (record.scope == "project") listOf(context.getString(R.string.mem_edit_new_project)) else emptyList()
        if (labels.isEmpty()) return
        val selectedIndex = when {
            stagedTargetUnlinked && offerUnlinked -> 0
            stagedTargetKey != null -> {
                val idx = available.indexOfFirst { it.key == stagedTargetKey }
                if (idx >= 0) idx + if (offerUnlinked) 1 else 0 else -1
            }
            else -> -1
        }
        AppDropdown.show(targetPicker, labels, selectedIndex) { i ->
            val offset = if (offerUnlinked) 1 else 0
            if (offerUnlinked && i == 0) {
                stagedTargetUnlinked = true
                stagedTargetKey = null
                refreshControls()
            } else if (i - offset < available.size) {
                stagedTargetUnlinked = false
                stagedTargetKey = available[i - offset].key
                refreshControls()
            } else {
                val input = android.view.LayoutInflater.from(context).inflate(R.layout.dialog_pending_review_name, null)
                val name = input.findViewById<EditText>(R.id.review_project_name)
                MaterialAlertDialogBuilder(context, R.style.App_MaterialAlertDialog)
                    .setTitle(R.string.mem_edit_new_project).setView(input)
                    .setNegativeButton(R.string.btn_cancel, null)
                    .setPositiveButton(R.string.btn_add) { _,_ ->
                        val text = name.text.toString().trim()
                        if (text.isNotEmpty()) {
                            PendingReviewIo.run {
                                try {
                                    val store = MemoryStore.getInstance(context)
                                    val id = MemoryStore.newId("proj-")
                                    store.upsertProject(ProjectRecord(id, text, "active", MemoryStore.nowIso(), null))
                                    view.post {
                                        options.targets.getValue("project")[id] = text
                                        if (record.scope == "project") {
                                            clearStagedTarget()
                                            update(withTargets(record, targets() + id))
                                            refreshControls()
                                        }
                                    }
                                } catch (_: Exception) { view.post { android.widget.Toast.makeText(context,R.string.pending_review_error,android.widget.Toast.LENGTH_LONG).show() } }
                            }
                        }
                    }.show()
            }
        }
    }
}
