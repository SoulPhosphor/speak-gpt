package org.teslasoft.assistant.preferences.models

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.teslasoft.assistant.preferences.FavoriteModelsPreferences
import org.teslasoft.assistant.preferences.ModelPickerScope
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject

/** One complete discovery, scoped to the profile configuration that produced it. */
data class ProviderCleanupSnapshot(
    val host: String,
    val discoveryPath: String,
    val providers: Map<String, String>
) {
    val available: Set<String> get() = providers.keys.mapTo(HashSet()) { it.lowercase() }

    fun matches(endpoint: ApiEndpointObject): Boolean = endpoint.isOpenRouterRouting() &&
        host.trimEnd('/') == endpoint.host.trimEnd('/') &&
        discoveryPath == endpoint.providerDiscoveryPath.ifBlank { ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH }
}

/** The same endpoint/model can have different choices in each job's favorites. */
data class ProviderCleanupFavorite(val scope: ModelPickerScope, val favorite: FavoriteModelObject) {
    val target: ModelIdentity get() = ModelIdentity(favorite.endpointId, favorite.modelId)

    companion object {
        fun load(context: Context): List<ProviderCleanupFavorite> = ModelPickerScope.entries
            .filter { it != ModelPickerScope.IMAGE_GENERATION }
            .flatMap { scope ->
                val store = FavoriteModelsPreferences.getPreferences(context, scope)
                store.getFavoriteModels().mapNotNull { entry ->
                    if (entry["modelId"].isNullOrBlank() || entry["endpointId"].isNullOrBlank()) null
                    else ProviderCleanupFavorite(scope, store.decodeFavorite(entry))
                }
            }
    }
}

/** Saved choices only; other live providers do not become selected implicitly. */
object ProviderCleanupPolicy {
    fun selected(favorite: FavoriteModelObject): List<String> = buildList {
        addAll(favorite.favoriteProviders)
        when (favorite.routingType) {
            FavoriteModelObject.ROUTING_ONLY -> add(favorite.selectedProvider)
            FavoriteModelObject.ROUTING_PREFERRED -> addAll(favorite.providerOrder)
        }
    }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }

    fun missing(favorite: FavoriteModelObject, available: Set<String>): List<String> =
        selected(favorite).filter { slug -> available.none { it.equals(slug, true) } }

    /** Choosing Automatic in the editor explicitly permits the live provider
     *  pool; it repairs routing even with no pinned providers. The Remove
     *  Unavailable Provider button still uses the separate removal policy. */
    fun fromEditor(favorite: FavoriteModelObject, available: Set<String>): FavoriteModelObject? {
        if (favorite.routingType != FavoriteModelObject.ROUTING_AUTOMATIC) {
            return withoutUnavailable(favorite, available)
        }
        return favorite.copy().also { updated ->
            updated.selectedProvider = ""
            updated.providerOrder = emptyList()
            updated.favoriteProviders = updated.favoriteProviders.filter { slug -> available.any { it.equals(slug, true) } }
            updated.ignoredProviders = updated.ignoredProviders.filter { slug -> available.any { it.equals(slug, true) } }
        }
    }

    /** Null explicitly means removing this favorite after confirmation. */
    fun withoutUnavailable(favorite: FavoriteModelObject, available: Set<String>): FavoriteModelObject? {
        val removed = missing(favorite, available)
        val kept = selected(favorite).filterNot { it in removed }
        if (kept.isEmpty()) return null
        return favorite.copy().also { updated ->
            fun keep(slug: String) = removed.none { it.equals(slug, true) }
            updated.favoriteProviders = updated.favoriteProviders.filter(::keep)
            updated.providerOrder = updated.providerOrder.filter(::keep)
            updated.ignoredProviders = updated.ignoredProviders.filter(::keep)
            if (updated.routingType == FavoriteModelObject.ROUTING_ONLY &&
                (updated.selectedProvider.isBlank() || !keep(updated.selectedProvider))) {
                updated.selectedProvider = kept.first()
            }
            if (updated.routingType == FavoriteModelObject.ROUTING_PREFERRED && updated.providerOrder.isEmpty()) {
                updated.providerOrder = kept
            }
        }
    }

    fun sameChoices(a: FavoriteModelObject, b: FavoriteModelObject): Boolean =
        a.modelId == b.modelId && a.endpointId == b.endpointId &&
            a.routingType == b.routingType && a.selectedProvider == b.selectedProvider &&
            a.allowFallbacks == b.allowFallbacks && a.providerOrder == b.providerOrder &&
            a.ignoredProviders == b.ignoredProviders && a.favoriteProviders == b.favoriteProviders
}

/** Added to the existing report without changing older saved-report compatibility. */
object ProviderCleanupSnapshotCodec {
    fun encode(snapshots: Map<ModelIdentity, ProviderCleanupSnapshot>): JSONArray = JSONArray().apply {
        snapshots.forEach { (target, snapshot) ->
            put(JSONObject().put("endpoint_id", target.endpointId).put("model_id", target.modelId)
                .put("host", snapshot.host).put("path", snapshot.discoveryPath)
                .put("providers", JSONObject(snapshot.providers)))
        }
    }

    fun decode(array: JSONArray?): Map<ModelIdentity, ProviderCleanupSnapshot> = buildMap {
        if (array == null) return@buildMap
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val target = ModelIdentity(item.optString("endpoint_id"), item.optString("model_id"))
            val providers = item.optJSONObject("providers") ?: continue
            val names = providers.keys().asSequence().mapNotNull { slug ->
                providers.optString(slug).takeIf { it.isNotBlank() && slug.isNotBlank() }?.let { slug to it }
            }.toMap()
            // Empty discovery is inconclusive, never evidence that every route vanished.
            if (target.endpointId.isNotBlank() && target.modelId.isNotBlank() && names.isNotEmpty()) {
                put(target, ProviderCleanupSnapshot(item.optString("host"), item.optString("path"), names))
            }
        }
    }
}
