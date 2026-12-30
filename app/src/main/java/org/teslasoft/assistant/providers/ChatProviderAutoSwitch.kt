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
import kotlinx.coroutines.CancellationException
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.util.GenerationErrorClassifier
import org.teslasoft.assistant.util.ProviderErrorInfo

/**
 * Automatic provider fallback for Chat favorites when a provider is
 * unavailable during a chat.
 *
 * Rules:
 * - Only applies when the favorite explicitly enables [FavoriteModelObject.autoSwitchProvider].
 * - Selects the next provider strictly underneath the last active provider in
 *   the favorite's ordered [FavoriteModelObject.favoriteProviders] list.
 * - Never mutates the favorite's stored primary provider; the switch applies
 *   to the current chat only, so a new chat resets to the primary provider.
 */
object ChatProviderAutoSwitch {

    private val gson = Gson()

    data class SwitchPlan(
        val failedProvider: String,
        val nextProvider: String,
        val nextRouting: FavoriteModelObject
    )

    data class FallbackNotice(
        val failedProvider: String,
        val activeProvider: String,
        val modelId: String,
        val endpointId: String
    )

    /**
     * Picks the next provider strictly underneath [currentProvider] in [providers],
     * skipping any slugs already tried during this turn. Returns null when no
     * untried provider remains underneath.
     */
    fun nextProvider(
        providers: List<String>,
        currentProvider: String?,
        alreadyTried: Set<String> = emptySet()
    ): String? {
        val cleaned = providers.filter { it.isNotBlank() }.distinctBy { it.lowercase() }
        if (cleaned.isEmpty()) return null
        val triedLower = alreadyTried.mapTo(HashSet()) { it.lowercase() }
        val startIdx = if (currentProvider.isNullOrBlank()) {
            0
        } else {
            val idx = cleaned.indexOfFirst { it.equals(currentProvider, ignoreCase = true) }
            if (idx >= 0) idx + 1 else 0
        }
        for (i in startIdx until cleaned.size) {
            val candidate = cleaned[i]
            if (candidate.lowercase() !in triedLower) return candidate
        }
        return null
    }

