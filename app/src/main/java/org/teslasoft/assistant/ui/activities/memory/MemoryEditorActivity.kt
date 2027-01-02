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

import org.teslasoft.assistant.ui.util.ParameterInfoDialog
import org.teslasoft.assistant.ui.util.SaveIconFlash
import org.teslasoft.assistant.ui.widgets.AppDropdown
import org.teslasoft.assistant.ui.util.ScreenChrome

import androidx.core.widget.doAfterTextChanged
import org.teslasoft.assistant.ui.widgets.MemoryTokenMeter
import org.teslasoft.assistant.preferences.memory.librarian.EmbeddingTokenCounter
import org.teslasoft.assistant.preferences.memory.librarian.MemoryTokenBudget

import org.teslasoft.assistant.preferences.memory.CompanionSharingDefaults
import org.teslasoft.assistant.preferences.memory.CompanionSharing
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.res.ResourcesCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import org.json.JSONArray
import org.teslasoft.assistant.ui.activities.SettingsPageActivity
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.memory.CardSections
import org.teslasoft.assistant.preferences.memory.CardType
import org.teslasoft.assistant.preferences.memory.MemoryRecord
import org.teslasoft.assistant.preferences.memory.MemoryScopeGrouping
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.memory.MemoryTypeMigration
import org.teslasoft.assistant.preferences.memory.ProjectRecord
import org.teslasoft.assistant.preferences.memory.librarian.Librarian
import org.teslasoft.assistant.theme.ThemeManager

/**
 * The full-screen memory add/edit form (Phase 5 Stage 2.2). Replaces the old
 * pop-up editor — the owner's device mishandles large dialogs, so anything with
 * this many fields opens as its own screen. Fields, per owner_approved_rules
 * §§2/5/6/8: optional browser title + required content, a Type dropdown (six types with their
 * meanings shown as a hint line), an Importance dropdown (five steps), a primary
 * Scope category (seven), and — for the target-bearing scopes — a multi-select
 * target picker whose choices show as removable pills (§2). Protection/handling
 * editing is unchanged; it stays on the browser row menu.
 *
 * All store work runs off the main thread; failures degrade to a toast.
 */
class MemoryEditorActivity : SettingsPageActivity() {

    private var preferences: Preferences? = null
    private var chatId: String = ""

    private var memoryId: String? = null
    private var existing: MemoryRecord? = null

    /** Guards Save until the record + pick lists have loaded, so an edit is
     *  never overwritten with the form's defaults before it populates. */
    private var dateFields: MemoryDateFields? = null
    private var restoredDate: Bundle? = null
    private var ready = false
    private var tokenMeter: MemoryTokenMeter? = null

    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null
    private var titleView: TextView? = null
    private var fieldTitle: EditText? = null
    private var fieldVibe: EditText? = null
    private var fieldContent: EditText? = null
    private var fieldContentExpanded: EditText? = null
    private var panelContentExpanded: View? = null
    private var scrollView: View? = null
    private var btnHeaderSave: ImageButton? = null
    private var btnType: TextView? = null
    private var btnImportance: TextView? = null
    private var btnScope: TextView? = null
    private var sectionTargets: View? = null
    private var targetsHeading: TextView? = null
    private var chipsTargets: ChipGroup? = null
    private var dropdownTargets: TextView? = null
    private var btnAddTarget: View? = null
    private var stagedTargetKey: String? = null
    private var stagedTargetUnlinked = false
    private var tagEntry: MemoryTagEntry? = null
    private var restoredTags: ArrayList<String>? = null
    private var existingTags: List<String> = emptyList()
    private var btnSave: MaterialButton? = null
    private var btnAccept: MaterialButton? = null
    private var sectionLinkCard: View? = null
    private var dropdownLinkCard: TextView? = null
    private var dropdownLinkSection: TextView? = null

    // The actual selected user-owned Type id — the source of truth (§5). It is
    // preserved verbatim across an edit and only changes when the user picks a
    // Type in the picker, so editing a memory with a CUSTOM Type never silently
    // drops it (item 2). null = No Type. New memories default to Fact. The
    // legacy kind is derived from this at save so the two can never disagree.
    private var currentTypeId: String? = "mtype-fact"
    // The current Type list (loaded once, off-thread) — for showing a Type's
    // name on the button, including a user-created custom Type the starter-only
    // picker cannot represent. Full Type CRUD / dynamic picker are Phase 2.
    private var memTypes: List<org.teslasoft.assistant.preferences.memory.MemoryTypeRecord> = emptyList()
    private var currentImportance: Int = 0
    private var sharing = CompanionSharing()
    private var currentScope: String = "global"

    /** "Link to Lore Card:" pick (roleplay drafts only, owner design July 8
     *  2026 evening). When both are set, Approve All As Shown MOVES the
     *  memory onto the card instead of activating it. */
    private var linkCardType: String? = null
    private var linkCardId: String? = null
    private var linkSection: String? = null

    /** True while editing a roleplay-scoped DRAFT — drives the "Needs
     *  roleplay target." note and the card-link gate (owner ruling, July 9
     *  2026: an untargeted roleplay draft cannot be added to a card). */
    private var isRoleplayDraft = false

    /** Selected targets for the current scope category, id -> display name. */
    private val selectedTargets = LinkedHashMap<String, String>()
    /** True when the user (or an existing unlinked roleplay record) explicitly
     *  selected Unlinked for a world/campaign/rp_character memory. */
    private var roleplayUnlinked = false

