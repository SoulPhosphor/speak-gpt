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

import org.teslasoft.assistant.ui.chat.setup.ParallelModelSelection
import org.teslasoft.assistant.ui.chat.setup.SetupModelResolver
import org.teslasoft.assistant.conversation.setup.ExperimentalSetup
import org.teslasoft.assistant.ui.chat.setup.ParallelPickerRouting
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.DialogInterface
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.AbsListView
import android.widget.ImageButton
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.aallam.openai.api.http.Timeout
import com.aallam.openai.api.logging.LogLevel
import com.aallam.openai.api.logging.Logger
import com.aallam.openai.api.model.Model
import com.aallam.openai.client.LoggingConfig
import com.aallam.openai.client.OpenAI
import com.aallam.openai.client.OpenAIConfig
import com.aallam.openai.client.OpenAIHost
import com.aallam.openai.client.RetryStrategy
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.loadingindicator.LoadingIndicator
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.FavoriteModelsPreferences
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.ChatModelRouting
import org.teslasoft.assistant.preferences.ModelPickerScope
import org.teslasoft.assistant.preferences.RecentModelsPreferences
import org.teslasoft.assistant.preferences.DedicatedModelRouting
import org.teslasoft.assistant.preferences.FavoriteModelParameters
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.providers.OnlyProviderAvailabilityClient
import org.teslasoft.assistant.ui.adapters.FavoriteModelListAdapter
import org.teslasoft.assistant.ui.adapters.ModelListAdapter
import org.teslasoft.assistant.ui.activities.ChooseProviderActivity
import org.teslasoft.assistant.ui.adapters.SavedModelPickerAdapter
import org.teslasoft.assistant.ui.util.ScreenChrome
import org.teslasoft.assistant.preferences.models.ModelCleanupReportStore
import org.teslasoft.assistant.preferences.models.ModelIdentity
import org.teslasoft.assistant.providers.ModelSupportedParametersStore
import org.teslasoft.assistant.providers.RecentOnlyProviders
import org.teslasoft.assistant.providers.RecentOnlyProvidersStore
import org.teslasoft.assistant.reasoning.EndpointReasoningCapability
import org.teslasoft.assistant.reasoning.EndpointReasoningCapabilityIndex
import org.teslasoft.assistant.reasoning.ReasoningProviderPath
import org.teslasoft.core.api.network.RequestNetwork
import kotlin.time.Duration.Companion.seconds

/** Full-screen model picker for chat, endpoint catalogs, and feature-specific selection. */
class AdvancedModelSelectorDialogFragment : DialogFragment() {
    companion object {
        const val REPLACE_RESULT = "parallelReplacement"
        private const val ARG_PARALLEL_MODELS = "parallelModels"
        const val PARALLEL_SELECTION_RESULT = "parallelModelSelection"
        const val PARALLEL_MODELS = "models"

        fun newParallelModelPicker(chatId: String, draft: String) =
            newChatModelPickerInstance("", chatId).apply {
                requireArguments().putString(ARG_PARALLEL_MODELS, draft)
            }

        private const val ARG_START_WITH_ALL_MODELS = "startWithAllModels"
        private const val ARG_RAW_MODEL_CATALOG = "rawModelCatalog"
        private const val ARG_CURRENT_CHAT_MODEL = "currentChatModel"
        private const val ARG_MODEL_RULE_PICKER = "modelRulePicker"
        const val MODEL_RULE_SELECTION_RESULT = "modelRulePickerSelection"
        private const val ARG_CHAT_MODEL_PICKER = "chatModelPicker"
        private const val ARG_SCOPE = "scope"
        private const val STATE_PICKER_TAB = "pickerTab"
        private const val STATE_CATALOG_PROFILE = "catalogProfile"
        private const val STATE_ROUTING_MODEL = "routingModel"
        private const val STATE_ROUTING_ENDPOINT = "routingEndpoint"
        const val IMAGE_SELECTION_RESULT = "imageModelPickerSelection"
        const val CHAT_SELECTION_RESULT = "chatModelPickerSelection"
        const val DIRECT_CHAT_SELECTION_RESULT = "directChatModelPickerSelection"
        const val ENDPOINT_EDITOR_SELECTION_RESULT = "endpointEditorModelSelection"
        const val SELECTED_MODEL = "modelId"
        const val SELECTED_ENDPOINT = "endpointId"
        /** Fragment result of a background job's picker after a model is
         *  chosen (already saved as that job's model). */
        const val DEDICATED_SELECTION_RESULT = "dedicatedModelPickerSelection"
        private const val ARG_START_TAB = "startTab"
        private const val ARG_OPEN_VIEW_ALL_IF_NO_FAVORITES = "openViewAllIfNoFavorites"
        private const val ARG_DIRECT_CHAT_PICKER = "directChatPicker"
        private const val ARG_ENDPOINT_EDITOR_PICKER = "endpointEditorPicker"
        private const val ARG_DRAFT_HOST = "draftHost"
        private const val ARG_DRAFT_API_KEY = "draftApiKey"
        private const val ARG_DRAFT_AUTH_TYPE = "draftAuthType"
        private const val ARG_DRAFT_LABEL = "draftLabel"
        private const val ARG_DRAFT_IDENTITY = "draftIdentity"

        fun newChatModelPickerInstance(name: String, chatId: String) =
            newInstance(name, chatId).apply {
                requireArguments().putBoolean(ARG_CHAT_MODEL_PICKER, true)
            }

        /** Stage an endpoint change until the user picks a model. */
        fun newChatEndpointPicker(chatId: String, endpointId: String) =
            newChatModelPickerInstance("", chatId).apply {
                requireArguments().putString("endpointId", endpointId)
                requireArguments().putBoolean("chatEndpointPicker", true)
                requireArguments().putBoolean(ARG_OPEN_VIEW_ALL_IF_NO_FAVORITES, true)
            }

        /** Opened directly from ChatActivity's "AI Model Required to Chat" prompt.
         *  Uses its own result key so it never collides with Quick Settings, and
         *  lands on View All automatically when the user has no favorites yet. */
        fun newDirectChatModelPickerInstance(name: String, chatId: String) =
            newChatModelPickerInstance(name, chatId).apply {
                requireArguments().putBoolean(ARG_DIRECT_CHAT_PICKER, true)
                requireArguments().putBoolean(ARG_OPEN_VIEW_ALL_IF_NO_FAVORITES, true)
            }

        /** Opened from the API Endpoint editor using the modern picker UI and
         *  live unsaved connection details so models fetch even before Save. */
        fun newEndpointEditorModelPicker(
            currentModel: String,
            endpointId: String,
            host: String,
            apiKey: String,
            authType: String,
            label: String,
            identity: String
        ) = newInstance(currentModel, "", endpointId).apply {
            requireArguments().putBoolean(ARG_CHAT_MODEL_PICKER, true)
            requireArguments().putBoolean(ARG_ENDPOINT_EDITOR_PICKER, true)
            requireArguments().putString(ARG_DRAFT_HOST, host)
            requireArguments().putString(ARG_DRAFT_API_KEY, apiKey)
            requireArguments().putString(ARG_DRAFT_AUTH_TYPE, authType)
            requireArguments().putString(ARG_DRAFT_LABEL, label)
            requireArguments().putString(ARG_DRAFT_IDENTITY, identity)
            if (endpointId.isBlank()) {
                requireArguments().putString(ARG_START_TAB, PickerTab.VIEW_ALL.name)
            } else {
                requireArguments().putBoolean(ARG_OPEN_VIEW_ALL_IF_NO_FAVORITES, true)
            }
        }

        /** Image generation uses the shared tabs with its own saved lists. */
        fun newImageModelPickerInstance(currentModel: String, endpointId: String) =
            newInstance(currentModel, "", endpointId, imageModels = true).apply {
                requireArguments().putBoolean(ARG_CHAT_MODEL_PICKER, true)
                requireArguments().putString(ARG_SCOPE, ModelPickerScope.IMAGE_GENERATION.name)
            }

        /**
         * Select Summarizer Model / Select Memory Scanner Model: the chat
         * picker's Favorites, Recent and View All, but with [scope]'s own
         * lists. Picking a model saves it (with its routing) as that job's
         * model. [startOnViewAll] opens on View All.
         */
        fun newDedicatedModelPickerInstance(scope: ModelPickerScope, endpointId: String, startOnViewAll: Boolean) =
            newInstance("", "", endpointId).apply {
                requireArguments().putBoolean(ARG_CHAT_MODEL_PICKER, true)
                requireArguments().putString(ARG_SCOPE, scope.name)
                if (startOnViewAll) requireArguments().putString(ARG_START_TAB, PickerTab.VIEW_ALL.name)
            }

        /** [endpointId], when non-blank, fetches models for that specific saved
         *  endpoint instead of the chat's own active endpoint (Preferences'
         *  apiEndpointId) — used by callers assigning a model to a feature that
         *  has its own independently-chosen endpoint (e.g. Memory Assistant).
         *
         *  [imageModels] selects the image-generator variant of this picker
         *  (image-generation-rebuild-plan.md §5/§10): the chat variant's
         *  name-based exclusions do NOT apply (they hide exactly the models
         *  that picker exists to show), the raw catalog is fetched so
         *  image-output capability information can narrow the list when the
         *  provider exposes any, and no model id is rejected merely because
         *  it is unfamiliar to the app. */
        fun newInstance(name: String, chatId: String, endpointId: String = "", imageModels: Boolean = false) : AdvancedModelSelectorDialogFragment {
            val advancedModelSelectorDialogFragment = AdvancedModelSelectorDialogFragment()

            val args = Bundle()
            args.putString("name", name)
            args.putString("chatId", chatId)
            args.putString("endpointId", endpointId)
            args.putBoolean("imageModels", imageModels)

            advancedModelSelectorDialogFragment.arguments = args

            return advancedModelSelectorDialogFragment
        }

        /**
         * Provider-wide entry point. It uses the same selector screen, fetch,
         * search, rows, and selection result as [newInstance], but opens on the
         * endpoint's complete model catalog instead of its favorites landing.
         * Back closes the screen rather than stepping into favorites.
         */
        fun newAllModelsInstance(
            name: String,
            chatId: String,
            endpointId: String,
            /** Whose favorites a starred model is added to. */
            scope: ModelPickerScope = ModelPickerScope.CHAT
        ): AdvancedModelSelectorDialogFragment =
            newInstance(name, chatId, endpointId).apply {
                requireArguments().putBoolean(ARG_START_WITH_ALL_MODELS, true)
                requireArguments().putString(ARG_SCOPE, scope.name)
            }

        private const val ARG_PROVIDER_SCREEN_PICKER = "providerScreenPicker"
        /** Fragment result of the provider screen's picker: the chosen model only. */
        const val PROVIDER_SCREEN_SELECTION_RESULT = "providerScreenModelSelection"

        /**
         * The provider screen's View All Models: Favorites / Recent / View All
         * for [endpointId] only, opening on View All. Picking a model only
         * returns it; nothing is saved and no chat changes. Provider controls
         * are hidden because providers are set on the calling screen.
         */
        fun newProviderScreenModelPicker(currentModel: String, endpointId: String, scope: ModelPickerScope) =
            newInstance(currentModel, "", endpointId).apply {
                requireArguments().putBoolean(ARG_CHAT_MODEL_PICKER, true)
                requireArguments().putBoolean(ARG_PROVIDER_SCREEN_PICKER, true)
                requireArguments().putString(ARG_SCOPE, scope.name)
                requireArguments().putString(ARG_START_TAB, PickerTab.VIEW_ALL.name)
            }

        /** Reuse Favorites / Recent / View All, returning an exact target without changing chat. */
        fun newModelRuleTargetInstance(chatId: String): AdvancedModelSelectorDialogFragment =
            newInstance(name = "", chatId = chatId).apply {
                requireArguments().putBoolean(ARG_CHAT_MODEL_PICKER, true)
                requireArguments().putBoolean(ARG_MODEL_RULE_PICKER, true)
                requireArguments().putBoolean(ARG_RAW_MODEL_CATALOG, true)
            }

    }

