package org.teslasoft.assistant.providers

import org.teslasoft.assistant.preferences.dto.FavoriteModelObject

/** A confirmed missing default is replaced, rather than treated as a trial. */
object ProviderRoutingRecovery {
    fun unavailableDefault(favorite: FavoriteModelObject, available: Set<String>?): Boolean =
        favorite.routingType == FavoriteModelObject.ROUTING_ONLY &&
            favorite.selectedProvider.isNotBlank() && available != null &&
            available.none { it.equals(favorite.selectedProvider, ignoreCase = true) }

    fun replacement(
        favorite: FavoriteModelObject,
        chosen: FavoriteModelObject,
        available: Set<String>?
    ): FavoriteModelObject? {
        if (favorite.modelId != chosen.modelId || favorite.endpointId != chosen.endpointId ||
            !unavailableDefault(favorite, available) ||
            chosen.routingType != FavoriteModelObject.ROUTING_ONLY ||
            chosen.selectedProvider.isBlank() ||
            available?.none { it.equals(chosen.selectedProvider, ignoreCase = true) } != false
        ) return null
        val old = favorite.selectedProvider
        return favorite.copy().also { repaired ->
            chosen.copyRoutingTo(repaired)
            repaired.favoriteProviders = repaired.favoriteProviders.filterNot { it.equals(old, true) }
            repaired.providerOrder = repaired.providerOrder.filterNot { it.equals(old, true) }
            repaired.ignoredProviders = repaired.ignoredProviders.filterNot { it.equals(old, true) }
        }
    }

    fun visibleProviders(providers: List<String>, available: Set<String>?): List<String> =
        if (available == null) providers else providers.filter { slug -> available.any { it.equals(slug, true) } }
}
