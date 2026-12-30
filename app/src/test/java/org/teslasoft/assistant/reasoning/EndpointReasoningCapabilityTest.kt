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

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EndpointReasoningCapabilityTest {

    private fun entry(json: String): JsonObject = JsonParser.parseString(json).asJsonObject

    @Test
    fun liveEntryWinsOverEverything() {
        val cap = EndpointReasoningCapability.resolve(
            reasoningCapabilityByModel = ReasoningCapabilityStore.EMPTY,
            modelId = "gpt-4o", // id tier would say Unknown
            liveModelEntry = entry("""{"supported_parameters":["reasoning"]}""")
        )
        assertEquals(CapabilitySource.PROVIDER_METADATA, cap.source)
        assertFalse(cap.effortConfigurable)
    }

    @Test
    fun persistedMetadataUsedWhenNoLiveEntry() {
        // grok-style id the direct-provider tier does not recognize, but which
        // was learned earlier and stored.
        val stored = EndpointReasoningCapability.learnFromEntry(
            ReasoningCapabilityStore.EMPTY,
            "x-ai/grok-4",
            entry("""{"supported_parameters":["reasoning"]}""")
        )
        val cap = EndpointReasoningCapability.resolve(stored, "x-ai/grok-4")
        assertTrue(cap.isReasoningCapable)
        assertFalse(cap.effortConfigurable)
    }

    @Test
    fun fallsBackToIdKnowledgeWhenNothingStored() {
        val cap = EndpointReasoningCapability.resolve(
            ReasoningCapabilityStore.EMPTY,
            "o3-mini",
            providerPath = ReasoningProviderPath.OPENAI
        )
        assertEquals(CapabilitySource.PROVIDER_ADAPTER, cap.source)
    }

    @Test
    fun unknownWhenNoSourceEstablishesCapability() {
        val cap = EndpointReasoningCapability.resolve(ReasoningCapabilityStore.EMPTY, "gpt-4o")
        assertEquals(ReasoningCapability.UNKNOWN, cap)
    }

    @Test
    fun reusableIndexMatchesStoredAndProviderAdapterResolution() {
        val stored = EndpointReasoningCapability.learnFromEntry(
            ReasoningCapabilityStore.EMPTY,
            "vendor/reasoner",
            entry("""{"supported_parameters":["reasoning"]}""")
        )
        val index = EndpointReasoningCapability.index(stored, ReasoningProviderPath.OPENAI)

        assertTrue(index.resolve("vendor/reasoner").isReasoningCapable)
        assertEquals(CapabilitySource.PROVIDER_ADAPTER, index.resolve("o3-mini").source)
        assertEquals(ReasoningSupport.UNKNOWN, index.resolve("unrecognized-model").support)
    }

    @Test
    fun learnFromCatalogRecordsKnownAndAuthoritativeAbsentModels() {
        val catalog = """
            {"data":[
              {"id":"x-ai/grok-4","supported_parameters":["reasoning"]},
              {"id":"plain/model","supported_parameters":["tools"]},
              {"id":"d/r1","supported_parameters":["include_reasoning"]}
            ]}
        """.trimIndent()
        val store = EndpointReasoningCapability.learnFromCatalogJson(ReasoningCapabilityStore.EMPTY, catalog)

        assertTrue(EndpointReasoningCapability.resolve(store, "x-ai/grok-4").isReasoningCapable)
        assertFalse(EndpointReasoningCapability.resolve(store, "x-ai/grok-4").effortConfigurable)
        assertTrue(EndpointReasoningCapability.resolve(store, "d/r1").isReasoningCapable)
        assertEquals(ReasoningSupport.ABSENT, EndpointReasoningCapability.resolve(store, "plain/model").support)
    }

    @Test
    fun learnFromCatalogLeavesStoreUnchangedOnJunk() {
        assertEquals(
            ReasoningCapabilityStore.EMPTY,
            EndpointReasoningCapability.learnFromCatalogJson(ReasoningCapabilityStore.EMPTY, "not json")
        )
        assertEquals(
            ReasoningCapabilityStore.EMPTY,
            EndpointReasoningCapability.learnFromCatalogJson(ReasoningCapabilityStore.EMPTY, null)
        )
    }

    @Test
    fun learnFromEntryOnlyChangesStoreWhenSomethingLearned() {
        val noReasoning = EndpointReasoningCapability.learnFromEntry(
            ReasoningCapabilityStore.EMPTY, "m", entry("""{"supported_parameters":["tools"]}""")
        )
        assertNotEquals(ReasoningCapabilityStore.EMPTY, noReasoning)
        assertEquals(ReasoningSupport.ABSENT, ReasoningCapabilityStore.get(noReasoning, "m").support)

        val learned = EndpointReasoningCapability.learnFromEntry(
            ReasoningCapabilityStore.EMPTY, "m", entry("""{"supported_parameters":["reasoning"]}""")
        )
        assertNotEquals(ReasoningCapabilityStore.EMPTY, learned)
    }
    @Test
    fun viewAllUsesOpenRouterPublishedReasoningMetadataAndExactEfforts() {
        val catalog = """
            {"data":[
              {
                "id":"thinkingmachines/inkling-small",
                "supported_parameters":["reasoning","reasoning_effort"],
                "reasoning":{
                  "mandatory":false,
                  "supported_efforts":["max","high","medium","low","minimal","none"],
                  "default_effort":"high"
                }
              },
              {
                "id":"vendor/plain-id",
                "supported_parameters":["reasoning","reasoning_effort"],
                "reasoning":{
                  "mandatory":true,
                  "supported_efforts":["high","low"],
                  "default_effort":"high"
                }
              },
              {
                "id":"arcee-ai/trinity-large-thinking",
                "supported_parameters":["reasoning"],
                "reasoning":{"mandatory":true}
              }
            ]}
        """.trimIndent()

        val refresh = EndpointReasoningCapability.refreshFromOpenRouterCatalog(
            ReasoningCapabilityStore.EMPTY,
            catalog
        )!!
        val index = EndpointReasoningCapability.index(
            refresh.capabilityJson,
            ReasoningProviderPath.OPENROUTER
        )

        assertTrue(index.resolve("thinkingmachines/inkling-small").isReasoningCapable)
        assertEquals(
            listOf(
                ReasoningEffort.MAX,
                ReasoningEffort.HIGH,
                ReasoningEffort.MEDIUM,
                ReasoningEffort.LOW,
                ReasoningEffort.MINIMAL
            ),
            index.resolve("thinkingmachines/inkling-small").supportedEfforts
        )
        assertTrue(index.resolve("thinkingmachines/inkling-small").canDisableReasoning)

        // Capability comes from the website response, not a word in the id.
        assertTrue(index.resolve("vendor/plain-id").isReasoningCapable)
        assertEquals(
            listOf(ReasoningEffort.HIGH, ReasoningEffort.LOW),
            index.resolve("vendor/plain-id").supportedEfforts
        )
        assertTrue(index.resolve("arcee-ai/trinity-large-thinking").isReasoningCapable)
    }

    @Test
    fun observedResponseDoesNotClobberGoogleAiStudioEffortLadder() {
        val observed = EndpointReasoningCapability.learnFromObservedResponse(
            ReasoningCapabilityStore.EMPTY,
            "gemini-3.1-pro-preview"
        )
        val resolved = EndpointReasoningCapability.resolve(
            reasoningCapabilityByModel = observed,
            modelId = "gemini-3.1-pro-preview",
            providerPath = ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE
        )
        assertTrue(resolved.effortConfigurable)
        assertEquals(
            listOf(ReasoningEffort.LOW, ReasoningEffort.MEDIUM, ReasoningEffort.HIGH),
            resolved.supportedEfforts
        )
        assertTrue(resolved.canReturnVisibleReasoning)
        assertEquals(CapabilitySource.PROVIDER_ADAPTER, resolved.source)

        val indexed = EndpointReasoningCapability.index(
            observed,
            ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE
        ).resolve("gemini-3.1-pro-preview")
        assertEquals(resolved, indexed)
    }

}
