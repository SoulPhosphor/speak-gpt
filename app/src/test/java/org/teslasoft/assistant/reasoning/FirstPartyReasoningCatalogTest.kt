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

package org.teslasoft.assistant.reasoning

import android.app.Application
import android.os.Looper
import android.widget.TextView
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.FavoriteModelsPreferences
import org.teslasoft.assistant.preferences.ModelPickerScope
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.ui.activities.FavoriteModelProfileActivity

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class FirstPartyReasoningCatalogTest {

    @Before
    fun setUp() {
        SecurePrefs.clearCacheForTest()
        ApiEndpointPreferences.resetForTest()
        FavoriteModelsPreferences.resetForTest()
        FirstPartyReasoningCatalogClient.clearCachesForTest()
    }

    @After
    fun tearDown() {
        FirstPartyReasoningCatalogClient.clearCachesForTest()
    }

    @Test
    fun googleAiStudioUsesExactServerEffortsFromOpenRouterAndFallsBackToGoogleNativeThinking() {
        val nativePage = """
            {
              "models": [
                {"name": "models/gemini-4-carbon", "baseModelId": "gemini-4-carbon", "thinking": true},
                {"name": "models/gemini-4-neon", "baseModelId": "gemini-4-neon", "thinking": true},
                {"name": "models/gemini-5-titanium", "baseModelId": "gemini-5-titanium", "thinking": true},
                {"name": "models/gemini-3.8-flash-tts", "baseModelId": "gemini-3.8-flash-tts"},
                {"name": "models/gemini-toggle-only", "baseModelId": "gemini-toggle-only", "thinking": true}
              ]
            }
        """.trimIndent()

        val openRouterCatalog = """
            {
              "data": [
                {
                  "id": "google/gemini-4-carbon",
                  "supported_parameters": ["reasoning"],
                  "reasoning": {
                    "mandatory": true,
                    "supported_efforts": ["low", "medium", "high"]
                  }
                },
                {
                  "id": "google/gemini-4-neon",
                  "supported_parameters": ["reasoning"],
                  "reasoning": {
                    "mandatory": true,
                    "supported_efforts": ["low", "medium", "high", "xhigh"]
                  }
                },
                {
                  "id": "google/gemini-toggle-only",
                  "supported_parameters": ["reasoning"],
                  "reasoning": {
                    "mandatory": false,
                    "supported_efforts": ["none"]
                  }
                }
              ]
            }
        """.trimIndent()

        val nativeMap = FirstPartyReasoningCatalog.parseGoogleNativeModels(listOf(nativePage))
        val orMap = FirstPartyReasoningCatalog.parseOpenRouterAuthorCapabilities(openRouterCatalog, "google")
        val resolved = FirstPartyReasoningCatalog.resolveCapabilities(
            modelIds = listOf(
                "models/gemini-4-carbon",
                "models/gemini-4-neon",
                "models/gemini-5-titanium",
                "models/gemini-3.8-flash-tts",
                "models/gemini-toggle-only"
            ),
            providerPath = ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE,
            googleNativeThinking = nativeMap,
            openRouterByBareId = orMap
        )

        val carbon = resolved["models/gemini-4-carbon"]!!
        assertEquals(CapabilitySource.PROVIDER_METADATA, carbon.source)
        assertTrue(carbon.effortsAuthoritative)
        assertEquals(
            listOf(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH),
            carbon.supportedEfforts
        )
        assertFalse(carbon.canDisableReasoning)
        assertFalse(carbon.canReturnVisibleReasoning)

        val neon = resolved["models/gemini-4-neon"]!!
        assertEquals(
            listOf(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH, ReasoningEffort.XHIGH),
            neon.supportedEfforts
        )
        assertTrue(neon.effortsAuthoritative)

        // Brand-new model not yet on OpenRouter still lights up from Google's native thinking: true.
        val futureModel = resolved["models/gemini-5-titanium"]!!
        assertEquals(CapabilitySource.PROVIDER_METADATA, futureModel.source)
        assertTrue(futureModel.effortConfigurable)
        assertFalse(futureModel.effortsAuthoritative)
        assertEquals(
            listOf(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH),
            futureModel.supportedEfforts
        )

        // Model omitted thinking:true in a catalog where thinking models declare it -> Not Supported.
        val tts = resolved["models/gemini-3.8-flash-tts"]!!
        assertEquals(ReasoningSupport.ABSENT, tts.support)
        assertEquals(CapabilitySource.PROVIDER_METADATA, tts.source)

        // On/Off-only models keep exact On/Off behavior without inventing Auto or levels.
        val toggleOnly = resolved["models/gemini-toggle-only"]!!
        assertTrue(toggleOnly.isOnOffOnly)
        assertEquals(listOf(ReasoningEffort.ON, ReasoningEffort.OFF), toggleOnly.thinkingChoices())
    }

    @Test
    fun googleNativeWithoutAnyThinkingFieldDoesNotCreateFalseAbsent() {
        val strippedPage = """
            {
              "models": [
                {"name": "models/gemini-unknown-1"},
                {"name": "models/gemini-unknown-2", "thinking": false}
              ]
            }
        """.trimIndent()
        val nativeMap = FirstPartyReasoningCatalog.parseGoogleNativeModels(listOf(strippedPage))
        assertFalse(nativeMap.containsKey("gemini-unknown-1"))
        assertEquals(
            FirstPartyReasoningCatalog.NativeThinking.UNSUPPORTED_EXPLICIT,
            nativeMap["gemini-unknown-2"]
        )
    }

    @Test
    fun geminiPrefixAliasingPrefersServerMetadataOverStaleObservedResponse() {
        var store = EndpointReasoningCapability.learnFromObservedResponse(null, "gemini-4-carbon")
        val serverCap = ReasoningCapability(
            support = ReasoningSupport.KNOWN,
            effortConfigurable = true,
            supportedEfforts = listOf(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH),
            canDisableReasoning = false,
            source = CapabilitySource.PROVIDER_METADATA,
            effortsAuthoritative = true,
            reasoningMandatory = true
        )
        store = ReasoningCapabilityStore.set(store, "models/gemini-4-carbon", serverCap)

        // Querying bare id resolves to PROVIDER_METADATA stored under models/ prefix.
        val resolved = EndpointReasoningCapability.resolve(
            reasoningCapabilityByModel = store,
            modelId = "gemini-4-carbon",
            providerPath = ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE
        )
        assertEquals(CapabilitySource.PROVIDER_METADATA, resolved.source)
        assertEquals(
            listOf(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH),
            resolved.supportedEfforts
        )

        // Indexed lookup matches the same behavior.
        val indexed = EndpointReasoningCapability.index(
            store,
            ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE
        ).resolve("gemini-4-carbon")
        assertEquals(resolved, indexed)

        // Observed response on bare id never overwrites PROVIDER_METADATA stored under models/ prefix.
        val onlyPrefixed = ReasoningCapabilityStore.set(null, "models/gemini-4-carbon", serverCap)
        assertEquals(
            onlyPrefixed,
            EndpointReasoningCapability.learnFromObservedResponse(onlyPrefixed, "gemini-4-carbon")
        )
    }

    @Test
    fun coarseOpenAiMetadataKeepsAdapterControlsUntilExplicitEffortsArrive() {
        val path = ReasoningProviderPath.OPENAI
        val adapter = DirectProviderReasoningKnowledge.fromModelId("o3-mini", path)!!
        assertTrue(adapter.effortConfigurable)
        fun resolve(extra: String): ReasoningCapability {
            val catalog = """{"data":[{"id":"openai/o3-mini","supported_parameters":["reasoning"]$extra}]}"""
            return FirstPartyReasoningCatalog.resolveCapabilities(
                modelIds = listOf("o3-mini"),
                providerPath = path,
                openRouterByBareId = FirstPartyReasoningCatalog.parseOpenRouterAuthorCapabilities(catalog, "openai")
            ).getValue("o3-mini")
        }
        val coarse = resolve("")
        assertTrue(coarse.effortConfigurable)
        assertEquals(adapter.supportedEfforts, coarse.supportedEfforts)
        val explicit = resolve(""","reasoning":{"mandatory":true,"supported_efforts":["low","high"]}""")
        assertTrue(explicit.effortsAuthoritative)
        assertEquals(listOf(ReasoningEffort.LOW, ReasoningEffort.HIGH), explicit.supportedEfforts)
    }

    @Test
    fun openAiDiscoversFutureModelsFromOpenRouterPublicCatalogWithoutHardcoding() {
        val openRouterCatalog = """
            {
              "data": [
                {
                  "id": "openai/gpt-6-nova",
                  "supported_parameters": ["reasoning"],
                  "reasoning": {
                    "mandatory": true,
                    "supported_efforts": ["low", "medium", "high", "xhigh"]
                  }
                }
              ]
            }
        """.trimIndent()
        val orMap = FirstPartyReasoningCatalog.parseOpenRouterAuthorCapabilities(openRouterCatalog, "openai")
        val resolved = FirstPartyReasoningCatalog.resolveCapabilities(
            modelIds = listOf("gpt-6-nova", "unlisted-custom-ft"),
            providerPath = ReasoningProviderPath.OPENAI,
            openRouterByBareId = orMap
        )
        val nova = resolved["gpt-6-nova"]!!
        assertEquals(CapabilitySource.PROVIDER_METADATA, nova.source)
        assertEquals(
            listOf(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH, ReasoningEffort.XHIGH),
            nova.supportedEfforts
        )
        assertFalse(nova.canReturnVisibleReasoning)
        // Unlisted OpenAI models stay unknown (not falsely recorded as ABSENT).
        assertFalse(resolved.containsKey("unlisted-custom-ft"))
    }

    @Test
    fun refreshSingleModelRejectsWriteWhenEndpointChangesMidFlight() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val prefs = ApiEndpointPreferences.getApiEndpointPreferences(context)
        val endpoint = ApiEndpointObject(
            label = "Google AI Studio",
            host = "https://generativelanguage.googleapis.com/v1beta/openai/",
            apiKey = "",
            id = "google-ep",
            identity = ApiEndpointObject.IDENTITY_GENERIC
        )
        prefs.setApiEndpointDefinition(endpoint)

        var fetchInvoked = false
        FirstPartyReasoningCatalogClient.fetcherForTest = object : FirstPartyReasoningCatalogClient.Fetcher {
            override suspend fun fetchGoogleNativePages(
                endpoint: ApiEndpointObject,
                singleModelId: String?
            ): List<String> {
                fetchInvoked = true
                // Simulate user changing the endpoint's host while the request is in flight.
                prefs.setApiEndpointDefinition(
                    ApiEndpointObject(
                        label = endpoint.label,
                        host = "https://custom-proxy.example.com/v1/",
                        apiKey = "",
                        id = endpoint.id,
                        identity = endpoint.identity
                    )
                )
                return listOf("""{"models":[{"name":"models/gemini-5-titanium","thinking":true}]}""")
            }

            override suspend fun fetchOpenRouterPublicCatalog(forceRefresh: Boolean): String? = null
        }

        val updated = FirstPartyReasoningCatalogClient.refreshSingleModel(context, endpoint, "gemini-5-titanium")
        assertTrue(fetchInvoked)
        assertFalse(updated)
        val stored = prefs.getApiEndpoint(context, "google-ep")
        assertEquals("", stored.reasoningCapabilityByModel)
    }

    @Test
    fun catalogRequestRefreshFirstPartyReasoningPersistsAndPrunesRetiredModels() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val prefs = ApiEndpointPreferences.getApiEndpointPreferences(context)
        val initialStore = ReasoningCapabilityStore.set(
            null,
            "models/gemini-retired-old",
            ReasoningCapability(
                support = ReasoningSupport.KNOWN,
                effortConfigurable = true,
                supportedEfforts = listOf(ReasoningEffort.LOW, ReasoningEffort.HIGH),
                source = CapabilitySource.PROVIDER_METADATA
            )
        )
        val endpoint = ApiEndpointObject(
            label = "Google AI Studio",
            host = "https://generativelanguage.googleapis.com/v1beta/openai/",
            apiKey = "",
            id = "google-ep",
            identity = ApiEndpointObject.IDENTITY_GENERIC,
            reasoningCapabilityByModel = initialStore
        )
        prefs.setApiEndpointDefinition(endpoint)

        val request = prefs.beginCatalog(endpoint)
        try {
            val updates = mapOf(
                "models/gemini-5-titanium" to ReasoningCapability(
                    support = ReasoningSupport.KNOWN,
                    effortConfigurable = true,
                    supportedEfforts = listOf(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH),
                    source = CapabilitySource.PROVIDER_METADATA,
                    effortsAuthoritative = true
                )
            )
            val result = request.refreshFirstPartyReasoning(
                updates = updates,
                liveModelIds = setOf("models/gemini-5-titanium")
            )
            assertNotNull(result)
            assertTrue(result!!.changed)
            assertTrue(result.index.resolve("gemini-5-titanium").effortConfigurable)
            assertEquals(
                ReasoningSupport.UNKNOWN,
                ReasoningCapabilityStore.get(result.endpoint.reasoningCapabilityByModel, "models/gemini-retired-old").support
            )
        } finally {
            request.finish()
        }
    }

    @Test
    fun favoriteModelProfileRefreshesNewGoogleModelFromServerAndKeepsCleanSaveState() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = ApiEndpointPreferences.getApiEndpointPreferences(context)
        val endpoint = ApiEndpointObject(
            label = "Google AI Studio",
            host = "https://generativelanguage.googleapis.com/v1beta/openai/",
            apiKey = "",
            id = "google-ep",
            identity = ApiEndpointObject.IDENTITY_GENERIC
        )
        prefs.setApiEndpointDefinition(endpoint)
        FavoriteModelsPreferences.getPreferences(context, ModelPickerScope.CHAT)
            .addFavoriteModel(FavoriteModelObject("gemini-5-titanium", "google-ep"))

        FirstPartyReasoningCatalogClient.fetcherForTest = object : FirstPartyReasoningCatalogClient.Fetcher {
            override suspend fun fetchGoogleNativePages(
                endpoint: ApiEndpointObject,
                singleModelId: String?
            ): List<String> = listOf("""{"models":[{"name":"models/gemini-5-titanium","thinking":true}]}""")

            override suspend fun fetchOpenRouterPublicCatalog(forceRefresh: Boolean): String = """
                {
                  "data": [
                    {
                      "id": "google/gemini-5-titanium",
                      "supported_parameters": ["reasoning"],
                      "reasoning": {
                        "mandatory": true,
                        "supported_efforts": ["low", "medium", "high", "xhigh"]
                      }
                    }
                  ]
                }
            """.trimIndent()
        }

        val intent = FavoriteModelProfileActivity.createIntent(context, "gemini-5-titanium", "google-ep", "")
        val owner = Robolectric.buildActivity(FavoriteModelProfileActivity::class.java, intent).setup()
        try {
            val activity = owner.get()
            // Wait briefly for the IO coroutine to post its result back to the main looper.
            val deadline = System.currentTimeMillis() + 5_000
            val dropdown = activity.findViewById<TextView>(R.id.dropdown_thinking_level)
            while (!dropdown.isEnabled && System.currentTimeMillis() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(25)
            }
            shadowOf(Looper.getMainLooper()).idle()

            assertTrue("Expected thinking dropdown to unlock after server refresh", dropdown.isEnabled)
            assertEquals("Auto", dropdown.text.toString())
            assertFalse("Background capability refresh must not mark profile dirty", activity.hasUnsavedChanges())
        } finally {
            owner.pause().stop().destroy()
        }
    }

    @Test
    fun versionAndPreviewModelAliasesResolveOpenRouterEffortsAndOfflineFailureDoesNotLockOutRetry() = runBlocking {
        val openRouterCatalog = """
            {
              "data": [
                {
                  "id": "google/gemini-4-neon",
                  "supported_parameters": ["reasoning"],
                  "reasoning": {
                    "mandatory": true,
                    "supported_efforts": ["low", "medium", "high", "xhigh"]
                  }
                },
                {
                  "id": "openai/gpt-6.3-astra",
                  "supported_parameters": ["reasoning"],
                  "reasoning": {
                    "mandatory": true,
                    "supported_efforts": ["low", "medium", "high"]
                  }
                }
              ]
            }
        """.trimIndent()

        val googleOr = FirstPartyReasoningCatalog.parseOpenRouterAuthorCapabilities(openRouterCatalog, "google")
        val googleResolved = FirstPartyReasoningCatalog.resolveCapabilities(
            modelIds = listOf("models/gemini-4-neon-001", "models/gemini-4-neon-preview-2026-12"),
            providerPath = ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE,
            openRouterByBareId = googleOr
        )
        assertEquals(
            listOf(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH, ReasoningEffort.XHIGH),
            googleResolved["models/gemini-4-neon-001"]?.supportedEfforts
        )
        assertEquals(
            listOf(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH, ReasoningEffort.XHIGH),
            googleResolved["models/gemini-4-neon-preview-2026-12"]?.supportedEfforts
        )

        val openAiOr = FirstPartyReasoningCatalog.parseOpenRouterAuthorCapabilities(openRouterCatalog, "openai")
        val openAiResolved = FirstPartyReasoningCatalog.resolveCapabilities(
            modelIds = listOf("gpt-6.3-astra-2026-12-11"),
            providerPath = ReasoningProviderPath.OPENAI,
            openRouterByBareId = openAiOr
        )
        assertEquals(
            listOf(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH),
            openAiResolved["gpt-6.3-astra-2026-12-11"]?.supportedEfforts
        )

        // Transient offline failure must not block needsServerRefresh for 10 minutes.
        val context = RuntimeEnvironment.getApplication()
        val prefs = ApiEndpointPreferences.getApiEndpointPreferences(context)
        val endpoint = ApiEndpointObject(
            label = "Google AI Studio",
            host = "https://generativelanguage.googleapis.com/v1beta/openai/",
            apiKey = "",
            id = "google-ep",
            identity = ApiEndpointObject.IDENTITY_GENERIC
        )
        prefs.setApiEndpointDefinition(endpoint)

        FirstPartyReasoningCatalogClient.fetcherForTest = object : FirstPartyReasoningCatalogClient.Fetcher {
            override suspend fun fetchGoogleNativePages(
                endpoint: ApiEndpointObject,
                singleModelId: String?
            ): List<String> = emptyList()

            override suspend fun fetchOpenRouterPublicCatalog(forceRefresh: Boolean): String? = null
        }
        assertFalse(FirstPartyReasoningCatalogClient.refreshSingleModel(context, endpoint, "gemini-4-neon-001"))
        assertTrue(
            "Transient offline failure should remain immediately retryable",
            FirstPartyReasoningCatalogClient.needsServerRefresh(endpoint, "gemini-4-neon-001")
        )
    }
}
