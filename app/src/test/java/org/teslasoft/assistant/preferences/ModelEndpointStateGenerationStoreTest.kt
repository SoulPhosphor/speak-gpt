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

package org.teslasoft.assistant.preferences

import android.content.SharedPreferences
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.system.measureNanoTime
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.teslasoft.assistant.preferences.includes.ImageCapabilityStore
import org.teslasoft.assistant.providers.ModelSupportedParametersStore
import org.teslasoft.assistant.reasoning.ReasoningCapabilityStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.preferences.backup.portable.ModelEndpointMergePlanner
import org.teslasoft.assistant.preferences.backup.portable.ModelEndpointPortableCodec
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.preferences.models.ModelIdentity

class ModelEndpointStateGenerationStoreTest {
    @Test fun exportFindsLegacyAndRestoredCredentialSlotsWithoutMigratingOrDecryptingPlainSettings() {
        val preferences = FakeSharedPreferences()
        preferences.edit().putString("legacy_label", "Legacy").putString("unrelated", "ordinary text").apply()
        val state = ModelEndpointStateGenerationStore.createForTest(preferences)
        val before = preferences.all
        assertEquals(setOf("legacy"), state.credentialIdsForExport())
        assertEquals(before, preferences.all)
        for (id in listOf("first", "second")) {
            assertTrue(state.install(ModelEndpointPortableCodec.Data(
                listOf(endpoint(id, "Profile", "model-a")), emptyList())))
        }
        assertEquals(setOf("legacy", "first", "second"), state.credentialIdsForExport())
    }

    @Test
    fun recentFavoriteAndPinKeepHistoryWhileRecentDeleteKeepsTheFavorite() {
        val preferences = FakeSharedPreferences()
        val state = ModelEndpointStateGenerationStore.createForTest(preferences)
        assertTrue(state.install(ModelEndpointPortableCodec.Data(
            listOf(endpoint("ep-1", "One", "model-a")), emptyList()
        )))
        val favorites = FavoriteModelsPreferences.createForTest(preferences)
        val recents = RecentModelsPreferences(FakeSharedPreferences())
        val model = FavoriteModelObject("model-a", "ep-1", selectedProvider = "saved")
        recents.record(model)

        favorites.addFavoriteIfAbsent(model)
        assertEquals(null, favorites.getFavoriteModels().single()["pinned"])
        favorites.setPinned(model, true)
        favorites.addFavoriteIfAbsent(FavoriteModelObject("model-a", "ep-1", selectedProvider = "different"))
        assertEquals("true", favorites.getFavoriteModels().single()["pinned"])
        assertEquals("saved", recents.models().single().selectedProvider)

        recents.remove(ModelIdentity("ep-1", "model-a"))
        assertTrue(recents.models().isEmpty())
        assertEquals("saved", favorites.getFavorite("model-a", "ep-1")?.selectedProvider)
        assertEquals("true", favorites.getFavoriteModels().single()["pinned"])
    }

    @Test
    fun pinAndUnpinPreserveSettingsAndFavoriteDeletionPreservesRecentHistory() {
        val preferences = FakeSharedPreferences()
        val state = ModelEndpointStateGenerationStore.createForTest(preferences)
        assertTrue(state.install(data(endpoint("ep-1", "One", "model-a"), favorite("ep-1", "model-a"))))
        val favorites = FavoriteModelsPreferences.createForTest(preferences)
        val recents = RecentModelsPreferences(FakeSharedPreferences())
        val model = FavoriteModelObject("model-a", "ep-1").apply {
            routingType = FavoriteModelObject.ROUTING_ONLY
            selectedProvider = "test-provider"
        }
        favorites.addFavoriteModel(model)
        recents.record(model)

        favorites.setPinned(model, true)
        model.temperature = 0.5f
        favorites.addFavoriteModel(model)
        assertEquals("true", favorites.getFavoriteModels().single()["pinned"])

        favorites.setPinned(model, false)
        assertEquals(null, favorites.getFavoriteModels().single()["pinned"])
        assertEquals("test-provider", favorites.getFavorite(model.modelId, model.endpointId)?.selectedProvider)
        assertEquals(0.5f, favorites.getFavorite(model.modelId, model.endpointId)?.temperature)

        favorites.setPinned(model, true)
        favorites.removeFavoriteModel(model.modelId, model.endpointId)
        assertTrue(favorites.getFavoriteModels().isEmpty())
        assertEquals("test-provider", recents.models().single().selectedProvider)
    }