    private var pendingConfigurationTarget: ModelIdentity? = null
    private var pendingConfigurationKind: String? = null
    private var parallelSelection: ParallelModelSelection? = null
    private val replacing get() = arguments?.getBoolean(REPLACE_RESULT) == true
    private val parallelPicker get() = arguments?.containsKey(ARG_PARALLEL_MODELS) == true

    private var modelList: ListView? = null
    private var progressBar: LoadingIndicator? = null
    private var selectorTitle: TextView? = null
    private var fieldSearch: TextInputEditText? = null
    private var btnBack: ImageButton? = null
    private var btnViewAll: MaterialButton? = null
    private var btnUseCurrentModel: MaterialButton? = null
    private var btnFavorites: MaterialButton? = null
    private var btnRecent: MaterialButton? = null

    private enum class PickerTab { FAVORITES, RECENT, VIEW_ALL }

    /** The Favorites / Recent / View All picker (chat or Summarizer). */
    private val modelRulePicker: Boolean
        get() = requireArguments().getBoolean(ARG_MODEL_RULE_PICKER)
    private val chatPicker: Boolean
        get() = requireArguments().getBoolean(ARG_CHAT_MODEL_PICKER)

    private val chatEndpointPicker: Boolean
        get() = requireArguments().getBoolean("chatEndpointPicker", false)

    /** Opened from the provider screen: one endpoint, model choice only. */
    private val providerScreenPicker: Boolean
        get() = requireArguments().getBoolean(ARG_PROVIDER_SCREEN_PICKER)
    /** Opened from the API Endpoint editor: single live/draft endpoint, model choice only. */
    private val endpointEditorPicker: Boolean
        get() = requireArguments().getBoolean(ARG_ENDPOINT_EDITOR_PICKER)
    /** Opened directly from ChatActivity (outside Quick Settings). */
    private val directChatPicker: Boolean
        get() = requireArguments().getBoolean(ARG_DIRECT_CHAT_PICKER)
    /** Model rules, provider screen, and endpoint editor choose a model only;
     *  provider choices on the rows would have no effect there. */
    private val showsProviderControls: Boolean
        get() = !modelRulePicker && !providerScreenPicker && !endpointEditorPicker && !imageMode
    private val scope: ModelPickerScope
        get() = ModelPickerScope.from(requireArguments().getString(ARG_SCOPE))
    /** Select Summarizer / Memory Scanner Model (the Favorites / Recent /
     *  View All picker in a background job's scope). */
    private val dedicatedPicker: Boolean
        get() = chatPicker && scope.isDedicated && !providerScreenPicker && !endpointEditorPicker
    private var favoriteSort = SavedModelPickerAdapter.Sort.LAST_USED
    private var recentSort = SavedModelPickerAdapter.Sort.LAST_USED
    private var favoriteUsageRanks = emptyMap<ModelIdentity, Int>()
    private var favoriteAdditionRanks = emptyMap<ModelIdentity, Int>()
    private var recentAdditionRanks = emptyMap<ModelIdentity, Int>()
    private var pickerTab = PickerTab.FAVORITES
    private var savedModelAdapter: SavedModelPickerAdapter? = null
    private var catalog: ModelPickerCatalog? = null
    private var catalogHeaderAttached = false
    private var catalogReasoningIndex: EndpointReasoningCapabilityIndex? = null
    private var catalogReasoningProfile: String? = null
    private var savedModels = emptyMap<ModelIdentity, Map<String, String>>()
    private var favoriteRows = emptyList<SavedModelPickerAdapter.Row>()
    private var recentRows = emptyList<SavedModelPickerAdapter.Row>()

    private var preferences: Preferences? = null
    private var apiEndpointPreferences: ApiEndpointPreferences? = null
    private var favoriteModelsPreferences: FavoriteModelsPreferences? = null

    private var apiEndpointObject: ApiEndpointObject? = null
    private var reasoningCapabilityIndex =
        org.teslasoft.assistant.reasoning.EndpointReasoningCapability.index(null)
    private var listener: OnModelSelectedListener? = null

    /** The endpoint this picker is choosing a model for (caller override, else
     *  the chat's active endpoint). Favorites and stars are scoped to it. */
    private var resolvedEndpointId: String = ""

    /** The endpoint's full catalog, populated once the fetch completes. */
    private var availableModels: ArrayList<String> = arrayListOf()
    private var catalogLoaded = false
    private var checkingProvider = false

    /** This endpoint's favorites (landing list). */
    private var favorites: ArrayList<Map<String, String>> = arrayListOf()

    /** false = favorites landing; true = the full "View all" list. */
    private var showingAll = false
    /** True when the caller's purpose is the provider-wide catalog itself. */
    private var startsWithAllModels = false
    private var rawModelCatalog = false
    private var currentChatModel = ""
    private var query = ""

    private var requestNetwork: RequestNetwork? = null

    private var mContext: Context? = null

    /** Image-generator picker variant (see [newInstance]). */
    private var imageMode = false

    /**
     * Only the ordinary chat model picker performs the interactive Only-provider
     * check. Provider-wide/model-rule/image pickers have different jobs and must
     * not suddenly acquire a chat-routing warning.
     */
    private var checkOnlyProviderOnSelection = false
    private var providerAvailabilityGeneration = 0
    /** A successful routing result completes the model pick for this target. */
    private var pendingRoutingTarget: ModelIdentity? = null

    /** How a chat-picker selection sets the chat's provider routing. */
    private sealed class RoutingChoice {
        /** The model's saved favorite routing (or Automatic). */
        object Saved : RoutingChoice()
        /** The chat uses this routing (a Recent entry or a trial). */
        class Use(val routing: FavoriteModelObject) : RoutingChoice()
        /** Already saved by the provider screen; leave it. */
        object Keep : RoutingChoice()
    }

    override fun onAttach(context: Context) {
        super.onAttach(context)

        mContext = context
    }

    override fun onDetach() {
        super.onDetach()

        mContext = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A match-parent view inside the default DialogFragment theme is still
        // a floating window with dialog insets. Use the app's normal screen
        // theme so the shared action bar and content genuinely fill the screen.
        setStyle(STYLE_NORMAL, R.style.UI_Material)
        if (parallelPicker) parallelSelection = ParallelModelSelection(
            savedInstanceState?.getString(ARG_PARALLEL_MODELS)
                ?: requireArguments().getString(ARG_PARALLEL_MODELS)!!
        )
        savedInstanceState?.getString("parallelConfigurationEndpoint")?.let { endpoint ->
            savedInstanceState.getString("parallelConfigurationModel")?.let { model ->
                pendingConfigurationTarget = ModelIdentity(endpoint, model)
                pendingConfigurationKind = savedInstanceState.getString("parallelConfigurationKind")
            }
        }
        favoriteSort = SavedModelPickerAdapter.Sort.savedOptions.firstOrNull {
            it.name == savedInstanceState?.getString("favoriteSort")
        } ?: favoriteSort
        recentSort = SavedModelPickerAdapter.Sort.entries.firstOrNull {
            it.name == savedInstanceState?.getString("recentSort")
        } ?: recentSort
        pickerTab = PickerTab.entries.firstOrNull {
            it.name == (savedInstanceState?.getString(STATE_PICKER_TAB) ?: arguments?.getString(ARG_START_TAB))
        } ?: PickerTab.FAVORITES
        val routingEndpoint = savedInstanceState?.getString(STATE_ROUTING_ENDPOINT)
        val routingModel = savedInstanceState?.getString(STATE_ROUTING_MODEL)
        if (routingEndpoint != null && routingModel != null) {
            pendingRoutingTarget = ModelIdentity(routingEndpoint, routingModel)
        }
    }

    private var modelSelectedListener: ModelListAdapter.OnItemClickListener = object : ModelListAdapter.OnItemClickListener {
        override fun onItemClick(model: String) {
            handleModelSelection(model)
        }

        override fun onActionClick(model: String, endpointId: String, position: Int) {
            // Star in the all-models list adds to this endpoint's favorites.
            val m = FavoriteModelObject(model, endpointId)
            Toast.makeText(mContext ?: return, getString(R.string.label_added_to_favorites), Toast.LENGTH_SHORT).show()
            favoriteModelsPreferences?.addFavoriteModel(m)
            reloadFavorites()
        }
    }

    private val chooseProviderLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        reloadFavorites()
        render()

