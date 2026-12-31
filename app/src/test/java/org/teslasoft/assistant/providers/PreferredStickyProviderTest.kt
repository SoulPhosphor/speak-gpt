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

package org.teslasoft.assistant.providers

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.preferences.ChatModelRouting
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class PreferredStickyProviderTest {

    @Before
    fun resetState() {
        SecurePrefs.clearCacheForTest()
    }

    @Test
    fun stickyProviderStaysActiveSameDayAndResetsNextDayAndInNewChat() {
        val context = RuntimeEnvironment.getApplication()
        val chatA = Preferences.getPreferences(context, "chat-sticky-a")
        val chatB = Preferences.getPreferences(context, "chat-sticky-b")
        val routing = FavoriteModelObject(
            modelId = "google/gemini-3.1-pro-preview",
            endpointId = "or-ep",
            routingType = FavoriteModelObject.ROUTING_PREFERRED,
            providerOrder = listOf("deepinfra", "crusoe", "together"),
            allowFallbacks = true,
            retryPreferredEachTurn = false
        )

        // Turn 1 fails over from DeepInfra to Crusoe on 2026-12-30.
        PreferredStickyProvider.recordWorkingProvider(
            chatPreferences = chatA,
            endpointId = "or-ep",
            modelId = "google/gemini-3.1-pro-preview",
            routing = routing,
            reportedProvider = "Crusoe",
            knownDisplayNames = mapOf("crusoe" to "Crusoe"),
            today = "2026-12-30"
        )

        // Turn 2 on the SAME day in Chat A promotes Crusoe to #1.
        val sameDay = PreferredStickyProvider.applyForRequest(
            routing, chatA, "or-ep", "google/gemini-3.1-pro-preview", today = "2026-12-30"
        )!!
        assertEquals(listOf("crusoe", "deepinfra", "together"), sameDay.providerOrder)

        // A brand-new Chat B starts with the original #1 preferred provider.
        val newChat = PreferredStickyProvider.applyForRequest(
            routing, chatB, "or-ep", "google/gemini-3.1-pro-preview", today = "2026-12-30"
        )!!
        assertEquals(listOf("deepinfra", "crusoe", "together"), newChat.providerOrder)

        // Next calendar day in Chat A resets back to #1 preferred (cache busted).
        val nextDay = PreferredStickyProvider.applyForRequest(
            routing, chatA, "or-ep", "google/gemini-3.1-pro-preview", today = "2026-12-31"
        )!!
        assertEquals(listOf("deepinfra", "crusoe", "together"), nextDay.providerOrder)
        assertNull(PreferredStickyProvider.read(chatA))
    }

    @Test
    fun legacyRetryFlagKeepsTheWorkingProviderFirst() {
        val context = RuntimeEnvironment.getApplication()
        val chat = Preferences.getPreferences(context, "chat-retry-each")
        val stickyFirst = FavoriteModelObject(
            modelId = "claude-sonnet",
            endpointId = "or-ep",
            routingType = FavoriteModelObject.ROUTING_PREFERRED,
            providerOrder = listOf("anthropic", "together"),
            retryPreferredEachTurn = false
        )
        PreferredStickyProvider.recordWorkingProvider(
            chat, "or-ep", "claude-sonnet", stickyFirst, "Together", today = "2026-12-30"
        )

        val retryOn = stickyFirst.copy().apply { retryPreferredEachTurn = true }
        val resolved = PreferredStickyProvider.applyForRequest(
            retryOn, chat, "or-ep", "claude-sonnet", today = "2026-12-30"
        )!!
        assertEquals(listOf("together", "anthropic"), resolved.providerOrder)
    }

    @Test
    fun automaticSwitchKeepsConversationProvidersAcrossTwoFailures() {
        val context = RuntimeEnvironment.getApplication()
        val chat = Preferences.getPreferences(context, "chat-switch-list")
        val initial = FavoriteModelObject(
            modelId = "model", endpointId = "endpoint",
            routingType = FavoriteModelObject.ROUTING_ONLY,
            selectedProvider = "a", favoriteProviders = listOf("a", "c", "d"),
            autoSwitchProvider = true
        )
        ChatModelRouting.useQuickSettings(chat, initial)
        for (expected in listOf("c", "d")) {
            val configured = ChatModelRouting.configured(context, chat, "endpoint", "model")!!
            val plan = ChatProviderAutoSwitch.resolveSwitch(configured, configured, emptySet())!!
            assertEquals(expected, plan.nextProvider)
            ChatModelRouting.useAfterSwitch(chat, plan.nextRouting)
        }
        val finalRouting = ChatModelRouting.configured(context, chat, "endpoint", "model")!!
        assertEquals(initial.favoriteProviders, finalRouting.favoriteProviders)
        assertEquals("d", finalRouting.selectedProvider)
    }

    @Test
    fun matchProviderSlugNormalizesDisplayNames() {
        assertEquals(
            "google-ai-studio",
            PreferredStickyProvider.matchProviderSlug(
                "Google AI Studio",
                listOf("google-ai-studio", "deepinfra")
            )
        )
        assertEquals(
            "deepinfra",
            PreferredStickyProvider.matchProviderSlug(
                "DeepInfra",
                listOf("crusoe", "deepinfra")
            )
        )
    }

    @Test
    fun chatModelRoutingEffectiveAppliesStickyOrderWhileConfiguredKeepsOriginalOrder() {
        val context = RuntimeEnvironment.getApplication()
        org.teslasoft.assistant.preferences.ApiEndpointPreferences.resetForTest()
        org.teslasoft.assistant.preferences.FavoriteModelsPreferences.resetForTest()
        org.teslasoft.assistant.preferences.ApiEndpointPreferences.getApiEndpointPreferences(context)
            .setApiEndpointDefinition(
                org.teslasoft.assistant.preferences.dto.ApiEndpointObject(
                    label = "OpenRouter",
                    host = "https://openrouter.ai/api/v1/",
                    apiKey = "",
                    id = "or-ep",
                    identity = org.teslasoft.assistant.preferences.dto.ApiEndpointObject.IDENTITY_OPENROUTER
                )
            )
        val favs = org.teslasoft.assistant.preferences.FavoriteModelsPreferences.getPreferences(context)
        favs.addFavoriteModel(
            FavoriteModelObject(
                modelId = "google/gemini-3.1-pro-preview",
                endpointId = "or-ep",
                routingType = FavoriteModelObject.ROUTING_PREFERRED,
                providerOrder = listOf("deepinfra", "crusoe"),
                favoriteProviders = listOf("deepinfra", "crusoe"),
                retryPreferredEachTurn = false
            )
        )
        val chat = Preferences.getPreferences(context, "chat-effective-sticky")
        PreferredStickyProvider.recordWorkingProvider(
            chat,
            "or-ep",
            "google/gemini-3.1-pro-preview",
            favs.getFavorite("google/gemini-3.1-pro-preview", "or-ep"),
            "Crusoe"
        )

        val effective = org.teslasoft.assistant.preferences.ChatModelRouting.effective(
            context, chat, "or-ep", "google/gemini-3.1-pro-preview"
        )!!
        val configured = org.teslasoft.assistant.preferences.ChatModelRouting.configured(
            context, chat, "or-ep", "google/gemini-3.1-pro-preview"
        )!!
        assertEquals(listOf("crusoe", "deepinfra"), effective.providerOrder)
        assertEquals(listOf("deepinfra", "crusoe"), configured.providerOrder)
    }
}