    @Test
    fun recentModelsKeepLatestSettingsAndApplyTheStoredLimit() {
        val preferences = FakeSharedPreferences()
        val recents = RecentModelsPreferences(preferences)
        assertEquals(20, recents.limit())
        val first = FavoriteModelObject("model-a", "ep-1")
        val otherProfile = FavoriteModelObject("model-a", "ep-2")
        recents.record(first)
        recents.record(otherProfile)
        recents.record(first.apply { routingType = FavoriteModelObject.ROUTING_PREFERRED })

        val reopened = RecentModelsPreferences(preferences)
        assertEquals(listOf("ep-1", "ep-2"), reopened.models().map { it.endpointId })
        assertEquals(FavoriteModelObject.ROUTING_PREFERRED, reopened.models().first().routingType)
        reopened.setLimit(1)
        assertEquals(listOf("ep-1", "ep-2"), recents.models().map { it.endpointId })
        reopened.record(FavoriteModelObject("model-b", "ep-1"))
        reopened.setLimit(20)
        assertEquals(listOf("ep-1" to "model-b", "ep-2" to "model-a"),
            recents.models().map { it.endpointId to it.modelId })
    }

    @Test
    fun stagedWriteLeavesOldGenerationVisibleUntilThePointerSwitch() {
        val preferences = FakeSharedPreferences()
        val store = ModelEndpointStateGenerationStore.createForTest(preferences)
        val old = data(endpoint("ep-old", "Old", "old/model"), favorite("ep-old", "old/model"))
        val desired = data(endpoint("ep-new", "New", "new/model"), favorite("ep-new", "new/model"))
        assertTrue(store.install(old))
        val originalGeneration = store.activeGenerationId()

        val desiredGeneration = store.stage(desired)

        assertNotNull(desiredGeneration)
        assertEquals(old, ModelEndpointStateGenerationStore.createForTest(preferences).read())
        assertEquals(originalGeneration, store.activeGenerationId())

        assertTrue(store.activate(desiredGeneration!!))
        assertEquals(desired, ModelEndpointStateGenerationStore.createForTest(preferences).read())
        assertNotEquals(originalGeneration, store.activeGenerationId())
    }

    @Test
    fun applyTwiceAndRollbackTwiceAreIdempotentPointerSwitches() {
        val preferences = FakeSharedPreferences()
        val store = ModelEndpointStateGenerationStore.createForTest(preferences)
        val old = data(endpoint("ep-1", "Old", "model-a"), favorite("ep-1", "model-a"))
        val desired = data(endpoint("ep-1", "New", "model-b"), favorite("ep-1", "model-b"))
        assertTrue(store.install(old))
        val originalGeneration = store.activeGenerationId()!!
        val desiredGeneration = store.stage(desired)!!

        assertTrue(store.activate(desiredGeneration))
        assertTrue(store.activate(desiredGeneration))
        assertEquals(desired, store.read())

        assertTrue(store.activate(originalGeneration))
        assertTrue(store.activate(originalGeneration))
        assertEquals(old, store.read())
    }

    @Test
    fun mergeInstalledTwiceKeepsOneCompleteLogicalState() {
        val preferences = FakeSharedPreferences()
        val store = ModelEndpointStateGenerationStore.createForTest(preferences)
        val current = data(endpoint("ep-1", "One", "model-a"), favorite("ep-1", "model-a"))
        val incoming = data(endpoint("ep-2", "Two", "model-b"), favorite("ep-2", "model-b"))
        assertTrue(store.install(current))
        val merged = ModelEndpointMergePlanner.merge(current, incoming).data

        assertTrue(store.install(merged))
        val firstGeneration = store.activeGenerationId()
        assertTrue(store.install(merged))

        assertEquals(firstGeneration, store.activeGenerationId())
        assertEquals(merged, store.read())
    }

