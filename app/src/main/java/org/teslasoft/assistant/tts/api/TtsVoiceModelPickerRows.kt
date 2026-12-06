package org.teslasoft.assistant.tts.api

import org.teslasoft.assistant.preferences.tts.SavedTtsSource
import org.teslasoft.assistant.preferences.tts.TtsRoutingSettings

/**
 * One card in the voice model picker. A Favorites card is one saved speech source
 * ([sourceId] set); a View All card is a model from the chosen endpoint's catalog.
 */
data class TtsVoiceModelRow(
    val endpointId: String,
    val modelId: String,
    val endpointLabel: String,
    val routing: TtsRoutingSettings,
    /** The saved source this Favorites card shows; null on a View All card. */
    val sourceId: String?,
    /** A View All card whose endpoint and model are already a favorite. */
    val saved: Boolean,
    /** The model the Select Voice screen is browsing. */
    val selected: Boolean,
    /** A pinned favorite, or a View All card whose model is one. */
    val pinned: Boolean = false
)

/** Which cards the voice model picker shows, kept out of the screen so it is tested locally. */
object TtsVoiceModelPickerRows {
    /**
     * Every saved source, pinned ones first, otherwise in saved order. A source whose endpoint no longer exists keeps its
     * endpoint ID as its label, so it can still be found and removed.
     */
    fun favorites(sources: List<SavedTtsSource>, endpointLabels: Map<String, String>,
        browsedSourceId: String?, query: String, routeLabel: (TtsRoutingSettings) -> String): List<TtsVoiceModelRow> {
        val wanted = query.trim()
        return sources.map { source ->
            TtsVoiceModelRow(source.endpointId, source.modelId,
                endpointLabels[source.endpointId] ?: source.endpointId, source.routing, source.sourceId,
                saved = true, selected = source.sourceId == browsedSourceId, pinned = source.pinned)
        }.sortedByDescending { it.pinned }.filter { row ->
            wanted.isEmpty() || row.modelId.contains(wanted, true) || row.endpointLabel.contains(wanted, true) ||
                routeLabel(row.routing).contains(wanted, true)
        }
    }

    /** The endpoint's speech models that match [query], marking those already saved. */
    fun catalog(catalog: TtsModelCatalog, endpointId: String, endpointLabel: String, sources: List<SavedTtsSource>,
        browsed: SavedTtsSource?, query: String): List<TtsVoiceModelRow> =
        TtsPickerPresentation.models(catalog, query).map { model ->
            TtsVoiceModelRow(endpointId, model.id, endpointLabel, TtsRoutingSettings(), null,
                saved = savedFor(sources, endpointId, model.id) != null,
                selected = browsed?.endpointId == endpointId && browsed.modelId == model.id,
                pinned = sources.any { it.endpointId == endpointId && it.modelId == model.id && it.pinned })
        }

    /** The first saved source for this endpoint and model, if any. */
    fun savedFor(sources: List<SavedTtsSource>, endpointId: String, modelId: String): SavedTtsSource? =
        sources.firstOrNull { it.endpointId == endpointId && it.modelId == modelId }

    /**
     * What tapping a View All model hands back to Select Voice: its favorite when it is one,
     * otherwise the model itself, which is not made a favorite.
     */
    fun picked(sources: List<SavedTtsSource>, endpointId: String, modelId: String): SavedTtsSource =
        savedFor(sources, endpointId, modelId) ?: SavedTtsSource.chosenModel(endpointId, modelId)

    /** The source Select Voice is browsing: a favorite, or a model chosen without being one. */
    fun browsed(sources: List<SavedTtsSource>, sourceId: String?): SavedTtsSource? =
        sourceId?.let { id -> sources.firstOrNull { it.sourceId == id } ?: SavedTtsSource.chosenModel(id) }

    /**
     * The chosen models (not favorites) that Select Voice lists besides the favorites, from
     * [sourceIds] in order: each once, and none that is a saved favorite's ID.
     */
    fun chosenSources(sources: List<SavedTtsSource>, sourceIds: List<String?>): List<SavedTtsSource> {
        val saved = sources.map { it.sourceId }.toSet()
        return sourceIds.filterNotNull().filterNot(saved::contains).distinct()
            .mapNotNull(SavedTtsSource::chosenModel)
    }

    /** The empty-list explanation to show, or null for none. */
    fun emptyText(rows: List<TtsVoiceModelRow>, query: String, catalogLoaded: Boolean, failure: String?,
        noMatch: String): String? = when {
        failure != null -> failure
        rows.isNotEmpty() -> null
        catalogLoaded && query.isNotBlank() -> noMatch
        else -> null
    }
}
