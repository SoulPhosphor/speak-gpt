package org.teslasoft.assistant.tts.api

import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.preferences.tts.SavedTtsSource
import org.teslasoft.assistant.preferences.tts.TtsRoutingMode
import org.teslasoft.assistant.preferences.tts.TtsRoutingSettings

class TtsVoiceModelPickerRowsTest {
    private val only = TtsRoutingSettings(TtsRoutingMode.ONLY, "fictional-host")
    private val sources = listOf(
        SavedTtsSource("a", "router", "vendor/speaker"),
        SavedTtsSource("b", "router", "vendor/speaker", only),
        SavedTtsSource("c", "removed-endpoint", "other/voice"))
    private val labels = mapOf("router" to "My Router")
    private fun route(routing: TtsRoutingSettings) = TtsManagerProviderDisplay.label(routing, "Any")
    private fun model(id: String) = TtsModel(id, id, setOf("output_modalities:speech"), TtsVoiceCatalog.Unavailable, null)

    @Test fun everySavedSourceIsAFavoriteInSavedOrderAndTheBrowsedOneIsSelected() {
        val rows = TtsVoiceModelPickerRows.favorites(sources, labels, "api-tts:b", "", ::route)
        assertEquals(listOf("api-tts:a", "api-tts:b", "api-tts:c"), rows.map { it.sourceId })
        assertEquals(listOf(false, true, false), rows.map { it.selected })
        // A favorite whose endpoint is gone keeps its endpoint ID so it can still be removed.
        assertEquals(listOf("My Router", "My Router", "removed-endpoint"), rows.map { it.endpointLabel })
    }

    @Test fun favoritesSearchMatchesTheModelTheEndpointOrTheProvider() {
        fun ids(query: String) = TtsVoiceModelPickerRows.favorites(sources, labels, null, query, ::route).map { it.sourceId }
        assertEquals(listOf("api-tts:c"), ids("OTHER"))
        assertEquals(listOf("api-tts:a", "api-tts:b"), ids("my router"))
        assertEquals(listOf("api-tts:b"), ids("fictional-host"))
        assertEquals(3, ids("  ").size)
    }

    @Test fun viewAllListsOnlyTheEndpointsSpeechModelsAndMarksSavedAndBrowsed() {
        val catalog = TtsModelCatalog(listOf(model("vendor/speaker"), model("new/voice"),
            TtsModel("chat/only", "chat/only", emptySet(), TtsVoiceCatalog.Unavailable, null)), true)
        val rows = TtsVoiceModelPickerRows.catalog(catalog, "router", "My Router", sources, sources[1], "")
        assertEquals(listOf("vendor/speaker", "new/voice"), rows.map { it.modelId })
        assertEquals(listOf(true, false), rows.map { it.saved })
        assertEquals(listOf(true, false), rows.map { it.selected })
        assertTrue(rows.all { it.sourceId == null })
        // The same model ID on another endpoint is a different model.
        val elsewhere = TtsVoiceModelPickerRows.catalog(catalog, "other", "Other", sources, sources[1], "")
        assertTrue(elsewhere.none { it.saved || it.selected })
        assertEquals(listOf("new/voice"),
            TtsVoiceModelPickerRows.catalog(catalog, "router", "My Router", sources, null, "NEW").map { it.modelId })
    }

    @Test fun choosingAViewAllModelUsesTheFirstSavedSourceForIt() {
        assertEquals("a", TtsVoiceModelPickerRows.savedFor(sources, "router", "vendor/speaker")?.id)
        assertNull(TtsVoiceModelPickerRows.savedFor(sources, "other", "vendor/speaker"))
    }

    @Test fun tappingAViewAllModelHandsBackItsFavoriteOrTheModelItselfWithoutSavingIt() {
        assertEquals("api-tts:a", TtsVoiceModelPickerRows.picked(sources, "router", "vendor/speaker").sourceId)
        val chosen = TtsVoiceModelPickerRows.picked(sources, "router", "new/voice")
        assertEquals("router", chosen.endpointId)
        assertEquals("new/voice", chosen.modelId)
        assertEquals(TtsRoutingSettings(), chosen.routing)
        // Its ID names the endpoint and model, so Select Voice can read it back.
        assertEquals(chosen, SavedTtsSource.chosenModel(chosen.sourceId))
        assertEquals(chosen, TtsVoiceModelPickerRows.browsed(sources, chosen.sourceId))
        assertEquals(sources[1], TtsVoiceModelPickerRows.browsed(sources, "api-tts:b"))
    }