    /**
     * Resolves an automatic provider switch for a Chat favorite. Returns null
     * when auto-switch is off, routing is Automatic, or no untried fallback
     * remains.
     *
     * - In **Only** mode, steps strictly down the backup provider chain
     *   (`selectedProvider` + `favoriteProviders`) without wrapping back to top.
     * - In **Preferred** mode, tries the next untried provider in the preferred
     *   list, and once all preferred providers are unavailable falls back to
     *   Automatic routing (preserving `ignoredProviders`) for this chat.
     */
    fun resolveSwitch(
        favorite: FavoriteModelObject?,
        effectiveRouting: FavoriteModelObject?,
        alreadyTried: Set<String> = emptySet()
    ): SwitchPlan? {
        if (favorite == null || favorite.autoSwitchProvider != true) return null
        if (favorite.routingType == FavoriteModelObject.ROUTING_AUTOMATIC) return null

        val activeMode = effectiveRouting?.routingType ?: favorite.routingType
        val currentSlug = activeProviderSlug(effectiveRouting, favorite)
        val tried = HashSet<String>().apply {
            alreadyTried.forEach { add(it.lowercase()) }
            if (currentSlug.isNotBlank()) add(currentSlug.lowercase())
        }

        if (favorite.routingType == FavoriteModelObject.ROUTING_PREFERRED) {
            // Once already fallen back to Automatic and that failed too, stop.
            if (activeMode == FavoriteModelObject.ROUTING_AUTOMATIC ||
                FavoriteModelObject.ROUTING_AUTOMATIC in tried
            ) {
                return null
            }
            // "Allow Other Providers if Preferred Fail" (allowFallbacks) is the single
            // master switch controlling whether unlisted/random providers or Automatic
            // mode may ever be used after preferred providers fail.
            val allowOtherProviders = effectiveRouting?.allowFallbacks ?: favorite.allowFallbacks
            val explicitPreferred = favorite.providerOrder
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
            val explicitPreferredLower = explicitPreferred.mapTo(HashSet()) { it.lowercase() }
            val ordered = buildList {
                if (activeMode == FavoriteModelObject.ROUTING_PREFERRED) {
                    val activeOrder = effectiveRouting?.providerOrder.orEmpty()
                    if (allowOtherProviders || explicitPreferredLower.isEmpty()) {
                        addAll(activeOrder)
                    } else {
                        addAll(activeOrder.filter { it.lowercase() in explicitPreferredLower })
                    }
                }
                addAll(explicitPreferred)
            }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }
            val nextPreferred = nextProvider(ordered, currentSlug, tried)
            if (nextPreferred != null) {
                val failedSlug = currentSlug.ifBlank { ordered.first() }
                val remainingOrder = buildList {
                    add(nextPreferred)
                    ordered.forEach { candidate ->
                        if (!candidate.equals(nextPreferred, ignoreCase = true) &&
                            candidate.lowercase() !in tried
                        ) {
                            add(candidate)
                        }
                    }
                }
                val nextRouting = FavoriteModelObject(
                    modelId = favorite.modelId,
                    endpointId = favorite.endpointId,
                    routingType = FavoriteModelObject.ROUTING_PREFERRED,
                    selectedProvider = "",
                    allowFallbacks = allowOtherProviders,
                    providerOrder = remainingOrder,
                    ignoredProviders = favorite.ignoredProviders.toList(),
                    autoSwitchProvider = favorite.autoSwitchProvider,
                    retryPreferredEachTurn = favorite.retryPreferredEachTurn
                )
                return SwitchPlan(failedSlug, nextPreferred, nextRouting)
            }
            // When "Allow Other Providers if Preferred Fail" is OFF, never fall back
            // to Automatic mode or any unlisted/random provider.
            if (!allowOtherProviders) {
                return null
            }
            // All preferred providers are unavailable and fallbacks are allowed -> Automatic for this chat.
            val failedSlug = currentSlug.ifBlank { ordered.firstOrNull().orEmpty() }
                .ifBlank { FavoriteModelObject.ROUTING_PREFERRED }
            val automaticRouting = FavoriteModelObject(
                modelId = favorite.modelId,
                endpointId = favorite.endpointId,
                routingType = FavoriteModelObject.ROUTING_AUTOMATIC,
                selectedProvider = "",
                allowFallbacks = true,
                providerOrder = emptyList(),
                ignoredProviders = favorite.ignoredProviders.toList(),
                autoSwitchProvider = favorite.autoSwitchProvider,
                retryPreferredEachTurn = favorite.retryPreferredEachTurn
            )
            return SwitchPlan(failedSlug, FavoriteModelObject.ROUTING_AUTOMATIC, automaticRouting)
        }

