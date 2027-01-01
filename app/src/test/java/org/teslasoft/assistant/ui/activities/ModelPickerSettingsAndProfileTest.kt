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
import kotlinx.coroutines.launch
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
import org.teslasoft.assistant.ui.fragments.dialogs.AdvancedModelSelectorDialogFragment
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.FavoriteModelParameters
import org.teslasoft.assistant.preferences.FavoriteModelsPreferences
import org.teslasoft.assistant.preferences.ModelPickerScope
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.RecentModelsPreferences
import org.teslasoft.assistant.preferences.backup.portable.RecentModelsBackup
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.providers.ProviderAvailabilityStore
import org.teslasoft.assistant.reasoning.ReasoningCapability
import org.teslasoft.assistant.reasoning.EndpointReasoningCapability
import org.teslasoft.assistant.reasoning.ReasoningProviderPath
import org.teslasoft.assistant.preferences.models.ModelIdentity
import org.teslasoft.assistant.ui.adapters.SavedModelPickerAdapter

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
    fun profileChoiceBelongsToTheHeaderOnlyForMultipleProfiles() {
        val owner = Robolectric.buildActivity(ModelPickerSettingsActivity::class.java).setup()
        try {
            val activity = owner.get()
            val screen = activity.layoutInflater.inflate(R.layout.fragment_chat_model_picker, null)
            activity.setContentView(screen)
            val field = screen.findViewById<TextView>(R.id.model_browser_header_profile)
            val first = ApiEndpointObject("First", "https://example.org/", "", model = "", id = "one")
            val second = ApiEndpointObject("Second", "https://example.net/", "", model = "", id = "two")
            fun picker(profiles: List<ApiEndpointObject>): org.teslasoft.assistant.ui.fragments.dialogs.ModelPickerCatalog {
                val body = activity.layoutInflater.inflate(R.layout.view_model_browser_controls, null)
                assertNull(body.findViewById<View>(R.id.model_browser_profile_row))
                return org.teslasoft.assistant.ui.fragments.dialogs.ModelPickerCatalog(
                    body, profiles, second.id, kotlinx.coroutines.MainScope(), {}, { _, _ -> },
                    ApiEndpointPreferences.getApiEndpointPreferences(activity), { _, _ -> })
            }
            val single = picker(listOf(first))
            single.bindProfileField(field)
            assertFalse(single.hasProfileChoice)
            assertEquals(View.GONE, field.visibility)
            val multi = picker(listOf(first, second))
            multi.bindProfileField(field)
            assertTrue(multi.hasProfileChoice)
            assertEquals(second.label, field.text.toString())
            assertTrue(field.hasOnClickListeners())
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun catalogHoldsServerOrderAndShowsNoticeUntilLastPageArrives() {
        val owner = Robolectric.buildActivity(ModelPickerSettingsActivity::class.java).setup()
        try {
            val activity = owner.get()
            val header = activity.layoutInflater.inflate(R.layout.view_model_browser_controls, null)
            activity.setContentView(header)
            val picker = org.teslasoft.assistant.ui.fragments.dialogs.ModelPickerCatalog(
                header, emptyList(), "", kotlinx.coroutines.MainScope(), {}, { _, _ -> },
                ApiEndpointPreferences.getApiEndpointPreferences(activity), { _, _ -> })
            fun entry(name: String) = org.teslasoft.assistant.providers.ModelBrowserEntry(
                name, name, null, false, emptyList(), false)
            val entries = linkedMapOf("zulu" to entry("zulu"), "bravo" to entry("bravo"))
            org.robolectric.util.ReflectionHelpers.setField(picker, "entries", entries)
            org.robolectric.util.ReflectionHelpers.setField(picker, "pageLoading", true)
            org.robolectric.util.ReflectionHelpers.setField(picker, "hasModels", true)
            val search = header.findViewById<EditText>(R.id.model_browser_search)
            search.setText(" ")
            header.findViewById<View>(R.id.model_browser_sort).performClick()
            val menu = org.robolectric.shadows.ShadowPopupMenu.getLatestPopupMenu()
            menu.menu.performIdentifierAction(menu.menu.getItem(1).itemId, 0)
            menu.dismiss()
            val message = header.findViewById<TextView>(R.id.model_browser_sort_pending)
            assertTrue(message.isShown)
            assertEquals(listOf("zulu", "bravo"), picker.visibleEntries().map { it.id })
            entries["alpha"] = entry("alpha")
            org.robolectric.util.ReflectionHelpers.setField(picker, "pageLoading", false)
            search.setText("")
            assertFalse(message.isShown)
            assertEquals(listOf("alpha", "bravo", "zulu"), picker.visibleEntries().map { it.id })
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun pencilFocusesSeparateManualFieldAndPreservesSearch() {
        val owner = Robolectric.buildActivity(ModelPickerSettingsActivity::class.java).setup()
        try {
            val activity = owner.get()
            val header = activity.layoutInflater.inflate(R.layout.view_model_browser_controls, null)
            activity.setContentView(header)
            val endpoint = ApiEndpointObject("Test", "https://example.org/", "", model = "", id = "ep")
            var submitted = ""
            org.teslasoft.assistant.ui.fragments.dialogs.ModelPickerCatalog(
                header, listOf(endpoint), endpoint.id, kotlinx.coroutines.MainScope(),
                onChanged = {}, onFailure = { _, _ -> },
                preferences = ApiEndpointPreferences.getApiEndpointPreferences(activity),
                onCatalogReceived = { _, _ -> },
                onManualModelSubmitted = { _, model -> submitted = model }
            )
            val search = header.findViewById<android.widget.EditText>(R.id.model_browser_search)
            val pencil = header.findViewById<View>(R.id.model_browser_manual_toggle)
            val manual = header.findViewById<android.widget.EditText>(R.id.model_browser_manual_field)
            search.requestFocus()
            search.setText("query")
            assertTrue(pencil.isShown)
            assertFalse(manual.isShown)
            pencil.performClick()
            assertTrue(manual.isShown)
            assertTrue(manual.hasFocus())
            manual.setText("custom/model")
            manual.setSelection(0)
            pencil.performClick()
            assertFalse(manual.isShown)
            pencil.performClick()
            assertTrue(manual.hasFocus())
            assertEquals(manual.length(), manual.selectionStart)
            assertEquals("query", search.text.toString())
            header.findViewById<View>(R.id.model_browser_manual_enter).performClick()
            assertEquals("custom/model", submitted)
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun endpointPresetsFollowLaterEditsExceptForOverriddenFields() {
        val context = RuntimeEnvironment.getApplication()
        val endpoints = ApiEndpointPreferences.getApiEndpointPreferences(context)
        val endpoint = ApiEndpointObject("Test", "https://example.org/", "", id = "preset",
            model = "", temperature = 0.5f, topP = 0.8f, streamingDefault = false, maxTokens = 1234, contextWindowTokens = 65536)
        endpoints.setApiEndpointDefinition(endpoint)
        val chat = Preferences.getPreferences(context, "preset-chat")
        chat.setApiEndpointId(endpoint.id)
        chat.setModel("test-model")
        val favorites = FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.CHAT)
        val original = FavoriteModelParameters.apiDefaults(context, "test-model", endpoint.id)
        original.temperature = 0.2f
        FavoriteModelParameters.retainInheritedFields(context, original)
        favorites.addFavoriteModel(original)
        FavoriteModelParameters.applyToChat(context, chat, "test-model", endpoint.id)
        assertEquals(0.8f, chat.getTopP(), 0.001f)
        assertFalse(chat.getStreaming())
        endpoint.streamingDefault = true
        endpoint.topP = 0.4f
        endpoint.temperature = 1.1f
        endpoint.maxTokens = 5678
        endpoints.setApiEndpointDefinition(endpoint)
        assertTrue(chat.getStreaming())
        assertEquals(0.2f, chat.getTemperature(), 0.001f)
        assertEquals(0.4f, chat.getTopP(), 0.001f)
        assertEquals(5678, FavoriteModelParameters.effectiveMaxTokens(context, "test-model", endpoint.id))
        chat.setTemperature(0.3f)
        assertEquals(0.3f, chat.getTemperature(), 0.001f)
        chat.setModel("another")
        FavoriteModelParameters.applyToChat(context, chat, "another", endpoint.id)
        assertEquals(1.1f, chat.getTemperature(), 0.001f)
        assertEquals(65536, endpoints.getApiEndpoint(context, endpoint.id).contextWindowTokens)
    }

    @Test
    fun favoriteAdditionDatesSurviveEditingAndReaddingGetsANewPosition() {
        val context = RuntimeEnvironment.getApplication()
        val endpoint = ApiEndpointObject("Test", "https://example.org/", "", id = "added")
        ApiEndpointPreferences.getApiEndpointPreferences(context).setApiEndpointDefinition(endpoint)
        val favorites = FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.CHAT)
        val first = FavoriteModelObject("zulu", endpoint.id)
        favorites.addFavoriteModel(first)
        favorites.addFavoriteModel(FavoriteModelObject("alpha", endpoint.id))
        fun dates() = favorites.getFavoriteModels(endpoint.id).associate {
            it.getValue("modelId") to it.getValue("addedAt").toLong()
        }
        val before = dates()
        assertTrue(before.getValue("zulu") < before.getValue("alpha"))
        favorites.addFavoriteModel(first.apply { temperature = 0.4f })
        assertEquals(before, dates())
        favorites.removeFavoriteModel(first.modelId, first.endpointId)
        favorites.addFavoriteModel(first)
        assertTrue(dates().getValue("zulu") > before.getValue("alpha"))
    }

    @Test
    fun recentReuseChangesLastUsedButKeepsInsertionOrderUntilRemoved() {
        val prefs = RecentModelsPreferences(RuntimeEnvironment.getApplication())
        prefs.setLimit(3)
        val first = FavoriteModelObject("alpha", "one")
        val second = FavoriteModelObject("alpha", "two")
        prefs.replaceAll(3, listOf(second, first))
        prefs.record(first)
        assertEquals(listOf("one", "two"), prefs.models().map { it.endpointId })
        assertEquals(listOf("two", "one"), prefs.insertionOrder().map { it.endpointId })
        val context = RuntimeEnvironment.getApplication()
        val snapshot = RecentModelsBackup.capture(context)
        val encoded = RecentModelsBackup.encode(snapshot)
        val restored = requireNotNull(RecentModelsBackup.parse(encoded))
        prefs.replaceAll(3, emptyList())
        RecentModelsBackup.apply(context, restored)
        assertEquals(listOf("two", "one"), prefs.insertionOrder().map { it.endpointId })
        assertEquals(listOf("one", "two"), prefs.models().map { it.endpointId })
        encoded.remove("additionOrder")
        val legacy = requireNotNull(RecentModelsBackup.parse(encoded))
        assertTrue(legacy.additionOrder.isEmpty())
        assertEquals(restored.additionOrder, RecentModelsBackup.merge(restored, legacy)?.additionOrder)
        prefs.remove(ModelIdentity("one", "alpha"))
        prefs.record(first)
        assertEquals(listOf("one", "two"), prefs.insertionOrder().map { it.endpointId })
    }

    @Test
    fun savedSortKeepsIndependentPinnedAndUnpinnedGroups() {
        val index = EndpointReasoningCapability.index(null, ReasoningProviderPath.OPENAI)
        val rows = listOf("zulu", "delta", "alpha", "Bravo").mapIndexed { i, name ->
            SavedModelPickerAdapter.Row(FavoriteModelObject(name, "ep"), "Profile", "", false,
                index, saved = true, pinned = i % 2 == 0)
        }
        val added = rows.withIndex().associate { it.value.identity to it.index }
        val used = mapOf(rows[2].identity to 0, rows[1].identity to 1)
        fun sorted(sort: SavedModelPickerAdapter.Sort) = sort.ordered(rows, added, used).map { it.identity.modelId }
        val forward = listOf("alpha", "zulu", "Bravo", "delta")
        val reverse = listOf("zulu", "alpha", "delta", "Bravo")
        assertEquals(forward, sorted(SavedModelPickerAdapter.Sort.A_Z))
        assertEquals(reverse, sorted(SavedModelPickerAdapter.Sort.Z_A))
        assertEquals(forward, sorted(SavedModelPickerAdapter.Sort.OLDEST))
        assertEquals(reverse, sorted(SavedModelPickerAdapter.Sort.NEWEST))
        assertEquals(listOf("alpha", "zulu", "delta", "Bravo"), sorted(SavedModelPickerAdapter.Sort.LAST_USED))
    }

    @Test
    fun favoritesUseRecentHistoryThenAlphabeticalOrderWithinEachPinGroup() {
        val index = EndpointReasoningCapability.index(null, ReasoningProviderPath.OPENAI)
        fun row(model: String, endpoint: String, pinned: Boolean = false) =
            SavedModelPickerAdapter.Row(FavoriteModelObject(model, endpoint), endpoint, "", false,
                index, saved = true, pinned = pinned)
        val rows = listOf(row("Zulu", "other"), row("camel", "two"), row("Bravo", "one"),
            row("Zulu", "one"), row("alpha", "two"), row("Yeti", "two", true),
            row("apple", "one", true), row("Zebra", "one", true))
        val used = mapOf(rows[3].identity to 0, rows[2].identity to 1, rows[7].identity to 2)
        val sort = SavedModelPickerAdapter.Sort.savedOptions.first()
        fun ordered(history: Map<ModelIdentity, Int>) =
            sort.ordered(rows, emptyMap(), history).map { it.identity }
        assertEquals(listOf(7, 6, 5, 3, 2, 4, 1, 0).map { rows[it].identity }, ordered(used))
        assertEquals(listOf(6, 5, 7, 4, 2, 1, 3, 0).map { rows[it].identity }, ordered(emptyMap()))
    }

    @Test
    fun favoriteProviderChangesStayInPickerUntilCardTap() {
        val owner = Robolectric.buildActivity(ModelPickerSettingsActivity::class.java).setup()
        try {
            val activity = owner.get()
            val endpoint = ApiEndpointObject("Router", "https://openrouter.ai/api/v1/", "",
                id = "provider-choice", identity = ApiEndpointObject.IDENTITY_OPENROUTER)
            ApiEndpointPreferences.getApiEndpointPreferences(activity).setApiEndpointDefinition(endpoint)
            val favorites = FavoriteModelsPreferences.getPreferences(activity, ModelPickerScope.CHAT)
            favorites.addFavoriteModel(FavoriteModelObject("test-model", endpoint.id,
                routingType = FavoriteModelObject.ROUTING_PREFERRED,
                providerOrder = listOf("deepinfra", "crusoe")))
            val manager = activity.supportFragmentManager
            val results = mutableListOf<String>()
            manager.setFragmentResultListener(AdvancedModelSelectorDialogFragment.CHAT_SELECTION_RESULT, activity) { _, result ->
                results.add(result.getString(AdvancedModelSelectorDialogFragment.SELECTED_MODEL).orEmpty())
            }
            val picker = AdvancedModelSelectorDialogFragment.newChatEndpointPicker("provider-test", endpoint.id)
            picker.showNow(manager, "provider-picker")
            val list = picker.requireView().findViewById<android.widget.ListView>(R.id.voices_list)
            val root = android.widget.FrameLayout(activity)
            activity.setContentView(root)
            fun bind(): View {
                root.removeAllViews()
                return list.adapter.getView(0, null, list).also { root.addView(it) }
            }
            val first = bind()
            first.findViewById<View>(R.id.favorite_provider_dropdown).performClick()
            val popup = org.robolectric.shadows.ShadowPopupMenu.getLatestPopupMenu()
            popup.menu.performIdentifierAction(popup.menu.getItem(0).itemId, 0)
            popup.dismiss()
            assertEquals(listOf("crusoe", "deepinfra"), favorites.getFavorite("test-model", endpoint.id)?.providerOrder)
            assertTrue(results.isEmpty())
            assertTrue(picker.requireDialog().isShowing)
            val refreshed = bind()
            assertTrue(refreshed.findViewById<TextView>(R.id.favorite_provider_dropdown)
                .text.toString().contains("crusoe", ignoreCase = true))
            refreshed.findViewById<View>(R.id.model_picker_card).performClick()
            assertEquals(listOf("test-model"), results)
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun modelMenuOffersBothDirectionsWithoutRemovingRecentWhenUnfavoriting() {
        val owner = Robolectric.buildActivity(ModelPickerSettingsActivity::class.java).setup()
        try {
            val activity = owner.get()
            val root = android.widget.FrameLayout(activity)
            activity.setContentView(root)
            val target = ModelIdentity("ep", "test-model")
            val settings = FavoriteModelObject(target.modelId, target.endpointId)
            val index = EndpointReasoningCapability.index(null, ReasoningProviderPath.OPENAI)
            var action = ""
            val adapter = SavedModelPickerAdapter(
                activity, "", target, emptySet(),
                onSelect = { _, _ -> action = "select" },
                onProvider = { _, _, slug -> action = slug }, onRoute = {},
                onPin = { _, pin -> action = if (pin) "pin" else "unpin" },
                onFavorite = { action = "favorite" },
                onDelete = { _, source -> action = "remove-$source" }
            )
            val only = settings.copy().apply {
                routingType = FavoriteModelObject.ROUTING_ONLY
                selectedProvider = "deepinfra"
            }
            val onlyRow = SavedModelPickerAdapter.Row(only, "Long API Endpoint Name", "DeepInfra", true,
                index, saved = true, pinned = false, providerOptions = listOf("deepinfra", "crusoe"),
                providerNames = listOf("DeepInfra", "Crusoe"))
            adapter.submit(listOf(onlyRow), "", SavedModelPickerAdapter.Source.FAVORITES)
            val favorite = adapter.getView(0, null, root)
            root.addView(favorite)
            val pill = favorite.findViewById<View>(R.id.favorite_provider_dropdown)
            assertEquals(View.VISIBLE, favorite.findViewById<View>(R.id.favorite_provider_slot).visibility)
            pill.performClick()
            val choices = org.robolectric.shadows.ShadowPopupMenu.getLatestPopupMenu()
            assertEquals(1, choices.menu.size())
            assertEquals("Crusoe", choices.menu.getItem(0).title.toString())
            choices.menu.performIdentifierAction(choices.menu.getItem(0).itemId, 0)
            assertEquals("crusoe", action)
            choices.dismiss()
            adapter.submit(listOf(onlyRow.copy(providerOptions = listOf("deepinfra"),
                providerNames = listOf("DeepInfra"))), "", SavedModelPickerAdapter.Source.FAVORITES)
            adapter.getView(0, favorite, root)
            assertEquals(View.GONE, favorite.findViewById<View>(R.id.favorite_provider_slot).visibility)

            fun tap(source: SavedModelPickerAdapter.Source, saved: Boolean, pinned: Boolean, label: Int, expected: String) {
                val row = SavedModelPickerAdapter.Row(settings, "Profile", "", false, index, saved, pinned)
                adapter.submit(listOf(row), "", source)
                root.removeAllViews()
                val card = adapter.getView(0, null, root)
                root.addView(card)
                action = ""
                card.findViewById<View>(R.id.model_picker_menu).performClick()
                val popup = org.robolectric.shadows.ShadowPopupMenu.getLatestPopupMenu()
                val menu = popup.menu
                val item = (0 until menu.size()).map { menu.getItem(it) }
                    .single { it.title.toString() == activity.getString(label) }
                assertTrue(item.isEnabled)
                menu.performIdentifierAction(item.itemId, 0)
                assertEquals(expected, action)
                popup.dismiss()
            }
            for (source in SavedModelPickerAdapter.Source.values()) {
                if (source != SavedModelPickerAdapter.Source.FAVORITES) {
                    tap(source, false, false, R.string.model_picker_favorite, "favorite")
                }
                tap(source, true, false, R.string.chat_menu_pin, "pin")
                tap(source, true, true, R.string.chat_menu_unpin, "unpin")
                tap(source, true, false, R.string.model_picker_unfavorite, "remove-FAVORITES")
            }
        } finally {
            owner.destroy()
        }
    }

    @Test
    fun endpointEditorSavesDefaultsWithoutSelectingAModelOrChangingFavorites() {
        val context = RuntimeEnvironment.getApplication()
        val endpoints = ApiEndpointPreferences.getApiEndpointPreferences(context)
        // Keep the real endpoint and favorite stores, replacing only the device keystore.
        val credentials = object : ApiEndpointPreferences.SecretStore {
            private val keys = mutableMapOf<String, String>()
            override fun get(key: String): String = keys[key].orEmpty()
            override fun set(key: String, value: String) { keys[key] = value }
        }
        try {
            org.robolectric.util.ReflectionHelpers.setField(endpoints, "secrets", credentials)
            exerciseEndpointEditor(context, endpoints)
        } finally {
            ApiEndpointPreferences.resetForTest()
        }
    }

    private fun exerciseEndpointEditor(context: Application, endpoints: ApiEndpointPreferences) {
        val owner = Robolectric.buildActivity(ApiEndpointEditorActivity::class.java).setup()
        try {
            val editor = owner.get()
            editor.findViewById<EditText>(R.id.field_label).setText("Studio")
            editor.findViewById<EditText>(R.id.field_host).setText("https://generativelanguage.googleapis.com/v1beta/openai/")
            editor.findViewById<EditText>(R.id.field_max_tokens).setText("2048")
            editor.findViewById<EditText>(R.id.field_context_window).setText("65536")
            val appDefault = Preferences.getPreferences(context, "").getStreaming()
            editor.findViewById<View>(R.id.row_streaming).performClick()
            editor.findViewById<View>(R.id.btn_save).performClick()
            val saved = endpoints.getApiEndpointsList(context).single { it.label == "Studio" }
            assertTrue(saved.model.isBlank())
            assertEquals(2048, saved.maxTokens)
            assertEquals(65536, saved.contextWindowTokens)
            assertEquals(!appDefault, saved.streamingDefault)
            assertEquals(appDefault, Preferences.getPreferences(context, "").getStreaming())
        } finally {
            owner.destroy()
        }

        val endpoint = ApiEndpointObject("Router", "https://openrouter.ai/api/v1/", "", model = "google/gemini-test", id = "router")
        endpoints.setApiEndpointDefinition(endpoint)
        val favorites = FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.CHAT)
        favorites.addFavoriteModel(FavoriteModelObject(endpoint.model, endpoint.id,
            routingType = FavoriteModelObject.ROUTING_ONLY, selectedProvider = "deepinfra"))
        val intent = android.content.Intent(context, ApiEndpointEditorActivity::class.java)
            .putExtra("position", 0).putExtra("id", endpoint.id)
        val edit = Robolectric.buildActivity(ApiEndpointEditorActivity::class.java, intent).setup()
        try {
            edit.get().findViewById<EditText>(R.id.field_max_tokens).setText("4096")
            edit.get().findViewById<View>(R.id.btn_save).performClick()
            val saved = endpoints.getApiEndpoint(context, endpoint.id)
            assertEquals(4096, saved.maxTokens)
            assertEquals(endpoint.model, saved.model)
            assertEquals("deepinfra", favorites.getFavorite(endpoint.model, endpoint.id)?.selectedProvider)
        } finally {
            edit.destroy()
        }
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
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.section_thinking).visibility)
            val thinkingRow = activity.findViewById<View>(R.id.row_thinking_level)
            val thinkingDropdown = activity.findViewById<TextView>(R.id.dropdown_thinking_level)
            assertEquals(View.VISIBLE, thinkingRow.visibility)
            assertFalse(thinkingRow.isEnabled)
            assertFalse(thinkingDropdown.isEnabled)
            assertEquals("Not Supported", thinkingDropdown.text.toString())
            assertEquals(View.GONE, activity.findViewById<View>(R.id.section_providers).visibility)
            // Parameters are always displayed directly (never hidden inside an accordion).
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.temperature_slider).visibility)
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.top_p_slider).visibility)
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun favoriteModelProfileShowsDragHandlesWithMultipleProvidersAndIsolatesDedicatedScopes() {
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
                View.VISIBLE,
                recycler.findViewHolderForAdapterPosition(0)!!.itemView.findViewById<View>(R.id.btn_drag_provider).visibility
            )

            // Turning auto-switch ON retains drag handles.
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
                favoriteProviders = listOf("anthropic", "together", "deepinfra"),
                autoSwitchProvider = true
            )
        )

        val intent = FavoriteModelProfileActivity.createIntent(context, "claude-sonnet", "or-ep", "")
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.profile_ordered_providers).visibility)
            assertEquals(
                activity.getString(R.string.model_profile_primary_title),
                activity.findViewById<TextView>(R.id.text_provider_list_title).text.toString()
            )
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.text_provider_list_hint).visibility)

            val recycler = activity.findViewById<RecyclerView>(R.id.list_profile_providers)
            fun layoutRecycler() {
                recycler.measure(
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST)
                )
                recycler.layout(0, 0, 1080, 1000)
            }
            layoutRecycler()
            assertEquals(3, recycler.adapter?.itemCount)

            assertTrue(activity.moveProvider(0, 1))
            activity.findViewById<MaterialSwitch>(R.id.switch_auto_switch_provider).isChecked = false
            layoutRecycler()
            val firstProvider = recycler.findViewHolderForAdapterPosition(0)!!
                .itemView.findViewById<TextView>(R.id.text_provider_name).text.toString()
            assertEquals("together", firstProvider.lowercase())

            // Restore Defaults resets parameters without erasing unsaved provider/auto-switch dirty state.
            assertTrue(activity.hasUnsavedChanges())
            activity.restoreDefaults()
            assertTrue(activity.hasUnsavedChanges())
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun profileShowsPreferredTogglesAndAlwaysVisibleDragHandlesAndHidesTogglesInAutomaticMode() {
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
                autoSwitchProvider = false
            )
        )

        val intent = FavoriteModelProfileActivity.createIntent(context, "claude-sonnet", "or-ep", "")
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.row_routing_type).visibility)
            assertEquals(
                activity.getString(R.string.choose_provider_routing_preferred),
                activity.findViewById<TextView>(R.id.text_routing_type).text.toString()
            )
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.row_auto_switch_provider).visibility)
            assertEquals(
                activity.getString(R.string.model_profile_preferred_title),
                activity.findViewById<TextView>(R.id.text_provider_list_title).text.toString()
            )


            // Drag handles stay visible in Preferred mode even with auto-switch OFF.
            val recycler = activity.findViewById<RecyclerView>(R.id.list_profile_providers)
            recycler.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST)
            )
            recycler.layout(0, 0, 1080, 1000)
            assertEquals(
                View.VISIBLE,
                recycler.findViewHolderForAdapterPosition(0)!!.itemView.findViewById<View>(R.id.btn_drag_provider).visibility
            )

            activity.findViewById<MaterialSwitch>(R.id.switch_auto_switch_provider).isChecked = true
            activity.findViewById<View>(R.id.btn_save).performClick()
            assertEquals(true, chatFavs.getFavorite("claude-sonnet", "or-ep")?.autoSwitchProvider)
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun profileSwitchesEndpointToServiceTiersAndShowsChooseModelWhenMissing() {
        val context = RuntimeEnvironment.getApplication()
        val openRouter = ApiEndpointObject(
            label = "OpenRouter",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "",
            id = "or-ep",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER
        )
        val google = ApiEndpointObject(
            label = "Google AI Studio",
            host = "https://generativelanguage.googleapis.com/v1beta/openai/",
            apiKey = "",
            id = "google-ep",
            identity = ApiEndpointObject.IDENTITY_GENERIC
        )
        val epPrefs = ApiEndpointPreferences.getApiEndpointPreferences(context)
        epPrefs.setApiEndpointDefinition(openRouter)
        epPrefs.setApiEndpointDefinition(google)

        val chatFavs = FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.CHAT)
        chatFavs.addFavoriteModel(
            FavoriteModelObject(
                modelId = "google/gemini-3.1-pro-preview",
                endpointId = "or-ep",
                routingType = FavoriteModelObject.ROUTING_AUTOMATIC
            )
        )
        chatFavs.addFavoriteModel(
            FavoriteModelObject(
                modelId = "gemini-3.1-pro-preview",
                endpointId = "google-ep",
                serviceTier = org.teslasoft.assistant.providers.ServiceTier.FLEX.serialized
            )
        )
        chatFavs.addFavoriteModel(
            FavoriteModelObject(
                modelId = "anthropic/claude-sonnet",
                endpointId = "or-ep",
                routingType = FavoriteModelObject.ROUTING_ONLY,
                selectedProvider = "anthropic"
            )
        )

        // Same Gemini model across OpenRouter ("google/gemini-3.1-pro-preview") and Google AI Studio
        // ("gemini-3.1-pro-preview") switches live between Provider Routing and Service Tiers.
        val intent = FavoriteModelProfileActivity.createIntent(context, "google/gemini-3.1-pro-preview", "or-ep", "")
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            assertEquals("OpenRouter", activity.findViewById<TextView>(R.id.dropdown_api_endpoint_profile).text.toString())
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.section_providers).visibility)
            assertEquals(View.GONE, activity.findViewById<View>(R.id.row_auto_switch_provider).visibility)

            activity.switchEndpoint(google)
            assertEquals("Google AI Studio", activity.findViewById<TextView>(R.id.dropdown_api_endpoint_profile).text.toString())
            assertEquals(View.GONE, activity.findViewById<View>(R.id.btn_choose_model).visibility)
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.section_model_details).visibility)
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.section_thinking).visibility)
            assertTrue(activity.findViewById<View>(R.id.row_thinking_level).isEnabled)
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.section_service_tier).visibility)
            assertEquals("Flex", activity.findViewById<TextView>(R.id.dropdown_service_tier).text.toString())
            assertEquals(View.GONE, activity.findViewById<View>(R.id.section_providers).visibility)
        } finally {
            owner.pause().stop().destroy()
        }

        // Model unavailable on Google AI Studio ("anthropic/claude-sonnet") hides details and shows
        // Choose AI Model, and switching back to OpenRouter restores the original model cleanly.
        val claudeIntent = FavoriteModelProfileActivity.createIntent(context, "anthropic/claude-sonnet", "or-ep", "")
        val claudeOwner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, claudeIntent).setup()
        try {
            val activity = claudeOwner.get()
            activity.switchEndpoint(google)
            assertEquals("Google AI Studio", activity.findViewById<TextView>(R.id.dropdown_api_endpoint_profile).text.toString())
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.btn_choose_model).visibility)
            assertEquals(View.GONE, activity.findViewById<View>(R.id.section_model_details).visibility)

            activity.switchEndpoint(openRouter)
            assertEquals("OpenRouter", activity.findViewById<TextView>(R.id.dropdown_api_endpoint_profile).text.toString())
            assertEquals(View.GONE, activity.findViewById<View>(R.id.btn_choose_model).visibility)
            assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.section_model_details).visibility)
            assertEquals("anthropic/claude-sonnet", activity.findViewById<TextView>(R.id.activity_title).text.toString())
        } finally {
            claudeOwner.pause().stop().destroy()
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
            assertTrue(childIntent.getBooleanExtra(ChooseProviderActivity.EXTRA_DRAFT_ALLOW_FALLBACKS, true))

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

            // Adding a provider to the preferred order updates the draft
            // without writing to storage until the profile itself is saved.
            val starredResult = android.content.Intent()
                .putExtra(ChooseProviderActivity.EXTRA_MODEL, "claude-sonnet")
                .putExtra(ChooseProviderActivity.EXTRA_ENDPOINT_ID, "or-ep")
                .putExtra(ChooseProviderActivity.EXTRA_ROUTING_TYPE, FavoriteModelObject.ROUTING_PREFERRED)
                .putStringArrayListExtra(ChooseProviderActivity.EXTRA_PROVIDER_ORDER, arrayListOf("anthropic", "fireworks"))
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

    @Test
    fun onlyIsRememberedAfterSaveWithoutCopyingProvidersAcrossModelsOrEndpoints() {
        val context = RuntimeEnvironment.getApplication()
        val endpoints = ApiEndpointPreferences.getApiEndpointPreferences(context)
        for (id in listOf("remember-a", "remember-b")) {
            endpoints.setApiEndpointDefinition(ApiEndpointObject("Router", "https://openrouter.ai/api/v1/", "",
                id = id, identity = ApiEndpointObject.IDENTITY_OPENROUTER))
        }
        fun open(model: String, endpoint: String) = Robolectric.buildActivity(
            FavoriteModelProfileActivity::class.java,
            FavoriteModelProfileActivity.createIntent(context, model, endpoint, "")
        ).setup()
        val first = open("one", "remember-a")
        try {
            val activity = first.get()
            val mode = activity.findViewById<TextView>(R.id.text_routing_type)
            assertEquals(activity.getString(R.string.choose_provider_routing_automatic), mode.text.toString())
            activity.selectRoutingMode(FavoriteModelObject.ROUTING_ONLY)
            assertEquals(0, activity.findViewById<RecyclerView>(R.id.list_profile_providers).adapter?.itemCount)
            assertTrue(activity.applyChooseProviderResult(android.content.Intent()
                .putExtra(ChooseProviderActivity.EXTRA_MODEL, "one")
                .putExtra(ChooseProviderActivity.EXTRA_ENDPOINT_ID, "remember-a")
                .putExtra(ChooseProviderActivity.EXTRA_ADD_TO_PROFILE, true)
                .putExtra(ChooseProviderActivity.EXTRA_ROUTING_TYPE, FavoriteModelObject.ROUTING_ONLY)
                .putExtra(ChooseProviderActivity.EXTRA_SELECTED_PROVIDER, "anthropic")))
            activity.findViewById<View>(R.id.btn_save).performClick()
        } finally {
            first.pause().stop().destroy()
        }
        for ((id, label) in listOf("remember-a" to R.string.choose_provider_routing_only,
            "remember-b" to R.string.choose_provider_routing_automatic)) {
            val next = open("two", id)
            try {
                val activity = next.get()
                assertEquals(activity.getString(label), activity.findViewById<TextView>(R.id.text_routing_type).text.toString())
                assertEquals(0, activity.findViewById<RecyclerView>(R.id.list_profile_providers).adapter?.itemCount)
            } finally {
                next.pause().stop().destroy()
            }
        }
    }

    @Test
    fun onlyModeAddProviderAppendsWithoutOverwritingFirstProvider() {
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
                selectedProvider = "deepinfra",
                favoriteProviders = listOf("deepinfra"),
                autoSwitchProvider = true
            )
        )

        val intent = FavoriteModelProfileActivity.createIntent(context, "claude-sonnet", "or-ep", "")
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            val addBackupResult = android.content.Intent()
                .putExtra(ChooseProviderActivity.EXTRA_MODEL, "claude-sonnet")
                .putExtra(ChooseProviderActivity.EXTRA_ENDPOINT_ID, "or-ep")
                .putExtra(ChooseProviderActivity.EXTRA_ADD_TO_PROFILE, true)
                .putExtra(ChooseProviderActivity.EXTRA_ROUTING_TYPE, FavoriteModelObject.ROUTING_ONLY)
                .putExtra(ChooseProviderActivity.EXTRA_SELECTED_PROVIDER, "crusoe")
                .putStringArrayListExtra(ChooseProviderActivity.EXTRA_FAVORITE_PROVIDERS, arrayListOf("deepinfra"))
                .putStringArrayListExtra(ChooseProviderActivity.EXTRA_ADDED_PROVIDERS, arrayListOf("crusoe"))
            assertTrue(activity.applyChooseProviderResult(addBackupResult))

            val recycler = activity.findViewById<RecyclerView>(R.id.list_profile_providers)
            assertEquals(2, recycler.adapter?.itemCount)

            activity.findViewById<View>(R.id.btn_save).performClick()
            val saved = chatFavs.getFavorite("claude-sonnet", "or-ep")!!
            assertEquals(FavoriteModelObject.ROUTING_ONLY, saved.routingType)
            assertEquals("deepinfra", saved.selectedProvider)
            assertEquals(listOf("deepinfra", "crusoe"), saved.favoriteProviders)
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun preferredModeUncheckingProviderRemovesFromListAndDraggingStarredProviderPromotesIntoOrder() {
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
                providerOrder = listOf("anthropic", "together", "fireworks"),
                favoriteProviders = listOf("anthropic", "together", "fireworks")
            )
        )

        val intent = FavoriteModelProfileActivity.createIntent(context, "claude-sonnet", "or-ep", "")
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            // Dragging starred "fireworks" (index 2 -> 1 -> 0) promotes it to #1 in preferredOrder.
            assertTrue(activity.moveProvider(2, 1))
            assertTrue(activity.moveProvider(1, 0))

            // Unchecking "together" in ChooseProviderActivity removes it from Provider List too.
            val uncheckedTogether = android.content.Intent()
                .putExtra(ChooseProviderActivity.EXTRA_MODEL, "claude-sonnet")
                .putExtra(ChooseProviderActivity.EXTRA_ENDPOINT_ID, "or-ep")
                .putExtra(ChooseProviderActivity.EXTRA_ROUTING_TYPE, FavoriteModelObject.ROUTING_PREFERRED)
                .putStringArrayListExtra(ChooseProviderActivity.EXTRA_PROVIDER_ORDER, arrayListOf("fireworks", "anthropic"))
                .putStringArrayListExtra(
                    ChooseProviderActivity.EXTRA_FAVORITE_PROVIDERS,
                    arrayListOf("fireworks", "anthropic", "together")
                )
            assertTrue(activity.applyChooseProviderResult(uncheckedTogether))
            val recycler = activity.findViewById<RecyclerView>(R.id.list_profile_providers)
            assertEquals(2, recycler.adapter?.itemCount)

            activity.findViewById<View>(R.id.btn_save).performClick()
            val saved = chatFavs.getFavorite("claude-sonnet", "or-ep")!!
            assertEquals(listOf("fireworks", "anthropic"), saved.providerOrder)
            assertEquals(listOf("fireworks", "anthropic"), saved.favoriteProviders)
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun nonFavoriteChatModelEditedViaProfilePreservesAutoSwitchRetryPreferredAndBackups() {
        val context = RuntimeEnvironment.getApplication()
        val endpoint = ApiEndpointObject(
            label = "My OpenRouter",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "",
            id = "or-ep",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER
        )
        ApiEndpointPreferences.getApiEndpointPreferences(context).setApiEndpointDefinition(endpoint)

        val chatId = "chat-non-fav-profile"
        val chatPrefs = Preferences.getPreferences(context, chatId)
        chatPrefs.setApiEndpointId("or-ep")
        chatPrefs.setModel("non-fav-model")
        org.teslasoft.assistant.preferences.ChatModelRouting.save(
            context,
            chatPrefs,
            FavoriteModelObject(
                modelId = "non-fav-model",
                endpointId = "or-ep",
                routingType = FavoriteModelObject.ROUTING_PREFERRED,
                providerOrder = listOf("deepinfra", "crusoe")
            )
        )
        org.teslasoft.assistant.preferences.ChatModelRouting.setFavoriteProviders(
            context, "or-ep", "non-fav-model", listOf("deepinfra", "crusoe")
        )

        val intent = FavoriteModelProfileActivity.createIntent(context, "non-fav-model", "or-ep", chatId)
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            activity.findViewById<MaterialSwitch>(R.id.switch_auto_switch_provider).isChecked = true
            activity.findViewById<View>(R.id.btn_save).performClick()
        } finally {
            owner.pause().stop().destroy()
        }

        // Still not promoted to Favorites when opened from an active chat without switching target.
        val chatFavs = FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.CHAT)
        assertFalse(chatFavs.isFavorite("non-fav-model", "or-ep"))

        val effective = org.teslasoft.assistant.preferences.ChatModelRouting.effective(
            context, chatPrefs, "or-ep", "non-fav-model"
        )!!
        assertEquals(FavoriteModelObject.ROUTING_PREFERRED, effective.routingType)
        assertEquals(true, effective.autoSwitchProvider)
        assertNull(effective.retryPreferredEachTurn)
        assertEquals(
            listOf("deepinfra", "crusoe"),
            org.teslasoft.assistant.preferences.ChatModelRouting.favoriteProviders(context, "or-ep", "non-fav-model")
        )
    }

    @Test
    fun legacyRetryFlagKeepsWorkingPreferredProviderAfterSwitch() {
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
                autoSwitchProvider = true,
                retryPreferredEachTurn = true
            )
        )

        val chatId = "chat-retry-preferred-turn"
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
            override fun lifecycleTurnId(): String = "turn-retry-1"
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

        val attempts = java.util.concurrent.atomic.AtomicInteger(0)
        val done = kotlinx.coroutines.CompletableDeferred<String>()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        val flow = run.relayWithProviderAutoSwitch(
            phase = org.teslasoft.assistant.preferences.ResponseLifecycle.PHASE_PRIMARY,
            requestedMaxOutput = 512,
            source = { _ ->
                kotlinx.coroutines.flow.flow {
                    val attempt = attempts.incrementAndGet()
                    if (attempt == 1) {
                        throw IllegalStateException("HTTP 503 Service Unavailable: provider is currently unavailable")
                    }
                    emit("Reply from together")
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
        scope.launch {
            try {
                var last = ""
                flow.collect { last = it }
                done.complete(last)
            } catch (t: Throwable) {
                done.completeExceptionally(t)
            }
        }
        val deadline = System.currentTimeMillis() + 10_000L
        while (!done.isCompleted && System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue("Expected auto-switch turn to complete", done.isCompleted)
        run.recordPreferredStickyProvider("Together")

        assertEquals(2, attempts.get())
        // With Retry Preferred Each Turn ON, the next turn starts back on #1 preferred ("anthropic")
        // in Preferred mode instead of staying pinned to Only("together").
        val nextTurnEffective = org.teslasoft.assistant.preferences.ChatModelRouting.effective(
            context, chatPrefs, "or-ep", "claude-sonnet"
        )!!
        assertEquals(FavoriteModelObject.ROUTING_PREFERRED, nextTurnEffective.routingType)
        assertEquals(listOf("together", "anthropic"), nextTurnEffective.providerOrder)
    }

    @Test
    fun nonFavoriteOnlyModelRetriesAcrossMultipleBackupsAndPreservesAutoSwitchPolicy() {
        val context = RuntimeEnvironment.getApplication()
        val endpoint = ApiEndpointObject(
            label = "My OpenRouter",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "",
            id = "or-ep",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER
        )
        ApiEndpointPreferences.getApiEndpointPreferences(context).setApiEndpointDefinition(endpoint)

        val chatId = "chat-non-fav-only-multihop"
        val chatPrefs = Preferences.getPreferences(context, chatId)
        chatPrefs.setApiEndpointId("or-ep")
        chatPrefs.setModel("non-fav-only")
        org.teslasoft.assistant.preferences.ChatModelRouting.save(
            context,
            chatPrefs,
            FavoriteModelObject(
                modelId = "non-fav-only",
                endpointId = "or-ep",
                routingType = FavoriteModelObject.ROUTING_ONLY,
                selectedProvider = "prov-a",
                autoSwitchProvider = true
            )
        )
        org.teslasoft.assistant.preferences.ChatModelRouting.setFavoriteProviders(
            context, "or-ep", "non-fav-only", listOf("prov-a", "prov-b", "prov-c")
        )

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
            override val model: String = "non-fav-only"
            override val storageUnavailable: Boolean = false
            override fun conversationSnapshot(): List<Map<String, Any>> = listOf(botRow)
            override fun lastRow(): HashMap<String, Any>? = botRow
            override fun containsRow(row: Map<String, Any>?): Boolean = row === botRow
            override fun saveInBackground() {}
            override fun usageCarrier(): HashMap<String, Any>? = botRow
            override fun lifecycleTurnId(): String = "turn-multihop-1"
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

        val attempts = java.util.concurrent.atomic.AtomicInteger(0)
        val done = kotlinx.coroutines.CompletableDeferred<String>()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        val flow = run.relayWithProviderAutoSwitch(
            phase = org.teslasoft.assistant.preferences.ResponseLifecycle.PHASE_PRIMARY,
            requestedMaxOutput = 512,
            source = { _ ->
                kotlinx.coroutines.flow.flow {
                    val attempt = attempts.incrementAndGet()
                    if (attempt <= 2) {
                        throw IllegalStateException("HTTP 503 Service Unavailable: provider is currently unavailable")
                    }
                    emit("Reply from prov-c")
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
        scope.launch {
            try {
                var last = ""
                flow.collect { last = it }
                done.complete(last)
            } catch (t: Throwable) {
                done.completeExceptionally(t)
            }
        }
        val deadline = System.currentTimeMillis() + 10_000L
        while (!done.isCompleted && System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        assertTrue("Expected multi-hop Only auto-switch to complete on prov-c", done.isCompleted)
        assertEquals(3, attempts.get())
        val effective = org.teslasoft.assistant.preferences.ChatModelRouting.effective(
            context, chatPrefs, "or-ep", "non-fav-only"
        )!!
        assertEquals(FavoriteModelObject.ROUTING_ONLY, effective.routingType)
        assertEquals("prov-c", effective.selectedProvider)
        assertEquals(true, effective.autoSwitchProvider)
    }

    @Test
    fun inFlightPreferredReplyDoesNotRecordStaleStickyProviderAfterUserReordersPreferredList() {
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
                providerOrder = listOf("prov-a", "prov-b"),
                favoriteProviders = listOf("prov-a", "prov-b"),
                retryPreferredEachTurn = false
            )
        )

        val chatId = "chat-inflight-reorder"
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
            override fun lifecycleTurnId(): String = "turn-reorder-1"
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

        val done = kotlinx.coroutines.CompletableDeferred<String>()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        val flow = run.relayWithProviderAutoSwitch(
            phase = org.teslasoft.assistant.preferences.ResponseLifecycle.PHASE_PRIMARY,
            requestedMaxOutput = 512,
            source = { _ ->
                kotlinx.coroutines.flow.flow {
                    // User edits preferred order from [prov-a, prov-b] to [prov-b, prov-a] while reply is in flight.
                    chatFavs.saveChatProfile(
                        FavoriteModelObject(
                            modelId = "claude-sonnet",
                            endpointId = "or-ep",
                            routingType = FavoriteModelObject.ROUTING_PREFERRED,
                            providerOrder = listOf("prov-b", "prov-a"),
                            favoriteProviders = listOf("prov-b", "prov-a"),
                            retryPreferredEachTurn = false
                        )
                    )
                    org.teslasoft.assistant.providers.PreferredStickyProvider.clear(chatPrefs)
                    emit("Reply from prov-a")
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
        scope.launch {
            try {
                var last = ""
                flow.collect { last = it }
                done.complete(last)
            } catch (t: Throwable) {
                done.completeExceptionally(t)
            }
        }
        val deadline = System.currentTimeMillis() + 10_000L
        while (!done.isCompleted && System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(done.isCompleted)

        // Completion of the pre-edit request must not record "prov-a" as sticky over the user's new [prov-b, prov-a] order.
        run.recordPreferredStickyProvider("prov-a")
        assertNull(org.teslasoft.assistant.providers.PreferredStickyProvider.read(chatPrefs))
        val effective = org.teslasoft.assistant.preferences.ChatModelRouting.effective(
            context, chatPrefs, "or-ep", "claude-sonnet"
        )!!
        assertEquals(listOf("prov-b", "prov-a"), effective.providerOrder)
    }

    @Test
    fun clearingMaxTokensOnNonFavoriteProfileClearsStoredOverrideAndInheritsEndpointDefault() {
        val context = RuntimeEnvironment.getApplication()
        val endpoint = ApiEndpointObject(
            label = "My OpenRouter",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "",
            id = "or-ep",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER,
            maxTokens = 8192
        )
        ApiEndpointPreferences.getApiEndpointPreferences(context).setApiEndpointDefinition(endpoint)
        Preferences.getPreferences(context, "").setModelSettingsEnabled(true)

        val chatId = "chat-clear-max-tokens"
        val chatPrefs = Preferences.getPreferences(context, chatId)
        chatPrefs.setApiEndpointId("or-ep")
        chatPrefs.setModel("non-fav-max")

        // Seed an existing maxTokens override of 2048 on the non-favorite model's Recent entry.
        FavoriteModelParameters.save(
            context,
            "non-fav-max",
            "or-ep",
            FavoriteModelObject(
                modelId = "non-fav-max",
                endpointId = "or-ep",
                streaming = true,
                temperature = 0.7f,
                topP = 1.0f,
                frequencyPenalty = 0f,
                presencePenalty = 0f,
                maxTokens = 2048
            ),
            ModelPickerScope.CHAT
        )
        assertEquals(2048, FavoriteModelParameters.effectiveMaxTokens(context, "non-fav-max", "or-ep"))

        // Quick Settings save (preserveExistingMaxTokensWhenNull = true) still preserves the override.
        FavoriteModelParameters.save(
            context,
            "non-fav-max",
            "or-ep",
            FavoriteModelObject(
                modelId = "non-fav-max",
                endpointId = "or-ep",
                streaming = true,
                temperature = 0.5f,
                topP = 1.0f,
                frequencyPenalty = 0f,
                presencePenalty = 0f,
                maxTokens = null
            ),
            ModelPickerScope.CHAT
        )
        assertEquals(2048, FavoriteModelParameters.effectiveMaxTokens(context, "non-fav-max", "or-ep"))

        // Clearing Max Tokens in FavoriteModelProfileActivity explicitly clears the stored override.
        val intent = FavoriteModelProfileActivity.createIntent(context, "non-fav-max", "or-ep", chatId)
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            val maxTokensField = activity.findViewById<EditText>(R.id.field_max_tokens)
            assertEquals("2048", maxTokensField.text.toString())
            maxTokensField.setText("")
            activity.findViewById<View>(R.id.btn_save).performClick()
        } finally {
            owner.pause().stop().destroy()
        }

        assertNull(FavoriteModelParameters.saved(context, "non-fav-max", "or-ep")?.maxTokens)
        assertEquals(8192, FavoriteModelParameters.effectiveMaxTokens(context, "non-fav-max", "or-ep"))
    }

    @Test
    fun disabledPreferredSwitchStopsAfterOneFailedRequest() {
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
                allowFallbacks = false,
                providerOrder = listOf("anthropic", "together"),
                favoriteProviders = listOf("anthropic", "together", "fireworks"),
                autoSwitchProvider = false
            )
        )

        val chatId = "chat-strict-preferred"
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
            override fun lifecycleTurnId(): String = "turn-strict-1"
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

        val attempts = java.util.concurrent.atomic.AtomicInteger(0)
        val seenAllowFallbacks = java.util.Collections.synchronizedList(ArrayList<Boolean>())
        val failed = kotlinx.coroutines.CompletableDeferred<Throwable>()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        val flow = run.relayWithProviderAutoSwitch(
            phase = org.teslasoft.assistant.preferences.ResponseLifecycle.PHASE_PRIMARY,
            requestedMaxOutput = 512,
            source = { _ ->
                kotlinx.coroutines.flow.flow {
                    attempts.incrementAndGet()
                    val payload = org.teslasoft.assistant.providers.ProviderRoutingResolver
                        .resolve(true, hooks.favorite("claude-sonnet"))
                        .providerJson
                    seenAllowFallbacks.add(payload?.get("allow_fallbacks")?.asBoolean == true)
                    throw IllegalStateException("HTTP 503 Service Unavailable: provider is currently unavailable")
                }
            },
            piece = { text: String ->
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
        scope.launch {
            try {
                flow.collect { }
                failed.completeExceptionally(AssertionError("Expected failure after explicit preferred providers failed"))
            } catch (t: Throwable) {
                failed.complete(t)
            }
        }
        val deadline = System.currentTimeMillis() + 10_000L
        while (!failed.isCompleted && System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        assertTrue("Expected error after the initial request failed", failed.isCompleted)
        // With switching off the client must stop after the first request.
        assertEquals(1, attempts.get())
        assertEquals(listOf(false), seenAllowFallbacks)
        val effective = org.teslasoft.assistant.preferences.ChatModelRouting.effective(
            context, chatPrefs, "or-ep", "claude-sonnet"
        )!!
        assertEquals(FavoriteModelObject.ROUTING_PREFERRED, effective.routingType)
        assertFalse(effective.allowFallbacks)
        assertEquals(listOf("anthropic", "together"), effective.providerOrder)
    }

    @Test
    fun preferredAutoSwitchControlsFallbacksAcrossProviderPickerAndProfileSave() {
        val context = RuntimeEnvironment.getApplication()
        val endpoint = ApiEndpointObject(
            label = "My OpenRouter",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "",
            id = "or-ep",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER
        )
        ApiEndpointPreferences.getApiEndpointPreferences(context).setApiEndpointDefinition(endpoint)

        val chatId = "chat-non-fav-allow-fallbacks"
        val chatPrefs = Preferences.getPreferences(context, chatId)
        chatPrefs.setApiEndpointId("or-ep")
        chatPrefs.setModel("non-fav-pref")

        // Model Profile sets Preferred + autoSwitchProvider ON + allowFallbacks ON initially.
        org.teslasoft.assistant.preferences.ChatModelRouting.save(
            context,
            chatPrefs,
            FavoriteModelObject(
                modelId = "non-fav-pref",
                endpointId = "or-ep",
                routingType = FavoriteModelObject.ROUTING_PREFERRED,
                allowFallbacks = true,
                providerOrder = listOf("deepinfra", "crusoe"),
                autoSwitchProvider = true
            )
        )
        // A picker save without an explicit switch must retain the profile setting.
        org.teslasoft.assistant.preferences.ChatModelRouting.save(
            context,
            chatPrefs,
            FavoriteModelObject(
                modelId = "non-fav-pref",
                endpointId = "or-ep",
                routingType = FavoriteModelObject.ROUTING_PREFERRED,
                allowFallbacks = false,
                providerOrder = listOf("deepinfra", "crusoe"),
                autoSwitchProvider = null
            )
        )

        val effective = org.teslasoft.assistant.preferences.ChatModelRouting.effective(
            context, chatPrefs, "or-ep", "non-fav-pref"
        )!!
        assertTrue(effective.allowFallbacks)
        assertEquals(true, effective.autoSwitchProvider)

        // Reopening FavoriteModelProfileActivity for this non-favorite model reflects automatic switching
        // and displays the preferred auto-switch explanation.
        val intent = FavoriteModelProfileActivity.createIntent(context, "non-fav-pref", "or-ep", chatId)
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            assertEquals(
                activity.getString(R.string.model_profile_preferred_hint),
                activity.findViewById<TextView>(R.id.text_provider_list_hint).text.toString()
            )
            activity.findViewById<View>(R.id.btn_save).performClick()
        } finally {
            owner.pause().stop().destroy()
        }

        val afterSave = org.teslasoft.assistant.preferences.ChatModelRouting.effective(
            context, chatPrefs, "or-ep", "non-fav-pref"
        )!!
        assertTrue(afterSave.allowFallbacks)
        assertEquals(true, afterSave.autoSwitchProvider)
    }

    @Test
    fun providerRemovalUndoIsInvalidatedAfterSwitchingEndpoint() {
        val context = RuntimeEnvironment.getApplication()
        val epA = ApiEndpointObject(
            label = "OpenRouter A",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "",
            id = "or-a",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER
        )
        val epB = ApiEndpointObject(
            label = "OpenRouter B",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "",
            id = "or-b",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER
        )
        val epPrefs = ApiEndpointPreferences.getApiEndpointPreferences(context)
        epPrefs.setApiEndpointDefinition(epA)
        epPrefs.setApiEndpointDefinition(epB)

        val chatFavs = FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.CHAT)
        chatFavs.addFavoriteModel(
            FavoriteModelObject(
                modelId = "claude-sonnet",
                endpointId = "or-a",
                routingType = FavoriteModelObject.ROUTING_ONLY,
                selectedProvider = "anthropic",
                favoriteProviders = listOf("anthropic", "together")
            )
        )
        chatFavs.addFavoriteModel(
            FavoriteModelObject(
                modelId = "claude-sonnet",
                endpointId = "or-b",
                routingType = FavoriteModelObject.ROUTING_ONLY,
                selectedProvider = "crusoe",
                favoriteProviders = listOf("crusoe")
            )
        )

        val intent = FavoriteModelProfileActivity.createIntent(context, "claude-sonnet", "or-a", "")
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            // Remove the active Only provider on endpoint A (creates Undo snackbar).
            val list = activity.findViewById<RecyclerView>(R.id.list_profile_providers)
            list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST))
            list.layout(0, 0, 1080, 1000)
            list.findViewHolderForAdapterPosition(0)!!.itemView.findViewById<View>(R.id.btn_remove_provider).performClick()
            val undoButton = activity.findViewById<View>(com.google.android.material.R.id.snackbar_action)
            // Switch to endpoint B while snackbar exists, then simulate a late tap on the stale Undo button.
            activity.switchEndpoint(epB)
            undoButton?.performClick()

            // Endpoint B's active provider must stay "crusoe", never overwritten with endpoint A's "anthropic".
            activity.findViewById<View>(R.id.btn_save).performClick()
            val savedB = chatFavs.getFavorite("claude-sonnet", "or-b")!!
            assertEquals("crusoe", savedB.selectedProvider)
            assertEquals(listOf("crusoe"), savedB.favoriteProviders)
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun retryPreferredEachTurnReconcilesAfterAutomaticFallbackSucceedsOrFails() {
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
                allowFallbacks = true,
                providerOrder = listOf("anthropic"),
                favoriteProviders = listOf("anthropic"),
                autoSwitchProvider = true,
                retryPreferredEachTurn = true
            )
        )

        val chatId = "chat-auto-fallback-reconcile"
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
            override fun lifecycleTurnId(): String = "turn-auto-rec-1"
            override fun replyUpdated(text: String) {}
            override fun replyFinished() {}
            override fun saveRow(row: HashMap<String, Any>) {}
            override fun removeRow(row: HashMap<String, Any>) {}
            override fun reasoningObserved(
                observation: org.teslasoft.assistant.conversation.reply.ReasoningObservationContext,
                learnedCapability: ReasoningCapability?
            ) {}
        }

        // Case 1: Only preferred provider fails -> Automatic fallback succeeds -> next turn resets to Preferred ["anthropic"].
        val run1 = org.teslasoft.assistant.conversation.reply.ReplyRun(context, state, hooks, fence, host)
        run1.claimRow(org.teslasoft.assistant.preferences.MessageIdentity.idOf(botRow))
        run1.dispatched = true
        val attempts1 = java.util.concurrent.atomic.AtomicInteger(0)
        val done1 = kotlinx.coroutines.CompletableDeferred<String>()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        val flow1 = run1.relayWithProviderAutoSwitch(
            phase = org.teslasoft.assistant.preferences.ResponseLifecycle.PHASE_PRIMARY,
            requestedMaxOutput = 512,
            source = { _ ->
                kotlinx.coroutines.flow.flow {
                    if (attempts1.incrementAndGet() == 1) {
                        throw IllegalStateException("HTTP 503 Service Unavailable: provider is currently unavailable")
                    }
                    emit("Reply via automatic fallback")
                }
            },
            piece = { text: String ->
                org.teslasoft.assistant.conversation.reply.ReplyPiece(
                    content = text, contentLength = text.length, finishReason = "stop",
                    id = "chunk-1", promptTokens = null, completionTokens = null, totalTokens = null
                )
            }
        )
        scope.launch {
            try {
                var last = ""
                flow1.collect { last = it }
                done1.complete(last)
            } catch (t: Throwable) {
                done1.completeExceptionally(t)
            }
        }
        val deadline1 = System.currentTimeMillis() + 10_000L
        while (!done1.isCompleted && System.currentTimeMillis() < deadline1) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(done1.isCompleted)
        assertEquals(2, attempts1.get())
        val afterSuccess = org.teslasoft.assistant.preferences.ChatModelRouting.effective(
            context, chatPrefs, "or-ep", "claude-sonnet"
        )!!
        assertEquals(FavoriteModelObject.ROUTING_PREFERRED, afterSuccess.routingType)
        assertEquals(listOf("anthropic"), afterSuccess.providerOrder)

        // Case 2: Both Preferred AND Automatic fallback fail -> chat routing must restore Preferred, not stay stuck on Automatic.
        val run2 = org.teslasoft.assistant.conversation.reply.ReplyRun(context, state, hooks, fence, host)
        run2.claimRow(org.teslasoft.assistant.preferences.MessageIdentity.idOf(botRow))
        run2.dispatched = true
        val attempts2 = java.util.concurrent.atomic.AtomicInteger(0)
        val failed2 = kotlinx.coroutines.CompletableDeferred<Throwable>()
        val flow2 = run2.relayWithProviderAutoSwitch(
            phase = org.teslasoft.assistant.preferences.ResponseLifecycle.PHASE_PRIMARY,
            requestedMaxOutput = 512,
            source = { _ ->
                kotlinx.coroutines.flow.flow {
                    attempts2.incrementAndGet()
                    throw IllegalStateException("HTTP 503 Service Unavailable: provider is currently unavailable")
                }
            },
            piece = { text: String ->
                org.teslasoft.assistant.conversation.reply.ReplyPiece(
                    content = text, contentLength = text.length, finishReason = "stop",
                    id = "chunk-1", promptTokens = null, completionTokens = null, totalTokens = null
                )
            }
        )
        scope.launch {
            try {
                flow2.collect { }
                failed2.completeExceptionally(AssertionError("Expected failure"))
            } catch (t: Throwable) {
                failed2.complete(t)
            }
        }
        val deadline2 = System.currentTimeMillis() + 10_000L
        while (!failed2.isCompleted && System.currentTimeMillis() < deadline2) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(failed2.isCompleted)
        assertEquals(2, attempts2.get())
        val afterFailure = org.teslasoft.assistant.preferences.ChatModelRouting.effective(
            context, chatPrefs, "or-ep", "claude-sonnet"
        )!!
        assertEquals(FavoriteModelObject.ROUTING_PREFERRED, afterFailure.routingType)
        assertEquals(listOf("anthropic"), afterFailure.providerOrder)
    }

    @Test
    fun nonFavoriteProfileSavesAtMinimumRecentLimit() {
        val context = RuntimeEnvironment.getApplication()
        val endpoint = ApiEndpointObject(
            label = "My OpenRouter",
            host = "https://openrouter.ai/api/v1/",
            apiKey = "",
            id = "or-ep",
            identity = ApiEndpointObject.IDENTITY_OPENROUTER,
            maxTokens = 4096
        )
        ApiEndpointPreferences.getApiEndpointPreferences(context).setApiEndpointDefinition(endpoint)
        RecentModelsPreferences(context, ModelPickerScope.CHAT).setLimit(1)

        val chatId = "chat-recent-limit-zero"
        val chatPrefs = Preferences.getPreferences(context, chatId)
        chatPrefs.setApiEndpointId("or-ep")
        chatPrefs.setModel("non-fav-zero")

        val intent = FavoriteModelProfileActivity.createIntent(context, "non-fav-zero", "or-ep", chatId)
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            activity.findViewById<EditText>(R.id.field_max_tokens).setText("2048")
            assertTrue(activity.hasUnsavedChanges())
            activity.findViewById<View>(R.id.btn_save).performClick()

            assertFalse(activity.hasUnsavedChanges())
            assertTrue(null != FavoriteModelParameters.saved(context, "non-fav-zero", "or-ep"))
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun automaticFallbackRecordsObservedServingProviderAsSameDayStickyWhenRetryEachTurnOff() {
        checkAutomaticFallback("novita")
    }

    @Test
    fun unnamedAutomaticFallbackReturnsToPreferredInsteadOfSavingAutomatic() {
        checkAutomaticFallback(null)
    }

    private fun checkAutomaticFallback(reported: String?) {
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
                allowFallbacks = true,
                providerOrder = listOf("anthropic"),
                favoriteProviders = listOf("anthropic"),
                autoSwitchProvider = true,
                retryPreferredEachTurn = false
            )
        )

        val chatId = "chat-auto-sticky-observed"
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
            override fun lifecycleTurnId(): String = "turn-auto-sticky-1"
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

        val attempts = java.util.concurrent.atomic.AtomicInteger(0)
        val done = kotlinx.coroutines.CompletableDeferred<String>()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        val flow = run.relayWithProviderAutoSwitch(
            phase = org.teslasoft.assistant.preferences.ResponseLifecycle.PHASE_PRIMARY,
            requestedMaxOutput = 512,
            source = { _ ->
                kotlinx.coroutines.flow.flow {
                    if (attempts.incrementAndGet() == 1) {
                        throw IllegalStateException("HTTP 503 Service Unavailable: provider is currently unavailable")
                    }
                    // Simulate OpenRouter reporting the serving provider on the Automatic attempt before finalizeLifecycleSuccess runs.
                    reported?.let { state.currentUsageAttempt?.noteProvider(it) }
                    emit("Reply")
                }
            },
            piece = { text: String ->
                org.teslasoft.assistant.conversation.reply.ReplyPiece(
                    content = text, contentLength = text.length, finishReason = "stop",
                    id = "chunk-1", promptTokens = null, completionTokens = null, totalTokens = null
                )
            }
        )
        scope.launch {
            try {
                var last = ""
                flow.collect { last = it }
                done.complete(last)
            } catch (t: Throwable) {
                done.completeExceptionally(t)
            }
        }
        val deadline = System.currentTimeMillis() + 10_000L
        while (!done.isCompleted && System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        assertTrue(done.isCompleted)
        assertEquals(2, attempts.get())
        assertEquals("Reply", kotlinx.coroutines.runBlocking { done.await() })
        assertEquals("", org.teslasoft.assistant.preferences.ChatModelRouting.storedOverride(chatPrefs))
        assertEquals(reported, org.teslasoft.assistant.providers.PreferredStickyProvider.read(chatPrefs)?.providerSlug)
        val sameDay = org.teslasoft.assistant.preferences.ChatModelRouting.effective(
            context, chatPrefs, "or-ep", "claude-sonnet"
        )!!
        assertEquals(FavoriteModelObject.ROUTING_PREFERRED, sameDay.routingType)
        assertEquals(listOfNotNull(reported, "anthropic"), sameDay.providerOrder)
    }

    @Test
    fun messageDeletionDuringPreferredRetryRestoresOriginalPreferredRouting() {
        checkDeletedRetry(editProfile = false)
    }

    @Test
    fun deletionDuringRetryRespectsNewOrderAndDoesNotReviveOldStickyProvider() {
        checkDeletedRetry(editProfile = true)
    }

    private fun checkDeletedRetry(editProfile: Boolean) {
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
                allowFallbacks = true,
                providerOrder = listOf("anthropic", "together"),
                favoriteProviders = listOf("anthropic", "together"),
                autoSwitchProvider = true,
                retryPreferredEachTurn = !editProfile
            )
        )

        val chatId = "chat-deletion-cancel-retry"
        val chatPrefs = Preferences.getPreferences(context, chatId)
        chatPrefs.setApiEndpointId("or-ep")
        chatPrefs.setModel("claude-sonnet")

        if (editProfile) {
            org.teslasoft.assistant.providers.PreferredStickyProvider.recordWorkingProvider(
                chatPrefs, endpoint.id, "claude-sonnet",
                org.teslasoft.assistant.preferences.ChatModelRouting.configured(
                    context, chatPrefs, endpoint.id, "claude-sonnet"
                ), "together"
            )
            assertTrue(chatPrefs.getPreferredStickyProvider().isNotBlank())
        }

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
            override fun lifecycleTurnId(): String = "turn-del-1"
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

        val attempts = java.util.concurrent.atomic.AtomicInteger(0)
        val cancelled = kotlinx.coroutines.CompletableDeferred<Unit>()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)
        val flow = run.relayWithProviderAutoSwitch(
            phase = org.teslasoft.assistant.preferences.ResponseLifecycle.PHASE_PRIMARY,
            requestedMaxOutput = 512,
            source = { _ ->
                kotlinx.coroutines.flow.flow {
                    if (attempts.incrementAndGet() == 1) {
                        throw IllegalStateException("HTTP 503 Service Unavailable: provider is currently unavailable")
                    }
                    if (editProfile) {
                        val order = listOf("anthropic", "novita", "together")
                        chatFavs.saveChatProfile(
                            FavoriteModelObject(
                                modelId = "claude-sonnet", endpointId = endpoint.id,
                                routingType = FavoriteModelObject.ROUTING_PREFERRED,
                                providerOrder = order, favoriteProviders = order,
                                autoSwitchProvider = true, retryPreferredEachTurn = false
                            )
                        )
                        org.teslasoft.assistant.providers.PreferredStickyProvider.clear(chatPrefs)
                    }
                    fence.retire()
                    throw kotlinx.coroutines.CancellationException("Message deleted")
                }
            },
            piece = { text: String ->
                org.teslasoft.assistant.conversation.reply.ReplyPiece(
                    content = text, contentLength = text.length, finishReason = "stop",
                    id = "chunk-1", promptTokens = null, completionTokens = null, totalTokens = null
                )
            }
        )
        scope.launch {
            try {
                flow.collect { }
            } catch (_: Throwable) {
                // Expected cancellation
            } finally {
                cancelled.complete(Unit)
            }
        }
        val deadline = System.currentTimeMillis() + 10_000L
        while (!cancelled.isCompleted && System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        assertTrue(cancelled.isCompleted)
        assertEquals(2, attempts.get())
        assertEquals("", chatPrefs.getPreferredStickyProvider())
        assertEquals("", org.teslasoft.assistant.preferences.ChatModelRouting.storedOverride(chatPrefs))
        val restored = org.teslasoft.assistant.preferences.ChatModelRouting.effective(
            context, chatPrefs, "or-ep", "claude-sonnet"
        )!!
        assertEquals(FavoriteModelObject.ROUTING_PREFERRED, restored.routingType)
        val expected = if (editProfile) listOf("anthropic", "novita", "together") else listOf("anthropic", "together")
        assertEquals(expected, restored.providerOrder)
    }
}