    @Test fun aChosenModelKeepsEndpointAndModelIdsWithAnyCharacters() {
        val chosen = SavedTtsSource.chosenModel("end.point:1", "vendor/model.v2:free")
        assertEquals(chosen, SavedTtsSource.chosenModel(chosen.sourceId))
        assertNull(SavedTtsSource.chosenModel("api-tts:a"))
        assertNull(SavedTtsSource.chosenModel("google"))
        assertNull(SavedTtsSource.chosenModel("api-tts:model.%%%.x"))
        assertNull(SavedTtsSource.chosenModel(chosen.id))
    }

    @Test fun aChosenModelResolvesForVoicesAndSpeechWithAutomaticRoutingWhileItsEndpointExists() {
        val chosen = SavedTtsSource.chosenModel("a", "vendor/voice")
        val endpoints = mutableListOf(org.teslasoft.assistant.preferences.dto.ApiEndpointObject(
            "A", "https://a.example", "", id = "a"))
        val resolver = TtsSourceResolver({ Result.success(emptyList()) }, { endpoints })
        val resolved = resolver.saved(chosen.sourceId, "v1").getOrThrow()
        assertEquals(TtsTarget("a", "vendor/voice", TtsRoutingSettings(), chosen.sourceId, "v1"), resolved.target)
        endpoints.clear()
        assertEquals(TtsFailureKind.PROFILE_MISSING, ((resolver.saved(chosen.sourceId, "v1").exceptionOrNull()
            as TtsException).failure.kind))
        assertEquals(TtsFailureKind.SOURCE_MISSING, ((resolver.saved("api-tts:gone", "v1").exceptionOrNull()
            as TtsException).failure.kind))
    }

    @Test fun selectVoiceListsChosenModelsOnceAndNeverAFavoriteTwice() {
        val one = SavedTtsSource.chosenModel("router", "new/voice")
        val two = SavedTtsSource.chosenModel("other", "x/y")
        assertEquals(listOf(one, two), TtsVoiceModelPickerRows.chosenSources(sources,
            listOf(one.sourceId, null, "api-tts:a", "google", one.sourceId, two.sourceId)))
    }

    @Test fun pinnedFavoritesComeFirstAndViewAllShowsWhichModelsArePinned() {
        val pinned = listOf(sources[0], sources[1], sources[2].copy(pinned = true))
        val rows = TtsVoiceModelPickerRows.favorites(pinned, labels, null, "", ::route)
        assertEquals(listOf("api-tts:c", "api-tts:a", "api-tts:b"), rows.map { it.sourceId })
        assertEquals(listOf(true, false, false), rows.map { it.pinned })
        val catalog = TtsModelCatalog(listOf(model("other/voice"), model("vendor/speaker")), true)
        assertEquals(listOf(true, false), TtsVoiceModelPickerRows.catalog(catalog, "removed-endpoint", "Gone",
            pinned, null, "").map { it.pinned })
    }

    @Test fun emptyTextExplainsAFailureOrASearchWithNoMatch() {
        val row = TtsVoiceModelPickerRows.favorites(sources, labels, null, "", ::route).first()
        assertEquals("Failed", TtsVoiceModelPickerRows.emptyText(emptyList(), "", false, "Failed", "None"))
        assertEquals("None", TtsVoiceModelPickerRows.emptyText(emptyList(), "x", true, null, "None"))
        assertNull(TtsVoiceModelPickerRows.emptyText(emptyList(), "", true, null, "None"))
        assertNull(TtsVoiceModelPickerRows.emptyText(emptyList(), "x", false, null, "None"))
        assertNull(TtsVoiceModelPickerRows.emptyText(listOf(row), "x", true, null, "None"))
    }
}