    @Test
    fun legacyFieldsFavoritesAndRejectedVoicesMigrateTogetherWithoutTouchingSecrets() {
        val definitions = FakeSharedPreferences()
        val favorites = FakeSharedPreferences()
        definitions.edit()
            .putString("ep-legacy_label", "Legacy")
            .putString("ep-legacy_host", "https://legacy.example/v1")
            .putString("ep-legacy_model", "legacy/model")
            .putString("ep-legacy_temperature", "0.4")
            .putString("ep-legacy_tts_rejected_voices", "[\"voice-b\",\"voice-a\"]")
            .commit()
        favorites.edit().putString(
            "favorite_models",
            "[{\"endpointId\":\"ep-legacy\",\"modelId\":\"legacy/model\"}]"
        ).commit()
        val secrets = FakeSecrets().apply {
            values["ep-legacy_api_key"] = "keep-me"
        }
        val endpointPreferences = ApiEndpointPreferences.createForTest(
            definitions, secrets, favorites
        )

        val migrated = endpointPreferences.getApiEndpointsList().single()
        val migratedFavorites = FavoriteModelsPreferences.createForTest(
            definitions, favorites
        ).getFavoriteModels()

        assertEquals("Legacy", migrated.label)
        assertEquals("keep-me", migrated.apiKey)
        assertEquals(setOf("voice-a", "voice-b"), endpointPreferences.getRejectedTtsVoices("ep-legacy"))
        assertEquals("ep-legacy", migratedFavorites.single()["endpointId"])
        assertTrue(secrets.setKeys.isEmpty())
        assertTrue(definitions.contains(ModelEndpointStateGenerationStore.ACTIVE_GENERATION_KEY))
    }

    @Test
    fun portableReplacementDeletionIdOverlapAndRollbackNeverTouchCredentials() {
        val preferences = FakeSharedPreferences()
        val secrets = FakeSecrets()
        val endpointPreferences = ApiEndpointPreferences.createForTest(preferences, secrets)
        endpointPreferences.setApiEndpoint(
            ApiEndpointObject("One", "https://one.example/v1", "secret-one", id = "ep-1")
        )
        endpointPreferences.setApiEndpoint(
            ApiEndpointObject("Delete", "https://delete.example/v1", "secret-delete", id = "ep-2")
        )
        val store = ModelEndpointStateGenerationStore.createForTest(preferences)
        val originalGeneration = store.activeGenerationId()!!
        secrets.setKeys.clear()
        val replacement = data(
            endpoint("ep-1", "Replaced", "replacement/model"),
            favorite("ep-1", "replacement/model")
        )
        val replacementGeneration = store.stage(replacement)!!

        assertTrue(store.activate(replacementGeneration))
        assertEquals("secret-one", endpointPreferences.getApiEndpoint("ep-1").apiKey)
        assertEquals("secret-delete", secrets.get("ep-2_api_key"))
        assertTrue(secrets.setKeys.isEmpty())

        assertTrue(store.activate(originalGeneration))
        assertEquals("secret-one", endpointPreferences.getApiEndpoint("ep-1").apiKey)
        assertEquals("secret-delete", endpointPreferences.getApiEndpoint("ep-2").apiKey)
        assertTrue(secrets.setKeys.isEmpty())
    }

    @Test
    fun definitionDeletionRemovesItsFavoritesAtomicallyButPreservesItsCredential() {
        val preferences = FakeSharedPreferences()
        val secrets = FakeSecrets()
        val endpoints = ApiEndpointPreferences.createForTest(preferences, secrets)
        endpoints.setApiEndpoint(
            ApiEndpointObject("One", "https://one.example/v1", "secret-one", id = "ep-1")
        )
        FavoriteModelsPreferences.createForTest(preferences).setFavoriteModels(
            arrayListOf(favorite("ep-1", "model-a"))
        )
        secrets.setKeys.clear()

        endpoints.deleteApiEndpointDefinition("ep-1")

        val active = ModelEndpointStateGenerationStore.createForTest(preferences).read()!!
        assertTrue(active.endpoints.isEmpty())
        assertTrue(active.favorites.isEmpty())
        assertEquals("secret-one", secrets.get("ep-1_api_key"))
        assertTrue(secrets.setKeys.isEmpty())
    }

    @Test
    fun orphanLegacyFavoritesAreNotPublishedIntoTheActiveGeneration() {
        val definitions = FakeSharedPreferences()
        val favorites = FakeSharedPreferences()
        favorites.edit().putString(
            "favorite_models",
            "[{\"endpointId\":\"missing\",\"modelId\":\"model-a\"}]"
        ).commit()

        val active = ModelEndpointStateGenerationStore.createForTest(definitions, favorites).read()!!

        assertTrue(active.endpoints.isEmpty())
        assertTrue(active.favorites.isEmpty())
    }

    private fun catalog(revision: Int) = (1..64).joinToString(",", """{"data":[""", "]}") { i ->
        val param = if (i > revision) "reasoning" else "temperature"
        """{"id":"model-$i","supported_parameters":["$param"],"architecture":{"input_modalities":["text","image"]}}"""
    }