        val pendingModel = pendingRoutingTarget ?: return@registerForActivityResult
        pendingRoutingTarget = null
        if (result.resultCode == Activity.RESULT_OK) {
            val savedModel = result.data?.getStringExtra(ChooseProviderActivity.EXTRA_MODEL)
                ?.takeIf { it.isNotBlank() }
                ?: pendingModel.modelId
            val savedEndpoint = result.data?.getStringExtra(ChooseProviderActivity.EXTRA_ENDPOINT_ID)
                ?.takeIf { it.isNotBlank() } ?: pendingModel.endpointId
            if (parallelPicker && result.data != null) {
                val original = parallelSelection?.models?.firstOrNull {
                    it.identity == ModelIdentity(pendingModel.endpointId, savedModel)
                }?.settings() ?: favoriteModelsPreferences?.getFavorite(savedModel, pendingModel.endpointId)
                    ?: FavoriteModelObject(savedModel, pendingModel.endpointId)
                val routing = ParallelPickerRouting.result(result.data!!, original)
                finishModelSelection(savedModel, savedEndpoint, RoutingChoice.Use(routing), updateParallelSelection = true,
                    previousProfile = pendingModel.takeIf { it.modelId == savedModel && it.endpointId != savedEndpoint })
            } else finishModelSelection(savedModel, savedEndpoint, RoutingChoice.Keep, updateParallelSelection = true)
        }
        // Cancel/back leaves the selector open on purpose. The not-yet-applied
        // bad model never reached the chat, so choosing another model is a valid
        // recovery without another modal layer.
    }

    private val modelConfigurationLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val target = pendingConfigurationTarget
        val kind = pendingConfigurationKind
        pendingConfigurationTarget = null
        pendingConfigurationKind = null
        if (parallelPicker && target != null && result.resultCode == Activity.RESULT_OK) {
            parallelSelection?.editSettings(target) { settings ->
                if (kind == "reasoning") {
                    favoriteModelsPreferences?.getFavorite(target.modelId, target.endpointId)?.let { saved ->
                        settings.reasoningEffort = saved.reasoningEffort
                        settings.showReasoning = saved.showReasoning
                    }
                } else if (kind == "parameters") {
                    val context = requireContext()
                    val saved = FavoriteModelParameters.startingParameters(context, target.modelId, target.endpointId)
                    val defaults = FavoriteModelParameters.apiDefaults(context, target.modelId, target.endpointId)
                    settings.streaming = saved.streaming ?: defaults.streaming
                    settings.temperature = saved.temperature ?: defaults.temperature
                    settings.topP = saved.topP ?: defaults.topP
                    settings.frequencyPenalty = saved.frequencyPenalty ?: defaults.frequencyPenalty
                    settings.presencePenalty = saved.presencePenalty ?: defaults.presencePenalty
                }
            }
            reloadFavorites()
            render()
        }
    }

    private fun openParallelModelConfiguration(target: ModelIdentity, kind: String) {
        pendingConfigurationTarget = target
        pendingConfigurationKind = kind
        val intent = if (kind == "reasoning") {
            org.teslasoft.assistant.ui.activities.ReasoningSettingsActivity.createIntent(
                requireContext(), target.modelId, target.endpointId)
        } else org.teslasoft.assistant.ui.activities.ModelParametersActivity.createIntent(
            requireContext(), target.modelId, target.endpointId, "", scope)
        modelConfigurationLauncher.launch(intent)
    }

    private var favoriteSelectedListener: FavoriteModelListAdapter.OnItemClickListener = object : FavoriteModelListAdapter.OnItemClickListener {
        override fun onItemClick(model: String, endpointId: String) {
            handleModelSelection(model)
        }

        override fun onActionClick(model: String, endpointId: String, position: Int) {
            // Removing a favorite also clears its provider-routing preferences,
            // so confirm first (owner ruling). "Okay" removes one entry from the
            // whole store.
            FavoriteRoutingActions.confirmRemove(requireContext()) {
                favoriteModelsPreferences?.removeFavoriteModel(model, endpointId)
                reloadFavorites()
                render()
            }
        }

        override fun onSettingsClick(model: String, endpointId: String) {
            openRoutingSettings(ModelIdentity(endpointId, model))
        }

        override fun onParametersClick(model: String, endpointId: String) {
            startActivity(
                org.teslasoft.assistant.ui.activities.ModelParametersActivity.createIntent(
                    requireActivity(), model, endpointId, requireArguments().getString("chatId").orEmpty()
                )
            )
        }
    }

    /** Finalize a normal model pick. Kept in one place so every resolution path
     *  (available provider, Automatic rescue, provider-screen Save) behaves the
     *  same and dismisses the selector exactly once. */
    private fun finishModelSelection(
        model: String,
        endpointId: String = resolvedEndpointId,
        choice: RoutingChoice = RoutingChoice.Saved,
        updateParallelSelection: Boolean = false,
        previousProfile: ModelIdentity? = null
    ) {
        if (parallelPicker) {
            val settings = when (choice) {
                is RoutingChoice.Use -> choice.routing.copy()
                else -> favoriteModelsPreferences?.getFavorite(model, endpointId)
                    ?: FavoriteModelObject(model, endpointId)
            }
            val identity = ModelIdentity(endpointId, model)
            if (updateParallelSelection && previousProfile == null && parallelSelection?.contains(identity) == true) {
                parallelSelection?.editSettings(identity) { settings.copyRoutingTo(it) }
                render()
                return
            }
            val selected = runCatching { SetupModelResolver.capture(requireContext(),
                requireArguments().getString("chatId").orEmpty(), settings) }.getOrNull()
            if (selected == null) {
                view?.findViewById<TextView>(R.id.parallel_picker_count)?.text =
                    getString(R.string.experimental_setup_unavailable, "$model ($endpointId)")
                return
            }
            if (previousProfile != null && parallelSelection?.contains(previousProfile) == true) {
                parallelSelection?.replaceProfile(previousProfile, selected)
            } else if (replacing && parallelSelection?.contains(identity) != true) {
                parallelSelection = ParallelModelSelection(org.teslasoft.assistant.conversation.setup.ExperimentalSetupCodec.encode(
                    ExperimentalSetup(models = listOf(selected))))
            } else if (updateParallelSelection) parallelSelection?.update(selected) else parallelSelection?.toggle(selected)
            render()
            return
        } else if (modelRulePicker) {
            parentFragmentManager.setFragmentResult(
                MODEL_RULE_SELECTION_RESULT,
                bundleOf(SELECTED_MODEL to model, SELECTED_ENDPOINT to endpointId)
            )
        } else if (endpointEditorPicker) {
            parentFragmentManager.setFragmentResult(
                ENDPOINT_EDITOR_SELECTION_RESULT,
                bundleOf(SELECTED_MODEL to model, SELECTED_ENDPOINT to endpointId)
            )
        } else if (providerScreenPicker) {
            parentFragmentManager.setFragmentResult(
                PROVIDER_SCREEN_SELECTION_RESULT,
                bundleOf(SELECTED_MODEL to model, SELECTED_ENDPOINT to endpointId)
            )
        } else if (imageMode && chatPicker) {
            org.teslasoft.assistant.imagegen.ImageModelPickerSelection.select(
                requireNotNull(preferences), RecentModelsPreferences(requireContext(), scope), endpointId, model
            )
            parentFragmentManager.setFragmentResult(
                IMAGE_SELECTION_RESULT,
                bundleOf(SELECTED_MODEL to model, SELECTED_ENDPOINT to endpointId)
            )
        } else if (dedicatedPicker) {
            applyDedicatedSelection(model, endpointId, choice)
            parentFragmentManager.setFragmentResult(
                DEDICATED_SELECTION_RESULT,
                bundleOf(SELECTED_MODEL to model, SELECTED_ENDPOINT to endpointId)
            )
        } else if (chatPicker) {
            applyChatRouting(model, endpointId, choice)
            parentFragmentManager.setFragmentResult(
                if (directChatPicker) DIRECT_CHAT_SELECTION_RESULT else CHAT_SELECTION_RESULT,
                bundleOf(SELECTED_MODEL to model, SELECTED_ENDPOINT to endpointId)
            )
        } else {
            listener?.onModelSelected(model)
        }
        dismiss()
    }

    /** Saves the picked model as the background job's, with the routing it
     *  was picked with, by the same rules as a chat, and (like Quick
     *  Settings) gives the job that model's parameters. */
    private fun applyDedicatedSelection(model: String, endpointId: String, choice: RoutingChoice) {
        val context = context ?: return
        val routing = DedicatedModelRouting.of(scope)
        when (choice) {
            RoutingChoice.Keep -> Unit
            RoutingChoice.Saved -> routing.clear(context)
            is RoutingChoice.Use -> {
                val favorite = favoriteModelsPreferences?.getFavorite(model, endpointId)
                if (favorite != null && ChatModelRouting.sameRouting(favorite, choice.routing)) {
                    routing.clear(context)
                } else {
                    routing.use(context, choice.routing)
                }
            }
        }
        routing.select(context, endpointId, model)
        FavoriteModelParameters.applyToDedicated(context, scope, model, endpointId)
    }

    /** Sets the chat's own routing for the picked model. */
    private fun applyChatRouting(model: String, endpointId: String, choice: RoutingChoice) {
        val chat = preferences ?: return
        when (choice) {
            RoutingChoice.Keep -> Unit
            RoutingChoice.Saved -> ChatModelRouting.clear(chat)
            is RoutingChoice.Use -> {
                val favorite = favoriteModelsPreferences?.getFavorite(model, endpointId)
                if (favorite != null && ChatModelRouting.sameRouting(favorite, choice.routing)) {
                    ChatModelRouting.clear(chat)
                } else {
                    ChatModelRouting.use(chat, choice.routing)
                }
            }
        }
    }

    /**
     * Before an ordinary chat adopts a favorite whose saved routing is Only,
     * verify that the selected provider is still in the model's current,
     * authoritative OpenRouter provider list. The check is deliberately
     * fail-open on UNKNOWN network state: request-time Only routing is still
     * fail-closed, but a transient lookup failure must not falsely accuse the
     * provider of being unavailable.
     */
    private fun handleModelSelection(
        model: String,
        endpointId: String = resolvedEndpointId,
        choice: RoutingChoice = RoutingChoice.Saved
    ) {
        if (checkingProvider) return
        val endpoint = if (endpointId == resolvedEndpointId) apiEndpointObject
            else apiEndpointPreferences?.getApiEndpoint(requireContext(), endpointId)
        // The routing this pick will use decides which provider to check.
        val favorite = (choice as? RoutingChoice.Use)?.routing
            ?: favoriteModelsPreferences?.getFavorite(model, endpointId)

        if (!checkOnlyProviderOnSelection ||
            endpoint == null ||
            !endpoint.isOpenRouterRouting() ||
            favorite?.routingType != FavoriteModelObject.ROUTING_ONLY ||
            favorite.selectedProvider.isBlank()
        ) {
            finishModelSelection(model, endpointId, choice)
            return
        }

        val selectedProvider = favorite.selectedProvider
        val generation = ++providerAvailabilityGeneration
        checkingProvider = true
        modelList?.isEnabled = false
        progressBar?.visibility = View.VISIBLE

        viewLifecycleOwner.lifecycleScope.launch {
            val checkStarted = System.nanoTime()
            val available = OnlyProviderAvailabilityClient.availableSlugs(
                endpoint = endpoint,
                modelId = model
            )
            if (!isAdded || generation != providerAvailabilityGeneration) return@launch
            org.teslasoft.assistant.providers.ProviderAvailabilityStore.get(requireContext()).remember(
                endpointId, model, endpoint.host, endpoint.providerDiscoveryPath, available, checkStarted
            )

            checkingProvider = false
            modelList?.isEnabled = true
            progressBar?.visibility = View.GONE

            if (available != null && selectedProvider.lowercase() !in available) {
                reloadFavorites()
                render()
                showProviderUnavailableDialog(model, endpointId, selectedProvider)
            } else {
                finishModelSelection(model, endpointId, choice)
            }
        }
    }

    /** Cancel and Change Model leave the existing picker open without adopting the invalid route. */
    private fun showProviderUnavailableDialog(model: String, endpointId: String, providerSlug: String) {
        if (!isAdded) return
        org.teslasoft.assistant.ui.util.ProviderUnavailableDialog.show(
            requireContext(), model, providerSlug,
            changeProvider = changeProvider@{
                val prefs = apiEndpointPreferences ?: return@changeProvider
                val favPrefs = favoriteModelsPreferences ?: return@changeProvider
                FavoriteRoutingActions.buildRoutingIntent(
                    requireContext(),
                    prefs,
                    favPrefs,
                    model,
                    endpointId,
                    FavoriteModelObject.ROUTING_ONLY,
                    keepRoutingOnModelChange = true,
                    chatId = chatIdForRouting(),
                    scope = scope
                )?.let { intent ->
                    pendingRoutingTarget = ModelIdentity(endpointId, model)
                    chooseProviderLauncher.launch(intent)
                }
            },
            useAutomatic = useAutomatic@{
                val favPrefs = favoriteModelsPreferences ?: return@useAutomatic
                val routing = favPrefs.getFavorite(model, endpointId)
                    ?: FavoriteModelObject(model, endpointId)
                // Preserve the remembered selected provider; only the routing
                // type changes, saved by the same rules as every routing choice.
                routing.routingType = FavoriteModelObject.ROUTING_AUTOMATIC
                if (dedicatedPicker) DedicatedModelRouting.of(scope).save(requireContext(), routing)
                else ChatModelRouting.save(requireContext(), preferences.takeIf { chatPicker }, routing)
                reloadFavorites()
                finishModelSelection(model, endpointId, RoutingChoice.Keep)
            }
        )
    }

    private var requestListener: RequestNetwork.RequestListener = object : RequestNetwork.RequestListener {
        override fun onResponse(tag: String, message: String) {
            try {
                val endpoint = apiEndpointObject
                if (endpoint?.hasOpenRouterCatalogAuthority() == true) {
                    mContext?.let { ModelSupportedParametersStore.get(it).learnFromCatalog(endpoint.id, message) }
                    val refresh = org.teslasoft.assistant.reasoning.EndpointReasoningCapability
                        .refreshFromOpenRouterCatalog(endpoint.reasoningCapabilityByModel, message)
                        ?: run {
                            logReasoningCatalogRefresh(success = false)
                            showProviderError(message)
                            return
                        }
                    val ids = refresh.models.mapNotNull { model ->
                        if (imageMode && !catalogAllowsImageOutput(model.entry)) null else model.id
                    }
                    val imageCapabilities =
                        org.teslasoft.assistant.preferences.includes.ImageCapabilityMetadata
                            .capabilitiesFromResponse(
                                message,
                                org.teslasoft.assistant.preferences.includes.ImageCapabilityProvider.OPENROUTER
                            )
                    val updatedCaps = apiEndpointPreferences?.updateImageAndReasoningCapabilities(endpoint.id) { currentImage, currentReasoning ->
                        val nextImage = imageCapabilities?.let {
                            org.teslasoft.assistant.preferences.includes.ImageCapabilityStore
                                .refreshMetadata(currentImage, it)
                        } ?: currentImage
                        val nextReasoning = org.teslasoft.assistant.reasoning.EndpointReasoningCapability
                            .refreshFromOpenRouterCatalog(currentReasoning, message)?.capabilityJson
                            ?: currentReasoning
                        nextImage to nextReasoning
                    }
                    if (updatedCaps != null) {
                        endpoint.imageCapabilityByModel = updatedCaps.first
                        endpoint.reasoningCapabilityByModel = updatedCaps.second
                    }
                    refreshReasoningCapabilityIndex(
                        capabilityJson = updatedCaps?.second ?: endpoint.reasoningCapabilityByModel,
                        providerPath = org.teslasoft.assistant.reasoning.ReasoningProviderPath.OPENROUTER
                    )
                    // Capability refresh succeeded even if a specialized picker
                    // (for example image-only) filters every model out.
                    logReasoningCatalogRefresh(success = true)
                    if (ids.isEmpty()) {
                        showProviderError(message)
                        return
                    }
                    availableModels.clear()
                    availableModels.addAll(ids)
                    catalogLoaded = true
                    render()
                    return
                }

                val parsed = com.google.gson.Gson().fromJson(message, com.google.gson.JsonObject::class.java)
                    ?: throw IllegalStateException("Empty response from provider.")

                val dataEl = parsed.get("data")
                if (dataEl == null || dataEl.isJsonNull || !dataEl.isJsonArray) {
                    showProviderError(message)
                    return
                }

                val ids = dataEl.asJsonArray.mapNotNull { el ->
                    if (!el.isJsonObject) return@mapNotNull null
                    val obj = el.asJsonObject
                    val id = obj.get("id")?.takeIf { !it.isJsonNull }?.asString
                        ?: return@mapNotNull null
                    // Image variant: capability metadata may narrow the list
                    // (§10) — an entry is dropped ONLY when its catalog entry
                    // explicitly says its outputs exclude image. Entries with
                    // no capability information always stay listed; metadata
                    // must never become a hard-coded name filter.
                    if (imageMode && !catalogAllowsImageOutput(obj)) return@mapNotNull null
                    id
                }

                if (ids.isEmpty()) {
                    showProviderError(message)
                    return
                }

                val provider = endpoint?.let {
                    org.teslasoft.assistant.preferences.includes.ImageCapabilityProvider
                        .forEndpoint(it)
                } ?: org.teslasoft.assistant.preferences.includes.ImageCapabilityProvider.GENERIC
                val imageCapabilities =
                    org.teslasoft.assistant.preferences.includes.ImageCapabilityMetadata
                        .capabilitiesFromResponse(message, provider)
                if (endpoint != null && imageCapabilities != null) {
                    val updated = apiEndpointPreferences?.updateImageCapabilityByModel(endpoint.id) { current ->
                        org.teslasoft.assistant.preferences.includes.ImageCapabilityStore
                            .refreshMetadata(current, imageCapabilities)
                    }
                    if (updated != null) {
                        endpoint.imageCapabilityByModel = updated
                    }
                }

                availableModels.clear()
                availableModels.addAll(ids)
                catalogLoaded = true
                render()
            } catch (e: Exception) {
                showProviderError(message, e)
            }
        }

        override fun onErrorResponse(tag: String, message: String) {
            logReasoningCatalogRefresh(success = false)
            showProviderError(message)
        }
    }

    /** True unless the catalog entry carries output-modality information
     *  that excludes image output (image-generation-rebuild-plan.md §10). */
    private fun catalogAllowsImageOutput(obj: com.google.gson.JsonObject): Boolean {
        val architecture = obj.get("architecture")
            ?.takeIf { it.isJsonObject }?.asJsonObject ?: return true
        val modalities = architecture.get("output_modalities")
            ?.takeIf { it.isJsonArray }?.asJsonArray ?: return true
        return modalities.any { m ->
            !m.isJsonNull && m.isJsonPrimitive && m.asString.equals("image", ignoreCase = true)
        }
    }

    private fun showProviderError(
        responseBody: String?,
        e: Exception? = null,
        endpointLabel: String? = apiEndpointObject?.label
    ) {
        if (context == null || view == null || (chatPicker && pickerTab != PickerTab.VIEW_ALL)) return
        val excerpt = (responseBody ?: "").take(400)
        val msg = buildString {
            // Plain-language cause first, so a human sees what to do before the
            // raw provider dump. The technical detail stays below, unchanged.
            append(plainLanguageCause(responseBody))
            append("\n\n")
            append("Couldn't read the models list from ")
            append(endpointLabel ?: "this profile")
            append(".\n\nProvider returned:\n")
            append(if (excerpt.isBlank()) "(empty response)" else excerpt)
            if (e != null) {
                append("\n\nDetails: ${e.javaClass.simpleName}: ${e.message}")
            }
        }
        progressBar?.visibility = View.GONE
        val dialog = MaterialAlertDialogBuilder(requireContext(), R.style.App_MaterialAlertDialog)
            .setTitle(R.string.label_error)
            .setMessage(msg)
            .setPositiveButton(R.string.btn_ok) { _, _ -> }
            .setNeutralButton(R.string.btn_copy, null)
            .create()
        // Override the Copy button AFTER show so a copy does NOT close the
        // dialog — the user can copy and keep reading.
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL)?.setOnClickListener {
                val ctx = context ?: return@setOnClickListener
                val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.label_error), msg))
                Toast.makeText(ctx, R.string.label_error_copied, Toast.LENGTH_SHORT).show()
            }
        }
        dialog.show()
    }

    /** One plain sentence naming the most likely cause of a failed models
     *  fetch, shown above the raw provider response. Detects the cases we can
     *  recognise from the response itself; falls back to an honest "couldn't
     *  read it" line when the cause is genuinely unknown (§8: no invented
     *  causes). */
    private fun plainLanguageCause(responseBody: String?): String {
        val body = (responseBody ?: "").trim()

        if (body.isEmpty()) {
            return "The server sent back an empty response, so there was no model list to read. The server may be temporarily down, or the Base URL for this profile may be wrong."
        }

        val lower = body.lowercase()
        if (lower.startsWith("<!doctype") || lower.startsWith("<html") || lower.startsWith("<?xml") || lower.startsWith("<")) {
            return "The server sent back a web page instead of data. This almost always means the Base URL for this profile is wrong. For OpenRouter it must be https://openrouter.ai/api/v1/ — open this profile's settings and check the Base URL."
        }

        // A real error the provider reported in JSON (e.g. a rejected key).
        // Showing its own message is the truthful cause, not a guess.
        extractProviderMessage(body)?.let { providerMsg ->
            return "The server reported an error: \"$providerMsg\""
        }

        return "The server replied, but its response was not a model list the app could read. The full response is shown below so you can see what it sent."
    }

    /** Pulls a human-readable message out of a provider JSON error body of the
     *  common shapes `{"error":{"message":...}}` or `{"error":"..."}`. Returns
     *  null when the body is not JSON or carries no such message. */
    private fun extractProviderMessage(body: String): String? {
        return try {
            val json = com.google.gson.Gson().fromJson(body, com.google.gson.JsonObject::class.java) ?: return null
            val errEl = json.get("error") ?: return null
            when {
                errEl.isJsonObject -> errEl.asJsonObject.get("message")?.takeIf { it.isJsonPrimitive }?.asString
                errEl.isJsonPrimitive -> errEl.asString
                else -> null
            }?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val layout = if (chatPicker) R.layout.fragment_chat_model_picker else R.layout.fragment_model_selector
        val palette = org.teslasoft.assistant.theme.Palettes.current(requireContext())
        inflater.context.theme.applyStyle(palette.style, true)
        return inflater.inflate(layout, container, false)
    }

    override fun onStart() {
        super.onStart()
        // Fill the screen: this is a full-screen selector, not a floating pop-up.
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        if (chatPicker) {
            @Suppress("DEPRECATION")
            dialog?.window?.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
            )
        } else {
            applySystemBarInsets()
        }
    }

    /** Match the app's full-screen activity treatment on Android 15+. */
    private fun applySystemBarInsets() {
        if (Build.VERSION.SDK_INT < 35) return
        val window = dialog?.window ?: return
        val root = view ?: return
        window.decorView.post {
            val insets = window.decorView.rootWindowInsets ?: return@post
            root.findViewById<View>(R.id.action_bar)?.setPadding(
                0,
                insets.getInsets(WindowInsets.Type.statusBars()).top,
                0,
                0
            )
            root.setPadding(
                root.paddingLeft,
                root.paddingTop,
                root.paddingRight,
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            )
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        ScreenChrome.applyHeader(view.context, view.findViewById(R.id.action_bar), view.findViewById(R.id.btn_back))
        modelList = view.findViewById(R.id.voices_list)
        if (chatPicker) {
            ScreenChrome.fitSystemBarsAndKeyboard(view, view.findViewById(R.id.action_bar), modelList)
        } else {
            modelList?.divider = null
        }
        selectorTitle = view.findViewById(R.id.selector_title)
        progressBar = view.findViewById(R.id.progressBar)
        fieldSearch = view.findViewById(R.id.field_search_text)
        btnBack = view.findViewById(R.id.btn_back)
        btnViewAll = view.findViewById(R.id.btn_view_all)
        btnUseCurrentModel = view.findViewById(R.id.btn_use_current_model)
        btnFavorites = view.findViewById(R.id.model_picker_favorites)
        btnRecent = view.findViewById(R.id.model_picker_recent)

        val ctx = mContext ?: requireContext()

        imageMode = requireArguments().getBoolean("imageModels", false)
        startsWithAllModels = requireArguments().getBoolean(ARG_START_WITH_ALL_MODELS, false)
        rawModelCatalog = requireArguments().getBoolean(ARG_RAW_MODEL_CATALOG, false)
        currentChatModel = requireArguments().getString(ARG_CURRENT_CHAT_MODEL).orEmpty()
        selectorTitle?.text = getString(
            when {
                imageMode -> R.string.label_select_image_model
                dedicatedPicker && scope == ModelPickerScope.SUMMARIZER -> R.string.summarizer_model_picker_title
                dedicatedPicker && scope == ModelPickerScope.MEMORY_CONTEXT_HELPER ->
                    R.string.memory_context_helper_model_picker_title
                dedicatedPicker -> R.string.memory_scanner_model_picker_title
                chatPicker -> R.string.model_picker_title
                else -> R.string.label_select_ai_model
            }
        )

        val chatId = requireArguments().getString("chatId").orEmpty()
        preferences = Preferences.getPreferences(ctx, chatId)
        apiEndpointPreferences = ApiEndpointPreferences.getApiEndpointPreferences(ctx)
        val endpointIdOverride = requireArguments().getString("endpointId").orEmpty()
        resolvedEndpointId = if (endpointEditorPicker) endpointIdOverride
            else endpointIdOverride.ifEmpty { preferences?.getApiEndpointId() ?: "" }
        apiEndpointObject = if (endpointEditorPicker) buildDraftEndpointObject(ctx)
            else apiEndpointPreferences?.getApiEndpoint(ctx, resolvedEndpointId)
        refreshReasoningCapabilityIndex()
        favoriteModelsPreferences = FavoriteModelsPreferences.getPreferences(ctx, scope)
        checkOnlyProviderOnSelection = !parallelPicker && !endpointEditorPicker && (dedicatedPicker ||
            (chatId.isNotBlank() && (endpointIdOverride.isBlank() || chatEndpointPicker) && !imageMode && !startsWithAllModels && !rawModelCatalog))

        if (!chatPicker) reloadFavorites()

        view.findViewById<View>(R.id.parallel_picker_actions)?.isVisible = parallelPicker
        view.findViewById<View>(R.id.parallel_picker_done)?.setOnClickListener {
            val draft = parallelSelection ?: return@setOnClickListener
            if (replacing && draft.models.size != 1 || !replacing && draft.models.size < ExperimentalSetup.MIN_MODELS) return@setOnClickListener
            parentFragmentManager.setFragmentResult(if (replacing) REPLACE_RESULT else PARALLEL_SELECTION_RESULT,
                bundleOf(PARALLEL_MODELS to draft.raw()))
            dismiss()
        }
        btnBack?.setOnClickListener { handleBack() }

        btnUseCurrentModel?.apply {
            visibility = if (currentChatModel.isBlank()) View.GONE else View.VISIBLE
            setOnClickListener {
                finishModelSelection(currentChatModel)
            }
        }

        btnFavorites?.setOnClickListener { showPickerTab(PickerTab.FAVORITES) }
        btnRecent?.setOnClickListener { showPickerTab(PickerTab.RECENT) }
        btnViewAll?.setOnClickListener {
            if (chatPicker) {
                showPickerTab(PickerTab.VIEW_ALL)
            } else {
                showingAll = true
                fieldSearch?.setText("")
                query = ""
                render()
            }
        }
        if (chatPicker) {
            view.findViewById<View>(R.id.model_picker_sort).setOnClickListener { anchor ->
                val tab = pickerTab
                val options = SavedModelPickerAdapter.Sort.savedOptions
                val popup = org.teslasoft.assistant.ui.util.CompactActionPopup(ctx, anchor)
                options.forEachIndexed { index, option -> popup.add(index + 1, index, getString(option.label)) }
                popup.onAction { id ->
                    if (tab == PickerTab.FAVORITES) favoriteSort = options[id - 1]
                    else recentSort = options[id - 1]
                    reloadSavedModelRows()
                    render()
                    modelList?.setSelection(0)
                    true
                }.show()
            }
            configureSavedModelAdapter(ctx, if (parallelPicker) "" else chatId)
            configureCatalog(savedInstanceState?.getString(STATE_CATALOG_PROFILE))
            if (savedInstanceState == null && arguments?.getString(ARG_START_TAB) == null &&
                arguments?.getBoolean(ARG_OPEN_VIEW_ALL_IF_NO_FAVORITES) == true && favoriteRows.isEmpty()
            ) {
                pickerTab = PickerTab.VIEW_ALL
            }
        }

        val clearSearch = view.findViewById<View>(R.id.model_picker_clear_search)
        clearSearch?.isVisible = !fieldSearch?.text.isNullOrEmpty()
        clearSearch?.setOnClickListener { fieldSearch?.text?.clear() }
        fieldSearch?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) { /* unused */ }
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                clearSearch?.isVisible = !s.isNullOrEmpty()
                query = s.toString().trim()
                render()
                if (chatPicker) modelList?.setSelection(0)
            }
            override fun afterTextChanged(s: Editable?) { /* unused */ }
        })

        // Image mode and provider-wide callers have no favorites landing.
        // The ordinary Select AI Model purpose remains favorites-first.
        if (imageMode || startsWithAllModels) showingAll = true

        render()
        if (!chatPicker) startCatalogFetch()
        else if (pickerTab == PickerTab.VIEW_ALL) catalog?.restart()
    }

    override fun onResume() {
        super.onResume()
        if (chatPicker) {
            reloadSavedModelRows()
            render()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingConfigurationTarget?.let { target ->
            outState.putString("parallelConfigurationEndpoint", target.endpointId)
            outState.putString("parallelConfigurationModel", target.modelId)
            outState.putString("parallelConfigurationKind", pendingConfigurationKind)
        }
        parallelSelection?.let { outState.putString(ARG_PARALLEL_MODELS, it.raw()) }
        outState.putString(STATE_PICKER_TAB, pickerTab.name)
        outState.putString("favoriteSort", favoriteSort.name)
        outState.putString("recentSort", recentSort.name)
        outState.putString(STATE_CATALOG_PROFILE, catalog?.profile?.id)
        pendingRoutingTarget?.let {
            outState.putString(STATE_ROUTING_ENDPOINT, it.endpointId)
            outState.putString(STATE_ROUTING_MODEL, it.modelId)
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        catalog?.stop()
        super.onDismiss(dialog)
    }

    override fun onDestroyView() {
        checkingProvider = false
        catalog?.stop()
        catalog = null
        catalogHeaderAttached = false
        catalogReasoningIndex = null
        catalogReasoningProfile = null
        modelList?.adapter = null
        modelList = null
        progressBar = null
        selectorTitle = null
        fieldSearch = null
        btnBack = null
        btnViewAll = null
        btnUseCurrentModel = null
        btnFavorites = null
        btnRecent = null
        savedModelAdapter = null
        super.onDestroyView()
    }

    private fun showPickerTab(tab: PickerTab) {
        if (checkingProvider) {
            render()
            return
        }
        if (tab == pickerTab) {
            render()
            return
        }
        val switchingCatalog = tab == PickerTab.VIEW_ALL || pickerTab == PickerTab.VIEW_ALL
        pickerTab = tab
        if (switchingCatalog) fieldSearch?.setText("")
        if (tab == PickerTab.VIEW_ALL) {
            catalog?.restart()
        } else {
            catalog?.stop()
            reloadSavedModelRows()
        }
        render()
        modelList?.setSelection(0)
    }

    private fun reportSavedAction(
        target: ModelIdentity,
        message: Int,
        matches: (Map<String, String>?) -> Boolean
    ) {
        val ctx = context ?: return
        // Verify the write without rebuilding Recent, re-sorting pinned rows,
        // or removing the current favorite from under the user's finger.
        val store = favoriteModelsPreferences ?: return
        val entry = store.getFavoriteModels().firstOrNull {
            it["endpointId"] == target.endpointId && it["modelId"] == target.modelId
        }
        savedModels = if (entry == null) savedModels - target else savedModels + (target to entry)
        val text = if (matches(entry)) getString(message, target.modelId)
            else getString(R.string.label_sorry_action_failed)
        Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show()
    }

    private fun configureSavedModelAdapter(context: Context, chatId: String) {
        val selectedModel = when {
            imageMode -> preferences?.getImageGeneratorModel().orEmpty()
            providerScreenPicker || endpointEditorPicker -> requireArguments().getString("name").orEmpty()
            dedicatedPicker -> DedicatedModelRouting.of(scope).modelId(context)
            else -> preferences?.getModel().orEmpty()
        }
        savedModelAdapter = SavedModelPickerAdapter(
            context,
            chatId,
            ModelIdentity(if (chatEndpointPicker) preferences?.getApiEndpointId().orEmpty() else resolvedEndpointId, selectedModel),
            if (imageMode) emptySet() else ModelCleanupReportStore.get(context).load().unavailable,
            onSelect = { row, source ->
                val target = row.identity
                val choice = if (source == SavedModelPickerAdapter.Source.RECENT) {
                    RoutingChoice.Use(row.settings.copy())
                } else RoutingChoice.Saved
                handleModelSelection(target.modelId, target.endpointId, choice)
            },
            onProvider = ::pickProvider,
            onRoute = ::openRoutingSettings,
            onPin = { settings, pinned ->
                if (settings.endpointId.isBlank()) return@SavedModelPickerAdapter
                favoriteModelsPreferences?.setPinned(settings, pinned)
                val target = ModelIdentity(settings.endpointId, settings.modelId)
                reportSavedAction(target, if (pinned) R.string.model_picker_pinned else R.string.model_picker_unpinned) {
                    it != null && (it["pinned"] == "true") == pinned
                }
            },
            onFavorite = { settings ->
                if (settings.endpointId.isBlank()) return@SavedModelPickerAdapter
                favoriteModelsPreferences?.addFavoriteIfAbsent(settings)
                reportSavedAction(ModelIdentity(settings.endpointId, settings.modelId), R.string.model_picker_favorited) {
                    it != null
                }
            },
            onDelete = { target, source ->
                if (source == SavedModelPickerAdapter.Source.RECENT) {
                    RecentModelsPreferences(requireContext(), scope).remove(target)
                    reloadSavedModelRows()
                    render()
                } else {
                    FavoriteRoutingActions.confirmRemove(requireContext()) {
                        val store = favoriteModelsPreferences ?: return@confirmRemove
                        val profile = store.getFavorite(target.modelId, target.endpointId) ?: return@confirmRemove
                        if (store.removeFavoriteModels(setOf(target)) == 1) {
                            RecentModelsPreferences(requireContext(), scope).saveProfile(profile)
                        }
                        reportSavedAction(target, R.string.model_picker_unfavorited) { it == null }
                    }
                }
            },
            scope = scope,
            isSelected = if (parallelPicker) ({ identity -> parallelSelection?.contains(identity) == true }) else null,
            onParameters = if (parallelPicker) ({ target -> openParallelModelConfiguration(target, "parameters") }) else null,
            onReasoning = if (parallelPicker) ({ target -> openParallelModelConfiguration(target, "reasoning") }) else null,
            providerControls = showsProviderControls,
            savedEntry = { savedModels[it] }
        )
        modelList?.adapter = savedModelAdapter
        reloadSavedModelRows()
    }

    private fun buildDraftEndpointObject(context: Context): ApiEndpointObject {
        val args = requireArguments()
        val host = args.getString(ARG_DRAFT_HOST).orEmpty().trim()
        val apiKey = args.getString(ARG_DRAFT_API_KEY).orEmpty()
        val authType = args.getString(ARG_DRAFT_AUTH_TYPE).orEmpty().ifBlank { ApiEndpointObject.AUTH_BEARER }
        val label = args.getString(ARG_DRAFT_LABEL).orEmpty().trim()
        val identityArg = args.getString(ARG_DRAFT_IDENTITY).orEmpty()
        val existing = if (resolvedEndpointId.isNotBlank()) {
            apiEndpointPreferences?.getApiEndpoint(context, resolvedEndpointId)
        } else null
        val identity = if (identityArg == ApiEndpointObject.IDENTITY_OPENROUTER ||
            existing?.identity == ApiEndpointObject.IDENTITY_OPENROUTER ||
            ApiEndpointObject.isRecognizedOpenRouterUrl(host)
        ) {
            ApiEndpointObject.IDENTITY_OPENROUTER
        } else {
            ApiEndpointObject.IDENTITY_GENERIC
        }
        return ApiEndpointObject(
            label = label.ifBlank { existing?.label.orEmpty() },
            host = host,
            apiKey = apiKey,
            authType = authType,
            model = args.getString("name").orEmpty(),
            id = resolvedEndpointId,
            identity = identity,
            imageCapabilityByModel = existing?.imageCapabilityByModel.orEmpty(),
            toolCapabilityByModel = existing?.toolCapabilityByModel.orEmpty(),
            reasoningCapabilityByModel = existing?.reasoningCapabilityByModel.orEmpty(),
            pdfCapabilityByModel = existing?.pdfCapabilityByModel.orEmpty()
        )
    }

    private fun configureCatalog(savedProfileId: String?) {
        val list = modelList ?: return
        val context = requireContext()
        val profiles = if (endpointEditorPicker) {
            listOfNotNull(apiEndpointObject)
        } else {
            apiEndpointPreferences?.getApiEndpointsList(context).orEmpty()
                .filter { !(providerScreenPicker || chatEndpointPicker) || it.id == resolvedEndpointId }
        }
        catalog = ModelPickerCatalog(
            LayoutInflater.from(context).inflate(R.layout.view_model_browser_controls, list, false),
            profiles,
            savedProfileId ?: resolvedEndpointId,
            viewLifecycleOwner.lifecycleScope,
            onChanged = ::render,
            onFailure = { endpoint, error ->
                showProviderError(error.message, endpointLabel = endpoint.label.ifBlank { endpoint.host })
            },
            preferences = requireNotNull(apiEndpointPreferences),
            onCatalogReceived = ::refreshChatCatalogCapabilities,
            rawCatalog = rawModelCatalog,
            imageModels = imageMode,
            persistCatalogCapabilities = !endpointEditorPicker,
            onManualModelSubmitted = { endpoint, typedModel ->
                handleModelSelection(typedModel, endpoint.id, RoutingChoice.Saved)
            }
        )
        catalog?.bindProfileField(requireView().findViewById(R.id.model_browser_header_profile))
        list.setItemsCanFocus(true)
        list.setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView, scrollState: Int) = Unit

            override fun onScroll(view: AbsListView, first: Int, visible: Int, total: Int) {
                if (pickerTab == PickerTab.VIEW_ALL && visible > 0 && first + visible >= total - 5) {
                    list.post { if (pickerTab == PickerTab.VIEW_ALL) catalog?.loadMore() }
                }
            }
        })
    }

    private fun refreshChatCatalogCapabilities(
        endpoint: ApiEndpointObject,
        result: ApiEndpointPreferences.CatalogResult
    ) {
        endpoint.reasoningCapabilityByModel = result.endpoint.reasoningCapabilityByModel
        endpoint.imageCapabilityByModel = result.endpoint.imageCapabilityByModel
        catalogReasoningProfile = endpoint.id
        catalogReasoningIndex = result.index
        if (endpoint.id == resolvedEndpointId) apiEndpointObject = result.endpoint
        // The page update renders View All. Favorites and Recent reload their
        // own rows when selected, without immediately rereading the generation.
    }

    private fun showCatalogRows(adapter: SavedModelPickerAdapter) {
        val browser = catalog ?: return
        val endpoint = browser.profile
        val visible = browser.visibleEntries()
        val rows = if (endpoint == null || visible.isEmpty()) emptyList() else {
            val reasoning = catalogReasoningIndex.takeIf { catalogReasoningProfile == endpoint.id }
                ?: EndpointReasoningCapability.index(
                    endpoint.reasoningCapabilityByModel,
                    ReasoningProviderPath.forEndpoint(endpoint.host, endpoint.hasOpenRouterCatalogAuthority())
                ).also {
                    catalogReasoningProfile = endpoint.id
                    catalogReasoningIndex = it
                }
            visible.map { entry ->
                val saved = savedModels[ModelIdentity(endpoint.id, entry.id)]
                val settings = saved?.let { favoriteModelsPreferences?.decodeFavorite(it) }
                    ?: FavoriteModelObject(entry.id, endpoint.id)
                SavedModelPickerAdapter.Row(
                    settings, "", "", endpoint.isOpenRouterRouting(),
                    reasoning, saved != null, saved?.get("pinned") == "true", entry.advertisesReasoning
                )
            }
        }
        adapter.submit(rows, "", SavedModelPickerAdapter.Source.CATALOG)
    }

    private fun openRoutingSettings(target: ModelIdentity) {
        if (checkingProvider) return
        val prefs = apiEndpointPreferences ?: return
        val favorites = favoriteModelsPreferences ?: return
        FavoriteRoutingActions.buildRoutingIntent(
            requireContext(), prefs, favorites, target.modelId, target.endpointId,
            returnOnBackAfterSave = chatPicker,
            chatId = chatIdForRouting(),
            scope = scope
        )?.let {
            if (chatPicker) pendingRoutingTarget = target
            if (parallelPicker) {
                val settings = parallelSelection?.models?.firstOrNull { model -> model.identity == target }?.settings()
                    ?: favorites.getFavorite(target.modelId, target.endpointId)
                    ?: FavoriteModelObject(target.modelId, target.endpointId)
                ParallelPickerRouting.prepare(it, settings)
            }
            chooseProviderLauncher.launch(it)
        }
    }

    /** The chat's id for the provider screen, only for the chat picker. */
    private fun chatIdForRouting(): String =
        if (chatPicker && !modelRulePicker && !parallelPicker) requireArguments().getString("chatId").orEmpty() else ""

    /** Favorites save the dropdown choice in place. Only a separate card tap
     *  commits the model to Quick Settings. Recent keeps its one-use selection. */
    private fun pickProvider(row: SavedModelPickerAdapter.Row, source: SavedModelPickerAdapter.Source, slug: String) {
        val target = row.identity
        if (row.supportsServiceTier) {
            val tier = org.teslasoft.assistant.providers.ServiceTier.fromSerialized(slug)
            if (parallelPicker) {
                val routing = row.settings.copy().apply { serviceTier = tier.serialized }
                finishModelSelection(target.modelId, target.endpointId, RoutingChoice.Use(routing), updateParallelSelection = true)
                return
            }
            if (modelRulePicker) {
                finishModelSelection(target.modelId, target.endpointId)
                return
            }
            if (source == SavedModelPickerAdapter.Source.FAVORITES) {
                val favorites = favoriteModelsPreferences ?: return
                val favorite = favorites.getFavorite(target.modelId, target.endpointId) ?: return
                favorite.serviceTier = tier.serialized
                favorites.addFavoriteModel(favorite, carryRecentRouting = false)
                reloadSavedModelRows()
                render()
            } else {
                val routing = row.settings.copy().apply { serviceTier = tier.serialized }
                if (dedicatedPicker) DedicatedModelRouting.of(scope).recordRecent(requireContext(), routing)
                else RecentModelsPreferences(requireContext(), scope).recordUse(target.modelId, target.endpointId)
                handleModelSelection(target.modelId, target.endpointId, RoutingChoice.Use(routing))
            }
            return
        }
        if (parallelPicker) {
            val routing = row.settings.copy().apply {
                routingType = FavoriteModelObject.ROUTING_ONLY
                selectedProvider = slug
            }
            finishModelSelection(target.modelId, target.endpointId, RoutingChoice.Use(routing), updateParallelSelection = true)
            return
        }
        if (modelRulePicker) {
            finishModelSelection(target.modelId, target.endpointId)
            return
        }
        if (source == SavedModelPickerAdapter.Source.FAVORITES) {
            val favorites = favoriteModelsPreferences ?: return
            val favorite = favorites.getFavorite(target.modelId, target.endpointId) ?: return
            if (favorite.routingType == FavoriteModelObject.ROUTING_PREFERRED) {
                val reordered = buildList {
                    add(slug)
                    favorite.providerOrder.forEach { existing ->
                        if (existing.isNotBlank() && !existing.equals(slug, ignoreCase = true)) {
                            add(existing)
                        }
                    }
                }
                favorite.providerOrder = reordered
                favorites.addFavoriteModel(favorite, carryRecentRouting = false)
            } else {
                val previousOnly = favorite.selectedProvider
                val updatedFavorites = buildList {
                    add(slug)
                    if (previousOnly.isNotBlank() && !previousOnly.equals(slug, ignoreCase = true)) {
                        add(previousOnly)
                    }
                    favorite.favoriteProviders.forEach { existing ->
                        if (existing.isNotBlank() && none { it.equals(existing, ignoreCase = true) }) {
                            add(existing)
                        }
                    }
                }
                favorite.routingType = FavoriteModelObject.ROUTING_ONLY
                favorite.selectedProvider = slug
                favorites.addFavoriteModel(favorite, carryRecentRouting = false)
                favorites.setFavoriteProviders(target.modelId, target.endpointId, updatedFavorites)
            }
            reloadSavedModelRows()
            render()
        } else {
            val routing = row.settings.copy().apply {
                routingType = FavoriteModelObject.ROUTING_ONLY
                selectedProvider = slug
            }
            RecentOnlyProvidersStore.get(requireContext(), scope).record(target.endpointId, target.modelId, slug)
            if (dedicatedPicker) DedicatedModelRouting.of(scope).recordRecent(requireContext(), routing)
            else RecentModelsPreferences(requireContext(), scope).recordUse(target.modelId, target.endpointId)
            handleModelSelection(target.modelId, target.endpointId, RoutingChoice.Use(routing))
        }
    }

    private fun reloadSavedModelRows() {
        val context = context ?: return
        val store = favoriteModelsPreferences ?: return
        val endpoints = apiEndpointPreferences?.getApiEndpointsList(context).orEmpty().associateBy { it.id }
        val saved = store.getFavoriteModels().associateBy {
            ModelIdentity(it["endpointId"].orEmpty(), it["modelId"].orEmpty())
        }
        savedModels = saved
        // Reuse the same ordering snapshot while filtering or typing a search.
        favoriteUsageRanks = org.teslasoft.assistant.preferences.FavoriteModelUsage(context, scope)
            .ordered().withIndex().associate { it.value to it.index }
        favoriteAdditionRanks = saved.mapNotNull { (identity, entry) ->
            entry["addedAt"]?.toLongOrNull()?.let { identity to it }
        }.sortedByDescending { it.second }.withIndex().associate { it.value.first to it.index }
        val providerNames = RecentOnlyProvidersStore.get(context, scope)
        val availabilityStore = org.teslasoft.assistant.providers.ProviderAvailabilityStore.get(context)
        val reasoningByEndpoint = mutableMapOf<String, EndpointReasoningCapabilityIndex>()

        val tierOptions = org.teslasoft.assistant.providers.ServiceTier.ALL.map { it.serialized }
        val tierNames = org.teslasoft.assistant.providers.ServiceTier.ALL.map {
            org.teslasoft.assistant.ui.util.ServiceTierSelectorController.label(context, it)
        }

        fun row(settings: FavoriteModelObject): SavedModelPickerAdapter.Row? {
            if ((providerScreenPicker || chatEndpointPicker) && settings.endpointId != resolvedEndpointId) return null
            if (endpointEditorPicker && (resolvedEndpointId.isBlank() || settings.endpointId != resolvedEndpointId)) return null
            val endpoint = endpoints[settings.endpointId] ?: return null
            val entry = saved[ModelIdentity(settings.endpointId, settings.modelId)]
            val isServiceTier = org.teslasoft.assistant.providers.ServiceTierProvider.supportsServiceTier(endpoint)
            val route = if (isServiceTier) {
                org.teslasoft.assistant.ui.util.ServiceTierSelectorController.label(
                    context,
                    org.teslasoft.assistant.providers.ServiceTier.fromSerialized(settings.serviceTier)
                )
            } else {
                when (settings.routingType) {
                    FavoriteModelObject.ROUTING_ONLY -> providerNames.displayName(settings.selectedProvider)
                        .ifBlank { getString(R.string.choose_provider_routing_only) }
                    FavoriteModelObject.ROUTING_PREFERRED -> {
                        val top = settings.providerOrder.firstOrNull().orEmpty()
                        val topName = if (top.isNotBlank()) providerNames.displayName(top) else ""
                        if (topName.isNotBlank()) "${getString(R.string.choose_provider_routing_preferred)} · $topName"
                        else getString(R.string.choose_provider_routing_preferred)
                    }
                    else -> getString(R.string.provider_filter_quant_any)
                }
            }
            val reasoning = reasoningByEndpoint.getOrPut(endpoint.id) {
                EndpointReasoningCapability.index(
                    endpoint.reasoningCapabilityByModel,
                    ReasoningProviderPath.forEndpoint(endpoint.host, endpoint.hasOpenRouterCatalogAuthority())
                )
            }
            return SavedModelPickerAdapter.Row(
                settings, endpoint.label.ifBlank { endpoint.host }, route, endpoint.isOpenRouterRouting(),
                reasoning,
                saved = entry != null, pinned = entry?.get("pinned") == "true",
                providerOptions = if (isServiceTier) tierOptions else emptyList(),
                providerNames = if (isServiceTier) tierNames else emptyList(),
                defaultProviderUnavailable = if (isServiceTier) false else org.teslasoft.assistant.providers.ProviderRoutingRecovery.unavailableDefault(
                    settings, availabilityStore.known(endpoint.id, settings.modelId, endpoint.host, endpoint.providerDiscoveryPath)
                ),
                supportsServiceTier = isServiceTier
            )
        }

        // Saved alternatives survive temporary outages. Only selection performs
        // its own live availability check before switching the chat.
        fun configured(model: FavoriteModelObject): List<String> = buildList {
            when (model.routingType) {
                FavoriteModelObject.ROUTING_ONLY -> add(model.selectedProvider)
                FavoriteModelObject.ROUTING_PREFERRED -> addAll(model.providerOrder)
            }
            addAll(model.favoriteProviders)
        }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }

        favoriteRows = saved.values.mapNotNull { entry ->
            val favorite = store.decodeFavorite(entry)
            val row = row(favorite) ?: return@mapNotNull null
            if (row.supportsServiceTier || !row.supportsRouting) return@mapNotNull row
            val options = configured(favorite).filterNot {
                org.teslasoft.assistant.providers.ProviderRoutingEnforcer.excluded(it, favorite.ignoredProviders)
            }
            row.copy(providerOptions = options, providerNames = options.map(providerNames::displayName))
        }
        val history = RecentModelsPreferences(context, scope)
        val recents = runCatching { history.history() }.getOrNull()
        recentAdditionRanks = recents?.additionOrder.orEmpty().withIndex().associate { it.value to it.index }
        recentRows = recents?.models.orEmpty()
            .filterNot { ModelIdentity(it.endpointId, it.modelId) in saved }
            .mapNotNull { recent ->
                row(recent)?.let { row ->
                    if (row.supportsServiceTier) return@let row
                    val favorites = saved[row.identity]?.let { configured(store.decodeFavorite(it)) }
                        ?: recent.favoriteProviders
                    val endpoint = endpoints.getValue(row.identity.endpointId)
                    val history = org.teslasoft.assistant.providers.ProviderRoutingRecovery.visibleProviders(
                        providerNames.recents(recent.endpointId, recent.modelId),
                        availabilityStore.known(endpoint.id, recent.modelId, endpoint.host, endpoint.providerDiscoveryPath)
                    )
                    val options = RecentOnlyProviders.quickSettingsOptions(
                        "", favorites + configured(recent), history, recent.ignoredProviders
                    )
                    if (!row.supportsRouting || options.isEmpty()) row
                    else row.copy(
                        providerOptions = options,
                        providerNames = options.map { slug ->
                            val name = providerNames.displayName(slug)
                            if (favorites.any { it.equals(slug, ignoreCase = true) }) {
                                getString(R.string.provider_favorite_option, name)
                            } else name
                        }
                    )
                }
            }
    }

    /** The header Back returns to Favorites from the other tabs. */
    private fun handleBack() {
        if (chatPicker) {
            if (pickerTab == PickerTab.FAVORITES || (endpointEditorPicker && resolvedEndpointId.isBlank())) dismiss()
            else showPickerTab(PickerTab.FAVORITES)
        } else if (showingAll && !imageMode && !startsWithAllModels) {
            showingAll = false
            fieldSearch?.setText("")
            query = ""
            render()
        } else {
            dismiss()
        }
    }

    private fun reloadFavorites() {
        if (chatPicker) {
            reloadSavedModelRows()
        } else {
            favorites = favoriteModelsPreferences?.getFavoriteModels(resolvedEndpointId) ?: arrayListOf()
        }
    }

    /** Decide, from the current mode/search/catalog state, which list to show
     *  and whether the "View all" button and spinner belong on screen. */
    private fun render() {
        if (!isAdded || modelList == null) return
        parallelSelection?.let { draft ->
            view?.findViewById<TextView>(R.id.parallel_picker_count)?.text =
                if (replacing) getString(R.string.parallel_choose_one) else getString(R.string.parallel_picker_count, draft.models.size)
            view?.findViewById<View>(R.id.parallel_picker_done)?.isEnabled =
                if (replacing) draft.models.size == 1 else draft.models.size >= ExperimentalSetup.MIN_MODELS
        }
        val allMode = if (chatPicker) pickerTab == PickerTab.VIEW_ALL
            else imageMode || showingAll || query.isNotEmpty()

        if (chatPicker) {
            val showProfile = allMode && catalog?.hasProfileChoice == true
            selectorTitle?.isVisible = !showProfile
            view?.findViewById<TextView>(R.id.catalog_title)?.apply {
                text = selectorTitle?.text
                isVisible = showProfile
            }
            view?.findViewById<View>(R.id.model_browser_header_profile)?.isVisible = showProfile
            btnFavorites?.isChecked = pickerTab == PickerTab.FAVORITES
            btnRecent?.isChecked = pickerTab == PickerTab.RECENT
            btnViewAll?.isChecked = allMode
            view?.findViewById<View>(R.id.field_search)?.isVisible = !allMode
            view?.findViewById<View>(R.id.model_picker_sort)?.apply {
                isVisible = !allMode
                val sort = if (pickerTab == PickerTab.FAVORITES) favoriteSort else recentSort
                contentDescription = context.getString(R.string.mem_filter_sort) + ", " + context.getString(sort.label)
            }
            progressBar?.isVisible = checkingProvider || (allMode && catalog?.loading == true)
            val adapter = savedModelAdapter ?: return
            val header = catalog?.header
            if (header != null && catalogHeaderAttached != allMode) {
                catalogHeaderAttached = allMode
                if (allMode) modelList?.addHeaderView(header, null, false)
                else modelList?.removeHeaderView(header)
            }
            when (pickerTab) {
                PickerTab.FAVORITES -> {
                    adapter.submit(favoriteSort.ordered(favoriteRows, favoriteAdditionRanks, favoriteUsageRanks), query, SavedModelPickerAdapter.Source.FAVORITES)
                }
                PickerTab.RECENT -> adapter.submit(recentSort.ordered(recentRows, recentAdditionRanks,
                    recentRows.withIndex().associate { it.value.identity to it.index }),
                    query, SavedModelPickerAdapter.Source.RECENT)
                PickerTab.VIEW_ALL -> showCatalogRows(adapter)
            }
            return
        }

        btnViewAll?.visibility = if (!imageMode && !showingAll && query.isEmpty()) View.VISIBLE else View.GONE
        progressBar?.visibility = if (allMode && !catalogLoaded) View.VISIBLE else View.GONE

        if (allMode) {
            val filtered = if (query.isEmpty()) {
                ArrayList(availableModels)
            } else {
                // Preserve the existing bidirectional substring match, ignoring capitalization.
                ArrayList(availableModels.filter { item -> item.contains(query, ignoreCase = true) || query.contains(item, ignoreCase = true) })
            }
            val adapter = ModelListAdapter(
                requireContext(),
                filtered,
                requireArguments().getString("chatId").toString(),
                resolvedEndpointId,
                reasoningCapabilityIndex
            )
            adapter.setOnItemClickListener(modelSelectedListener)
            modelList?.adapter = adapter
        } else {
            val endpointId = resolvedEndpointId
            val adapter = FavoriteModelListAdapter(
                requireContext(),
                ArrayList(favorites),
                requireArguments().getString("chatId").toString(),
                showRoutingGear = true,
                reasoningCapabilityIndexes = if (endpointId.isBlank()) emptyMap()
                    else mapOf(endpointId to reasoningCapabilityIndex)
            )
            adapter.setOnItemClickListener(favoriteSelectedListener)
            modelList?.adapter = adapter
        }
    }

    private fun refreshReasoningCapabilityIndex(
        capabilityJson: String? = apiEndpointObject?.reasoningCapabilityByModel,
        providerPath: org.teslasoft.assistant.reasoning.ReasoningProviderPath? = null
    ) {
        val endpoint = apiEndpointObject
        reasoningCapabilityIndex = org.teslasoft.assistant.reasoning.EndpointReasoningCapability.index(
            capabilityJson,
            providerPath ?: if (endpoint == null) {
                org.teslasoft.assistant.reasoning.ReasoningProviderPath.GENERIC_OPENAI_COMPATIBLE
            } else {
                org.teslasoft.assistant.reasoning.ReasoningProviderPath.forEndpoint(
                    endpoint.host,
                    endpoint.hasOpenRouterCatalogAuthority()
                )
            }
        )
    }

    /** Catalog fetch for the feature-specific pickers. The chat browser uses
     * [ModelPickerCatalog] for profile switching, filtering and pagination. */
    private fun startCatalogFetch() {
        val endpoint = apiEndpointObject ?: return
        if (imageMode) {
            lifecycleScope.launch {
                try {
                    val models = kotlinx.coroutines.withContext(Dispatchers.IO) {
                        org.teslasoft.assistant.imagegen.ImageCatalogClient.models(endpoint)
                    }
                    if (!isAdded) return@launch
                    availableModels.clear()
                    availableModels.addAll(models.filter { it.hasDisplayableOutput() }.map { it.id })
                    catalogLoaded = true
                    render()
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (isAdded) showProviderError(failure.message, failure)
                }
            }
            return
        }
        // OpenRouter's raw catalog contains both ids and authoritative
        // reasoning metadata. Use it as the one shared request instead of an
        // SDK id fetch plus a disposable second capability fetch.
        if (endpoint.hasOpenRouterCatalogAuthority() || startsWithAllModels || rawModelCatalog) {
            startRawModelsRequest()
            return
        }

        val extraHeaders: Map<String, String> = when (endpoint.authType) {
            ApiEndpointObject.AUTH_X_API_KEY -> mapOf("x-api-key" to endpoint.apiKey)
            ApiEndpointObject.AUTH_API_KEY -> mapOf("api-key" to endpoint.apiKey)
            else -> emptyMap()
        }

        val config = OpenAIConfig(
            token = endpoint.apiKey,
            logging = LoggingConfig(LogLevel.None, Logger.Simple),
            timeout = Timeout(socket = 30.seconds),
            organization = null,
            headers = extraHeaders,
            host = OpenAIHost(endpoint.host),
            proxy = null,
            retry = RetryStrategy()
        )
        val ai = OpenAI(config)

        CoroutineScope(Dispatchers.Main).launch {
            try {
                val models: List<Model> = ai.models()
                availableModels.clear()
                for (model in models) {
                    if (!model.id.id.contains("tts") && !model.id.id.contains("dall") && !model.id.id.contains("whisper") && !model.id.id.contains("embedding") && !model.id.id.contains("vision")) {
                        availableModels.add(model.id.id)
                    } else if (model.id.id.contains("ft:") || model.id.id.contains(":ft")) {
                        availableModels.add(model.id.id)
                    }
                }
                    catalogLoaded = true
                render()
            } catch (_: Exception) {
                startRawModelsRequest()
            }
        }
    }

    /** Plain GET {base}models with the endpoint's auth mode; the parsed
     *  response lands in [requestListener]. Used as the fallback when the SDK
     *  path fails, and as the primary path in image/provider-wide modes. */
    private fun startRawModelsRequest() {
        requestNetwork = RequestNetwork((mContext as Activity?) ?: return)
        val authHeaders = HashMap<String, Any>()
        val apiKey = apiEndpointObject?.apiKey ?: ""
        when (apiEndpointObject?.authType) {
            ApiEndpointObject.AUTH_X_API_KEY -> authHeaders["x-api-key"] = apiKey
            ApiEndpointObject.AUTH_API_KEY -> authHeaders["api-key"] = apiKey
            else -> authHeaders["Authorization"] = "Bearer $apiKey"
        }
        requestNetwork?.setHeaders(authHeaders)
        val endpoint = apiEndpointObject
        val base = (endpoint?.host ?: "").let { if (it.isBlank() || it.endsWith("/")) it else "$it/" }
        when (endpoint?.let {
            org.teslasoft.assistant.preferences.includes.ImageCapabilityProvider.forEndpoint(it)
        }) {
            org.teslasoft.assistant.preferences.includes.ImageCapabilityProvider.NANOGPT ->
                requestNetwork?.startRequestNetwork(
                    "GET", base + "models?detailed=true", "A", requestListener
                )
            org.teslasoft.assistant.preferences.includes.ImageCapabilityProvider.VENICE ->
                requestNetwork?.startRequestNetwork(
                    "GET", base + "models?type=text", "A", requestListener
                )
            else -> requestNetwork?.startRequestNetwork("GET", base + "models", "A", requestListener)
        }
    }

    private fun logReasoningCatalogRefresh(success: Boolean) {
        if (!isAdded) return
        val endpoint = apiEndpointObject ?: return
        if (!endpoint.hasOpenRouterCatalogAuthority()) return
        val model = preferences?.getModel().orEmpty()
        val capability = org.teslasoft.assistant.reasoning.EndpointReasoningCapability.resolve(
            endpoint.reasoningCapabilityByModel,
            model,
            providerPath = org.teslasoft.assistant.reasoning.ReasoningProviderPath.OPENROUTER
        )
        val efforts = capability.supportedEfforts.joinToString(",") { it.serialized }
            .ifEmpty { "unknown" }
        org.teslasoft.assistant.preferences.Logger.logAsync(
            requireContext().applicationContext,
            "event",
            "ReasoningCapability",
            if (success) "info" else "warning",
            "Reasoning capability source: ${capability.source}\n" +
                "Catalog refresh: ${if (success) "success" else "unavailable; cache preserved"}\n" +
                "Model: ${model.ifBlank { "(none selected)" }}\n" +
                "Reasoning: ${capability.support}\n" +
                "Supported efforts: $efforts"
        )
    }

    fun interface OnModelSelectedListener {
        fun onModelSelected(model: String)
    }

    fun setModelSelectedListener(listener: OnModelSelectedListener) {
        this.listener = listener
    }
}
