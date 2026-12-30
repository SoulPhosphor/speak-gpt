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

package org.teslasoft.assistant.providers

import com.google.gson.Gson
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import java.time.LocalDate

/**
 * Per-chat sticky provider memory for Preferred routing.
 *
 * When a chat favorite uses Preferred routing and `retryPreferredEachTurn` is off
 * (default), once a provider serves a turn successfully the chat keeps putting
 * that provider first on subsequent turns the same calendar day so prompt cache
 * stays warm and failed higher-priority providers are not retried every turn.
 *
 * Starting a new chat — or sending a message on a later calendar day in the same
 * chat — naturally resets back to the favorite's #1 preferred provider.
 */
object PreferredStickyProvider {

    private val gson = Gson()

    data class StickyState(
        val endpointId: String,
        val modelId: String,
        val providerSlug: String,
        val localDate: String
    )

    fun todayIso(): String = LocalDate.now().toString()

    fun clear(chatPreferences: Preferences?) {
        chatPreferences?.setPreferredStickyProvider("")
    }

    fun read(chatPreferences: Preferences?): StickyState? {
        val json = chatPreferences?.getPreferredStickyProvider().orEmpty()
        if (json.isBlank()) return null
        return runCatching { gson.fromJson(json, StickyState::class.java) }
            .getOrNull()
            ?.takeIf {
                it.endpointId.isNotBlank() &&
                    it.modelId.isNotBlank() &&
                    it.providerSlug.isNotBlank() &&
                    it.localDate.isNotBlank()
            }
    }

    fun save(chatPreferences: Preferences?, state: StickyState) {
        chatPreferences?.setPreferredStickyProvider(gson.toJson(state))
    }

    /**
     * Resolves a response-reported provider string (which may be a display name
     * like "DeepInfra" or a slug like "deepinfra") to the matching configured
     * slug when known, or returns the trimmed reported value otherwise.
     */
    fun matchProviderSlug(
        reportedProvider: String?,
        configuredSlugs: List<String>,
        knownDisplayNames: Map<String, String> = emptyMap()
    ): String? {
        val raw = reportedProvider?.trim()?.takeIf { it.isNotBlank() } ?: return null
        configuredSlugs.firstOrNull { it.equals(raw, ignoreCase = true) }?.let { return it }
        val normalizedRaw = normalizeToken(raw)
        if (normalizedRaw.isNotEmpty()) {
            configuredSlugs.firstOrNull { slug ->
                normalizeToken(slug) == normalizedRaw ||
                    knownDisplayNames[slug.lowercase()]?.let { normalizeToken(it) == normalizedRaw } == true
            }?.let { return it }
            knownDisplayNames.entries.firstOrNull { (slug, displayName) ->
                normalizeToken(slug) == normalizedRaw || normalizeToken(displayName) == normalizedRaw
            }?.let { return it.key }
        }
        return raw
    }

    /**
     * Records the last working provider for a Preferred-mode chat turn.
     * Does nothing when routing is not Preferred, when `retryPreferredEachTurn`
     * is enabled, or when no response-derived provider was observed.
     */
    fun recordWorkingProvider(
        chatPreferences: Preferences?,
        endpointId: String,
        modelId: String,
        routing: FavoriteModelObject?,
        reportedProvider: String?,
        knownDisplayNames: Map<String, String> = emptyMap(),
        today: String = todayIso()
    ) {
        if (chatPreferences == null || endpointId.isBlank() || modelId.isBlank()) return
        if (routing == null || routing.routingType != FavoriteModelObject.ROUTING_PREFERRED) return
        if (routing.retryPreferredEachTurn == true) {
            clear(chatPreferences)
            return
        }
        val candidates = (routing.providerOrder + routing.favoriteProviders)
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
        val resolved = matchProviderSlug(reportedProvider, candidates, knownDisplayNames) ?: return
        if (routing.ignoredProviders.any { it.equals(resolved, ignoreCase = true) }) return
        if (!routing.allowFallbacks &&
            routing.providerOrder.none { it.equals(resolved, ignoreCase = true) }
        ) {
            return
        }
        save(chatPreferences, StickyState(endpointId, modelId, resolved, today))
    }

    /**
     * Returns [routing] with the active same-day sticky provider promoted to #1
     * in [FavoriteModelObject.providerOrder], or [routing] unchanged when sticky
     * behavior does not apply (non-Preferred mode, `retryPreferredEachTurn` on,
     * different model/endpoint, or next calendar day).
     */
    fun applyForRequest(
        routing: FavoriteModelObject?,
        chatPreferences: Preferences?,
        endpointId: String,
        modelId: String,
        today: String = todayIso()
    ): FavoriteModelObject? {
        if (routing == null || chatPreferences == null) return routing
        if (routing.routingType != FavoriteModelObject.ROUTING_PREFERRED) return routing
        if (routing.retryPreferredEachTurn == true) return routing
        if (routing.providerOrder.isEmpty()) return routing

        val sticky = read(chatPreferences) ?: return routing
        if (sticky.endpointId != endpointId || sticky.modelId != modelId) return routing
        if (sticky.localDate != today) {
            clear(chatPreferences)
            return routing
        }
        val slug = sticky.providerSlug
        if (routing.ignoredProviders.any { it.equals(slug, ignoreCase = true) }) return routing
        if (!routing.allowFallbacks &&
            routing.providerOrder.none { it.equals(slug, ignoreCase = true) }
        ) {
            return routing
        }
        if (routing.providerOrder.firstOrNull()?.equals(slug, ignoreCase = true) == true) {
            return routing
        }
        val reordered = buildList {
            add(slug)
            routing.providerOrder.forEach { existing ->
                if (!existing.equals(slug, ignoreCase = true)) add(existing)
            }
        }
        return routing.copy().apply { providerOrder = reordered }
    }

    private fun normalizeToken(value: String): String =
        value.lowercase().filter { it.isLetterOrDigit() }
}