    private class PickerFixture(val prefs: SharedPreferences = FakeSharedPreferences()) {
        val secrets = FakeSecrets()
        val profiles = ApiEndpointPreferences.createForTest(prefs, secrets)
        val parameters = ModelSupportedParametersStore(FakeSharedPreferences())
        val state = ModelEndpointStateGenerationStore.createForTest(prefs)
        init {
            // Normal saves infer identity from the host, ignoring a caller-supplied flag.
            profiles.setApiEndpoint(ApiEndpointObject("One", "https://openrouter.ai/api/v1", "dummy",
                id = "ep-1"))
            check(profiles.getApiEndpoint("ep-1").hasOpenRouterCatalogAuthority())
            secrets.setKeys.clear()
        }
        fun start() = profiles.beginCatalog(profiles.getApiEndpoint("ep-1"))
        suspend fun receive(body: String, request: ApiEndpointPreferences.CatalogRequest = start()) =
            try { request.refresh(body, parameters) } finally { request.finish() }
        fun size(): Pair<Int, Int> {
            val versions = prefs.all.filterKeys { it.startsWith("model_endpoint_generation_v1_") }
            return versions.size to versions.values.sumOf { (it as String).toByteArray().size }
        }
    }

    @Test fun identicalCatalogsReuseVerifiedStateAndDistinctVersionsRemainExportable() = runBlocking {
        val f = PickerFixture()
        val baseline = f.size()
        val first = catalog(0)
        val result = checkNotNull(f.receive(first))
        assertTrue(result.changed)
        assertEquals(64, ImageCapabilityStore.metadataEntries(result.endpoint.imageCapabilityByModel).size)
        assertEquals(64, ReasoningCapabilityStore.snapshot(result.endpoint.reasoningCapabilityByModel).size)
        val once = f.size()
        assertEquals(baseline.first + 1, once.first)
        repeat(3) { assertTrue(checkNotNull(f.receive(first)).let { !it.changed }) }
        assertEquals(once, f.size())
        val elapsed = measureNanoTime {
            for (revision in 1..4) assertTrue(checkNotNull(f.receive(catalog(revision))).changed)
        }
        val finalSize = f.size()
        assertEquals(once.first + 4, finalSize.first)
        assertTrue(finalSize.second > once.second)
        val export = measureNanoTime { assertEquals(setOf("ep-1"), f.state.credentialIdsForExport()) }
        println("Synthetic catalog (versions, UTF8 bytes) base=$baseline first=$once final=$finalSize fourUpdatesNs=$elapsed exportNs=$export")
        assertEquals(setOf("temperature"), f.parameters.supported("ep-1", "model-1"))
        assertTrue(f.secrets.setKeys.isEmpty())
    }

    @Test fun pickerIgnoresLateDismissedAndRecredentialedResponsesAndPreservesEdits() = runBlocking {
        val f = PickerFixture()
        val old = f.start()
        val newest = f.start()
        f.profiles.setApiEndpoint(f.profiles.getApiEndpoint("ep-1").apply { label = "Renamed" })
        assertEquals("Renamed", f.receive(catalog(0), newest)?.endpoint?.label)
        val saved = f.size()
        assertEquals(null, f.receive(catalog(1), old))
        val dismissed = f.start()
        dismissed.finish()
        assertEquals(null, f.receive(catalog(2), dismissed))
        assertEquals(saved, f.size())
        val edit = f.start()
        f.profiles.setImageCapabilityByModel("ep-1", """{"manual":"supported"}""")
        assertEquals("""{"manual":"supported"}""", f.receive(catalog(3), edit)?.endpoint?.imageCapabilityByModel)
        val keyChange = f.start()
        f.profiles.setApiEndpoint(f.profiles.getApiEndpoint("ep-1").apply { apiKey = "replacement" })
        assertEquals(null, f.receive(catalog(4), keyChange))
        val switched = f.start()
        f.profiles.setApiEndpoint(f.profiles.getApiEndpoint("ep-1").apply { host = "https://other.test/v1" })
        assertEquals(null, f.receive(catalog(5), switched))
        assertEquals("replacement", f.profiles.getApiEndpoint("ep-1").apiKey)
        assertEquals(setOf("reasoning"), f.parameters.supported("ep-1", "model-1"))
    }

