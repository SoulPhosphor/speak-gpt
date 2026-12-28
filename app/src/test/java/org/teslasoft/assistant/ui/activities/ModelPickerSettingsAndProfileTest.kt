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

import android.app.Application
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.materialswitch.MaterialSwitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.FavoriteModelParameters
import org.teslasoft.assistant.preferences.FavoriteModelsPreferences
import org.teslasoft.assistant.preferences.ModelPickerScope
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.RecentModelsPreferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.providers.ProviderAvailabilityStore
import org.teslasoft.assistant.reasoning.ReasoningCapability

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class ModelPickerSettingsAndProfileTest {

    @Before
    fun resetState() {
        SecurePrefs.clearCacheForTest()
        ApiEndpointPreferences.resetForTest()
        FavoriteModelsPreferences.resetForTest()
    }

    @Test
    fun modelPickerSettingsDefaultsAndPersistenceWork() {
        val owner = Robolectric.buildActivity(ModelPickerSettingsActivity::class.java).setup()
        try {
            val activity = owner.get()
            val prefs = Preferences.getPreferences(activity, "")
            val thinkingSwitch = activity.findViewById<MaterialSwitch>(R.id.switch_thinking_model_indicator)
            val autoSwitch = activity.findViewById<MaterialSwitch>(R.id.switch_auto_switch_provider_default)
            val routingDropdown = activity.findViewById<TextView>(R.id.dropdown_default_routing)
            val recentLimit = activity.findViewById<EditText>(R.id.model_picker_recent_limit)

            assertTrue(thinkingSwitch.isChecked)
            assertFalse(autoSwitch.isChecked)
            assertEquals(activity.getString(R.string.choose_provider_routing_only), routingDropdown.text.toString())
            assertNotNull(recentLimit)

            thinkingSwitch.isChecked = false
            autoSwitch.isChecked = true
            assertFalse(prefs.getThinkingModelIndicatorEnabled())
            assertTrue(prefs.getAutoSwitchProviderDefault())

            recentLimit.setText("7")
            owner.pause()
            assertEquals(7, RecentModelsPreferences(activity).limit())
        } finally {
            owner.stop().destroy()
        }
    }

    @Test
    fun appAppearanceNoLongerContainsMovedModelPickerControlsAndModelSettingsAlwaysEnabled() {
        val owner = Robolectric.buildActivity(AppAppearanceActivity::class.java).setup()
        try {
            val activity = owner.get()
            assertNull(activity.findViewById<View>(R.id.model_picker_recent_limit))
            assertTrue(Preferences.getPreferences(activity, "").getModelSettingsEnabled())
            assertTrue(FavoriteModelParameters.isEnabled(activity))
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun favoriteModelProfileHidesProvidersForSingleProviderEndpointAndShowsAlwaysVisibleParameters() {
        val context = RuntimeEnvironment.getApplication()
        val endpoint = ApiEndpointObject(
            label = "Direct OpenAI",
            host = "https://api.openai.com/v1/",
            apiKey = "",
            id = "direct-ep",
            identity = ApiEndpointObject.IDENTITY_GENERIC
        )
        ApiEndpointPreferences.getApiEndpointPreferences(context).setApiEndpointDefinition(endpoint)
        FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.CHAT)
            .addFavoriteModel(FavoriteModelObject("gpt-4o", "direct-ep"))

        val intent = FavoriteModelProfileActivity.createIntent(context, "gpt-4o", "direct-ep", "")
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            assertEquals("gpt-4o", activity.findViewById<TextView>(R.id.activity_title).text.toString())
            assertEquals(View.GONE, activity.findViewById<View>(R.id.section_providers).visibility)
            // Parameters are always displayed directly (never hidden inside an accordion).
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.temperature_slider).visibility)
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.top_p_slider).visibility)
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun favoriteModelProfileShowsDragHandlesOnlyWhenAutoSwitchOnAndIsolatesDedicatedScopes() {
        val context = RuntimeEnvironment.getApplication()
        val capJson = org.teslasoft.assistant.reasoning.ReasoningCapabilityStore.setAll(
            null,
            mapOf(
                "claude-sonnet" to ReasoningCapability(
                    support = org.teslasoft.assistant.reasoning.ReasoningSupport.KNOWN,
                    effortConfigurable = true,
                    supportedEfforts = listOf(
                        org.teslasoft.assistant.reasoning.ReasoningEffort.LOW,
                        org.teslasoft.assistant.reasoning.ReasoningEffort.MEDIUM,
                        org.teslasoft.assistant.reasoning.ReasoningEffort.HIGH
                    ),
                    canDisableReasoning = true
                )
            )
        )
        val endpoint = ApiEndpointObject(
            label = "My OpenRouter",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "",
            id = "or-ep",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER,
            reasoningCapabilityByModel = capJson
        )
        ApiEndpointPreferences.getApiEndpointPreferences(context).setApiEndpointDefinition(endpoint)

        val chatFavs = FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.CHAT)
        chatFavs.addFavoriteModel(
            FavoriteModelObject(
                modelId = "claude-sonnet",
                endpointId = "or-ep",
                routingType = FavoriteModelObject.ROUTING_ONLY,
                selectedProvider = "anthropic",
                favoriteProviders = listOf("anthropic", "together"),
                autoSwitchProvider = false
            )
        )
        ProviderAvailabilityStore.get(context).remember(
            "or-ep", "claude-sonnet", endpoint.host,
            ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH,
            setOf("anthropic")
        )
        val storedKnown = ProviderAvailabilityStore.get(context).known(
            "or-ep", "claude-sonnet", endpoint.host, ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH
        )
        val storedFav = chatFavs.getFavorite("claude-sonnet", "or-ep")

        val scannerFavs = FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.MEMORY_SCANNER)
        scannerFavs.addFavoriteModel(FavoriteModelObject("claude-sonnet", "or-ep").apply { temperature = 0.2f })

        val intent = FavoriteModelProfileActivity.createIntent(context, "claude-sonnet", "or-ep", "")
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.section_thinking).visibility)
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.section_providers).visibility)
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.btn_add_provider).visibility)
            assertEquals(
                "storedKnown=$storedKnown storedFavProviders=${storedFav?.favoriteProviders} storedFav=$storedFav",
                View.VISIBLE,
                activity.findViewById<View>(R.id.btn_clear_unavailable_providers).visibility
            )

            val recycler = activity.findViewById<RecyclerView>(R.id.list_profile_providers)
            recycler.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST)
            )
            recycler.layout(0, 0, 1080, 1000)

            val autoSwitch = activity.findViewById<MaterialSwitch>(R.id.switch_auto_switch_provider)
            assertFalse(autoSwitch.isChecked)
            assertEquals(
                View.GONE,
                recycler.findViewHolderForAdapterPosition(0)!!.itemView.findViewById<View>(R.id.btn_drag_provider).visibility
            )

            // Turning auto-switch ON reveals drag handles.
            autoSwitch.isChecked = true
            recycler.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST)
            )
            recycler.layout(0, 0, 1080, 1000)
            assertEquals(
                View.VISIBLE,
                recycler.findViewHolderForAdapterPosition(0)!!.itemView.findViewById<View>(R.id.btn_drag_provider).visibility
            )

            // Saving chat favorite persists autoSwitchProvider and never touches Memory Scanner favorite.
            activity.findViewById<View>(R.id.btn_save).performClick()
            val savedChat = chatFavs.getFavorite("claude-sonnet", "or-ep")!!
            assertEquals(true, savedChat.autoSwitchProvider)
            val savedScanner = scannerFavs.getFavorite("claude-sonnet", "or-ep")!!
            assertEquals(0.2f, savedScanner.temperature)
            assertNull(savedScanner.autoSwitchProvider)
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun profileRejectsMismatchedChooseProviderIdentityAndPreservesExplicitAutomaticRouting() {
        val context = RuntimeEnvironment.getApplication()
        val endpoint = ApiEndpointObject(
            label = "My OpenRouter",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "",
            id = "or-ep",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER
        )
        ApiEndpointPreferences.getApiEndpointPreferences(context).setApiEndpointDefinition(endpoint)
        val chatFavs = FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.CHAT)
        chatFavs.addFavoriteModel(
            FavoriteModelObject(
                modelId = "claude-sonnet",
                endpointId = "or-ep",
                routingType = FavoriteModelObject.ROUTING_AUTOMATIC,
                selectedProvider = "",
                favoriteProviders = listOf("anthropic", "together")
            )
        )

        val intent = FavoriteModelProfileActivity.createIntent(context, "claude-sonnet", "or-ep", "")
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            // Finding 1: mismatched model or endpoint from Choose Provider must be ignored.
            val wrongModel = android.content.Intent()
                .putExtra(ChooseProviderActivity.EXTRA_MODEL, "other-model")
                .putExtra(ChooseProviderActivity.EXTRA_ENDPOINT_ID, "or-ep")
                .putExtra(ChooseProviderActivity.EXTRA_ROUTING_TYPE, FavoriteModelObject.ROUTING_ONLY)
                .putExtra(ChooseProviderActivity.EXTRA_SELECTED_PROVIDER, "fireworks")
            assertFalse(activity.applyChooseProviderResult(wrongModel))

            val wrongEndpoint = android.content.Intent()
                .putExtra(ChooseProviderActivity.EXTRA_MODEL, "claude-sonnet")
                .putExtra(ChooseProviderActivity.EXTRA_ENDPOINT_ID, "other-ep")
                .putExtra(ChooseProviderActivity.EXTRA_ROUTING_TYPE, FavoriteModelObject.ROUTING_ONLY)
                .putExtra(ChooseProviderActivity.EXTRA_SELECTED_PROVIDER, "fireworks")
            assertFalse(activity.applyChooseProviderResult(wrongEndpoint))

            // Finding 2: saving a favorite that has favoriteProviders but Automatic routing must keep Automatic.
            activity.findViewById<View>(R.id.btn_save).performClick()
            val saved = chatFavs.getFavorite("claude-sonnet", "or-ep")!!
            assertEquals(FavoriteModelObject.ROUTING_AUTOMATIC, saved.routingType)
            assertEquals(listOf("anthropic", "together"), saved.favoriteProviders)
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun draggingProviderKeepsAdapterOrderAfterRebindAndRestoreDefaultsRetainsOtherDirtyEdits() {
        val context = RuntimeEnvironment.getApplication()
        val endpoint = ApiEndpointObject(
            label = "My OpenRouter",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "",
            id = "or-ep",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER
        )
        ApiEndpointPreferences.getApiEndpointPreferences(context).setApiEndpointDefinition(endpoint)
        val chatFavs = FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.CHAT)
        chatFavs.addFavoriteModel(
            FavoriteModelObject(
                modelId = "claude-sonnet",
                endpointId = "or-ep",
                routingType = FavoriteModelObject.ROUTING_ONLY,
                selectedProvider = "anthropic",
                favoriteProviders = listOf("anthropic", "together"),
                autoSwitchProvider = true
            )
        )

        val intent = FavoriteModelProfileActivity.createIntent(context, "claude-sonnet", "or-ep", "")
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            val recycler = activity.findViewById<RecyclerView>(R.id.list_profile_providers)
            fun layoutRecycler() {
                recycler.measure(
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST)
                )
                recycler.layout(0, 0, 1080, 1000)
            }
            layoutRecycler()

            // Finding 4: drag move updates adapter backing list so rebinding after toggling auto-switch preserves order.
            assertTrue(activity.moveProvider(0, 1))
            activity.findViewById<MaterialSwitch>(R.id.switch_auto_switch_provider).isChecked = false
            layoutRecycler()
            val firstDisplayed = recycler.findViewHolderForAdapterPosition(0)!!
                .itemView.findViewById<TextView>(R.id.text_provider_name).text.toString()
            assertEquals("together", firstDisplayed.lowercase())

            // Finding 5: Restore Defaults resets parameters without erasing unsaved provider/auto-switch dirty state.
            assertTrue(activity.hasUnsavedChanges())
            activity.restoreDefaults()
            assertTrue(activity.hasUnsavedChanges())
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun chatModelRoutingSaveCarriesInitializedAutoSwitchDefaultOntoExistingFavorite() {
        val context = RuntimeEnvironment.getApplication()
        val endpoint = ApiEndpointObject(
            label = "My OpenRouter",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "",
            id = "or-ep",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER
        )
        ApiEndpointPreferences.getApiEndpointPreferences(context).setApiEndpointDefinition(endpoint)
        val chatFavs = FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.CHAT)
        chatFavs.addFavoriteModel(
            FavoriteModelObject(
                modelId = "claude-sonnet",
                endpointId = "or-ep",
                routingType = FavoriteModelObject.ROUTING_AUTOMATIC,
                favoriteProviders = listOf("anthropic", "together"),
                autoSwitchProvider = null
            )
        )

        val chatPrefs = Preferences.getPreferences(context, "chat-test")
        val routing = FavoriteModelObject(
            modelId = "claude-sonnet",
            endpointId = "or-ep",
            routingType = FavoriteModelObject.ROUTING_ONLY,
            selectedProvider = "anthropic",
            autoSwitchProvider = true
        )
        org.teslasoft.assistant.preferences.ChatModelRouting.save(context, chatPrefs, routing)

        // Finding 3: initialized autoSwitchProvider is persisted on the actual favorite.
        val saved = chatFavs.getFavorite("claude-sonnet", "or-ep")!!
        assertEquals(true, saved.autoSwitchProvider)
        val plan = org.teslasoft.assistant.providers.ChatProviderAutoSwitch.resolveSwitch(saved, saved)
        assertNotNull(plan)
        assertEquals("together", plan!!.nextProvider)
    }

    @Test
    fun profileReopeningProviderEditorUsesCurrentDraftAndReconcilesFavoriteMenuActions() {
        val context = RuntimeEnvironment.getApplication()
        val endpoint = ApiEndpointObject(
            label = "My OpenRouter",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "",
            id = "or-ep",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER
        )
        ApiEndpointPreferences.getApiEndpointPreferences(context).setApiEndpointDefinition(endpoint)
        val chatFavs = FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.CHAT)
        chatFavs.addFavoriteModel(
            FavoriteModelObject(
                modelId = "claude-sonnet",
                endpointId = "or-ep",
                routingType = FavoriteModelObject.ROUTING_PREFERRED,
                providerOrder = listOf("anthropic", "together"),
                favoriteProviders = listOf("anthropic", "together"),
                ignoredProviders = listOf("bad-prov"),
                allowFallbacks = false,
                autoSwitchProvider = true
            )
        )

        val intent = FavoriteModelProfileActivity.createIntent(context, "claude-sonnet", "or-ep", "")
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            val recycler = activity.findViewById<RecyclerView>(R.id.list_profile_providers)
            recycler.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST)
            )
            recycler.layout(0, 0, 1080, 1000)

            // Remove "together" in the profile draft (without saving yet).
            recycler.findViewHolderForAdapterPosition(1)!!
                .itemView.findViewById<View>(R.id.btn_remove_provider).performClick()

            // Reopening ChooseProviderActivity must carry the edited draft, not persisted [anthropic, together].
            val childIntent = activity.buildChooseProviderIntent(addMode = false)
            assertNotNull(childIntent)
            assertTrue(childIntent!!.getBooleanExtra(ChooseProviderActivity.EXTRA_USE_DRAFT_STATE, false))
            assertEquals(listOf("anthropic"), childIntent.getStringArrayListExtra(ChooseProviderActivity.EXTRA_DRAFT_PROVIDER_ORDER))
            assertEquals(listOf("anthropic"), childIntent.getStringArrayListExtra(ChooseProviderActivity.EXTRA_DRAFT_FAVORITE_PROVIDERS))
            assertEquals(listOf("bad-prov"), childIntent.getStringArrayListExtra(ChooseProviderActivity.EXTRA_DRAFT_IGNORED_PROVIDERS))
            assertFalse(childIntent.getBooleanExtra(ChooseProviderActivity.EXTRA_DRAFT_ALLOW_FALLBACKS, true))

            // Saving ChooseProviderActivity with no further edits must not re-add "together".
            val unchangedResult = android.content.Intent()
                .putExtra(ChooseProviderActivity.EXTRA_MODEL, "claude-sonnet")
                .putExtra(ChooseProviderActivity.EXTRA_ENDPOINT_ID, "or-ep")
                .putExtra(ChooseProviderActivity.EXTRA_ROUTING_TYPE, FavoriteModelObject.ROUTING_PREFERRED)
                .putStringArrayListExtra(ChooseProviderActivity.EXTRA_PROVIDER_ORDER, arrayListOf("anthropic"))
                .putStringArrayListExtra(ChooseProviderActivity.EXTRA_IGNORED_PROVIDERS, arrayListOf("bad-prov"))
                .putExtra(ChooseProviderActivity.EXTRA_ALLOW_FALLBACKS, false)
                .putStringArrayListExtra(ChooseProviderActivity.EXTRA_FAVORITE_PROVIDERS, arrayListOf("anthropic"))
            activity.applyChooseProviderResult(unchangedResult)
            assertEquals(1, recycler.adapter?.itemCount)

            // Starring a new provider via the child ⋮ menu (without checking it in orderList) updates the draft
            // without writing to storage until the profile itself is saved.
            val starredResult = android.content.Intent()
                .putExtra(ChooseProviderActivity.EXTRA_MODEL, "claude-sonnet")
                .putExtra(ChooseProviderActivity.EXTRA_ENDPOINT_ID, "or-ep")
                .putExtra(ChooseProviderActivity.EXTRA_ROUTING_TYPE, FavoriteModelObject.ROUTING_PREFERRED)
                .putStringArrayListExtra(ChooseProviderActivity.EXTRA_PROVIDER_ORDER, arrayListOf("anthropic"))
                .putStringArrayListExtra(ChooseProviderActivity.EXTRA_IGNORED_PROVIDERS, arrayListOf("bad-prov"))
                .putExtra(ChooseProviderActivity.EXTRA_ALLOW_FALLBACKS, false)
                .putStringArrayListExtra(ChooseProviderActivity.EXTRA_FAVORITE_PROVIDERS, arrayListOf("anthropic", "fireworks"))
            assertTrue(activity.applyChooseProviderResult(starredResult))
            assertEquals(2, recycler.adapter?.itemCount)

            // Persisted favorite is still untouched until Save is clicked.
            assertEquals(listOf("anthropic", "together"), chatFavs.getFavorite("claude-sonnet", "or-ep")?.favoriteProviders)

            activity.findViewById<View>(R.id.btn_save).performClick()
            assertEquals(listOf("anthropic", "fireworks"), chatFavs.getFavorite("claude-sonnet", "or-ep")?.favoriteProviders)
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun detachedReplyRunAutoSwitchesToNextProviderAfterScreenCloses() {
        val context = RuntimeEnvironment.getApplication()
        val endpoint = ApiEndpointObject(
            label = "My OpenRouter",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "",
            id = "or-ep",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER
        )
        ApiEndpointPreferences.getApiEndpointPreferences(context).setApiEndpointDefinition(endpoint)
        val chatFavs = FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.CHAT)
        chatFavs.addFavoriteModel(
            FavoriteModelObject(
                modelId = "claude-sonnet",
                endpointId = "or-ep",
                routingType = FavoriteModelObject.ROUTING_PREFERRED,
                providerOrder = listOf("anthropic", "together"),
                favoriteProviders = listOf("anthropic", "together"),
                autoSwitchProvider = true
            )
        )

        val chatId = "chat-detached-fallback"
        val chatPrefs = Preferences.getPreferences(context, chatId)
        chatPrefs.setApiEndpointId("or-ep")
        chatPrefs.setModel("claude-sonnet")

        val state = org.teslasoft.assistant.conversation.reply.ChatRequestState().apply {
            this.chatId = chatId
            this.endpoint = endpoint
            this.chatPreferences = chatPrefs
            this.endpointPreferences = ApiEndpointPreferences.getApiEndpointPreferences(context)
        }
        val hooks = org.teslasoft.assistant.conversation.reply.ChatRequestHooks(context, state)
        val fence = org.teslasoft.assistant.ui.chat.ConversationTurnFence()
        val botRow = hashMapOf<String, Any>("isBot" to true, "message" to "")
        org.teslasoft.assistant.preferences.MessageIdentity.ensure(listOf(botRow))

        val host = object : org.teslasoft.assistant.conversation.reply.ReplyRunHost {
            override val model: String = "claude-sonnet"
            override val storageUnavailable: Boolean = false
            override fun conversationSnapshot(): List<Map<String, Any>> = listOf(botRow)
            override fun lastRow(): HashMap<String, Any>? = botRow
            override fun containsRow(row: Map<String, Any>?): Boolean = row === botRow
            override fun saveInBackground() {}
            override fun usageCarrier(): HashMap<String, Any>? = botRow
            override fun lifecycleTurnId(): String = "turn-1"
            override fun replyUpdated(text: String) {}
            override fun replyFinished() {}
            override fun saveRow(row: HashMap<String, Any>) {}
            override fun removeRow(row: HashMap<String, Any>) {}
            override fun reasoningObserved(
                observation: org.teslasoft.assistant.conversation.reply.ReasoningObservationContext,
                learnedCapability: ReasoningCapability?
            ) {}
        }

        val run = org.teslasoft.assistant.conversation.reply.ReplyRun(context, state, hooks, fence, host)
        run.claimRow(org.teslasoft.assistant.preferences.MessageIdentity.idOf(botRow))
        run.dispatched = true

        val attemptGate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val finished = kotlinx.coroutines.CompletableDeferred<Unit>()
        val detachedHost = object : org.teslasoft.assistant.conversation.reply.ReplyRunHost {
            override val model: String = "claude-sonnet"
            override val storageUnavailable: Boolean = false
            override fun conversationSnapshot(): List<Map<String, Any>> = listOf(botRow)
            override fun lastRow(): HashMap<String, Any>? = botRow
            override fun containsRow(row: Map<String, Any>?): Boolean = row === botRow
            override fun saveInBackground() {}
            override fun usageCarrier(): HashMap<String, Any>? = botRow
            override fun lifecycleTurnId(): String = "turn-1"
            override fun replyUpdated(text: String) {}
            override fun replyFinished() { finished.complete(Unit) }
            override fun saveRow(row: HashMap<String, Any>) {}
            override fun removeRow(row: HashMap<String, Any>) {}
            override fun reasoningObserved(
                observation: org.teslasoft.assistant.conversation.reply.ReasoningObservationContext,
                learnedCapability: ReasoningCapability?
            ) {}
        }

        val attempts = java.util.concurrent.atomic.AtomicInteger(0)
        val retryHadGenerationActive = java.util.concurrent.atomic.AtomicBoolean(false)
        run.relayWithProviderAutoSwitch(
            phase = org.teslasoft.assistant.preferences.ResponseLifecycle.PHASE_PRIMARY,
            requestedMaxOutput = 1024,
            source = { _ ->
                kotlinx.coroutines.flow.flow {
                    val attempt = attempts.incrementAndGet()
                    if (attempt == 1) {
                        attemptGate.await()
                        throw IllegalStateException("HTTP 503 Service Unavailable: provider is currently unavailable")
                    }
                    retryHadGenerationActive.set(state.generationRequestActive)
                    emit("Hello from together")
                }
            },
            piece = { text ->
                org.teslasoft.assistant.conversation.reply.ReplyPiece(
                    content = text,
                    contentLength = text.length,
                    finishReason = "stop",
                    id = "chunk-1",
                    promptTokens = null,
                    completionTokens = null,
                    totalTokens = null
                )
            }
        )

        // Simulate the user closing the chat screen before the first provider fails
        // (and ChatSession's finally clearing generationRequestActive).
        run.handOff(detachedHost, run.screenCompletion)
        state.generationRequestActive = false
        run.screenCompletion.complete(Unit)
        attemptGate.complete(Unit)

        val deadline = System.currentTimeMillis() + 10_000L
        while (!finished.isCompleted && System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        assertTrue("Detached reply should complete after auto-switching", finished.isCompleted)
        assertEquals(2, attempts.get())
        assertTrue("Detached retry must keep generationRequestActive true", retryHadGenerationActive.get())
        assertEquals("Hello from together", run.text)
        val effective = org.teslasoft.assistant.preferences.ChatModelRouting.effective(
            context, chatPrefs, "or-ep", "claude-sonnet"
        )
        val notice = org.teslasoft.assistant.providers.ChatProviderAutoSwitch.activeNotice(
            chatPrefs, "or-ep", "claude-sonnet", effective
        )
        assertNotNull(notice)
        assertEquals("anthropic", notice!!.failedProvider)
        assertEquals("together", notice.activeProvider)
        // Favorite primary order must remain untouched.
        assertEquals(listOf("anthropic", "together"), chatFavs.getFavorite("claude-sonnet", "or-ep")?.providerOrder)
    }

    @Test
    fun profilePreservesPreferredOrderAndSamplingDraftValuesAcrossRecreation() {
        val context = RuntimeEnvironment.getApplication()
        val endpoint = ApiEndpointObject(
            label = "My OpenRouter",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "",
            id = "or-ep",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER
        )
        ApiEndpointPreferences.getApiEndpointPreferences(context).setApiEndpointDefinition(endpoint)
        val chatFavs = FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.CHAT)
        chatFavs.addFavoriteModel(
            FavoriteModelObject(
                modelId = "claude-sonnet",
                endpointId = "or-ep",
                routingType = FavoriteModelObject.ROUTING_PREFERRED,
                providerOrder = listOf("anthropic", "together"),
                favoriteProviders = listOf("together", "anthropic", "fireworks"),
                autoSwitchProvider = true
            )
        )

        val intent = FavoriteModelProfileActivity.createIntent(context, "claude-sonnet", "or-ep", "")
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        val savedBundle = android.os.Bundle()
        try {
            val activity = owner.get()
            activity.findViewById<org.teslasoft.assistant.ui.widgets.SamplingParameterControl>(R.id.temperature_slider)
                .configure(org.teslasoft.assistant.ui.widgets.SamplingParameterSpec.TEMPERATURE, 0.35f) {}
            activity.findViewById<org.teslasoft.assistant.ui.widgets.SamplingParameterControl>(R.id.top_p_slider)
                .configure(org.teslasoft.assistant.ui.widgets.SamplingParameterSpec.TOP_P, 0.85f) {}
            activity.findViewById<org.teslasoft.assistant.ui.widgets.SamplingParameterControl>(R.id.frequency_penalty_slider)
                .configure(org.teslasoft.assistant.ui.widgets.SamplingParameterSpec.FREQUENCY_PENALTY, 0.4f) {}
            activity.findViewById<org.teslasoft.assistant.ui.widgets.SamplingParameterControl>(R.id.presence_penalty_slider)
                .configure(org.teslasoft.assistant.ui.widgets.SamplingParameterSpec.PRESENCE_PENALTY, -0.2f) {}
            owner.saveInstanceState(savedBundle)
        } finally {
            owner.pause().stop().destroy()
        }

        // Recreate activity from savedInstanceState (simulating rotation or child activity recreation).
        val recreated = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent)
            .create(savedBundle)
            .start()
            .restoreInstanceState(savedBundle)
            .resume()
        try {
            val activity = recreated.get()
            assertEquals(
                0.35f,
                activity.findViewById<org.teslasoft.assistant.ui.widgets.SamplingParameterControl>(R.id.temperature_slider).value,
                0.01f
            )
            assertEquals(
                0.85f,
                activity.findViewById<org.teslasoft.assistant.ui.widgets.SamplingParameterControl>(R.id.top_p_slider).value,
                0.01f
            )
            assertEquals(
                0.4f,
                activity.findViewById<org.teslasoft.assistant.ui.widgets.SamplingParameterControl>(R.id.frequency_penalty_slider).value,
                0.01f
            )
            assertEquals(
                -0.2f,
                activity.findViewById<org.teslasoft.assistant.ui.widgets.SamplingParameterControl>(R.id.presence_penalty_slider).value,
                0.01f
            )

            // Saving after only changing sampling values must preserve exact Preferred order
            // without reordering or adding starred-only "fireworks" into providerOrder.
            activity.findViewById<View>(R.id.btn_save).performClick()
            val saved = chatFavs.getFavorite("claude-sonnet", "or-ep")!!
            assertEquals(listOf("anthropic", "together"), saved.providerOrder)
        } finally {
            recreated.pause().stop().destroy()
        }
    }
}
