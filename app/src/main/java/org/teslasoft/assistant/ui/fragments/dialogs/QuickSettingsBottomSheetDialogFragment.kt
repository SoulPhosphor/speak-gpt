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

package org.teslasoft.assistant.ui.fragments.dialogs

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import org.teslasoft.assistant.ui.chat.setup.ParallelPickerRouting
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.ImageView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.widget.addTextChangedListener
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.textfield.TextInputEditText
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ActivationPromptPreferences
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.ChatModelRouting
import org.teslasoft.assistant.preferences.FavoriteModelParameters
import org.teslasoft.assistant.preferences.FavoriteModelsPreferences
import org.teslasoft.assistant.preferences.LogitBiasConfigPreferences
import org.teslasoft.assistant.preferences.PersonaPreferences
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SystemPromptsPreferences
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.preferences.dto.PersonaObject
import org.teslasoft.assistant.preferences.lorebook.LoreBookStore
import org.teslasoft.assistant.preferences.lorebook.ChatLoreBookSelection
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.memory.UserPersonaRecord
import org.teslasoft.assistant.ui.activities.memory.MemoryUserPersonasActivity
import org.teslasoft.assistant.preferences.memory.CampaignRecord
import org.teslasoft.assistant.preferences.memory.CardEntryRecord
import org.teslasoft.assistant.preferences.memory.CardSections
import org.teslasoft.assistant.preferences.memory.CardType
import org.teslasoft.assistant.preferences.memory.ProjectRecord
import org.teslasoft.assistant.preferences.memory.RoleplayCharacterRecord
import org.teslasoft.assistant.preferences.memory.WorldRecord
import org.teslasoft.assistant.ui.activities.ActivationPromptsListActivity
import org.teslasoft.assistant.ui.activities.ApiEndpointEditorActivity
import org.teslasoft.assistant.ui.activities.ChooseProviderActivity
import org.teslasoft.assistant.ui.activities.EditPersonaActivity
import org.teslasoft.assistant.ui.activities.LogitBiasConfigListActivity
import org.teslasoft.assistant.ui.activities.LoreBookEntriesActivity
import org.teslasoft.assistant.ui.activities.LoreBooksListActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.ui.activities.PersonasListActivity
import org.teslasoft.assistant.ui.activities.SystemPromptsListActivity
import org.teslasoft.assistant.ui.widgets.AppDropdown
import org.teslasoft.assistant.providers.RecentOnlyProviders
import org.teslasoft.assistant.providers.OnlyProviderAvailabilityClient
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.teslasoft.assistant.providers.RecentOnlyProvidersStore
import org.teslasoft.assistant.ui.activities.SummarizerPromptsActivity
import org.teslasoft.assistant.preferences.dto.CompanionPromptVariant
import org.teslasoft.assistant.util.summarizer.SummarizerPromptSession
import org.teslasoft.assistant.util.summarizer.SummarizerPromptSets
import org.teslasoft.assistant.ui.widgets.SamplingParameterControl
import org.teslasoft.assistant.ui.widgets.SamplingParameterSpec

class QuickSettingsBottomSheetDialogFragment : BottomSheetDialogFragment() {
    companion object {
        fun newInstance(chatId: String): QuickSettingsBottomSheetDialogFragment {
            return QuickSettingsBottomSheetDialogFragment().apply {
                arguments = Bundle().apply {
                    putString("chatId", chatId)
                }
            }
        }
    }

    private var btnSelectModel: ConstraintLayout? = null
    private var btnEditModelProfile: ImageView? = null
    private var providerModeTile: ConstraintLayout? = null
    private var textProviderLabel: TextView? = null
    private var dropdownProviderMode: TextView? = null
    private var btnEditProviderRouting: ImageView? = null
    private var providerTile: ConstraintLayout? = null
    private var btnEditProviderRoutingOnly: ImageView? = null
    /** Model whose recents were already checked against OpenRouter this time
     *  Quick Settings was opened, so the check runs once per model. */
    private var recentsCheckedForModel: String? = null
    private var dropdownProvider: TextView? = null
    private var btnSelectSystemPrompt: ConstraintLayout? = null
    private var textSystemPrompt: TextView? = null
    private var rowReasoning: View? = null
    private var textReasoningEffort: TextView? = null
    private var systemPromptsPreferences: SystemPromptsPreferences? = null
    private var btnSelectLogitBias: ConstraintLayout? = null
    private var btnEditApiEndpoint: ImageView? = null
    private var switchStreaming: MaterialSwitch? = null
    private var apiEndpointPreferences: ApiEndpointPreferences? = null
    private var apiEndpoint: ApiEndpointObject? = null

    private var logitBiasConfigPreferences: LogitBiasConfigPreferences? = null

    private var personaPreferences: PersonaPreferences? = null
    private var textPersona: TextView? = null

    // Summoning Circle tiles (owner ruling, July 21 2026): each tile's value is
    // an inline dropdown; the edit button opens that category's manager. Glamour
    // is the new square middle tile (the chat's user persona). cachedUserPersonas
    // backs the Glamour dropdown - loaded off-main since it comes from the store.
    private var textGlamour: TextView? = null
    private var btnEditPersona: ImageView? = null
    private var btnEditGlamour: ImageView? = null
    private var btnEditActivation: ImageView? = null
    private var btnEditSystemPrompt: ImageView? = null
    private var cachedUserPersonas: List<UserPersonaRecord> = emptyList()

    private var activationPromptPreferences: ActivationPromptPreferences? = null
    private var textActivation: TextView? = null

    private var lorebookCheckList: LinearLayout? = null
    private var btnAddLoreBook: MaterialButton? = null

    private var temperatureSeekbar: SamplingParameterControl? = null
    private var topPSeekbar: SamplingParameterControl? = null
    private var frequencyPenaltySeekbar: SamplingParameterControl? = null
    private var presencePenaltySeekbar: SamplingParameterControl? = null
    private var fieldSeed: TextInputEditText? = null
    private var switchChatMemory: MaterialSwitch? = null
    private var switchChatAlwaysSpeak: MaterialSwitch? = null
    private var switchChatExcluded: MaterialSwitch? = null
    // Per-chat lore books on/off, independent of the memory switch. QUICK
    // SETTINGS IS AUTHORITATIVE (owner ruling, July 10 2026): these two
    // switches decide what this chat injects; the global Memory engine picker
    // only supplies defaults for chats that never touched them.
    private var switchChatLoreBooks: MaterialSwitch? = null

    // Per-chat roleplay scene (world / campaign / played character / project).
    // These choices are always exposed and do not depend on Saved Memories.
    private var textChatWorld: TextView? = null
    private var textChatCampaign: TextView? = null
    private var textChatRoleplayCharacter: TextView? = null
    private var textChatProject: TextView? = null

    // Model rules (owner_approved_rules §11 Revision 6): the per-chat
    // "Apply Model Rules" toggle. NOT part of the memory-scene container —
    // model rules are their own prompt layer and apply at any memory-engine
    // tier. Follows the global "Automatically Apply Model Rules" default (on);
    // flipping it overrides that for this chat only.
    private var rowChatModelRules: View? = null
    private var switchChatModelRules: MaterialSwitch? = null

    // Conversation summarizer (conversation-summary-plan.md decisions 3 + 8):
    // the whole card stays hidden until a summarizer endpoint/model exists, so
    // the feature can never be switched on in a broken state. The toggle IS
    // the pause control; the number box appears only while it is on.
    private var cardSummarizer: ConstraintLayout? = null
    private var rowSummarizerWindow: LinearLayout? = null
    private var switchUseSummarizer: MaterialSwitch? = null
    private var fieldSummarizerWindow: TextInputEditText? = null
    private var suppressSummarizerWindowWatcher = false

    // Summary / Compaction / Image prompt rows (owner ruling, Oct 3 2026): the
    // prompt each one shows is this chat screen's choice, held in memory by
    // SummarizerPromptSession and reset whenever a chat screen opens.
    private class SummarizerPromptRow(
        val kind: SummarizerPromptSets.Kind,
        val row: View,
        val value: TextView,
        val plainValue: TextView,
        val gear: View
    )
    private var summarizerPromptRows: List<SummarizerPromptRow> = emptyList()

    private var textModel: TextView? = null
    private var textHost: TextView? = null
    private var textLogitBiasesConfig: TextView? = null
    private var favoriteModelsPreferences: FavoriteModelsPreferences? = null

    private var preferences: Preferences? = null
    private var chatId: String = ""

    private var updateListener: OnUpdateListener? = null
    // Model, provider and thinking changes refresh in place. Reserve a reload for changes that rebuild chat content.
    private var shouldForceUpdate: Boolean = false
    private var companionPicked = false


    private var isAttached = false
    private var reasoningRefreshJob: kotlinx.coroutines.Job? = null
    private var lastReasoningRefreshKey: String? = null

    // Cached from a background load (see loadMemorySceneLists) so the picker
    // dialogs don't touch the encrypted store from the click handler.
    private var cachedWorlds: List<WorldRecord> = emptyList()
    private var cachedCampaigns: List<CampaignRecord> = emptyList()
    private var cachedRoleplayCharacters: List<RoleplayCharacterRecord> = emptyList()
    private var cachedProjects: List<ProjectRecord> = emptyList()

    // Name lookups over ALL worlds/characters (not just active ones) so a
    // selected campaign's links still display when the linked card is
    // dormant or archived (3.6c).
    private var worldNames: Map<String, String> = emptyMap()
    private var roleplayCharacterNames: Map<String, String> = emptyMap()

    override fun onAttach(context: Context) {
        super.onAttach(context)

        isAttached = true
    }

    override fun onDestroyView() {
        reasoningRefreshJob?.cancel()
        reasoningRefreshJob = null
        super.onDestroyView()
    }

    override fun onDetach() {
        reasoningRefreshJob?.cancel()
        reasoningRefreshJob = null
        super.onDetach()

        isAttached = false
    }

    private var logitBiasesActivityResultLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data: Intent? = result.data
            val configId = data?.getStringExtra("configId")