    // Gate the actual editor, before it mutates the fake. No test-only
    // callbacks in production and no concurrent changes to the fake's map.
    private class GatedPreferences(val base: SharedPreferences = FakeSharedPreferences()) : SharedPreferences by base {
        var beforeCommit: (String?) -> Boolean = { true }
        override fun edit(): SharedPreferences.Editor {
            val editor = base.edit()
            return object : SharedPreferences.Editor by editor {
                private var name: String? = null
                private var pending: String? = null
                override fun putString(key: String?, value: String?): SharedPreferences.Editor {
                    name = key
                    pending = value
                    return this
                }
                override fun commit() = beforeCommit(name) && editor.putString(name, pending).commit()
            }
        }
    }

    @Test fun blockedActivationDoesNotBlockReaderAndFailedSwitchKeepsOldMetadata() = runBlocking {
        val prefs = GatedPreferences()
        val f = PickerFixture(prefs)
        val old = f.state.read()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val caller = Thread.currentThread()
        prefs.beforeCommit = { key ->
            assertNotEquals(caller, Thread.currentThread())
            if (key == ModelEndpointStateGenerationStore.ACTIVE_GENERATION_KEY) {
                entered.countDown()
                assertTrue(release.await(10, TimeUnit.SECONDS))
                false
            } else true
        }
        val pending = async(start = CoroutineStart.UNDISPATCHED) { f.receive(catalog(0)) }
        try {
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            assertEquals(old, f.state.read())
        } finally { release.countDown() }
        assertTrue(!checkNotNull(pending.await()).changed)
        assertEquals(old, f.state.read())
        assertEquals(null, f.parameters.supported("ep-1", "model-1"))
    }

    @Test fun editDuringStagingWinsAndCancelledPickerNeverActivates() = runBlocking {
        for (cancel in listOf(false, true)) {
            val prefs = GatedPreferences()
            val f = PickerFixture(prefs)
            val entered = CountDownLatch(1)
            val release = CountDownLatch(1)
            prefs.beforeCommit = {
                prefs.beforeCommit = { true }
                entered.countDown()
                release.await(10, TimeUnit.SECONDS)
            }
            val pending = async(start = CoroutineStart.UNDISPATCHED) { f.receive(catalog(0)) }
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS))
                if (cancel) pending.cancel()
                else f.profiles.setApiEndpoint(f.profiles.getApiEndpoint("ep-1").apply { label = "Edited" })
            } finally { release.countDown() }
            pending.join()
            if (!cancel) assertEquals("Edited", pending.await()?.endpoint?.label)
            assertEquals("", f.profiles.getApiEndpoint("ep-1").reasoningCapabilityByModel)
            assertEquals(null, f.parameters.supported("ep-1", "model-1"))
        }
    }

    private class FakeSecrets : ApiEndpointPreferences.SecretStore {
        val values = HashMap<String, String>()
        val setKeys = ArrayList<String>()
        override fun get(key: String): String = values[key].orEmpty()
        override fun set(key: String, value: String) {
            setKeys.add(key)
            values[key] = value
        }
    }

    private fun data(
        endpoint: ModelEndpointPortableCodec.Endpoint,
        favorite: Map<String, String>
    ) = ModelEndpointPortableCodec.Data(listOf(endpoint), listOf(favorite))

    private fun favorite(endpointId: String, modelId: String) = linkedMapOf(
        "endpointId" to endpointId,
        "modelId" to modelId,
        "routingType" to "automatic"
    )

    private fun endpoint(
        id: String,
        label: String,
        model: String
    ) = ModelEndpointPortableCodec.Endpoint(
        id = id,
        label = label,
        host = "https://example.com/v1",
        chatEndpoint = "/chat/completions",
        speechEndpoint = "/audio/speech",
        authType = "bearer",
        model = model,
        temperature = 0.7,
        topP = 1.0,
        frequencyPenalty = 0.0,
        presencePenalty = 0.0,
        maxTokens = 1500,
        endSeparator = "",
        prefix = "",
        provider = "",
        connectTimeoutSeconds = 30,
        responseTimeoutSeconds = 600,
        contextWindowTokens = null,
        contextWindowModelId = "",
        imageCapabilityByModel = "",
        toolCapabilityByModel = "",
        reasoningCapabilityByModel = "",
        reasoningRejectedLevelsByModel = "",
        providerDiscoveryPath = "",
        identity = "generic",
        rejectedTtsVoices = emptyList()
    )
}
