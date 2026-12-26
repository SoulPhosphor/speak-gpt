package org.teslasoft.assistant.ui.activities.memory

import org.teslasoft.assistant.preferences.memory.CompanionSharingDefaults
import org.teslasoft.assistant.preferences.memory.CompanionSharing
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONArray
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.MemoryRecord
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.memory.MemoryTypeRecord
import org.teslasoft.assistant.preferences.memory.ProjectRecord
import org.teslasoft.assistant.ui.widgets.AppDropdown
import org.teslasoft.assistant.ui.widgets.AppRemovableChip

internal data class ReviewFormOptions(
    val types: List<MemoryTypeRecord>,
    val targets: Map<String, MutableMap<String, String>>,
    val unavailableCompanions: Set<String> = emptySet()
) {
    companion object {
        val scopes = listOf("global", "real_life", "companion", "project", "world", "campaign", "rp_character")
        fun load(store: MemoryStore) = ReviewFormOptions(store.getMemoryTypes(), mapOf(
            "companion" to store.getCompanions().associate { it.companionId to it.currentName }.toMutableMap(),
            "project" to store.getProjects().associate { it.projectId to it.name }.toMutableMap(),
            "world" to store.getAllWorlds().associate { it.worldId to it.name }.toMutableMap(),
            "campaign" to store.getCampaigns().associate { it.campaignId to it.name }.toMutableMap(),
            "rp_character" to store.getAllRoleplayCharacters().associate { it.roleplayCharacterId to it.name }.toMutableMap()
        ), store.getCompanions().filter { it.status == "draft" }.map { it.companionId }.toSet())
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
    private val changed: (MemoryRecord) -> Unit
) {
    private var record = initial
    private var binding = false
    private var roleplayUnlinked = org.teslasoft.assistant.preferences.memory.MemoryTargetRules.isUnlinkedRoleplay(initial)
    val isTargetChoiceMissing: Boolean
        get() = org.teslasoft.assistant.preferences.memory.MemoryTargetRules.isRoleplayScope(record.scope) &&
            targets().isEmpty() && !roleplayUnlinked
    private val context get() = view.context
    private fun <T: View> field(id: Int): T = view.findViewById(id)
    private val title = field<EditText>(R.id.review_title)
    private val body = field<EditText>(R.id.review_body)
    private val vibe = field<EditText>(R.id.review_vibe)
    private val scope = field<TextView>(R.id.review_scope)
    private val type = field<TextView>(R.id.review_type)
    private val importance = field<TextView>(R.id.review_importance)

    init {
        field<View>(R.id.review_importance_row).visibility = if (importanceOn) View.VISIBLE else View.GONE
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
        field<View>(R.id.review_targets).setOnClickListener { pickTarget() }
        field<View>(R.id.review_add_tag).setOnClickListener {
            val input = field<EditText>(R.id.review_tag_input)
            val text = input.text.toString().trim()
            if (text.isNotEmpty()) {
                val tags = tags()
                if (text !in tags) update(record.copy(tagsJson = JSONArray(tags + text).toString()))
                input.setText(""); renderTags()
            }
        }
        setRecord(initial)
    }

    fun changeDate(date: org.teslasoft.assistant.preferences.memory.MemoryDate?) {
        update(record.copy(importantDate = date))
    }

    fun setRecord(value: MemoryRecord) {
        record = value
        roleplayUnlinked = org.teslasoft.assistant.preferences.memory.MemoryTargetRules.isUnlinkedRoleplay(value)
        binding = true
        title.setText(value.title); body.setText(value.content); vibe.setText(value.vibe)
        binding = false; refreshControls(); renderTags()
    }
    fun setOptions(value: ReviewFormOptions) { options=value;refreshControls() }
    fun setImportanceVisible(enabled: Boolean) {
        field<View>(R.id.review_importance_row).visibility = if (enabled) View.VISIBLE else View.GONE
    }
    private fun update(value: MemoryRecord) { record = value; changed(value) }
    private fun signed(i: Int) = if (i > 0) "+$i" else i.toString()
    private fun refreshControls() {
        scope.setText(ReviewFormOptions.scopeLabel(record.scope))
        type.text = options.types.firstOrNull { it.typeId == record.typeId }?.name ?: context.getString(R.string.mem_type_none)
        importance.text = signed(record.importance)
        AppDropdown.sizeToOptions(importance, (-2..3).map(::signed)) { view.width }
        field<View>(R.id.review_targets_section).visibility = if (record.scope in options.targets) View.VISIBLE else View.GONE
        val section = field<View>(R.id.sharing_section)
        val owned = record.scope == "companion"
        field<TextView>(R.id.review_owner_heading).setText(if (owned) R.string.sharing_belongs else R.string.pending_review_associated)
        field<View>(R.id.review_targets).visibility = if (owned && targets().isNotEmpty()) View.GONE else View.VISIBLE
        if (owned) CompanionSharingForm.bind(section, record.sharing,
            options.targets["companion"].orEmpty().filterKeys { it !in options.unavailableCompanions },
            record.companionIds) { update(record.copy(sharing = it)) }
        else section.visibility = View.GONE
        val group = field<ChipGroup>(R.id.review_target_chips)
        group.removeAllViews()
        val selected = targets()
        if (selected.isEmpty() && roleplayUnlinked &&
            org.teslasoft.assistant.preferences.memory.MemoryTargetRules.isRoleplayScope(record.scope)) {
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
    private fun withTargets(m: MemoryRecord, ids: List<String>) = m.copy(
        sharing = m.sharing.copy(readers = m.sharing.readers - ids.toSet()),
        companionIds = if (m.scope == "companion") ids else emptyList(),
        projectIds = if (m.scope == "project") ids else emptyList(),
        worldIds = if (m.scope == "world") ids else emptyList(),
        campaignIds = if (m.scope == "campaign") ids else emptyList(),
        roleplayCharacterIds = if (m.scope == "rp_character") ids else emptyList())

    private fun pickTarget() {
        val anchor = field<TextView>(R.id.review_targets)
        val available = options.targets[record.scope].orEmpty().filterKeys { it !in targets() && (record.scope != "companion" || it !in options.unavailableCompanions) }.entries.toList()
        val offerUnlinked = org.teslasoft.assistant.preferences.memory.MemoryTargetRules.isRoleplayScope(record.scope) &&
            targets().isEmpty() && !roleplayUnlinked
        val labels = (if (offerUnlinked) listOf(context.getString(R.string.mem_target_unlinked)) else emptyList()) +
            available.map { it.value } +
            if (record.scope == "project") listOf(context.getString(R.string.mem_edit_new_project)) else emptyList()
        if (labels.isEmpty()) return
        AppDropdown.show(anchor, labels, -1) { i ->
            val offset = if (offerUnlinked) 1 else 0
            if (offerUnlinked && i == 0) {
                roleplayUnlinked = true
                refreshControls()
            } else if (i - offset < available.size) {
                roleplayUnlinked = false
                update(withTargets(record, targets() + available[i - offset].key)); refreshControls()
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
                                        if (record.scope == "project") { update(withTargets(record, targets() + id)); refreshControls() }
                                    }
                                } catch (_: Exception) { view.post { android.widget.Toast.makeText(context,R.string.pending_review_error,android.widget.Toast.LENGTH_LONG).show() } }
                            }
                        }
                    }.show()
            }
        }
    }
    private fun tags(): List<String> { val a = JSONArray(record.tagsJson); return (0 until a.length()).map(a::getString) }
    private fun renderTags() {
        val group = field<ChipGroup>(R.id.review_tags)
        group.removeAllViews()
        tags().forEach { tag -> group.addView(AppRemovableChip.create(context, group).apply {
            text = tag; isCloseIconVisible = true
            setOnCloseIconClickListener { update(record.copy(tagsJson = JSONArray(tags() - tag).toString())); renderTags() }
        }) }
    }
}