    // Loaded pick lists (id -> name), populated off-thread once.
    private val companionItems = LinkedHashMap<String, String>()
    /** ALL companions (drafts included) for id→name display only. */
    private val companionNames = LinkedHashMap<String, String>()
    private val projectItems = LinkedHashMap<String, String>()
    private val worldItems = LinkedHashMap<String, String>()
    private val campaignItems = LinkedHashMap<String, String>()
    private val rpItems = LinkedHashMap<String, String>()

    /** Live lore cards for the Link to Lore Card dropdown: (cardType, id, name). */
    private val loreCards = ArrayList<Triple<String, String, String>>()

    companion object {
        private const val STATE_MEMORY_ID = "memoryId"
        private const val STATE_CONTENT_EXPANDED = "contentExpanded"
        private const val STATE_TAGS = "tags"
        // No Type plus the starter Types, in STARTER_TYPES order. Lore is not a
        // Type (§5.1) and is deliberately absent. The keys map to type_ids at
        // save time.
        private val TYPE_KEYS = listOf("none", "fact", "preference", "event", "status", "instruction", "inside joke")
        private val SCOPE_KEYS = listOf("global", "real_life", "companion", "project", "world", "campaign", "rp_character")
        private val TARGET_SCOPES = setOf("companion", "project", "world", "campaign", "rp_character")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_memory_editor)
        restoredDate = savedInstanceState?.getBundle("dateFields")
        restoredTags = savedInstanceState?.getStringArrayList(STATE_TAGS)

        chatId = intent.extras?.getString("chatId", "") ?: ""
        val openedMemoryId = intent.extras?.getString("memoryId")?.takeIf { it.isNotEmpty() }
        // A memory saved from this screen keeps its id across recreation, so a
        // later save updates it instead of adding another.
        memoryId = savedInstanceState?.getString(STATE_MEMORY_ID)?.takeIf { it.isNotEmpty() } ?: openedMemoryId
        preferences = Preferences.getPreferences(this, chatId)

        actionBar = findViewById(R.id.action_bar)
        btnBack = findViewById(R.id.btn_back)
        titleView = findViewById(R.id.activity_title)
        fieldTitle = findViewById(R.id.field_mem_title)
        fieldVibe = findViewById(R.id.field_mem_vibe)
        tokenMeter = findViewById(R.id.memory_length_meter)
        fieldContent = findViewById(R.id.field_mem_content)
        fieldContentExpanded = findViewById(R.id.field_mem_content_expanded)
        panelContentExpanded = findViewById(R.id.panel_content_expanded)
        scrollView = findViewById(R.id.scroll)
        btnHeaderSave = findViewById(R.id.btn_header_save)
        btnType = findViewById(R.id.btn_mem_type)
        btnImportance = findViewById(R.id.btn_mem_importance)
        btnScope = findViewById(R.id.btn_mem_scope)
        sectionTargets = findViewById(R.id.section_targets)
        targetsHeading = findViewById(R.id.text_targets_heading)
        chipsTargets = findViewById(R.id.chips_targets)
        dropdownTargets = findViewById(R.id.dropdown_targets)
        btnAddTarget = findViewById(R.id.btn_add_target)
        btnSave = findViewById(R.id.btn_mem_save)
        btnAccept = findViewById(R.id.btn_mem_accept)
        sectionLinkCard = findViewById(R.id.section_link_card)
        dropdownLinkCard = findViewById(R.id.dropdown_link_card)
        dropdownLinkSection = findViewById(R.id.dropdown_link_section)

        titleView?.setText(if (openedMemoryId == null) R.string.mem_edit_title_new else R.string.mem_edit_title_edit)

        applyTheme()

        btnBack?.setOnClickListener { finish() }
        btnType?.setOnClickListener { showTypePicker() }
        btnImportance?.setOnClickListener { showImportancePicker() }
        // Importance controls are hidden unless Use Importance Ratings is On
        // (§7.1). When Off (the default), a new memory keeps the neutral 0 and
        // an edit preserves its stored value without exposing the control.
        val importanceOn = preferences?.getUseImportanceRatings() == true
        val importanceVisibility = if (importanceOn) View.VISIBLE else View.GONE
        findViewById<View>(R.id.row_importance)?.visibility = importanceVisibility
        btnScope?.setOnClickListener { showScopePicker() }
        findViewById<View>(R.id.btn_info_scope)?.setOnClickListener {
            ParameterInfoDialog.show(this, getString(R.string.mem_info_scope_title), getString(R.string.mem_info_scope_body))
        }
        findViewById<View>(R.id.btn_info_type)?.setOnClickListener {
            ParameterInfoDialog.show(this, getString(R.string.mem_info_type_title), typeDefinitionsText())
        }
        findViewById<View>(R.id.btn_info_importance)?.setOnClickListener {
            ParameterInfoDialog.show(this, getString(R.string.mem_info_importance_title), getString(R.string.mem_info_importance_body))
        }
        dropdownTargets?.setOnClickListener { showTargetDropdown(it as TextView) }
        btnAddTarget?.setOnClickListener { commitStagedTarget() }
        btnSave?.setOnClickListener { save(activate = false) }
        btnAccept?.setOnClickListener { save(activate = true) }
        btnHeaderSave?.setOnClickListener { save(activate = false) }
        findViewById<View>(R.id.btn_expand_content)?.setOnClickListener { setContentExpanded(true) }
        findViewById<View>(R.id.btn_collapse_content)?.setOnClickListener { setContentExpanded(false) }

        fieldContent?.doAfterTextChanged { refreshTokenMeter() }
        fieldContentExpanded?.doAfterTextChanged { refreshTokenMeter() }
        tagEntry = MemoryTagEntry(findViewById(R.id.tag_entry_section), emptyList(), restoredTags.orEmpty()) {
            refreshTokenMeter()
        }

