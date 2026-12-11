package org.teslasoft.assistant.providers

import android.content.Context
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.models.ModelCleanupReport
import org.teslasoft.assistant.preferences.models.ProviderCleanupFavorite
import org.teslasoft.assistant.preferences.models.ProviderCleanupPolicy
import org.teslasoft.assistant.preferences.models.ProviderCleanupSnapshot

/** One bounded discovery per saved profile/model, shared across favorite scopes. */
object ProviderCleanupScanner {
    suspend fun scan(
        context: Context,
        report: ModelCleanupReport,
        favorites: List<ProviderCleanupFavorite>,
        endpoints: Map<String, ApiEndpointObject>
    ): ModelCleanupReport = coroutineScope {
        val targets = favorites.filter { ProviderCleanupPolicy.selected(it.favorite).isNotEmpty() }
            .map { it.target }.distinct()
            .filter { endpoints[it.endpointId]?.isOpenRouterRouting() == true }
        val limit = Semaphore(4)
        val results = targets.map { target -> async {
            limit.withPermit {
                val endpoint = endpoints.getValue(target.endpointId)
                val startedAt = System.nanoTime()
                val result = OnlyProviderAvailabilityClient.availableProviders(endpoint, target.modelId)
                val snapshot = result?.let {
                    ProviderCleanupSnapshot(endpoint.host, endpoint.providerDiscoveryPath
                        .ifBlank { ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH },
                        it.endpoints.associate { provider -> provider.slug.lowercase() to provider.providerName })
                }
                if (snapshot != null) {
                    ProviderAvailabilityStore.get(context).remember(target.endpointId, target.modelId,
                        endpoint.host, endpoint.providerDiscoveryPath, snapshot.available, startedAt)
                    result?.endpoints?.forEach { provider ->
                        RecentOnlyProvidersStore.get(context).rememberName(provider.slug, provider.providerName)
                    }
                }
                target to snapshot
            }
        } }.awaitAll().toMap()
        val snapshots = report.providerSnapshots.filter { (target, snapshot) ->
            target in targets && endpoints[target.endpointId]?.let(snapshot::matches) == true
        }.toMutableMap()
        results.forEach { (target, snapshot) -> if (snapshot != null) snapshots[target] = snapshot }
        report.copy(
            // A complete live route list proves the base model is still served,
            // even if a catalog has renamed its alias.
            unavailable = report.unavailable - results.filterValues { it != null }.keys,
            providerSnapshots = snapshots,
            uncheckedProviderTargets = results.filterValues { it == null }.keys
        )
    }
}