            if (configId != null) {
                preferences?.setLogitBiasesConfigId(configId)
                textLogitBiasesConfig?.text = if (configId != ""){
                    logitBiasConfigPreferences?.getConfigById(configId)?.get("label") ?: getString(R.string.label_tap_to_set)
                } else {
                    getString(R.string.label_tap_to_set)
                }
                shouldForceUpdate = true
            }
        }
    }

    /** The lorebook editor is opened directly from the chat's expanded
     * Lorebooks segment. Finishing with either top Back or system Back returns
     * to this same fragment on the same ChatActivity task; every Quick Settings
     * control persists immediately, so no in-progress choice is discarded. */
    private val lorebookEditorLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (isAdded) renderLoreBookList()
        }

    private val addLoreBooksLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (!isAdded || result.resultCode != Activity.RESULT_OK) {
                if (isAdded) renderLoreBookList()
                return@registerForActivityResult
            }
            val selected = result.data
                ?.getStringArrayListExtra(LoreBooksListActivity.EXTRA_SELECTED_IDS)
                .orEmpty()
            preferences?.setChatExtraLoreBookIds(selected)
            currentLoreBookSelection()?.let { state ->
                // Reconciliation preserves retained off choices, enables newly
                // added books, and removes specialty books unchecked in picker.
                ChatLoreBookSelection.reconcile(
                    preferences ?: return@let,
                    state.first,
                    state.second
                )
            }
            renderLoreBookList()
            shouldForceUpdate = true
        }

    private var apiEndpointEditorLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data: Intent? = result.data
            if (data?.getBooleanExtra("deleted", false) == true) {
                val fallback = apiEndpointPreferences?.getApiEndpointsList(requireContext())?.firstOrNull()
                // The old endpoint no longer exists. Require an explicit model selection.
                preferences?.setModel("")
                preferences?.setApiEndpointId(fallback?.id.orEmpty())
                preferences?.setReasoningEffortOverride("")
                ChatModelRouting.clear(preferences ?: return@registerForActivityResult)
                org.teslasoft.assistant.providers.ChatProviderAutoSwitch.clearNotice(preferences)
                apiEndpoint = fallback
                textHost?.text = fallback?.label?.ifBlank { fallback.host } ?: getString(R.string.label_tap_to_set)
                textModel?.text = getString(R.string.label_tap_to_set)
                refreshEndpointControls()
                if (fallback != null) chooseModelForEndpoint(fallback)
                return@registerForActivityResult
            }
            val apiEndpointId = data?.getStringExtra("apiEndpointId")
            if (apiEndpointId != null) {
                if (apiEndpointId != preferences?.getApiEndpointId()) return@registerForActivityResult
                val saved = apiEndpointPreferences?.getApiEndpoint(requireContext(), apiEndpointId)
                    ?: return@registerForActivityResult
                apiEndpoint = saved
                textHost?.text = saved.label.ifBlank { saved.host }
                refreshEndpointControls()
            }
        }
    }

    private fun refreshProfileActions() {
        val root = view ?: return
        val prefs = preferences ?: return
        val model = prefs.getModel()
        val endpoint = prefs.getApiEndpointId()
        val ready = model.isNotBlank() && endpoint.isNotBlank()
        val favorite = root.findViewById<TextView>(R.id.quick_profile_favorite)
        favorite.setText(if (ready && favoriteModelsPreferences?.isFavorite(model, endpoint) == true)
            R.string.model_picker_unfavorite else R.string.model_picker_favorite)
        listOf(root.findViewById<TextView>(R.id.quick_profile_reset),
            root.findViewById<TextView>(R.id.quick_profile_save), favorite).forEach {
            it.isEnabled = ready && (it.id != R.id.quick_profile_save || FavoriteModelParameters.isEnabled(root.context))
            it.alpha = if (it.isEnabled) 1f else 0.5f
        }
    }

    private fun bindProfileActions(root: View) {
        root.findViewById<View>(R.id.quick_profile_reset).setOnClickListener {
            val prefs = preferences ?: return@setOnClickListener
            val model = prefs.getModel()
            val endpoint = prefs.getApiEndpointId()
            if (model.isBlank() || endpoint.isBlank()) return@setOnClickListener
            val ctx = requireContext()
            ChatModelRouting.clear(prefs)
            prefs.setReasoningEffortOverride("")
            org.teslasoft.assistant.providers.ChatProviderAutoSwitch.clearNotice(prefs)
            if (FavoriteModelParameters.isEnabled(ctx)) {
                FavoriteModelParameters.applyToChat(ctx, prefs, model, endpoint)
            } else {
                prefs.applyModelSampling(null, FavoriteModelParameters.apiDefaults(ctx, model, endpoint).streaming)
            }
            refreshSamplingControlsFromPreferences()
            refreshProviderModeTile()
            setupReasoningTile()
            updateListener?.onUpdate()
        }
        root.findViewById<View>(R.id.quick_profile_save).setOnClickListener {
            val prefs = preferences ?: return@setOnClickListener
            val model = prefs.getModel()
            val endpoint = prefs.getApiEndpointId()
            val ctx = requireContext()
            if (model.isBlank() || endpoint.isBlank() || !FavoriteModelParameters.isEnabled(ctx)) return@setOnClickListener
            // Use configured choices, never the temporary fallback selected for a request.
            val values = ChatModelRouting.configured(ctx, prefs, endpoint, model)?.copy()
                ?: FavoriteModelObject(model, endpoint)
            val maxTokens = values.maxTokens
            FavoriteModelParameters.fromChat(prefs, model, endpoint).copySamplingTo(values)
            values.maxTokens = maxTokens
            prefs.getReasoningEffortOverride().takeIf { it.isNotBlank() }?.let { values.reasoningEffort = it }
            FavoriteModelParameters.retainInheritedFields(ctx, values)
            val saved = FavoriteModelParameters.saveProfile(ctx, values)
            if (saved) {
                ChatModelRouting.clear(prefs)
                prefs.setReasoningEffortOverride("")
                refreshProviderModeTile()
                setupReasoningTile()
                updateListener?.onUpdate()
            }
            Toast.makeText(ctx, if (saved) R.string.model_parameters_saved_toast else R.string.label_sorry_action_failed,
                Toast.LENGTH_SHORT).show()
        }
        root.findViewById<View>(R.id.quick_profile_favorite).setOnClickListener {
            val prefs = preferences ?: return@setOnClickListener
            val favorites = favoriteModelsPreferences ?: return@setOnClickListener
            val model = prefs.getModel()
            val endpoint = prefs.getApiEndpointId()
            if (model.isBlank() || endpoint.isBlank()) return@setOnClickListener
            val ctx = requireContext()
            val existing = favorites.getFavorite(model, endpoint)
            val success = if (existing == null) {
                favorites.addFavoriteIfAbsent(FavoriteModelParameters.profile(ctx, model, endpoint)
                    ?: FavoriteModelObject(model, endpoint))
                favorites.isFavorite(model, endpoint)
            } else {
                val target = org.teslasoft.assistant.preferences.models.ModelIdentity(endpoint, model)
                favorites.removeFavoriteModels(setOf(target)) == 1 &&
                    org.teslasoft.assistant.preferences.RecentModelsPreferences(ctx).saveProfile(existing)
            }
            val message = when {
                !success -> getString(R.string.label_sorry_action_failed)
                existing == null -> getString(R.string.model_picker_favorited, model)
                else -> getString(R.string.model_picker_unfavorited, model)
            }
            Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
            refreshProfileActions()
        }
        refreshProfileActions()
    }

    private fun editChatRouting(intent: Intent, mode: String? = null) {
        val prefs = preferences ?: return
        val model = prefs.getModel()
        val endpoint = prefs.getApiEndpointId()
        val values = ChatModelRouting.configured(requireContext(), prefs, endpoint, model)?.copy()
            ?: FavoriteModelObject(model, endpoint)
        if (mode != null) values.routingType = mode
        chooseProviderLauncher.launch(
            ParallelPickerRouting.prepare(intent, values).putExtra(ChooseProviderActivity.EXTRA_CHAT_ROUTE, true)
        )
    }

    private val chooseProviderLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data ?: return@registerForActivityResult
        if (!isAdded || result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        val prefs = preferences ?: return@registerForActivityResult
        val model = data.getStringExtra(ChooseProviderActivity.EXTRA_MODEL) ?: return@registerForActivityResult
        val endpoint = data.getStringExtra(ChooseProviderActivity.EXTRA_ENDPOINT_ID) ?: return@registerForActivityResult
        if (model.isBlank() || endpoint.isBlank()) return@registerForActivityResult
        if (model != prefs.getModel() || endpoint != prefs.getApiEndpointId()) {
            applyPickerSelection(model, endpoint)
            if (model != prefs.getModel() || endpoint != prefs.getApiEndpointId()) return@registerForActivityResult
        }
        val base = ChatModelRouting.configured(requireContext(), prefs, endpoint, model)
            ?: FavoriteModelObject(model, endpoint)
        val draft = ParallelPickerRouting.result(data, base)
        data.getStringArrayListExtra(ChooseProviderActivity.EXTRA_FAVORITE_PROVIDERS)?.let {
            draft.favoriteProviders = it.toList()
        }
        ChatModelRouting.useQuickSettings(prefs, draft)
        org.teslasoft.assistant.providers.ChatProviderAutoSwitch.clearNotice(prefs)
        refreshProfileActions()
        updateListener?.onUpdate()
        refreshProviderModeDisplay()
        setupReasoningTile()
    }

    private val modelProfileLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (!isAdded) return@registerForActivityResult
        if (result.resultCode == Activity.RESULT_OK) {
            updateListener?.onUpdate()
        }
        refreshSamplingControlsFromPreferences()
        refreshProviderModeTile()
        setupReasoningTile()
        refreshProfileActions()
    }

    private var personaActivityResultLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data: Intent? = result.data
            val personaId = data?.getStringExtra("personaId")

            if (personaId != null) {
                preferences?.setPersonaId(personaId)
                updatePersonaLabel(personaId)
                renderLoreBookList()
                shouldForceUpdate = true
            }
        }
    }

    private fun updatePersonaLabel(personaId: String) {
        // Empty id — or an id whose persona was deleted — reads as "none" rather
        // than "Tap to set", so a chat with no persona says so explicitly.
        textPersona?.text = if (personaId != "") {
            val label = personaPreferences?.getPersona(personaId)?.label ?: ""
            if (label != "") label else getString(R.string.label_persona_none)
        } else {
            getString(R.string.label_persona_none)
        }
    }

    private var activationActivityResultLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data: Intent? = result.data
            val activationPromptId = data?.getStringExtra("activationPromptId")

            if (activationPromptId != null) {
                preferences?.setActivationPromptId(activationPromptId)
                // Remember this as the global default for the next new chat
                // (recorded even when it's "none", so the latest choice wins).
                preferences?.setLastUsedActivationPromptId(activationPromptId)
                // Keep the existing chat-activation flow working: the selected
                // prompt text is what actually gets sent as the first message.
                val prompt = if (activationPromptId != "") {
                    activationPromptPreferences?.getActivationPrompt(activationPromptId)?.prompt ?: ""
                } else ""
                preferences?.setPrompt(prompt)
                updateActivationLabel(activationPromptId)
                shouldForceUpdate = true
            }
        }
    }

    private fun updateActivationLabel(activationPromptId: String) {
        // Empty id — or an id whose activation prompt was deleted — reads as
        // "None" rather than "Tap to set", so "no activation" is explicit.
        textActivation?.text = if (activationPromptId != "") {
            val label = activationPromptPreferences?.getActivationPrompt(activationPromptId)?.label ?: ""
            if (label != "") label else getString(R.string.label_activation_none)
        } else {
            getString(R.string.label_activation_none)
        }
    }

    private fun currentLoreBookSelection(): Pair<PersonaObject, LoreBookStore>? {
        val personaId = preferences?.getPersonaId().orEmpty()
        if (personaId.isBlank()) return null
        val persona = personaPreferences?.getPersona(personaId) ?: return null
        val store = try {
            LoreBookStore.getInstance(requireContext())
        } catch (_: Exception) {
            return null
        }
        return persona to store
    }

    /** Build the selected companion's books plus any temporary chat-level
     * specialty books inside the Lorebooks segment. A single default/core book
     * needs no redundant toggle list, but Add Lorebook remains available while
     * the master switch is on. */
    private fun renderLoreBookList() {
        val container = lorebookCheckList ?: return
        container.removeAllViews()
        container.visibility = View.GONE
        val enabled = switchChatLoreBooks?.isChecked == true
        btnAddLoreBook?.visibility = if (enabled) View.VISIBLE else View.GONE
        if (!enabled) return

        val (persona, store) = currentLoreBookSelection() ?: return
        val personaId = persona.id
        val chatPreferences = preferences ?: return
        val state = ChatLoreBookSelection.reconcile(chatPreferences, persona, store)
        val hasAdditionalCompanionBook = state.companionBooks.any {
            it.id != persona.coreLoreBookId
        }
        if (!hasAdditionalCompanionBook && state.extraBooks.isEmpty()) return

        val heading = TextView(requireContext(), null, 0, R.style.Widget_App_QuickSettings_LorebookHeading)
        heading.setText(R.string.quick_lorebooks_used_title)
        container.addView(heading)

        for (book in state.displayedBooks) {
            val row = layoutInflater.inflate(R.layout.view_quick_settings_lorebook_toggle_row, container, false)
            row.findViewById<TextView>(R.id.row_name)?.text = book.name
            val toggle = row.findViewById<MaterialSwitch>(R.id.row_switch)
            toggle?.isChecked = state.activeIds.contains(book.id)
            toggle?.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) state.activeIds.add(book.id) else state.activeIds.remove(book.id)
                chatPreferences.setActiveLoreBookIds(state.activeIds.toList())
                personaPreferences?.setLastUsedLoreBookIds(
                    personaId,
                    PersonaObject.joinIds(
                        state.companionBooks.map { it.id }
                            .filter { it != persona.coreLoreBookId && it in state.activeIds }
                    )
                )
            }
            row.findViewById<ImageView>(R.id.row_btn_edit)?.apply {
                contentDescription = getString(R.string.quick_edit_lorebook_desc, book.name)
                setOnClickListener {
                    lorebookEditorLauncher.launch(
                        Intent(requireContext(), LoreBookEntriesActivity::class.java)
                            .putExtra("lorebookId", book.id)
                            .putExtra("lorebookName", book.name)
                    )
                }
            }
            container.addView(row)
        }
        container.visibility = View.VISIBLE
    }

    private fun openAddLoreBooksPicker() {
        val (persona, store) = currentLoreBookSelection() ?: return
        val state = ChatLoreBookSelection.reconcile(preferences ?: return, persona, store)
        addLoreBooksLauncher.launch(
            Intent(requireContext(), LoreBooksListActivity::class.java)
                .putExtra(LoreBooksListActivity.EXTRA_PICK_MODE, true)
                .putExtra(LoreBooksListActivity.EXTRA_SELECTION_ONLY, true)
                .putStringArrayListExtra(
                    LoreBooksListActivity.EXTRA_SELECTED_IDS,
                    ArrayList(state.extraBooks.map { it.id })
                )
                .putStringArrayListExtra(
                    LoreBooksListActivity.EXTRA_EXCLUDED_IDS,
                    ArrayList(state.companionBooks.map { it.id })
                )
        )
    }

    // Returning from the system prompt library (pick mode): the chosen prompt is
    // already recorded and mirrored into the global system message by the list
    // screen, so we just refresh the label and force the chat to reload.
    private var systemPromptActivityResultLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            updateSystemPromptLabel()
            shouldForceUpdate = true
            updateListener?.onUpdate()
        }
    }

    private fun updateSystemPromptLabel() {
        val effective = systemPromptsPreferences?.getEffectivePrompt()
        textSystemPrompt?.text = effective?.title ?: getString(R.string.system_prompt_none)
    }

    // The tile edit buttons open a category's manager screen (Companions /
    // Glamour Studio / Activation prompts / System prompts). Editing there can
    // rename/add/remove items, so on return every tile's label is re-resolved
    // and the Glamour list reloaded - cheaply, from prefs, plus one off-main
    // store read for glamours. Selection itself is done by the dropdowns, not
    // here, so this never changes what's chosen.
    // Returning from Summarizer Prompts: prompts may have been added, renamed,
    // or deleted, so each row re-resolves the prompt it shows.
    private val summarizerPromptsLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (!isAdded) return@registerForActivityResult
        refreshSummarizerPromptRows()
    }

    private val managerRefreshLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (!isAdded) return@registerForActivityResult
        updatePersonaLabel(preferences?.getPersonaId() ?: "")
        updateActivationLabel(preferences?.getActivationPromptId() ?: "")
        updateSystemPromptLabel()
        loadUserPersonasForGlamour()
    }

    // The Companion tile's edit button goes straight to the active companion's
    // own editor (owner ruling, Aug 16 2026 - it previously opened the general
    // Companions list instead). Save/delete handling mirrors
    // PersonasListActivity.editPersonaLauncher exactly, since this bypasses
    // that screen and must persist the result itself.
    private val editActivePersonaLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (!isAdded) return@registerForActivityResult
        if (result.resultCode != android.app.Activity.RESULT_OK) return@registerForActivityResult
        val data = result.data ?: return@registerForActivityResult
        when (data.getStringExtra(EditPersonaActivity.EXTRA_RESULT_ACTION)) {
            EditPersonaActivity.ACTION_SAVE -> {
                val persona = EditPersonaActivity.readResultPersona(data)
                personaPreferences?.setPersona(persona)
                updatePersonaLabel(preferences?.getPersonaId() ?: "")
            }
            EditPersonaActivity.ACTION_DELETE -> {
                val id = data.getStringExtra(EditPersonaActivity.EXTRA_RESULT_ID)
                if (id != null) {
                    personaPreferences?.deletePersona(id)
                    updatePersonaLabel(preferences?.getPersonaId() ?: "")
                    // Deleting from this shortcut always deletes the chat's
                    // own active companion (that's the one it was launched
                    // for), so the chat is now left pointing at an id that no
                    // longer exists - resolve that before leaving the user
                    // here with an invalid selection (owner spec, Aug 16 2026).
                    recoverFromMissingActiveCompanion()
                }
            }
        }
    }

    // Launches PersonasListActivity's createOnStart flow when no companions
    // remain to choose from - the exact same mechanism
    // ChatActivity.createFirstCompanionLauncher already uses for "a chat has
    // no companion yet", reused here rather than calling EditPersonaActivity
    // directly a second way. On success PersonasListActivity.finishWithActive
    // returns the new companion's id via the "personaId" extra.
    private val recoverCompanionCreationLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (!isAdded) return@registerForActivityResult
        if (result.resultCode != android.app.Activity.RESULT_OK) return@registerForActivityResult
        val personaId = result.data?.getStringExtra("personaId")
        if (!personaId.isNullOrEmpty()) {
            preferences?.setPersonaId(personaId)
            updatePersonaLabel(personaId)
            renderLoreBookList()
            shouldForceUpdate = true
        }
    }

    /**
     * Required recovery when the chat's active companion no longer exists.
     * Never leaves that state unresolved: if other companions exist, a
     * non-dismissible picker forces an explicit choice; if none remain, the
     * app's existing "create the first companion" flow opens directly. Both
     * paths reuse the app's normal companion selection/creation plumbing -
     * this only detects the gap and forces it to be filled.
     */
    private fun recoverFromMissingActiveCompanion() {
        if (!isAdded) return
        val activeId = preferences?.getPersonaId() ?: ""
        val companions = personaPreferences?.getPersonasList() ?: emptyList()
        val activeStillExists = activeId != "" && companions.any { it.id == activeId }
        if (activeStillExists) return

        if (companions.isNotEmpty()) {
            showRequiredCompanionSelectionDialog(companions)
        } else {
            recoverCompanionCreationLauncher.launch(
                Intent(requireContext(), PersonasListActivity::class.java)
                    .putExtra("createOnStart", true)
            )
        }
    }

    /**
     * Non-dismissible companion picker (owner spec, Aug 16 2026): the chat
     * has no valid companion until one is explicitly chosen, so there is no
     * back/outside-tap/skip escape. Uses the same canonical dropdown control
     * and AppDropdown behavior as the inline Companion tile, just presented
     * modally since this choice is required rather than optional, and the
     * same companion list/selection plumbing as [showCompanionDropdown].
     */
    private fun showRequiredCompanionSelectionDialog(companions: List<PersonaObject>) {
        val context = requireContext()
        val labels = companions.map { it.label }
        val density = resources.displayMetrics.density

        val dropdown = TextView(context, null, 0, R.style.Widget_App_Dropdown_CanonicalValue)
        dropdown.text = getString(R.string.qs_companion_deleted_dropdown_placeholder)
        dropdown.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )

        val padding = (24 * density).toInt()
        val wrapper = LinearLayout(context)
        wrapper.orientation = LinearLayout.VERTICAL
        wrapper.setPadding(padding, padding, padding, padding)
        wrapper.addView(dropdown)

        val dialog = MaterialAlertDialogBuilder(context, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.qs_companion_deleted_dialog_title)
            .setView(wrapper)
            .setCancelable(false)
            .create()
        dialog.setCanceledOnTouchOutside(false)

        AppDropdown.sizeToOptions(dropdown, labels) {
            resources.displayMetrics.widthPixels - padding * 2 - (48 * density).toInt()
        }

        dropdown.setOnClickListener {
            AppDropdown.show(dropdown, labels, selectedIndex = -1) { position ->
                val chosen = companions[position]
                preferences?.setPersonaId(chosen.id)
                updatePersonaLabel(chosen.id)
                renderLoreBookList()
                shouldForceUpdate = true
                dialog.dismiss()
            }
        }

        dialog.show()
    }

    /* ------------------------------ Summoning Circle dropdowns ------------------------------ */

    /** Canonical anchored dropdown shared with Provider Mode. */
    private fun showTileDropdown(anchor: View, labels: List<String>, onPick: (Int) -> Unit) {
        val dropdown = anchor as? TextView ?: return
        AppDropdown.show(dropdown, labels, onPick = onPick)
    }

    /** Companion has no None (a chat always has a companion). */
    private fun showCompanionDropdown(anchor: View) {
        val personas = personaPreferences?.getPersonasList() ?: return
        val labels = personas.map { it.label }
        showTileDropdown(anchor, labels) { position ->
            val id = personas[position].id
            preferences?.setPersonaId(id)
            updatePersonaLabel(id)
            renderLoreBookList()
            companionPicked = true
        }
    }

    /** Glamour = the chat's user persona; None is the first entry. */
    private fun showGlamourDropdown(anchor: View) {
        val labels = listOf(getString(R.string.label_user_persona_none)) + cachedUserPersonas.map { it.name }
        showTileDropdown(anchor, labels) { position ->
            val id = if (position == 0) "" else cachedUserPersonas[position - 1].personaId
            preferences?.setChatUserPersonaId(id)
            updateGlamourLabel()
            shouldForceUpdate = true
        }
    }

    private fun showActivationDropdown(anchor: View) {
        val prompts = activationPromptPreferences?.getActivationPromptsList() ?: return
        val labels = listOf(getString(R.string.label_activation_none)) + prompts.map { it.label }
        showTileDropdown(anchor, labels) { position ->
            val id = if (position == 0) "" else prompts[position - 1].id
            preferences?.setActivationPromptId(id)
            preferences?.setLastUsedActivationPromptId(id)
            val prompt = if (id != "") activationPromptPreferences?.getActivationPrompt(id)?.prompt ?: "" else ""
            preferences?.setPrompt(prompt)
            updateActivationLabel(id)
            shouldForceUpdate = true
        }
    }

    private fun showSystemPromptDropdown(anchor: View) {
        val prompts = systemPromptsPreferences?.getSystemPrompts() ?: return
        val labels = prompts.map { it.title }
        showTileDropdown(anchor, labels) { position ->
            systemPromptsPreferences?.setSelectedId(prompts[position].id)
            preferences?.let { systemPromptsPreferences?.applyEffectiveToGlobal(it) }
            updateSystemPromptLabel()
            shouldForceUpdate = true
            updateListener?.onUpdate()
        }
    }

    /**
     * The reasoning capability of the chat's current model/endpoint, resolved
     * through the §7.7 ladder over the endpoint's persisted capability store.
     */
    private fun currentReasoningCapability(): org.teslasoft.assistant.reasoning.ReasoningCapability {
        val endpointId = preferences?.getApiEndpointId().orEmpty()
        val model = preferences?.getModel().orEmpty()
        if (model.isBlank()) return org.teslasoft.assistant.reasoning.ReasoningCapability.UNKNOWN
        val endpoint = apiEndpointPreferences?.getApiEndpoint(requireContext(), endpointId)
        return org.teslasoft.assistant.reasoning.EndpointReasoningCapability.resolveWithLearnedRejections(
            endpoint?.reasoningCapabilityByModel,
            endpoint?.reasoningRejectedLevelsByModel,
            model,
            providerPath = org.teslasoft.assistant.reasoning.ReasoningProviderPath.forEndpoint(
                endpoint?.host,
                endpoint?.isOpenRouterRouting() == true
            )
        )
    }

    /**
     * Quick Settings Thinking control (chat-redesign-plan.md §7.5). Shown only
     * when the active model/provider exposes configurable reasoning; its value
     * is the conversation's effective effort, and picking a level persists a
     * per-conversation override without rewriting the favorite.
     */
    private fun setupReasoningTile() {
        val row = rowReasoning ?: return
        val capability = currentReasoningCapability()
        // Interactive whenever the path exposes any adjustable control — an
        // effort ladder OR an On/Off choice (disable-only models included).
        if (capability.thinkingChoices().isNotEmpty()) {
            row.visibility = View.VISIBLE
            row.isEnabled = true
            row.alpha = 1f
            textReasoningEffort?.isEnabled = true
            refreshReasoningEffortLabel(capability)
            row.setOnClickListener { showReasoningEffortDropdown(textReasoningEffort ?: it, capability) }
            textReasoningEffort?.setOnClickListener { showReasoningEffortDropdown(it, capability) }
            maybeRefreshFirstPartyReasoning()
            return
        }
        if (capability.isReasoningCapable) {
            // Reasons but offers no adjustable control. Non-interactive, and the
            // label tells the truth: "Fixed" only when the app positively knows
            // reasoning is mandatory; otherwise "Auto" — reasoning is on and left
            // automatic, its controls not established (never falsely "Fixed").
            row.visibility = View.VISIBLE
            textReasoningEffort?.text = getString(
                if (capability.reasoningMandatory) R.string.reasoning_effort_fixed
                else R.string.reasoning_effort_auto
            )
            row.isEnabled = false
            row.alpha = 0.5f
            textReasoningEffort?.isEnabled = false
            row.setOnClickListener(null)
            textReasoningEffort?.setOnClickListener(null)
        } else {
            // No thinking available: a plain, non-interactive "Not Supported"
            // instead of a dropdown.
            row.visibility = View.VISIBLE
            textReasoningEffort?.text = getString(R.string.reasoning_effort_unavailable)
            row.isEnabled = false
            row.alpha = 0.5f
            textReasoningEffort?.isEnabled = false
            row.setOnClickListener(null)
            textReasoningEffort?.setOnClickListener(null)
        }
        maybeRefreshFirstPartyReasoning()
    }

    private fun maybeRefreshFirstPartyReasoning() {
        val ctx = context ?: return
        val requestedEndpointId = preferences?.getApiEndpointId().orEmpty()
        val requestedModel = preferences?.getModel().orEmpty()
        if (requestedEndpointId.isBlank() || requestedModel.isBlank()) return
        val endpoint = apiEndpointPreferences?.getApiEndpoint(ctx, requestedEndpointId) ?: return
        if (!org.teslasoft.assistant.reasoning.FirstPartyReasoningCatalogClient.needsServerRefresh(endpoint, requestedModel)) {
            return
        }
        val key = "$requestedEndpointId|${requestedModel.trim().lowercase()}"
        if (lastReasoningRefreshKey == key && reasoningRefreshJob?.isActive == true) return
        lastReasoningRefreshKey = key
        val appContext = ctx.applicationContext
        reasoningRefreshJob?.cancel()
        reasoningRefreshJob = viewLifecycleOwner.lifecycleScope.launch {
            val updated = try {
                org.teslasoft.assistant.reasoning.FirstPartyReasoningCatalogClient.refreshSingleModel(
                    appContext,
                    endpoint,
                    requestedModel
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            if (!updated || !isAdded || view == null) return@launch
            if (preferences?.getApiEndpointId().orEmpty() != requestedEndpointId ||
                preferences?.getModel().orEmpty() != requestedModel
            ) {
                return@launch
            }
            setupReasoningTile()
        }
    }

    /** The effort this conversation would send now: its own override, else the
     *  favorite default, else Auto — clamped to what the path supports (§7.9). */
    private fun effectiveReasoningEffort(
        capability: org.teslasoft.assistant.reasoning.ReasoningCapability
    ): org.teslasoft.assistant.reasoning.ReasoningEffort {
        val endpointId = preferences?.getApiEndpointId().orEmpty()
        val model = preferences?.getModel().orEmpty()
        val favorite = FavoriteModelParameters.profile(requireContext(), model, endpointId)
        val favoriteEffort = favorite?.let {
            org.teslasoft.assistant.reasoning.ReasoningEffort.fromSerialized(it.reasoningEffort)
        }
        val override = org.teslasoft.assistant.reasoning.ReasoningEffort.fromSerialized(
            preferences?.getReasoningEffortOverride()
        )
        return org.teslasoft.assistant.reasoning.ReasoningSettingsResolver.resolve(
            override, favoriteEffort, favorite?.showReasoning, capability
        ).effort
    }

    private fun refreshReasoningEffortLabel(
        capability: org.teslasoft.assistant.reasoning.ReasoningCapability
    ) {
        textReasoningEffort?.text = org.teslasoft.assistant.ui.reasoning.ReasoningEffortLabels.label(
            requireContext(), effectiveReasoningEffort(capability)
        )
    }

    private fun showReasoningEffortDropdown(
        anchor: View,
        capability: org.teslasoft.assistant.reasoning.ReasoningCapability
    ) {
        val choices = capability.thinkingChoices()
        if (choices.isEmpty()) return
        val labels = choices.map {
            org.teslasoft.assistant.ui.reasoning.ReasoningEffortLabels.label(requireContext(), it)
        }
        showTileDropdown(anchor, labels) { position ->
            // The conversation owns and persists its override (§7.5); Auto is a
            // real persisted choice, not "inherit the favorite".
            preferences?.setReasoningEffortOverride(choices[position].serialized)
            refreshReasoningEffortLabel(capability)
            updateListener?.onUpdate()
        }
    }

    private fun updateGlamourLabel() {
        val id = preferences?.getChatUserPersonaId().orEmpty()
        textGlamour?.text = if (id.isEmpty()) {
            getString(R.string.label_user_persona_none)
        } else {
            cachedUserPersonas.firstOrNull { it.personaId == id }?.name
                ?: getString(R.string.label_user_persona_none)
        }
    }

    /** Loads the user personas that back the Glamour dropdown off the main
     *  thread (they come from the SQLCipher store), then refreshes the label. */
    private fun loadUserPersonasForGlamour() {
        val appContext = context?.applicationContext ?: return
        Thread {
            val personas = try {
                if (MemoryStore.isProvisioned(appContext)) MemoryStore.getInstance(appContext).getActiveUserPersonas()
                else emptyList()
            } catch (_: Exception) {
                emptyList()
            }
            activity?.runOnUiThread {
                if (!isAdded) return@runOnUiThread
                cachedUserPersonas = personas
                updateGlamourLabel()
            }
        }.start()
    }

    private fun applyPickerSelection(model: String, endpointId: String) {
        val prefs = preferences ?: return
        val changed = model != prefs.getModel() || endpointId != prefs.getApiEndpointId()
        if (endpointId != prefs.getApiEndpointId()) {
            val endpoint = apiEndpointPreferences?.getApiEndpoint(requireContext(), endpointId) ?: return
            if (endpoint.host.isBlank()) return
            prefs.setApiEndpointId(endpointId)
            apiEndpoint = endpoint
            textHost?.text = endpoint.label.ifBlank { endpoint.host }
            Toast.makeText(requireContext(), R.string.msg_api_compatibility_change, Toast.LENGTH_SHORT).show()
        }
        prefs.setModel(model)
        org.teslasoft.assistant.providers.ChatProviderAutoSwitch.clearNotice(prefs)
        org.teslasoft.assistant.providers.PreferredStickyProvider.clear(prefs)
        if (changed) {
            prefs.setReasoningEffortOverride("")
            applyFavoriteParametersForCurrentModel(model)
        }
        refreshProfileActions()
        updateListener?.onUpdate()
        textModel?.text = model
        refreshProviderModeTile()
        setupReasoningTile()
    }

    /* ------------------------------ Provider Mode (OpenRouter) ------------------------------ */

    private val providerModeOrder = arrayOf(
        FavoriteModelObject.ROUTING_AUTOMATIC,
        FavoriteModelObject.ROUTING_PREFERRED,
        FavoriteModelObject.ROUTING_ONLY
    )

    private fun providerModeLabel(mode: String): String = when (mode) {
        FavoriteModelObject.ROUTING_PREFERRED -> getString(R.string.choose_provider_routing_preferred)
        FavoriteModelObject.ROUTING_ONLY -> getString(R.string.choose_provider_routing_only)
        else -> getString(R.string.choose_provider_routing_automatic)
    }

    private fun setupProviderModeDropdown() {
        val dropdown = dropdownProviderMode ?: return
        dropdown.setOnClickListener {
            val endpointId = preferences?.getApiEndpointId() ?: return@setOnClickListener
            val endpoint = if (endpointId.isBlank()) null
                else apiEndpointPreferences?.getApiEndpoint(requireContext(), endpointId)
            if (org.teslasoft.assistant.providers.ServiceTierProvider.supportsServiceTier(endpoint)) {
                val tiers = org.teslasoft.assistant.providers.ServiceTier.ALL
                val labels = tiers.map { org.teslasoft.assistant.ui.util.ServiceTierSelectorController.label(requireContext(), it) }
                val model = preferences?.getModel().orEmpty()
                val activeTier = org.teslasoft.assistant.providers.ServiceTier.fromSerialized(
                    chatRouting(model, endpointId)?.serviceTier
                )
                val current = tiers.indexOf(activeTier).coerceAtLeast(0)
                AppDropdown.show(dropdown, labels, current) { position ->
                    applyServiceTier(tiers[position])
                }
            } else {
                val labels = providerModeOrder.map { providerModeLabel(it) }
                AppDropdown.show(dropdown, labels) { position ->
                    onProviderModePicked(providerModeOrder[position])
                }
            }
        }
    }

    private fun applyServiceTier(tier: org.teslasoft.assistant.providers.ServiceTier) {
        val endpointId = preferences?.getApiEndpointId() ?: return
        val model = preferences?.getModel() ?: return
        if (model.isBlank()) return
        val routing = chatRouting(model, endpointId)?.copy() ?: FavoriteModelObject(model, endpointId)
        if (!routing.serviceTier.equals(tier.serialized, ignoreCase = true)) {
            routing.serviceTier = tier.serialized
            preferences?.let { ChatModelRouting.useQuickSettings(it, routing) }
        }
        updateListener?.onUpdate()
        refreshProviderModeDisplay()
    }

    /** Show the AI Model profile cog whenever a model and endpoint are selected. */
    private fun refreshModelProfileButton() {
        val endpointId = preferences?.getApiEndpointId().orEmpty()
        val model = preferences?.getModel().orEmpty()
        btnEditModelProfile?.visibility = if (endpointId.isNotBlank() && model.isNotBlank()) View.VISIBLE else View.GONE
    }

    /** Show the Provider Mode tile for OpenRouter endpoints, or substitute the
     *  Service Tier dropdown for Google AI Studio / OpenAI endpoints. */
    private fun refreshProviderModeTile() {
        refreshModelProfileButton()
        val endpointId = preferences?.getApiEndpointId() ?: ""
        val endpoint = if (endpointId.isBlank()) null
            else apiEndpointPreferences?.getApiEndpoint(requireContext(), endpointId)
        val isOpenRouter = endpoint != null && endpoint.isOpenRouterRouting()
        val isServiceTier = org.teslasoft.assistant.providers.ServiceTierProvider.supportsServiceTier(endpoint)
        providerModeTile?.visibility = if (isOpenRouter || isServiceTier) View.VISIBLE else View.GONE
        if (isOpenRouter) {
            textProviderLabel?.setText(R.string.quick_provider_mode_title)
            refreshProviderModeDisplay()
        } else if (isServiceTier) {
            textProviderLabel?.setText(R.string.service_tier_quick_title)
            providerTile?.visibility = View.GONE
            btnEditProviderRouting?.visibility = View.VISIBLE
            refreshProviderModeDisplay()
        } else {
            providerTile?.visibility = View.GONE
        }
    }

    /** Set the dropdown to the active model's stored routing mode or service tier. */
    private fun refreshProviderModeDisplay() {
        val endpointId = preferences?.getApiEndpointId() ?: return
        val model = preferences?.getModel() ?: return
        val endpoint = if (endpointId.isBlank()) null
            else apiEndpointPreferences?.getApiEndpoint(requireContext(), endpointId)
        if (org.teslasoft.assistant.providers.ServiceTierProvider.supportsServiceTier(endpoint)) {
            val tier = org.teslasoft.assistant.providers.ServiceTier.fromSerialized(
                chatRouting(model, endpointId)?.serviceTier
            )
            dropdownProviderMode?.text = org.teslasoft.assistant.ui.util.ServiceTierSelectorController.label(requireContext(), tier)
            providerTile?.visibility = View.GONE
            btnEditProviderRouting?.visibility = View.VISIBLE
            return
        }
        val mode = chatRouting(model, endpointId)?.routingType
            ?: FavoriteModelObject.ROUTING_AUTOMATIC
        dropdownProviderMode?.text = providerModeLabel(mode)
        refreshProviderRow(model, endpointId, mode)
    }

    /* ------------------------------ Provider (Only mode) ------------------------------ */

    /** The Provider row shows only while the mode is Only, naming the provider
     *  in use so it can be recognized at a glance. */
    private fun refreshProviderRow(model: String, endpointId: String, mode: String) {
        val provider = chatRouting(model, endpointId)?.selectedProvider.orEmpty()
        val show = providerModeTile?.visibility == View.VISIBLE &&
            mode == FavoriteModelObject.ROUTING_ONLY && provider.isNotBlank()
        providerTile?.visibility = if (show) View.VISIBLE else View.GONE
        // One gear at a time: on the Provider row in Only mode, otherwise on
        // the Provider Mode row.
        btnEditProviderRouting?.visibility = if (show) View.GONE else View.VISIBLE
        if (show) {
            dropdownProvider?.text = RecentOnlyProvidersStore.get(requireContext()).displayName(provider)
            dropUnavailableRecents(model, endpointId, provider)
        }
    }

    /** Quietly removes recent providers that OpenRouter's complete provider
     *  list no longer shows for this model. An incomplete or failed lookup
     *  changes nothing, and the provider in use is never removed. */
    private fun dropUnavailableRecents(model: String, endpointId: String, provider: String) {
        if (recentsCheckedForModel == "$endpointId/$model") return
        recentsCheckedForModel = "$endpointId/$model"
        val endpoint = apiEndpointPreferences?.getApiEndpoint(requireContext(), endpointId) ?: return
        val store = RecentOnlyProvidersStore.get(requireContext())
        val availabilityStore = org.teslasoft.assistant.providers.ProviderAvailabilityStore.get(requireContext())
        lifecycleScope.launch {
            val checkStarted = System.nanoTime()
            val available = OnlyProviderAvailabilityClient.availableSlugs(endpoint, model) ?: return@launch
            availabilityStore.remember(endpointId, model, endpoint.host, endpoint.providerDiscoveryPath, available, checkStarted)
            // The provider may have changed while the lookup ran; keep the one
            // in use now, not the one from before.
            val current = chatRouting(model, endpointId)?.selectedProvider ?: provider
            store.dropUnavailable(endpointId, model, current, available)
        }
    }

    /** The routing this chat uses for the model: its own, else the favorite's. */
    private fun chatRouting(model: String, endpointId: String): FavoriteModelObject? {
        // Also called after a network check, when the sheet may be gone.
        val context = context ?: return null
        return ChatModelRouting.effective(context, preferences, endpointId, model)
    }

    /** Lists the model's favorite providers (starred) and then the last five
     *  used. New providers are chosen through the gear. */
    private fun setupProviderDropdown() {
        val dropdown = dropdownProvider ?: return
        dropdown.setOnClickListener {
            val endpointId = preferences?.getApiEndpointId() ?: return@setOnClickListener
            val model = preferences?.getModel() ?: return@setOnClickListener
            val routing = chatRouting(model, endpointId) ?: return@setOnClickListener
            val favorites = routing.favoriteProviders
            val recents = RecentOnlyProvidersStore.get(requireContext())
            val options = RecentOnlyProviders.quickSettingsOptions(
                routing.selectedProvider,
                favorites,
                recents.recents(endpointId, model), routing.ignoredProviders
            )
            if (options.isEmpty()) return@setOnClickListener
            val labels = options.map { slug ->
                val name = recents.displayName(slug)
                if (favorites.any { it.equals(slug, ignoreCase = true) }) {
                    getString(R.string.provider_favorite_option, name)
                } else name
            }
            val current = options.indexOfFirst { it.equals(routing.selectedProvider, ignoreCase = true) }
            AppDropdown.show(dropdown, labels, current) { position ->
                applyOnlyProvider(routing, options[position])
            }
        }
    }

    private fun applyOnlyProvider(original: FavoriteModelObject, slug: String) {
        val prefs = preferences ?: return
        if (prefs.getApiEndpointId() != original.endpointId || prefs.getModel() != original.modelId) return
        val routing = chatRouting(original.modelId, original.endpointId) ?: return
        if (routing.routingType != FavoriteModelObject.ROUTING_ONLY ||
            org.teslasoft.assistant.providers.ProviderRoutingEnforcer.excluded(slug, routing.ignoredProviders) ||
            slug.equals(routing.selectedProvider, ignoreCase = true)) return
        routing.selectedProvider = slug
        ChatModelRouting.useQuickSettings(prefs, routing)
        org.teslasoft.assistant.providers.ChatProviderAutoSwitch.clearNotice(preferences)
        updateListener?.onUpdate()
        refreshProviderModeDisplay()
    }

    private fun onProviderModePicked(mode: String) {
        val endpointId = preferences?.getApiEndpointId() ?: return
        val model = preferences?.getModel() ?: return
        if (model.isBlank()) return
        val favorite = chatRouting(model, endpointId)
        val needsSetup = when (mode) {
            FavoriteModelObject.ROUTING_PREFERRED -> favorite == null || favorite.providerOrder.isEmpty()
            FavoriteModelObject.ROUTING_ONLY -> favorite == null || favorite.selectedProvider.isBlank() ||
                org.teslasoft.assistant.providers.ProviderRoutingEnforcer.excluded(favorite.selectedProvider, favorite.ignoredProviders)
            else -> false
        }
        if (needsSetup) showProviderModeSetupDialog(mode) else applyProviderMode(mode)
    }

    private fun setupApiEndpointDropdown() {
        val dropdown = textHost ?: return
        dropdown.setOnClickListener {
            val endpoints = apiEndpointPreferences?.getApiEndpointsList(requireContext()).orEmpty()
            if (endpoints.isEmpty()) return@setOnClickListener
            val labels = endpoints.map { endpoint ->
                endpoint.label.takeIf(String::isNotBlank) ?: endpoint.host
            }
            val activeId = preferences?.getApiEndpointId().orEmpty()
            val current = endpoints.indexOfFirst { it.id == activeId }.coerceAtLeast(0)
            AppDropdown.show(dropdown, labels, current) { position ->
                val target = endpoints[position]
                if (target.id != preferences?.getApiEndpointId()) chooseModelForEndpoint(target)
            }
        }
    }

    private fun chooseModelForEndpoint(endpoint: ApiEndpointObject) {
        AdvancedModelSelectorDialogFragment.newChatEndpointPicker(chatId, endpoint.id)
            .show(parentFragmentManager, "AdvancedModelSelectorDialogFragment")
    }

    private fun refreshEndpointControls() {
        refreshSamplingControlsFromPreferences()
        refreshProfileActions()
        updateListener?.onUpdate()
        refreshProviderModeTile()
        setupReasoningTile()
    }

    private fun openSelectedApiEndpointEditor() {
        val endpointId = preferences?.getApiEndpointId().orEmpty()
        val endpoints = apiEndpointPreferences?.getApiEndpointsList(requireContext()).orEmpty()
        val position = endpoints.indexOfFirst { it.id == endpointId }
        if (position < 0) return
        apiEndpointEditorLauncher.launch(
            Intent(requireContext(), ApiEndpointEditorActivity::class.java)
                .putExtra("position", position)
                .putExtra("id", endpointId)
        )
    }

    /** A mode picked here affects this conversation until Save Profile. */
    private fun applyProviderMode(mode: String) {
        val endpointId = preferences?.getApiEndpointId() ?: return
        val model = preferences?.getModel() ?: return
        if (model.isBlank()) return
        val routing = ChatModelRouting.configured(requireContext(), preferences, endpointId, model)?.copy()
            ?: FavoriteModelObject(model, endpointId)
        if (routing.routingType != mode) {
            routing.routingType = mode
            preferences?.let { ChatModelRouting.useQuickSettings(it, routing) }
            org.teslasoft.assistant.providers.ChatProviderAutoSwitch.clearNotice(preferences)
        }
        updateListener?.onUpdate()
        refreshProviderModeDisplay()
    }

    /** Preferred/Only picked but not set up yet: confirm before leaving Quick
     *  Settings. Set up opens the Choose Provider screen for the active model
     *  with the chosen mode preselected; Cancel or dismiss reverts the dropdown
     *  to the stored mode. */
    private fun showProviderModeSetupDialog(mode: String) {
        var launched = false
        val dialog = MaterialAlertDialogBuilder(requireContext(), R.style.App_MaterialAlertDialog)
            .setTitle(R.string.provider_mode_setup_title)
            .setMessage(R.string.provider_mode_setup_message)
            .setPositiveButton(R.string.provider_mode_setup_confirm) { _, _ ->
                val endpointId = preferences?.getApiEndpointId() ?: return@setPositiveButton
                val model = preferences?.getModel() ?: return@setPositiveButton
                val prefs = apiEndpointPreferences ?: return@setPositiveButton
                val favPrefs = favoriteModelsPreferences ?: return@setPositiveButton
                FavoriteRoutingActions.buildRoutingIntent(requireContext(), prefs, favPrefs, model, endpointId, mode, keepRoutingOnModelChange = true, chatId = chatId)?.let {
                    launched = true
                    editChatRouting(it, mode)
                }
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .create()
        dialog.setOnDismissListener { if (!launched) refreshProviderModeDisplay() }
        dialog.show()
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)

        dispatchQuickSettingsDismissal(updateListener, chatId, shouldForceUpdate, companionPicked)
    }

    fun setOnUpdateListener(listener: OnUpdateListener) {
        updateListener = listener
    }

    override fun onResume() {
        super.onResume()
        // Coming back from the gear (entries editor) or the persona screen may
        // have changed books, links, or names — rebuild the checklist.
        if (lorebookCheckList != null) renderLoreBookList()
        // Model Settings (opened from the model picker) may have saved new
        // parameters, thinking level, or service tier for this chat's model;
        // refresh the sheet so it never shows stale values on return.
        refreshSamplingControlsFromPreferences()
        refreshProviderModeTile()
        setupReasoningTile()
        refreshProfileActions()
        view?.let { root -> preferences?.let { prefs ->
            org.teslasoft.assistant.ui.chat.setup.ExperimentalQuickSettings.bind(this, root, prefs, chatId) {
                shouldForceUpdate = true
                textModel?.text = prefs.getModel().ifBlank { getString(R.string.label_tap_to_set) }
                apiEndpoint = apiEndpointPreferences?.getApiEndpoint(requireContext(), prefs.getApiEndpointId())
                apiEndpoint?.let { endpoint -> textHost?.text = endpoint.label.ifBlank { endpoint.host } }
                refreshProfileActions()
                refreshSamplingControlsFromPreferences()
                switchStreaming?.isChecked = prefs.getStreaming()
                refreshProviderModeTile()
                setupReasoningTile()
                updateListener?.onUpdate()
            }
        } }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        return inflater.inflate(R.layout.fragment_quick_settings, container, false)
    }

    @SuppressLint("SetTextI18n")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        chatId = requireArguments().getString("chatId")!!
        preferences = Preferences.getPreferences(requireContext(), chatId)
        apiEndpointPreferences = ApiEndpointPreferences.getApiEndpointPreferences(requireContext())
        apiEndpoint = apiEndpointPreferences?.getApiEndpoint(requireContext(), preferences?.getApiEndpointId()!!)
        logitBiasConfigPreferences = LogitBiasConfigPreferences.getLogitBiasConfigPreferences(requireContext())
        favoriteModelsPreferences = FavoriteModelsPreferences.getPreferences(requireContext())
        personaPreferences = PersonaPreferences.getPersonaPreferences(requireContext())
        activationPromptPreferences = ActivationPromptPreferences.getActivationPromptPreferences(requireContext())
        systemPromptsPreferences = SystemPromptsPreferences.getSystemPromptsPreferences(requireContext())

        btnSelectModel = view.findViewById(R.id.btn_select_model)
        btnEditModelProfile = view.findViewById(R.id.btn_edit_model_profile)
        providerModeTile = view.findViewById(R.id.provider_mode_tile)
        textProviderLabel = view.findViewById(R.id.text_provider_label)
        dropdownProviderMode = view.findViewById(R.id.dropdown_provider_mode)
        btnEditProviderRouting = view.findViewById(R.id.btn_edit_provider_routing)
        providerTile = view.findViewById(R.id.provider_tile)
        btnEditProviderRoutingOnly = view.findViewById(R.id.btn_edit_provider_routing_only)
        dropdownProvider = view.findViewById(R.id.dropdown_provider)
        btnSelectSystemPrompt = view.findViewById(R.id.btn_select_system_prompt)
        textSystemPrompt = view.findViewById(R.id.text_system_prompt)
        rowReasoning = view.findViewById(R.id.row_reasoning)
        textReasoningEffort = view.findViewById(R.id.text_reasoning_effort)
        btnSelectLogitBias = view.findViewById(R.id.btn_set_logit_biases)
        btnEditApiEndpoint = view.findViewById(R.id.btn_edit_api_endpoint)
        textPersona = view.findViewById(R.id.text_persona)
        textGlamour = view.findViewById(R.id.text_glamour)
        textActivation = view.findViewById(R.id.text_activation)
        btnEditPersona = view.findViewById(R.id.btn_edit_persona)
        btnEditGlamour = view.findViewById(R.id.btn_edit_glamour)
        btnEditActivation = view.findViewById(R.id.btn_edit_activation)
        btnEditSystemPrompt = view.findViewById(R.id.btn_edit_system_prompt)
        lorebookCheckList = view.findViewById(R.id.lorebook_check_list)
        btnAddLoreBook = view.findViewById(R.id.btn_add_lorebook)
        switchStreaming = view.findViewById(R.id.switch_streaming)

        temperatureSeekbar = view.findViewById(R.id.temperature_slider)
        frequencyPenaltySeekbar = view.findViewById(R.id.frequency_penalty_slider)
        presencePenaltySeekbar = view.findViewById(R.id.presence_penalty_slider)
        topPSeekbar = view.findViewById(R.id.top_p_slider)
        fieldSeed = view.findViewById(R.id.field_seed)

        // Memory system (Phase 2): per-chat injection switch + reversible
        // Archive pause. The durable bookmark hides a paused chat without
        // consuming its already-queued or subsequently captured turns.
        switchChatMemory = view.findViewById(R.id.switch_chat_memory)
        switchChatExcluded = view.findViewById(R.id.switch_chat_excluded)
        textChatWorld = view.findViewById(R.id.text_chat_world)
        textChatCampaign = view.findViewById(R.id.text_chat_campaign)
        textChatRoleplayCharacter = view.findViewById(R.id.text_chat_roleplay_character)
        textChatProject = view.findViewById(R.id.text_chat_project)
        rowChatModelRules = view.findViewById(R.id.row_chat_model_rules)
        switchChatModelRules = view.findViewById(R.id.switch_chat_model_rules)
        cardSummarizer = view.findViewById(R.id.card_summarizer)
        rowSummarizerWindow = view.findViewById(R.id.row_summarizer_window)
        switchUseSummarizer = view.findViewById(R.id.switch_use_summarizer)
        fieldSummarizerWindow = view.findViewById(R.id.field_summarizer_window)
        summarizerPromptRows = listOf(
            SummarizerPromptRow(
                SummarizerPromptSets.Kind.SUMMARY,
                view.findViewById(R.id.row_summary_prompt),
                view.findViewById(R.id.text_summary_prompt),
                view.findViewById(R.id.plain_summary_prompt),
                view.findViewById(R.id.btn_edit_summary_prompt)
            ),
            SummarizerPromptRow(
                SummarizerPromptSets.Kind.COMPACTION,
                view.findViewById(R.id.row_compaction_prompt),
                view.findViewById(R.id.text_compaction_prompt),
                view.findViewById(R.id.plain_compaction_prompt),
                view.findViewById(R.id.btn_edit_compaction_prompt)
            ),
            SummarizerPromptRow(
                SummarizerPromptSets.Kind.IMAGE,
                view.findViewById(R.id.row_image_prompt),
                view.findViewById(R.id.text_image_prompt),
                view.findViewById(R.id.plain_image_prompt),
                view.findViewById(R.id.btn_edit_image_prompt)
            )
        )
        setupModelRulesRow()
        setupSummarizerControls()
        // This chat only: starts from the Settings default, never changes it.
        switchChatAlwaysSpeak = view.findViewById(R.id.switch_chat_always_speak)
        switchChatAlwaysSpeak?.isChecked = preferences?.getChatAlwaysSpeak() ?: false
        switchChatAlwaysSpeak?.setOnCheckedChangeListener { _, checked ->
            preferences?.setChatAlwaysSpeak(checked)
        }
        // This chat only; every chat starts with it off.
        view.findViewById<MaterialSwitch>(R.id.switch_chat_experimental_mode)?.apply {
            isChecked = preferences?.getChatExperimentalMode() ?: false
            setOnCheckedChangeListener { _, checked ->
                preferences?.setChatExperimentalMode(checked)
                updateListener?.onUpdate()
            }
        }
        switchChatMemory?.isChecked = preferences?.getChatMemoryEnabled() ?: true
        // "Archive this chat": positive framing. Checked = archive (capture on).
        // The stored pref is still "excluded" (the inverse), so flip both ways.
        switchChatExcluded?.isChecked = !(preferences?.isChatExcludedFromMemory() ?: false)
        switchChatMemory?.setOnCheckedChangeListener { _, checked ->
            preferences?.setChatMemoryEnabled(checked)
        }
        switchChatLoreBooks = view.findViewById(R.id.switch_chat_lorebooks)
        switchChatLoreBooks?.isChecked = preferences?.getChatLoreBooksEnabled() ?: true
        switchChatLoreBooks?.setOnCheckedChangeListener { _, checked ->
            preferences?.setChatLoreBooksEnabled(checked)
            renderLoreBookList()
        }
        btnAddLoreBook?.setOnClickListener { openAddLoreBooksPicker() }
        switchChatExcluded?.setOnCheckedChangeListener { _, archive ->
            // The Memory Scanner reads this setting from the chat itself when
            // it selects chats (Stage 6A); nothing else needs updating.
            preferences?.setChatArchiveEnabled(archive)
        }
        setupMemorySceneRows()
        bindProfileActions(view)
        textModel = view.findViewById(R.id.text_model)
        textHost = view.findViewById(R.id.text_host)
        textLogitBiasesConfig = view.findViewById(R.id.text_logit_biases_config)

        textHost?.text = if (apiEndpoint?.label != "") apiEndpoint?.label ?: getString(R.string.label_tap_to_set) else getString(R.string.label_tap_to_set)
        updatePersonaLabel(preferences?.getPersonaId() ?: "")
        updateActivationLabel(preferences?.getActivationPromptId() ?: "")
        // Glamour (user persona) tile: label shows None until the store read
        // returns and fills cachedUserPersonas for the dropdown.
        updateGlamourLabel()
        loadUserPersonasForGlamour()
        // Fold any pre-library system message into the library so the label names
        // it, then show the effective (chosen or top) prompt's title.
        preferences?.let { systemPromptsPreferences?.migrateExistingSystemMessage(it) }
        updateSystemPromptLabel()
        renderLoreBookList()
        textLogitBiasesConfig?.text = if (preferences?.getLogitBiasesConfigId() != "") {
            logitBiasConfigPreferences?.getConfigById(preferences?.getLogitBiasesConfigId()!!)?.get("label") ?: getString(R.string.label_tap_to_set)
        } else {
            getString(R.string.label_tap_to_set)
        }

        temperatureSeekbar?.configure(
            SamplingParameterSpec.TEMPERATURE,
            preferences?.getTemperature() ?: ApiEndpointObject.DEFAULT_TEMPERATURE
        ) { preferences?.setTemperature(it) }
        topPSeekbar?.configure(
            SamplingParameterSpec.TOP_P,
            preferences?.getTopP() ?: ApiEndpointObject.DEFAULT_TOP_P
        ) { preferences?.setTopP(it) }
        frequencyPenaltySeekbar?.configure(
            SamplingParameterSpec.FREQUENCY_PENALTY,
            preferences?.getFrequencyPenalty() ?: ApiEndpointObject.DEFAULT_FREQUENCY_PENALTY
        ) { preferences?.setFrequencyPenalty(it) }
        presencePenaltySeekbar?.configure(
            SamplingParameterSpec.PRESENCE_PENALTY,
            preferences?.getPresencePenalty() ?: ApiEndpointObject.DEFAULT_PRESENCE_PENALTY
        ) { preferences?.setPresencePenalty(it) }
        fieldSeed?.setText(preferences?.getSeed())
        switchStreaming?.isChecked = preferences?.getStreaming() ?: true
        switchStreaming?.setOnCheckedChangeListener { _, checked ->
            preferences?.let { if (it.getStreaming() != checked) it.setStreaming(checked) }
        }

        val model = preferences?.getModel().orEmpty()
        textModel?.text = model.ifBlank { getString(R.string.label_tap_to_set) }

        parentFragmentManager.setFragmentResultListener(
            AdvancedModelSelectorDialogFragment.CHAT_SELECTION_RESULT, viewLifecycleOwner
        ) { _, result ->
            val selectedModel = result.getString(AdvancedModelSelectorDialogFragment.SELECTED_MODEL).orEmpty()
            val endpointId = result.getString(AdvancedModelSelectorDialogFragment.SELECTED_ENDPOINT).orEmpty()
            if (selectedModel.isNotBlank() && endpointId.isNotBlank()) {
                applyPickerSelection(selectedModel, endpointId)
            }
        }
        btnSelectModel?.setOnClickListener {
            AdvancedModelSelectorDialogFragment.newChatModelPickerInstance(
                preferences?.getModel().orEmpty(), chatId
            ).show(parentFragmentManager, "AdvancedModelSelectorDialogFragment")
        }
        btnEditModelProfile?.setOnClickListener {
            val endpointId = preferences?.getApiEndpointId().orEmpty()
            val selectedModel = preferences?.getModel().orEmpty()
            if (endpointId.isBlank() || selectedModel.isBlank()) return@setOnClickListener
            modelProfileLauncher.launch(
                org.teslasoft.assistant.ui.activities.FavoriteModelProfileActivity.createIntent(
                    requireContext(),
                    selectedModel,
                    endpointId,
                    chatId
                )
            )
        }

        val openProviderRouting = View.OnClickListener {
            val endpointId = preferences?.getApiEndpointId() ?: return@OnClickListener
            val selectedModel = preferences?.getModel() ?: return@OnClickListener
            if (selectedModel.isBlank()) return@OnClickListener
            val endpointPrefs = apiEndpointPreferences ?: return@OnClickListener
            val favoritePrefs = favoriteModelsPreferences ?: return@OnClickListener
            FavoriteRoutingActions.buildRoutingIntent(
                requireContext(),
                endpointPrefs,
                favoritePrefs,
                selectedModel,
                endpointId,
                chatId = chatId
            )?.let { editChatRouting(it) }
        }
        btnEditProviderRouting?.setOnClickListener(openProviderRouting)
        btnEditProviderRoutingOnly?.setOnClickListener(openProviderRouting)

        setupProviderModeDropdown()
        setupProviderDropdown()
        refreshProviderModeTile()

        // System Prompt tile: the value is an inline dropdown of saved prompts;
        // the edit button opens the library. NOTE: a "None" (send no system
        // prompt) isn't offered here yet - the prompt library always keeps the
        // selected-or-first prompt effective, so a real None needs a small
        // per-chat mechanism that doesn't exist; deferred rather than guessed.
        textSystemPrompt?.setOnClickListener { showSystemPromptDropdown(it) }
        setupReasoningTile()
        btnEditSystemPrompt?.setOnClickListener {
            managerRefreshLauncher.launch(Intent(requireContext(), SystemPromptsListActivity::class.java))
        }

        fieldSeed?.addTextChangedListener { text ->
            val value = text?.toString().orEmpty().trim()
            if (value.isEmpty() || value.toIntOrNull() != null) {
                preferences?.setSeed(value)
            }
        }

        btnSelectLogitBias?.setOnClickListener {
            logitBiasesActivityResultLauncher.launch(Intent(requireContext(), LogitBiasConfigListActivity::class.java))
        }

        setupApiEndpointDropdown()
        btnEditApiEndpoint?.setOnClickListener { openSelectedApiEndpointEditor() }

        // Companion / Glamour / Activation tiles (owner ruling, July 21 2026):
        // the value is an inline dropdown; the edit button opens that category's
        // manager. Companion has no None (a chat always has one); Glamour and
        // Activation include None.
        textPersona?.setOnClickListener { showCompanionDropdown(it) }
        btnEditPersona?.setOnClickListener {
            val activeId = preferences?.getPersonaId() ?: ""
            val activePersona = if (activeId != "") personaPreferences?.getPersona(activeId) else null
            if (activePersona != null) {
                editActivePersonaLauncher.launch(EditPersonaActivity.createIntent(requireContext(), activePersona, 0))
            } else {
                // No active companion to edit directly (shouldn't normally
                // happen - a chat always has one) - fall back to the manager.
                managerRefreshLauncher.launch(Intent(requireContext(), PersonasListActivity::class.java))
            }
        }

        textGlamour?.setOnClickListener { showGlamourDropdown(it) }
        btnEditGlamour?.setOnClickListener {
            managerRefreshLauncher.launch(Intent(requireContext(), MemoryUserPersonasActivity::class.java))
        }

        textActivation?.setOnClickListener { showActivationDropdown(it) }
        btnEditActivation?.setOnClickListener {
            managerRefreshLauncher.launch(Intent(requireContext(), ActivationPromptsListActivity::class.java))
        }

        refreshProfileActions()
    }

    /* ------------------------------ memory scene (Phase 4) ------------------------------ */

    /** Roleplay context is independent of Use Saved Memories. The rows remain
     * available at all times; a provisioned store supplies their current lists. */
    private fun setupMemorySceneRows() {
        updateChatWorldLabel()
        updateChatCampaignLabel()
        updateChatRoleplayCharacterLabel()
        updateChatProjectLabel()

        textChatWorld?.setOnClickListener { showWorldPicker() }
        textChatCampaign?.setOnClickListener { showCampaignPicker() }
        textChatRoleplayCharacter?.setOnClickListener { showRoleplayCharacterPicker() }
        textChatProject?.setOnClickListener { showProjectPicker() }

        if (MemoryStore.isProvisioned(requireContext())) loadMemorySceneLists()
    }

    private fun loadMemorySceneLists() {
        val appContext = context?.applicationContext ?: return
        Thread {
            try {
                val store = MemoryStore.getInstance(appContext)
                val worlds = store.getActiveWorlds()
                val campaigns = store.getActiveCampaigns()
                // Only characters played by the user belong here — companion-played
                // characters are the Storyteller/companion's own cast, not a chat scene pick.
                val roleplayCharacters = store.getActiveRoleplayCharacters().filter { it.playedBy == "user" }
                val projects = store.getActiveProjects()
                val allWorldNames = store.getAllWorlds().associate { it.worldId to it.name }
                val allCharacterNames = store.getAllRoleplayCharacters()
                    .associate { it.roleplayCharacterId to it.name }
                activity?.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    cachedWorlds = worlds
                    cachedCampaigns = campaigns
                    cachedRoleplayCharacters = roleplayCharacters
                    cachedProjects = projects
                    worldNames = allWorldNames
                    roleplayCharacterNames = allCharacterNames
                    updateChatWorldLabel()
                    updateChatCampaignLabel()
                    updateChatRoleplayCharacterLabel()
                    updateChatProjectLabel()
                }
            } catch (_: Exception) { /* the rows keep working, just empty until the store is reachable */ }
        }.start()
    }

    /** The chat's selected campaign, resolved from the active-campaign cache. */
    private fun selectedCampaign(): CampaignRecord? {
        val id = preferences?.getChatCampaignId().orEmpty()
        if (id.isEmpty()) return null
        return cachedCampaigns.firstOrNull { it.campaignId == id }
    }

    private fun updateChatWorldLabel() {
        // While a campaign is selected the world slot displays the CAMPAIGN's
        // world — auto-filled from its links, visibly (spec §2/§8b).
        val campaignWorldId = selectedCampaign()?.worldId
        if (campaignWorldId != null) {
            // §5: a campaign link to a gone world says so — never a fake "None".
            textChatWorld?.text = worldNames[campaignWorldId] ?: getString(R.string.rp_ref_deleted)
            return
        }
        val id = preferences?.getChatWorldId().orEmpty()
        textChatWorld?.text = if (id.isEmpty()) {
            getString(R.string.label_world_none)
        } else {
            cachedWorlds.firstOrNull { it.worldId == id }?.name ?: getString(R.string.label_world_none)
        }
    }

    private fun updateChatCampaignLabel() {
        val id = preferences?.getChatCampaignId().orEmpty()
        textChatCampaign?.text = if (id.isEmpty()) {
            getString(R.string.label_campaign_none)
        } else {
            cachedCampaigns.firstOrNull { it.campaignId == id }?.name ?: getString(R.string.label_campaign_none)
        }
    }

    // Stage 3.0 (owner_approved_rules §3/§12 rev 3): selecting a campaign is
    // the explicit "this chat is inside that playthrough" signal the retrieval
    // engine reads — campaign memories join, and the campaign's GM companion
    // defines the narrator path for companion memories in roleplay.
    private fun showCampaignPicker() {
        val dropdown = textChatCampaign ?: return
        val ids = listOf("") + cachedCampaigns.map { it.campaignId }
        val labels = listOf(getString(R.string.label_campaign_none)) + cachedCampaigns.map { it.name }
        val current = ids.indexOf(preferences?.getChatCampaignId().orEmpty()).coerceAtLeast(0)

        AppDropdown.show(dropdown, labels, current) { which ->
            preferences?.setChatCampaignId(ids[which])
            updateChatCampaignLabel()
            // Auto-fill the world/character slots from the campaign's links,
            // visibly (3.6c, spec §2/§8b).
            updateChatWorldLabel()
            updateChatRoleplayCharacterLabel()
        }
    }

    private fun updateChatRoleplayCharacterLabel() {
        // A campaign's character fills the slot as a display (spec §2/§8b).
        val campaignCharacterId = selectedCampaign()?.roleplayCharacterId
        if (campaignCharacterId != null) {
            // §5: a campaign link to a gone character says so.
            textChatRoleplayCharacter?.text =
                roleplayCharacterNames[campaignCharacterId] ?: getString(R.string.rp_ref_deleted)
            return
        }
        val id = preferences?.getChatRoleplayCharacterId().orEmpty()
        textChatRoleplayCharacter?.text = if (id.isEmpty()) {
            getString(R.string.label_roleplay_character_none)
        } else {
            cachedRoleplayCharacters.firstOrNull { it.roleplayCharacterId == id }?.name
                ?: getString(R.string.label_roleplay_character_none)
        }
    }

    private fun updateChatProjectLabel() {
        val id = preferences?.getChatProjectId().orEmpty()
        textChatProject?.text = if (id.isEmpty()) {
            getString(R.string.label_project_none)
        } else {
            cachedProjects.firstOrNull { it.projectId == id }?.name ?: getString(R.string.label_project_none)
        }
    }

    // §4 rev 3 (Stage 3.5): selecting a project BOOSTS its memories in
    // ranking; with none selected, project memories still retrieve on
    // relevance in ordinary chats. Never an eligibility gate.
    private fun showProjectPicker() {
        val dropdown = textChatProject ?: return
        val ids = listOf("") + cachedProjects.map { it.projectId }
        val labels = listOf(getString(R.string.label_project_none)) + cachedProjects.map { it.name }
        val current = ids.indexOf(preferences?.getChatProjectId().orEmpty()).coerceAtLeast(0)

        AppDropdown.show(dropdown, labels, current) { which ->
            preferences?.setChatProjectId(ids[which])
            updateChatProjectLabel()
        }
    }

    /* ------------------------------ conversation summarizer ------------------------------ */

    /**
     * Decision 3: "Use Summarizer" turns the summarizer on or off for this
     * chat (turning it off IS the pause action). When on, the "Complete
     * Messages" number box appears, prefilled from the Summarizer Settings
     * default; changing it affects only this chat. The whole card is hidden
     * until a summarizer endpoint/model is configured (decision 8).
     */
    private fun setupSummarizerControls() {
        val configured = try {
            org.teslasoft.assistant.util.summarizer.SummarizerController.isConfigured(requireContext())
        } catch (_: Exception) {
            false
        }
        cardSummarizer?.visibility = if (configured) View.VISIBLE else View.GONE
        summarizerPromptRows.forEach { it.row.visibility = if (configured) View.VISIBLE else View.GONE }
        if (!configured) return
        setupSummarizerPromptRows()

        val on = preferences?.getChatUseSummarizer() == true
        switchUseSummarizer?.isChecked = on
        rowSummarizerWindow?.visibility = if (on) View.VISIBLE else View.GONE
        setSummarizerWindowFieldText(preferences?.getChatSummarizerWindow()?.toString() ?: "")

        switchUseSummarizer?.setOnCheckedChangeListener { _, checked ->
            preferences?.setChatUseSummarizer(checked)
            if (checked) {
                preferences?.setSummarizerCatchUpPending(true)
            } else {
                org.teslasoft.assistant.util.summarizer.SummarizerControllerRegistry
                    .cancel(arguments?.getString("chatId").orEmpty())
            }
            rowSummarizerWindow?.visibility = if (checked) View.VISIBLE else View.GONE
            if (checked) {
                setSummarizerWindowFieldText(preferences?.getChatSummarizerWindow()?.toString() ?: "")
            }
            // The chat screen re-reads the toggle, refreshes its icons, and
            // runs catch-up (or cancels an in-flight fold-in) on reload.
            shouldForceUpdate = true
        }

        fieldSummarizerWindow?.addTextChangedListener { text ->
            if (suppressSummarizerWindowWatcher) return@addTextChangedListener
            val parsed = text?.toString()?.trim()?.toIntOrNull()
            if (parsed != null && parsed >= 1) {
                preferences?.setChatSummarizerWindow(parsed)
                shouldForceUpdate = true
            }
        }
    }

    private fun setupSummarizerPromptRows() {
        for (promptRow in summarizerPromptRows) {
            promptRow.value.setOnClickListener { onSummarizerPromptTapped(promptRow) }
            promptRow.plainValue.setOnClickListener { openSummarizerPrompts(promptRow.kind) }
            promptRow.gear.setOnClickListener { openSummarizerPrompts(promptRow.kind) }
        }
        refreshSummarizerPromptRows()
    }

    /** The collection's prompts and the index this chat screen uses. */
    private fun summarizerPromptChoices(
        kind: SummarizerPromptSets.Kind
    ): Pair<List<CompanionPromptVariant>, Int> {
        val prefs = preferences ?: return emptyList<CompanionPromptVariant>() to 0
        val variants = SummarizerPromptSets.load(prefs, kind)
        val index = SummarizerPromptSets.selectedIndex(
            variants,
            SummarizerPromptSession.chosenId(chatId, kind)
        )
        return variants to index
    }

    private fun refreshSummarizerPromptRows() {
        for (promptRow in summarizerPromptRows) {
            val (variants, index) = summarizerPromptChoices(promptRow.kind)
            val name = variants.getOrNull(index)?.name.orEmpty()
            val single = variants.size <= 1
            promptRow.value.text = name
            promptRow.plainValue.text = name
            promptRow.value.visibility = if (single) View.GONE else View.VISIBLE
            promptRow.plainValue.visibility = if (single) View.VISIBLE else View.GONE
        }
    }

    /** More than one prompt: an inline dropdown that changes only this chat
     *  screen's choice. A single prompt shows as plain text that opens the
     *  prompt editor instead. */
    private fun onSummarizerPromptTapped(promptRow: SummarizerPromptRow) {
        val (variants, index) = summarizerPromptChoices(promptRow.kind)
        if (variants.size <= 1) {
            openSummarizerPrompts(promptRow.kind)
            return
        }
        AppDropdown.show(promptRow.value, variants.map { it.name }, index) { picked ->
            SummarizerPromptSession.choose(chatId, promptRow.kind, variants[picked].id)
            refreshSummarizerPromptRows()
        }
    }

    private fun openSummarizerPrompts(kind: SummarizerPromptSets.Kind) {
        val (variants, index) = summarizerPromptChoices(kind)
        summarizerPromptsLauncher.launch(
            SummarizerPromptsActivity.createIntent(requireContext(), kind, variants.getOrNull(index)?.id)
        )
    }

    private fun setSummarizerWindowFieldText(text: String) {
        suppressSummarizerWindowWatcher = true
        fieldSummarizerWindow?.setText(text)
        fieldSummarizerWindow?.setSelection(text.length)
        suppressSummarizerWindowWatcher = false
    }

    /* ------------------------------ model rules (Stage 4, §11) ------------------------------ */

    /**
     * The per-chat "Apply Model Rules" toggle (§11 Revision 6). Unlike the
     * scene rows it is not gated on the full memory engine — model rules are
     * their own prompt layer at any tier. Follows the global "Automatically
     * Apply Model Rules" default (on); flipping it overrides for this chat.
     */
    private fun setupModelRulesRow() {
        switchChatModelRules?.isChecked = preferences?.getChatApplyModelRules() ?: true
        switchChatModelRules?.setOnCheckedChangeListener { _, checked ->
            preferences?.setChatApplyModelRules(checked)
        }
    }

    private fun showWorldPicker() {
        val dropdown = textChatWorld ?: return
        // 3.6c (spec §2/§8b): while a campaign is selected there is no
        // per-chat world override — the slot is the campaign's fact. Picking
        // a different world asks the owner-worded continue-in-new-world
        // question and, on confirm, edits the campaign itself.
        val campaign = selectedCampaign()
        if (campaign != null) {
            val ids = cachedWorlds.map { it.worldId }
            val labels = cachedWorlds.map { it.name }
            if (ids.isEmpty()) return
            AppDropdown.show(dropdown, labels, ids.indexOf(campaign.worldId)) { which ->
                val picked = ids[which]
                if (picked != campaign.worldId) confirmWorldMove(campaign, picked)
            }
            return
        }

        val ids = listOf("") + cachedWorlds.map { it.worldId }
        val labels = listOf(getString(R.string.label_world_none)) + cachedWorlds.map { it.name }
        val current = ids.indexOf(preferences?.getChatWorldId().orEmpty()).coerceAtLeast(0)

        AppDropdown.show(dropdown, labels, current) { which ->
            preferences?.setChatWorldId(ids[which])
            updateChatWorldLabel()
        }
    }

    /** The owner-worded 3.6c dialog (spec §8b): optional "what happened?"
     *  reason, and the prompted choice of whether the move is told to the AI
     *  every turn (by updating the campaign's Active Scene). */
    private fun confirmWorldMove(campaign: CampaignRecord, newWorldId: String) {
        val ctx = context ?: return
        val reasonInput = TextInputEditText(ctx).apply {
            hint = getString(R.string.rp_continue_reason_hint)
        }
        val sceneBox = MaterialCheckBox(ctx).apply {
            text = getString(R.string.rp_continue_scene_check)
            isChecked = true
        }
        val pad = (20 * resources.displayMetrics.density).toInt()
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, 0, pad, 0)
            addView(reasonInput)
            addView(sceneBox)
        }
        MaterialAlertDialogBuilder(ctx, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.rp_continue_title)
            .setMessage(R.string.rp_continue_msg)
            .setView(container)
            .setPositiveButton(R.string.btn_ok) { _, _ ->
                applyWorldMove(
                    campaign, newWorldId,
                    reasonInput.text?.toString()?.trim().orEmpty(),
                    sceneBox.isChecked
                )
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> }
            .show()
    }

    /** The user just confirmed the dialog, so this is an explicit user edit —
     *  the no-mid-conversation-writes law is satisfied (spec §2/§8b). The
     *  permanent history note is a Plot Ledger entry ON the campaign card
     *  (started in X → moved to Y → …), per the owner's ruling. */
    private fun applyWorldMove(campaign: CampaignRecord, newWorldId: String, reason: String, updateScene: Boolean) {
        val appContext = context?.applicationContext ?: return
        val newName = worldNames[newWorldId] ?: newWorldId
        val oldName = campaign.worldId?.let { worldNames[it] }
        Thread {
            try {
                val store = MemoryStore.getInstance(appContext)
                val descParts = ArrayList<String>()
                if (oldName != null) descParts.add(appContext.getString(R.string.rp_move_ledger_from, oldName))
                if (reason.isNotEmpty()) descParts.add(reason)
                store.upsertCardEntry(
                    CardEntryRecord(
                        entryId = MemoryStore.newId("ce-"),
                        cardType = CardType.CAMPAIGN,
                        cardId = campaign.campaignId,
                        section = CardSections.PLOT_LEDGER,
                        // The owner's progression reads "started in X → moved
                        // to Y → …": the campaign's first world is a start,
                        // every later change a move.
                        name = if (oldName == null) {
                            appContext.getString(R.string.rp_move_ledger_started_title, newName)
                        } else {
                            appContext.getString(R.string.rp_move_ledger_title, newName)
                        },
                        description = descParts.joinToString(" ").ifEmpty { null },
                        createdAt = MemoryStore.nowIso()
                    )
                )
                store.upsertCampaign(
                    campaign.copy(
                        worldId = newWorldId,
                        // The prompted "send to the AI every turn" choice: the
                        // Active Scene is the bookmark line that already rides
                        // every message.
                        activeScene = if (updateScene) {
                            if (reason.isNotEmpty()) appContext.getString(R.string.rp_scene_fmt, newName, reason)
                            else newName
                        } else campaign.activeScene
                    )
                )
                activity?.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    loadMemorySceneLists()
                }
            } catch (e: Exception) {
                activity?.runOnUiThread {
                    if (!isAdded) return@runOnUiThread
                    // A failed move must be READABLE — dialog, not toast
                    // (owner ruling, spec §8b).
                    MaterialAlertDialogBuilder(requireContext(), R.style.App_MaterialAlertDialog)
                        .setMessage(getString(R.string.memory_operation_failed, e.message ?: e.javaClass.simpleName))
                        .setPositiveButton(R.string.btn_ok) { _, _ -> }
                        .show()
                }
            }
        }.start()
    }

    private fun showRoleplayCharacterPicker() {
        // 3.6c (spec §8b): a campaign's character is not changeable from the
        // chat — the owner-worded explanation shows as a DIALOG (readable),
        // never a toast.
        if (selectedCampaign()?.roleplayCharacterId != null) {
            MaterialAlertDialogBuilder(requireContext(), R.style.App_MaterialAlertDialog)
                .setMessage(R.string.rp_character_locked_msg)
                .setPositiveButton(R.string.btn_ok) { _, _ -> }
                .show()
            return
        }

        val dropdown = textChatRoleplayCharacter ?: return
        val ids = listOf("") + cachedRoleplayCharacters.map { it.roleplayCharacterId }
        val labels = listOf(getString(R.string.label_roleplay_character_none)) + cachedRoleplayCharacters.map { it.name }
        val current = ids.indexOf(preferences?.getChatRoleplayCharacterId().orEmpty()).coerceAtLeast(0)

        AppDropdown.show(dropdown, labels, current) { which ->
            preferences?.setChatRoleplayCharacterId(ids[which])
            updateChatRoleplayCharacterLabel()
        }
    }

    /** Apply the just-selected model's saved parameters against the chat's own
     *  active endpoint, then refresh the visible controls to match. */
    private fun applyFavoriteParametersForCurrentModel(model: String) {
        val prefs = preferences ?: return
        if (!isAdded) return
        FavoriteModelParameters.applyToChat(requireContext(), prefs, model, prefs.getApiEndpointId())
        refreshSamplingControlsFromPreferences()
    }

    /** Re-seed the streaming toggle and the four sampling controls from the
     *  chat's stored values. Used after a model selection applied a favorite's
     *  saved parameters, so the open sheet shows the new values instead of a
     *  stale slider position that a later drag would write back. */
    private fun refreshSamplingControlsFromPreferences() {
        val prefs = preferences ?: return
        temperatureSeekbar?.configure(
            SamplingParameterSpec.TEMPERATURE, prefs.getTemperature()
        ) { prefs.setTemperature(it) }
        topPSeekbar?.configure(
            SamplingParameterSpec.TOP_P, prefs.getTopP()
        ) { prefs.setTopP(it) }
        frequencyPenaltySeekbar?.configure(
            SamplingParameterSpec.FREQUENCY_PENALTY, prefs.getFrequencyPenalty()
        ) { prefs.setFrequencyPenalty(it) }
        presencePenaltySeekbar?.configure(
            SamplingParameterSpec.PRESENCE_PENALTY, prefs.getPresencePenalty()
        ) { prefs.setPresencePenalty(it) }
        switchStreaming?.isChecked = prefs.getStreaming()
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        return BottomSheetDialog(requireContext(), R.style.ThemeOverlay_App_BottomSheetDialog)
    }

    interface OnUpdateListener {
        fun onUpdate()
        fun onForceUpdate()
        fun onCompanionPicked(sourceChatId: String) = onForceUpdate()
    }
}

/** A second setting that needs a rebuild always wins, regardless of edit order. */
internal fun dispatchQuickSettingsDismissal(
    listener: QuickSettingsBottomSheetDialogFragment.OnUpdateListener?,
    chatId: String,
    requiresReload: Boolean,
    companionPicked: Boolean
) {
    when {
        requiresReload -> listener?.onForceUpdate()
        companionPicked -> listener?.onCompanionPicked(chatId)
    }
}