        // Preset scope/target for a new memory opened from a scoped browser door.
        intent.getStringExtra("presetScope")?.takeIf { it in SCOPE_KEYS }?.let { currentScope = it }

        refreshType()
        refreshImportance()
        sharing = CompanionSharingDefaults.read(this)
        refreshScope()

        loadEverything()
    }

    /* ------------------------------ load ------------------------------ */

    private fun loadEverything() {
        runOffThread {
            if (!MemoryStore.isProvisioned(this)) {
                runOnUiThread { Toast.makeText(this, R.string.memory_not_provisioned_toast, Toast.LENGTH_SHORT).show() }
                return@runOffThread
            }
            val store = MemoryStore.getInstance(this)
            // The current Type list — for showing a Type's name on the button
            // (including a custom Type the starter-only picker cannot represent).
            memTypes = store.getMemoryTypes()
            // The PICKER offers approved companions only, but name display
            // must resolve every id — the owner's rule (July 8 2026): the
            // internal identifier is never shown; always the current name.
            // A memory can point at a draft companion (auto-created on first
            // contact), and its pill used to leak the raw id.
            store.getCompanions().forEach { companionNames[it.companionId] = it.currentName }
            store.getCompanions().filter { it.status != "draft" }.forEach { companionItems[it.companionId] = it.currentName }
            store.getProjects().forEach { projectItems[it.projectId] = it.name }
            store.getAllWorlds().forEach { worldItems[it.worldId] = it.name }
            store.getCampaigns().forEach { campaignItems[it.campaignId] = it.name }
            store.getAllRoleplayCharacters().forEach { rpItems[it.roleplayCharacterId] = it.name }
            // Live cards for Link to Lore Card (archived cards are shelved
            // and not offered as destinations).
            loreCards.clear()
            store.getAllWorlds().filter { it.status == "active" }
                .forEach { loreCards.add(Triple(CardType.WORLD, it.worldId, it.name)) }
            store.getActiveCampaigns()
                .forEach { loreCards.add(Triple(CardType.CAMPAIGN, it.campaignId, it.name)) }
            store.getAllRoleplayCharacters().filter { it.status == "active" }
                .forEach { loreCards.add(Triple(CardType.RP_CHARACTER, it.roleplayCharacterId, it.name)) }
            store.getPartyMembers(includeArchived = false)
                .forEach { loreCards.add(Triple(CardType.PARTY_MEMBER, it.partyMemberId, it.name)) }
            existingTags = MemoryTagEntry.loadExistingTags(store)

            val savedRecord = memoryId?.let { store.getMemory(it) }
            val stagedReview = savedRecord?.takeIf { it.status == "draft" }?.let {
                org.teslasoft.assistant.preferences.memory.PendingReviewStorage(store).read(it.memoryId)
            }
            val record = stagedReview?.edited ?: savedRecord
            runOnUiThread {
                existing = record
                val date = if (restoredDate == null) record?.importantDate else
                    org.teslasoft.assistant.preferences.memory.MemoryDate.decode(restoredDate?.getString("value"))
                dateFields = MemoryDateFields(findViewById(R.id.md_root), date, supportFragmentManager, "editorDate").also { fields ->
                    fields.restoreRawInput(restoredDate?.getString("rawInput"))
                    restoredDate = null
                }
                tagEntry?.setAvailableTags(existingTags)
                val initialTags = restoredTags
                if (initialTags != null) {
                    tagEntry?.setTags(initialTags)
                    restoredTags = null
                } else if (record != null) {
                    tagEntry?.setTags(MemoryTagEntry.parseJson(record.tagsJson))
                }
                if (record != null) {
                    fieldTitle?.setText(record.title)
                    fieldVibe?.setText(record.vibe)
                    fieldContent?.setText(record.content)
                    // Type is the user-owned type_id itself (source of truth),
                    // preserved verbatim — a custom Type survives an edit
                    // untouched (item 2). It changes only if the user picks a
                    // different Type in the picker.
                    currentTypeId = record.typeId
                    // Preserve the stored importance unchanged; range is 0..5 (§7).
                    currentImportance = record.importance.coerceIn(-2, 3)
                    sharing = record.sharing
                    currentScope = record.scope.takeIf { it in SCOPE_KEYS } ?: "global"
                    selectedTargets.clear()
                    targetsForScope(currentScope, record).forEach { id ->
                        selectedTargets[id] = nameFor(currentScope, id)
                    }
                    roleplayUnlinked = org.teslasoft.assistant.preferences.memory.MemoryTargetRules.isUnlinkedRoleplay(record)
                    refreshType()
                    refreshImportance()
                    // Pending mode (owner design, July 8 2026 evening): the
                    // bottom button reads "Approve All As Shown" — approving
                    // the draft with everything as shown and returning to the
                    // pending screen. It replaces the old separate Accept
                    // button (which stays hidden as redundant).
                    if (record.status == "draft") {
                        btnSave?.setText(R.string.mem_approve_all_as_shown)
                        btnSave?.setOnClickListener { save(activate = true) }
                        btnAccept?.visibility = View.GONE
                        // Roleplay drafts get the Link to Lore Card spot:
                        // picking a card + section makes approval MOVE the
                        // memory onto the card (owner ruling — it leaves the
                        // browser and lives with the card).
                        if (MemoryScopeGrouping.isRoleplayGroup(record.scope) && stagedReview == null) {
                            isRoleplayDraft = true
                            wireLinkCardDropdowns()
                            // A Memory Assistant placement suggestion
                            // pre-selects both dropdowns ("Select" otherwise);
                            // the user can change or ignore it.
                            val suggested = loreCards.firstOrNull {
                                it.first == record.suggestedCardType && it.second == record.suggestedCardId
                            }
                            if (suggested != null) {
                                linkCardType = suggested.first
                                linkCardId = suggested.second
                                dropdownLinkCard?.text = suggested.third
                                val section = record.suggestedSection
                                if (section != null && section in CardSections.sectionsFor(suggested.first)) {
                                    linkSection = section
                                    dropdownLinkSection?.text =
                                        getString(CardEntryEditorActivity.sectionLabelRes(section))
                                }
                            }
                        }
                    }
                } else {
                    // New memory: a single preset target from a scoped door.
                    val presetTarget = intent.getStringExtra("presetTargetId")
                    if (presetTarget != null && currentScope in TARGET_SCOPES) {
                        selectedTargets[presetTarget] = nameFor(currentScope, presetTarget)
                    }
                }
                refreshScope()
                ready = true
                refreshTokenMeter()
                record?.let { loadSources(it.memoryId) }
            }
        }
    }

    /** Sources remain attached to the stored memory after approval and editing. */
    private fun loadSources(id: String) {
        runOffThread {
            val groups = MemorySourceLines.load(this, MemoryStore.getInstance(this), id)
            runOnUiThread {
                if (isFinishing || isDestroyed || memoryId != id) return@runOnUiThread
                findViewById<android.widget.LinearLayout>(R.id.section_memory_sources)?.let {
                    MemorySourceLines.render(this, it, groups, beforeOpen = { open ->
                        save(activate = false, afterSave = open)
                    })
                }
            }
        }
    }

    private val sourceIndexListener: () -> Unit = { existing?.memoryId?.let { loadSources(it) } }

    override fun onStart() {
        super.onStart()
        org.teslasoft.assistant.preferences.chatnavigation.ChatListIndex.addListener(sourceIndexListener)
    }

    override fun onStop() {
        org.teslasoft.assistant.preferences.chatnavigation.ChatListIndex.removeListener(sourceIndexListener)
        super.onStop()
    }

    private fun targetsForScope(scope: String, r: MemoryRecord): List<String> = when (scope) {
        "companion" -> r.companionIds
        "project" -> r.projectIds
        "world" -> r.worldIds
        "campaign" -> r.campaignIds
        "rp_character" -> r.roleplayCharacterIds
        else -> emptyList()
    }

    private fun itemsForScope(scope: String): LinkedHashMap<String, String> = when (scope) {
        "companion" -> companionItems
        "project" -> projectItems
        "world" -> worldItems
        "campaign" -> campaignItems
        "rp_character" -> rpItems
        else -> LinkedHashMap()
    }

    private fun nameFor(scope: String, id: String): String =
        itemsForScope(scope)[id]
            ?: (if (scope == "companion") companionNames[id] else null)
            ?: id

    /* ------------------------------ type ------------------------------ */

    private fun typeLabel(key: String): String = getString(
        when (key) {
            "fact" -> R.string.mem_type_fact
            "preference" -> R.string.mem_type_preference
            "event" -> R.string.mem_type_event
            "status" -> R.string.mem_type_status
            "instruction" -> R.string.mem_type_instruction
            "inside joke" -> R.string.mem_type_inside_joke
            else -> R.string.mem_type_none
        }
    )

    private fun typeHintText(key: String): String = getString(
        when (key) {
            "fact" -> R.string.mem_type_fact_hint
            "preference" -> R.string.mem_type_preference_hint
            "event" -> R.string.mem_type_event_hint
            "status" -> R.string.mem_type_status_hint
            "instruction" -> R.string.mem_type_instruction_hint
            "inside joke" -> R.string.mem_type_inside_joke_hint
            else -> R.string.mem_type_none_hint
        }
    )

    /** The starter dropdown key for a type_id, or "none" for No Type / a custom
     *  Type (which the starter-only picker cannot represent as a selection).
     *  Starter ids and their initial labels are fixed literals, so the key is
     *  the initial label lowercased ("fact", "preference", …). */
    private fun starterKeyFor(typeId: String?): String {
        if (typeId == null) return "none"
        return MemoryTypeMigration.STARTER_TYPES
            .firstOrNull { it.typeId == typeId }?.name?.lowercase() ?: "none"
    }

    private fun refreshType() {
        // The button shows the Type's actual name (a custom Type included);
        // No Type when there is none.
        btnType?.text = when {
            currentTypeId == null -> getString(R.string.mem_type_none)
            else -> memTypes.firstOrNull { it.typeId == currentTypeId }?.name
                ?: typeLabel(starterKeyFor(currentTypeId))
        }
    }

    /** The Type Definitions pop-up: every Type the picker offers, each with
     *  its definition, separated by a blank line. */
    private fun typeDefinitionsText(): String =
        TYPE_KEYS.joinToString("\n\n") {
            getString(R.string.mem_info_type_line_fmt, typeLabel(it), typeHintText(it))
        }

    private fun showTypePicker() {
        // The picker offers No Type plus the starter Types only (the dynamic
        // Type picker is Phase 2). A custom Type stays selected until the user
        // explicitly chooses one of these, so opening the picker without picking
        // never drops a custom Type.
        val anchor = btnType ?: return
        val labels = TYPE_KEYS.map { typeLabel(it) }
        val key = starterKeyFor(currentTypeId)
        // A custom Type is not one of these options, so nothing is marked
        // selected and No Type stays in the list.
        val current = if (currentTypeId != null && key == "none") -1 else TYPE_KEYS.indexOf(key)
        AppDropdown.show(anchor, labels, current) { which ->
            // index 0 = No Type; 1..6 = the matching starter Type id.
            currentTypeId = if (which == 0) null
                else MemoryTypeMigration.STARTER_TYPES[which - 1].typeId
            refreshType()
        }
    }

    /* ------------------------------ importance ------------------------------ */

    private fun importanceLabel(i: Int): String = getString(
        when (i.coerceIn(-2, 3)) {
            -2 -> R.string.mem_importance_minus_2
            -1 -> R.string.mem_importance_minus_1
            0 -> R.string.mem_importance_0
            1 -> R.string.mem_importance_1
            2 -> R.string.mem_importance_2
            else -> R.string.mem_importance_3
        }
    )

    private fun refreshImportance() {
        btnImportance?.text = importanceLabel(currentImportance)
    }

    private fun showImportancePicker() {
        // Signed scale: -2, -1, 0 (neutral), +1, +2, +3 (mandatory when relevant).
        val values = listOf(-2, -1, 0, 1, 2, 3)
        val anchor = btnImportance ?: return
        val labels = values.map { importanceLabel(it) }
        val selected = values.indexOf(currentImportance.coerceIn(-2, 3)).coerceAtLeast(0)
        AppDropdown.show(anchor, labels, selected) { which ->
            currentImportance = values[which]
            refreshImportance()
        }
    }

    /* ------------------------------ scope ------------------------------ */

    private fun scopeLabel(key: String): String = getString(
        when (key) {
            "global" -> R.string.mem_scope_global
            "real_life" -> R.string.mem_scope_real_life
            "companion" -> R.string.mem_scope_companion
            "project" -> R.string.mem_scope_project
            "world" -> R.string.mem_scope_world
            "campaign" -> R.string.mem_scope_campaign
            else -> R.string.mem_scope_rp_character
        }
    )

    private fun refreshScope() {
        btnScope?.text = scopeLabel(currentScope)
        val hasTargets = currentScope in TARGET_SCOPES
        sectionTargets?.visibility = if (hasTargets) View.VISIBLE else View.GONE
        // "Associated Companion" / "Associated World" / … — the owner's label
        // pattern applied to the approved scope names.
        if (hasTargets) {
            targetsHeading?.text = if (currentScope == "companion") getString(R.string.sharing_belongs) else getString(R.string.mem_edit_associated_fmt, scopeLabel(currentScope))
        }
        renderChips()
    }

    private fun showScopePicker() {
        val anchor = btnScope ?: return
        val labels = SCOPE_KEYS.map { scopeLabel(it) }
        val current = SCOPE_KEYS.indexOf(currentScope).coerceAtLeast(0)
        AppDropdown.show(anchor, labels, current) { which ->
            val picked = SCOPE_KEYS[which]
            if (picked != currentScope) {
                currentScope = picked
                sharing = CompanionSharingDefaults.read(this)
                // Targets belong to one category; switching clears them.
                selectedTargets.clear()
                roleplayUnlinked = false
                stagedTargetKey = null
                stagedTargetUnlinked = false
                refreshScope()
            }
        }
    }

    /* ------------------------------ targets ------------------------------ */

    private fun renderChips() {
        val available = itemsForScope(currentScope).entries.filter { it.key !in selectedTargets }
        val offerUnlinked = org.teslasoft.assistant.preferences.memory.MemoryTargetRules.isRoleplayScope(currentScope) &&
            selectedTargets.isEmpty() && !roleplayUnlinked
        if (stagedTargetKey != null && available.none { it.key == stagedTargetKey }) stagedTargetKey = null
        if (stagedTargetUnlinked && !offerUnlinked) stagedTargetUnlinked = false
        dropdownTargets?.visibility = View.VISIBLE
        dropdownTargets?.isEnabled = available.isNotEmpty() || offerUnlinked || currentScope == "project"
        dropdownTargets?.text = when {
            stagedTargetUnlinked -> getString(R.string.mem_target_unlinked)
            stagedTargetKey != null -> itemsForScope(currentScope)[stagedTargetKey].orEmpty()
            else -> getString(R.string.mem_dropdown_select)
        }
        btnAddTarget?.isEnabled = stagedTargetUnlinked || stagedTargetKey != null
        val section = findViewById<View>(R.id.sharing_section)
        if (currentScope == "companion") {
            sharing = sharing.copy(readers = sharing.readers - selectedTargets.keys)
            CompanionSharingForm.bind(section, sharing, companionItems, selectedTargets.keys) { sharing = it }
        } else section.visibility = View.GONE
        val group = chipsTargets ?: return
        group.removeAllViews()
        fun addChip(label: String, onRemove: () -> Unit) {
            group.addView(org.teslasoft.assistant.ui.widgets.AppRemovableChip.create(this, group).apply {
                text = label
                isCloseIconVisible = true
                setOnCloseIconClickListener { onRemove() }
            })
        }
        if (selectedTargets.isEmpty() && roleplayUnlinked &&
            org.teslasoft.assistant.preferences.memory.MemoryTargetRules.isRoleplayScope(currentScope)) {
            addChip(getString(R.string.mem_target_unlinked)) {
                roleplayUnlinked = false
                renderChips()
            }
        } else {
            for ((id, name) in selectedTargets) {
                addChip(name) {
                    selectedTargets.remove(id)
                    roleplayUnlinked = false
                    renderChips()
                }
            }
        }
        refreshRoleplayDraftGate()
    }

    /** Owner ruling (July 9 2026): an untargeted roleplay draft shows the
     *  persistent "Needs roleplay target." note and cannot be linked to a
     *  card; assigning a target (via the picker) opens the Link section.
     *  Re-evaluated on every target change. */
    private fun refreshRoleplayDraftGate() {
        if (!isRoleplayDraft) return
        val needsTarget = selectedTargets.isEmpty()
        findViewById<TextView>(R.id.text_needs_target)?.visibility =
            if (needsTarget) View.VISIBLE else View.GONE
        sectionLinkCard?.visibility = if (needsTarget) View.GONE else View.VISIBLE
        if (needsTarget && linkCardId != null) {
            // Losing the last target also clears any pending card link —
            // approval then activates normally instead of converting.
            linkCardType = null
            linkCardId = null
            linkSection = null
            dropdownLinkCard?.setText(R.string.mem_dropdown_select)
            dropdownLinkSection?.setText(R.string.mem_dropdown_select)
        }
    }

    private fun commitStagedTarget() {
        when {
            stagedTargetUnlinked -> {
                roleplayUnlinked = true
                stagedTargetUnlinked = false
                stagedTargetKey = null
                renderChips()
            }
            stagedTargetKey != null -> {
                val id = stagedTargetKey ?: return
                val name = itemsForScope(currentScope)[id] ?: return
                roleplayUnlinked = false
                selectedTargets[id] = name
                stagedTargetKey = null
                stagedTargetUnlinked = false
                renderChips()
            }
        }
    }

    /** The canonical target dropdown: stages a target for the Add button,
     *  allowing multiple companions or targets to be added as removable chips.
     *  Projects keep their create-from-picker ability as the last entry. */
    private fun showTargetDropdown(anchor: TextView) {
        val items = itemsForScope(currentScope)
        val available = items.entries.filter { it.key !in selectedTargets }
        val offerUnlinked = org.teslasoft.assistant.preferences.memory.MemoryTargetRules.isRoleplayScope(currentScope) &&
            selectedTargets.isEmpty() && !roleplayUnlinked
        val labels = (if (offerUnlinked) listOf(getString(R.string.mem_target_unlinked)) else emptyList()) +
            available.map { it.value } +
            if (currentScope == "project") listOf(getString(R.string.mem_edit_new_project)) else emptyList()
        if (labels.isEmpty()) return
        val selectedIndex = when {
            stagedTargetUnlinked && offerUnlinked -> 0
            stagedTargetKey != null -> {
                val idx = available.indexOfFirst { it.key == stagedTargetKey }
                if (idx >= 0) idx + if (offerUnlinked) 1 else 0 else -1
            }
            else -> -1
        }
        AppDropdown.show(anchor, labels, selectedIndex) { which ->
            val offset = if (offerUnlinked) 1 else 0
            if (offerUnlinked && which == 0) {
                stagedTargetUnlinked = true
                stagedTargetKey = null
                renderChips()
            } else if (which - offset < available.size) {
                stagedTargetUnlinked = false
                stagedTargetKey = available[which - offset].key
                renderChips()
            } else if (currentScope == "project") {
                showNewProjectDialog()
            }
        }
    }

    private fun showNewProjectDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.mem_edit_new_project_hint)
            setSingleLine()
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(pad, pad, pad, 0)
            addView(input)
        }
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.mem_edit_new_project)
            .setView(container)
            .setPositiveButton(R.string.btn_save) { _, _ ->
                val name = input.text?.toString()?.trim().orEmpty()
                if (name.isEmpty()) return@setPositiveButton
                val id = MemoryStore.newId("proj-")
                val record = ProjectRecord(id, name, "active", MemoryStore.nowIso(), MemoryStore.nowIso())
                runOffThread {
                    MemoryStore.getInstance(this).upsertProject(record)
                    runOnUiThread {
                        projectItems[id] = name
                        selectedTargets[id] = name
                        renderChips()
                    }
                }
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ -> }
            .show()
    }

    /* ------------------------------ link to lore card ------------------------------ */

    private fun wireLinkCardDropdowns() {
        dropdownLinkCard?.setOnClickListener { anchor ->
            val menu = android.widget.PopupMenu(this, anchor)
            loreCards.forEachIndexed { i, c -> menu.menu.add(0, i, i, c.third) }
            menu.setOnMenuItemClickListener { item ->
                val card = loreCards[item.itemId]
                linkCardType = card.first
                linkCardId = card.second
                dropdownLinkCard?.text = card.third
                // Sections belong to the picked card's type; reset the choice.
                linkSection = null
                dropdownLinkSection?.setText(R.string.mem_dropdown_select)
                true
            }
            menu.show()
        }
        dropdownLinkSection?.setOnClickListener { anchor ->
            val type = linkCardType ?: return@setOnClickListener
            val sections = CardSections.sectionsFor(type)
            val menu = android.widget.PopupMenu(this, anchor)
            sections.forEachIndexed { i, s ->
                menu.menu.add(0, i, i, getString(CardEntryEditorActivity.sectionLabelRes(s)))
            }
            menu.setOnMenuItemClickListener { item ->
                linkSection = sections[item.itemId]
                dropdownLinkSection?.text = getString(CardEntryEditorActivity.sectionLabelRes(linkSection!!))
                true
            }
            menu.show()
        }
    }

    /* ------------------------------ save ------------------------------ */

    private fun save(activate: Boolean, afterSave: (() -> Unit)? = null) {
        if (!ready) {
            btnHeaderSave?.let { SaveIconFlash.flashError(it) }
            Toast.makeText(this, R.string.mem_edit_still_loading, Toast.LENGTH_SHORT).show()
            return
        }
        val title = fieldTitle?.text?.toString()?.trim().orEmpty()
        val importantDate = dateFields?.value
        val vibe = fieldVibe?.text?.toString()?.trim().orEmpty()
        val content = activeContentField()?.text?.toString().orEmpty()
        if (content.isBlank()) {
            btnHeaderSave?.let { SaveIconFlash.flashError(it) }
            Toast.makeText(this, R.string.mem_edit_required, Toast.LENGTH_SHORT).show()
            return
        }
        if (dateFields?.validate() == false) {
            btnHeaderSave?.let { SaveIconFlash.flashError(it) }
            Toast.makeText(this, R.string.md_invalid, Toast.LENGTH_SHORT).show()
            return
        }
        // The user-owned Type id is the source of truth and is saved verbatim
        // (a custom Type survives an edit — item 2).
        val typeId = currentTypeId
        val tagsJson = tagEntry?.tagsJson() ?: "[]"
        val targets = selectedTargets.keys.toList()
        if (currentScope == "companion" && targets.isEmpty()) {
            btnHeaderSave?.let { SaveIconFlash.flashError(it) }
            Toast.makeText(this, R.string.sharing_required, Toast.LENGTH_SHORT).show()
            return
        }
        if (!org.teslasoft.assistant.preferences.memory.MemoryTargetRules.hasValidFormSelection(
                currentScope, targets, roleplayUnlinked)) {
            btnHeaderSave?.let { SaveIconFlash.flashError(it) }
            Toast.makeText(this, R.string.mem_roleplay_target_required, Toast.LENGTH_SHORT).show()
            return
        }
        val savedSharing = if (currentScope == "companion") sharing else CompanionSharing()
        val stagedScope = currentScope
        val stagedImportance = currentImportance

        val companionIds = if (currentScope == "companion") targets else emptyList()
        val projectIds = if (currentScope == "project") targets else emptyList()
        val worldIds = if (currentScope == "world") targets else emptyList()
        val campaignIds = if (currentScope == "campaign") targets else emptyList()
        val rpIds = if (currentScope == "rp_character") targets else emptyList()

        runOffThread(onFailure = { btnHeaderSave?.let { SaveIconFlash.flashError(it) } }) {
            val store = MemoryStore.getInstance(this)
            val prior = memoryId?.let { store.getMemory(it) } ?: existing
            val input = MemoryTokenBudget.Input.forEdit(prior, content, tagsJson)
            if (EmbeddingTokenCounter.reader(this)?.measure(input)?.fits == false) {
                runOnUiThread {
                    btnHeaderSave?.let { SaveIconFlash.flashError(it) }
                    MemoryLengthDialog.show(this)
                }
                return@runOffThread
            }
            // A Pending review may also be opened through older editor doors.
            // Those doors stage the same form instead of bypassing its mixed Save.
            if (prior?.status == "draft" &&
                (!MemoryScopeGrouping.isRoleplayGroup(prior.scope) ||
                    org.teslasoft.assistant.preferences.memory.PendingReviewStorage(store).read(prior.memoryId) != null)) {
                val reviews = org.teslasoft.assistant.preferences.memory.PendingReviewStorage(store)
                reviews.open(prior.memoryId)
                reviews.mutate(prior.memoryId) { review -> review.copy(edited = review.edited.copy(
                    scope = stagedScope, typeId = typeId, content = content, title = title, vibe = vibe, importantDate = importantDate,
                    importance = stagedImportance, tagsJson = tagsJson, worldIds = worldIds,
                    roleplayCharacterIds = rpIds, campaignIds = campaignIds, projectIds = projectIds,
                    sharing = savedSharing, companionIds = companionIds)) }
                runOnUiThread {
                    if (activate) PendingReviewApproval.save(this,prior.memoryId,
                        lock = { locked ->
                            btnSave?.isEnabled = !locked; btnHeaderSave?.isEnabled = !locked
                            fun setInputs(view: View) {
                                view.isEnabled = !locked
                                if (view is android.view.ViewGroup) for (i in 0 until view.childCount) setInputs(view.getChildAt(i))
                            }
                            setInputs(findViewById(R.id.scroll))
                            btnBack?.isEnabled = !locked
                        }, refresh = { finish() }, success = { finish() })
                    else {
                        btnHeaderSave?.let { SaveIconFlash.flash(it) }
                        Toast.makeText(this, R.string.mem_edit_saved_toast, Toast.LENGTH_SHORT).show()
                        afterSave?.invoke()
                    }
                }
                return@runOffThread
            }

            // Approving a roleplay draft with a Lore Card picked MOVES it onto
            // the card (owner ruling, July 8 2026 evening): the edited content
            // becomes the entry, and the memory row is gone for good.
            val cardType = linkCardType
            val cardId = linkCardId
            val section = linkSection
            if (activate && prior != null && cardType != null && cardId != null && section != null) {
                store.updateMemory(
                    prior.copy(content = content, typeId = typeId, title = title, vibe = vibe),
                    getString(R.string.memory_change_edited)
                )
                store.convertMemoryToCardEntry(prior.memoryId, cardType, cardId, section)
                runOnUiThread {
                    Toast.makeText(this, R.string.memory_saved, Toast.LENGTH_SHORT).show()
                    finish()
                }
                return@runOffThread
            }
            var savedId = prior?.memoryId
            if (prior == null) {
                val record = MemoryRecord(
                    memoryId = org.teslasoft.assistant.preferences.memory.MemoryId
                        .generate(org.teslasoft.assistant.preferences.memory.MemoryId.Type.ASSOCIATIVE),
                    scope = currentScope, typeId = typeId, content = content, title = title,
                    vibe = vibe, importantDate = importantDate, embeddingText = null, tagsJson = tagsJson, importance = currentImportance,
                    worldIds = worldIds, roleplayCharacterIds = rpIds, campaignIds = campaignIds,
                    projectIds = projectIds,
                    protectionJson = null, modeHintsJson = "[]",
                    createdAt = MemoryStore.nowIso(), updatedAt = null, status = "active",
                    supersedes = null, sharing = savedSharing, companionIds = companionIds, entityRefs = emptyList(),
                    changeLog = emptyList(), origin = "user"
                )
                store.insertMemory(record)
                Librarian.getInstance(this).reindexMemory(record.memoryId)
                savedId = record.memoryId
            } else {
                val updated = prior.copy(
                    scope = currentScope, typeId = typeId, content = content, title = title,
                    vibe = vibe, importantDate = importantDate, importance = currentImportance, tagsJson = tagsJson,
                    worldIds = worldIds, roleplayCharacterIds = rpIds, campaignIds = campaignIds,
                    projectIds = projectIds, sharing = savedSharing, companionIds = companionIds,
                    // Save keeps a draft a draft (§14); Accept activates it.
                    status = if (activate) "active" else prior.status
                )
                store.updateMemory(updated, getString(R.string.memory_change_edited))
                Librarian.getInstance(this).reindexMemory(prior.memoryId)
            }
            val saved = savedId?.let { store.getMemory(it) }
            runOnUiThread {
                if (activate) {
                    Toast.makeText(this, R.string.memory_saved, Toast.LENGTH_SHORT).show()
                    finish()
                } else {
                    // The header save icon keeps the user on this screen
                    // (owner ruling, Nov 3 2026). Later saves update this
                    // same memory instead of adding another.
                    if (saved != null) {
                        existing = saved
                        memoryId = saved.memoryId
                        loadSources(saved.memoryId)
                    }
                    btnHeaderSave?.let { SaveIconFlash.flash(it) }
                    Toast.makeText(this, R.string.mem_edit_saved_toast, Toast.LENGTH_SHORT).show()
                        afterSave?.invoke()
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        // The expanded panel holds the current text while open; copy it to the
        // small box before the views save their state, so the small box is
        // always the one source of the text across recreation.
        val expanded = panelContentExpanded?.visibility == View.VISIBLE
        if (expanded) {
            val from = fieldContentExpanded
            val to = fieldContent
            if (from != null && to != null) {
                val start = from.selectionStart
                val end = from.selectionEnd
                to.setText(from.text)
                val length = to.text?.length ?: 0
                if (start in 0..length && end in 0..length) to.setSelection(start, end)
            }
        }
        val state = dateFields?.let { fields ->
            Bundle().apply {
                putString("value", fields.value?.encode())
                putString("rawInput", fields.rawInput)
            }
        } ?: restoredDate
        outState.putBundle("dateFields", state)
        if (ready) {
            outState.putStringArrayList(STATE_TAGS, ArrayList(tagEntry?.tags().orEmpty()))
        } else if (restoredTags != null) {
            outState.putStringArrayList(STATE_TAGS, restoredTags)
        }
        super.onSaveInstanceState(outState)
        memoryId?.let { outState.putString(STATE_MEMORY_ID, it) }
        outState.putBoolean(STATE_CONTENT_EXPANDED, expanded)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        if (savedInstanceState.getBoolean(STATE_CONTENT_EXPANDED, false)) setContentExpanded(true)
    }

    /* ------------------------------ Memory box ------------------------------ */

    /** The Memory box the user is typing in: the expanded panel while open. */
    private fun activeContentField(): EditText? =
        if (panelContentExpanded?.visibility == View.VISIBLE) fieldContentExpanded else fieldContent

    /**
     * Expand fills the page below the header with the Memory box; Collapse
     * returns to the small box. The text and cursor carry across both ways.
     */
    private fun setContentExpanded(expanded: Boolean) {
        val from = if (expanded) fieldContent else fieldContentExpanded
        val to = if (expanded) fieldContentExpanded else fieldContent
        if (from == null || to == null) return
        val start = from.selectionStart
        val end = from.selectionEnd
        to.setText(from.text)
        val length = to.text?.length ?: 0
        if (start in 0..length && end in 0..length) to.setSelection(start, end)
        panelContentExpanded?.visibility = if (expanded) View.VISIBLE else View.GONE
        scrollView?.visibility = if (expanded) View.GONE else View.VISIBLE
        to.requestFocus()
        refreshTokenMeter()
    }

    override fun onResume() {
        super.onResume()
        refreshTokenMeter()
    }

    private fun refreshTokenMeter() {
        val tagsJson = tagEntry?.tagsJson() ?: "[]"
        tokenMeter?.refresh(MemoryTokenBudget.Input.forEdit(
            existing, activeContentField()?.text?.toString().orEmpty(), tagsJson
        ))
    }

    /* ------------------------------ off-thread ------------------------------ */

    private fun runOffThread(onFailure: (() -> Unit)? = null, work: () -> Unit) {
        Thread {
            try {
                work()
            } catch (e: Exception) {
                runOnUiThread {
                    onFailure?.invoke()
                    Toast.makeText(
                        this,
                        getString(R.string.mem_edit_op_failed, e.message ?: e.javaClass.simpleName),
                        Toast.LENGTH_LONG
                    ).show()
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
            btnBack?.backgroundTintList = ColorStateList.valueOf(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
        } else {
            ScreenChrome.apply(this, actionBar, btnBack, btnHeaderSave)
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