        // Only mode: build active provider + backup provider list cleanly,
        // supporting both legacy lists (selectedProvider inside favoriteProviders)
        // and separated backup lists (selectedProvider outside favoriteProviders).
        val ordered = buildList {
            if (favorite.selectedProvider.isNotBlank() &&
                favorite.favoriteProviders.none { it.equals(favorite.selectedProvider, ignoreCase = true) }
            ) {
                add(favorite.selectedProvider)
            }
            addAll(favorite.favoriteProviders)
        }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }
        if (ordered.size < 2) return null

        val nextSlug = nextProvider(ordered, currentSlug, tried) ?: return null
        val failedSlug = currentSlug.ifBlank { ordered.first() }

        val nextRouting = FavoriteModelObject(
            modelId = favorite.modelId,
            endpointId = favorite.endpointId,
            routingType = FavoriteModelObject.ROUTING_ONLY,
            selectedProvider = nextSlug,
            allowFallbacks = false,
            providerOrder = emptyList(),
            ignoredProviders = favorite.ignoredProviders.toList(),
            autoSwitchProvider = favorite.autoSwitchProvider,
            retryPreferredEachTurn = favorite.retryPreferredEachTurn
        )
        return SwitchPlan(failedSlug, nextSlug, nextRouting)
    }

    /** Returns the active provider slug for a chat turn, if pinned or ordered. */
    fun activeProviderSlug(effectiveRouting: FavoriteModelObject?, favorite: FavoriteModelObject?): String {
        val routing = effectiveRouting ?: favorite ?: return ""
        return when (routing.routingType) {
            FavoriteModelObject.ROUTING_ONLY -> routing.selectedProvider
            FavoriteModelObject.ROUTING_PREFERRED ->
                routing.providerOrder.firstOrNull().orEmpty().ifBlank { favorite?.favoriteProviders?.firstOrNull().orEmpty() }
            else -> ""
        }
    }

    /**
     * True when [error] indicates that the chosen upstream provider was
     * unavailable for the request (as opposed to user cancellation, auth
     * failure, or an invalid user prompt/context size).
     */
    fun isProviderUnavailableError(error: Throwable): Boolean {
        if (error is CancellationException) return false
        var current: Throwable? = error
        while (current != null) {
            if (current is CancellationException) return false
            if (current is ProviderRoutingBlockedException) return true
            current = current.cause
        }

        val classified = GenerationErrorClassifier.classify(error)
        val status = classified.httpStatus
        if (status == 401 || status == 403) return false
        if (status == 404 || status == 429 || status == 502 || status == 503 || status == 504) {
            return true
        }

        val rawText = buildString {
            var node: Throwable? = error
            while (node != null) {
                node.message?.let { append(it).append('\n') }
                node = node.cause
            }
        }
        val parsedMessage = ProviderErrorInfo.parse(rawText).message.orEmpty()
        val lower = "$rawText\n$parsedMessage".lowercase()
        return lower.contains("no allowed providers") ||
            lower.contains("no endpoints found") ||
            lower.contains("provider is unavailable") ||
            lower.contains("provider unavailable") ||
            lower.contains("provider returned error")
    }

    fun saveNotice(chatPreferences: Preferences?, notice: FallbackNotice) {
        chatPreferences?.setProviderFallbackNotice(gson.toJson(notice))
    }

    fun clearNotice(chatPreferences: Preferences?) {
        chatPreferences?.setProviderFallbackNotice("")
    }

    fun readNotice(chatPreferences: Preferences?): FallbackNotice? {
        val json = chatPreferences?.getProviderFallbackNotice().orEmpty()
        if (json.isBlank()) return null
        return runCatching { gson.fromJson(json, FallbackNotice::class.java) }
            .getOrNull()
            ?.takeIf {
                it.failedProvider.isNotBlank() &&
                    it.activeProvider.isNotBlank() &&
                    it.modelId.isNotBlank() &&
                    it.endpointId.isNotBlank()
            }
    }

    /**
     * Returns the active fallback notice for this chat if it still matches
     * [endpointId], [modelId], and the chat's current active provider.
     */
    fun activeNotice(
        chatPreferences: Preferences?,
        endpointId: String,
        modelId: String,
        effectiveRouting: FavoriteModelObject? = null
    ): FallbackNotice? {
        val notice = readNotice(chatPreferences) ?: return null
        if (notice.endpointId != endpointId || notice.modelId != modelId) return null
        if (effectiveRouting != null) {
            if (notice.activeProvider.equals(FavoriteModelObject.ROUTING_AUTOMATIC, ignoreCase = true)) {
                if (effectiveRouting.routingType != FavoriteModelObject.ROUTING_AUTOMATIC) return null
            } else {
                val current = activeProviderSlug(effectiveRouting, null)
                if (!current.equals(notice.activeProvider, ignoreCase = true)) return null
            }
        }
        return notice
    }
}
