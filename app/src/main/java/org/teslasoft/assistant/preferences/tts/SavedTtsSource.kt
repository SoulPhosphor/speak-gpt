package org.teslasoft.assistant.preferences.tts

/** Routing belongs to this speech source, never to a chat favorite. */
enum class TtsRoutingMode(val key: String) {
    AUTOMATIC("automatic"), PREFERRED("preferred"), ONLY("only")
}

data class TtsRoutingSettings(
    val mode: TtsRoutingMode = TtsRoutingMode.AUTOMATIC,
    val selectedProvider: String = "",
    val providerOrder: List<String> = emptyList(),
    val allowFallbacks: Boolean = true
) {
    internal fun validate() {
        require(providerOrder.all(String::isNotBlank) && providerOrder.distinct().size == providerOrder.size)
        require(mode != TtsRoutingMode.ONLY || selectedProvider.isNotBlank())
    }

    /** Mode/fallback/priority changes alone do not create a different provider combination. */
    internal fun providerCombination(): Set<String> = buildSet {
        addAll(providerOrder)
        if (selectedProvider.isNotBlank()) add(selectedProvider)
    }
}

data class SavedTtsSource(
    val id: String,
    val endpointId: String,
    val modelId: String,
    val routing: TtsRoutingSettings = TtsRoutingSettings(),
    /** Pinned favorites are listed first in the voice model picker. */
    val pinned: Boolean = false
) {
    /** Stable Voice Browser provider key, independent of labels or routing edits. */
    val sourceId: String get() = "api-tts:$id"

    internal fun validate() {
        require(id.isNotBlank() && endpointId.isNotBlank() && modelId.isNotBlank())
        routing.validate()
    }

    companion object {
        /** Saved entries use "tts-" IDs, so a chosen model's ID can never collide with one. */
        private const val CHOSEN_MODEL_PREFIX = "model."
        private val encoder = java.util.Base64.getUrlEncoder().withoutPadding()
        private val decoder = java.util.Base64.getUrlDecoder()

        /**
         * A model picked in the voice model picker without being made a favorite. It is never
         * stored as a saved source; its ID carries the endpoint and model, and it uses Automatic
         * routing.
         */
        fun chosenModel(endpointId: String, modelId: String): SavedTtsSource =
            SavedTtsSource(CHOSEN_MODEL_PREFIX + encode(endpointId) + "." + encode(modelId), endpointId, modelId)

        /** The chosen model a source ID names, or null for a saved entry or anything else. */
        fun chosenModel(sourceId: String): SavedTtsSource? {
            val id = sourceId.removePrefix("api-tts:").takeIf { it != sourceId } ?: return null
            if (!id.startsWith(CHOSEN_MODEL_PREFIX)) return null
            val parts = id.removePrefix(CHOSEN_MODEL_PREFIX).split('.')
            if (parts.size != 2) return null
            val endpointId = decode(parts[0]) ?: return null
            val modelId = decode(parts[1]) ?: return null
            if (endpointId.isBlank() || modelId.isBlank()) return null
            return chosenModel(endpointId, modelId).takeIf { it.id == id }
        }

        private fun encode(value: String) = encoder.encodeToString(value.toByteArray(Charsets.UTF_8))
        private fun decode(value: String): String? =
            runCatching { String(decoder.decode(value), Charsets.UTF_8) }.getOrNull()
    }
}
