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
}
