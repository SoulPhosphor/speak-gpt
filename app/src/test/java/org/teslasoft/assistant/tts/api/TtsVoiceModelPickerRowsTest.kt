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

    @Test fun emptyTextExplainsAFailureOrASearchWithNoMatch() {
        val row = TtsVoiceModelPickerRows.favorites(sources, labels, null, "", ::route).first()
        assertEquals("Failed", TtsVoiceModelPickerRows.emptyText(emptyList(), "", false, "Failed", "None"))
        assertEquals("None", TtsVoiceModelPickerRows.emptyText(emptyList(), "x", true, null, "None"))
        assertNull(TtsVoiceModelPickerRows.emptyText(emptyList(), "", true, null, "None"))
        assertNull(TtsVoiceModelPickerRows.emptyText(emptyList(), "x", false, null, "None"))
        assertNull(TtsVoiceModelPickerRows.emptyText(listOf(row), "x", true, null, "None"))
    }
}
