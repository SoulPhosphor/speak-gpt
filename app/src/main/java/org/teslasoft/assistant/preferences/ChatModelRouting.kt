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

import android.content.Context
import com.google.gson.Gson
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.preferences.models.ModelIdentity
import org.teslasoft.assistant.providers.RecentOnlyProvidersStore

/**
 * Which provider routing a chat uses, and where a routing choice is saved.
 *
 * A favorite model keeps its routing on the favorite. A chat keeps its own
 * routing (the "override") when it uses something the favorite does not hold:
 * a model that is not a favorite, or a provider tried on a favorite that is
 * not one of the model's favorite providers. Nothing here ever makes a model
 * a favorite from a chat. Every chat routing choice is also recorded on the
 * model's Recent entry, the picker's trial area.
 */
object ChatModelRouting {

    private val gson = Gson()

    /** The chat's own routing for this exact model, or null. */
    fun overrideFor(chat: Preferences, endpointId: String, modelId: String): FavoriteModelObject? {
        val json = chat.getChatRoutingOverride()
        if (json.isBlank()) return null
        val stored = decode(json) ?: return null
        return stored.takeIf { it.endpointId == endpointId && it.modelId == modelId }
    }

    /** The chat's configured routing for this model (its own override when set,
     *  else the stored favorite), before any temporary same-day sticky provider
     *  promotion is applied. */
    fun configured(context: Context, chat: Preferences?, endpointId: String, modelId: String): FavoriteModelObject? {
        if (endpointId.isBlank() || modelId.isBlank()) return null
        fun resolved(profile: FavoriteModelObject?): FavoriteModelObject? = profile?.apply {
            if (routingType == FavoriteModelObject.ROUTING_PREFERRED || routingType == FavoriteModelObject.ROUTING_ONLY) {
                val enabled = autoSwitchProvider ?: Preferences.getPreferences(context, "").getAutoSwitchProviderDefault()
                autoSwitchProvider = enabled
                allowFallbacks = routingType == FavoriteModelObject.ROUTING_PREFERRED && enabled
            }
            retryPreferredEachTurn = null
        }
        val favorite = FavoriteModelParameters.profile(context, modelId, endpointId)
        val raw = chat?.getChatRoutingOverride()?.takeIf { it.isNotBlank() } ?: return resolved(favorite)
        val own = decode(raw)?.takeIf { it.endpointId == endpointId && it.modelId == modelId } ?: return resolved(favorite)
        val result = favorite?.copy() ?: FavoriteModelObject(modelId, endpointId)
        own.copyRoutingTo(result)
        if (gson.fromJson(raw, com.google.gson.JsonObject::class.java)?.get("quickProviderList")?.asBoolean == true) {
            result.favoriteProviders = own.favoriteProviders
        }
        if (favorite?.autoSwitchProvider == null) result.autoSwitchProvider = own.autoSwitchProvider
        // A conversation override cannot undo a profile exclusion.
        result.ignoredProviders = (result.ignoredProviders + favorite?.ignoredProviders.orEmpty()).distinctBy { it.lowercase() }
        return resolved(result)
    }

    /** The routing the chat actually uses for this model: its own routing
     *  when it has one, otherwise the favorite's, with any active same-day
     *  sticky Preferred provider promoted first. Null when neither exists
     *  (the provider chooses automatically). Other favorite values, such as
     *  reasoning, always come from the favorite. */
    fun effective(context: Context, chat: Preferences?, endpointId: String, modelId: String): FavoriteModelObject? {
        val base = configured(context, chat, endpointId, modelId) ?: return null
        return org.teslasoft.assistant.providers.PreferredStickyProvider.applyForRequest(
            base, chat, endpointId, modelId
        )
    }

    /** The routing to show when editing this model's providers: what the
     *  chat has configured (its own, else the favorite's), else what the model
     *  last used from its Recent entry. Only for editing; requests use [effective]. */
    fun forEditing(context: Context, chat: Preferences?, endpointId: String, modelId: String): FavoriteModelObject? {
        configured(context, chat, endpointId, modelId)?.let { return it }
        if (endpointId.isBlank() || modelId.isBlank()) return null
        val recent = RecentModelsPreferences(context).entry(ModelIdentity(endpointId, modelId)) ?: return null
        return FavoriteModelObject(modelId, endpointId).also { recent.copyRoutingTo(it) }
    }

    /** The providers the user marked Favorite for this model: on its favorite
     *  when it is one, otherwise on its Recent entry. */
    fun favoriteProviders(context: Context, endpointId: String, modelId: String): List<String> {
        val favorite = FavoriteModelsPreferences.getPreferences(context).getFavorite(modelId, endpointId)
        return favorite?.favoriteProviders
            ?: RecentModelsPreferences(context).favoriteProviders(ModelIdentity(endpointId, modelId))
    }

    /** Saves this model's favorite providers where [favoriteProviders] reads them. */
    fun setFavoriteProviders(context: Context, endpointId: String, modelId: String, providers: List<String>): Boolean {
        val favorites = FavoriteModelsPreferences.getPreferences(context)
        return if (favorites.isFavorite(modelId, endpointId)) {
            favorites.setFavoriteProviders(modelId, endpointId, providers)
        } else {
            RecentModelsPreferences(context).setFavoriteProviders(ModelIdentity(endpointId, modelId), providers)
        }
    }

    /** The chat goes back to the favorite's routing (or Automatic). */
    fun clear(chat: Preferences) {
        chat.setChatRoutingOverride("")
        org.teslasoft.assistant.providers.PreferredStickyProvider.clear(chat)
    }

    /** Keep an edited provider list in the conversation, including a deliberate empty list. */
    fun useQuickSettings(chat: Preferences, routing: FavoriteModelObject) {
        val draft = gson.fromJson(encode(routing), com.google.gson.JsonObject::class.java)
        draft.add("favoriteProviders", gson.toJsonTree(routing.favoriteProviders))
        draft.addProperty("quickProviderList", true)
        chat.setChatRoutingOverride(gson.toJson(draft))
        org.teslasoft.assistant.providers.PreferredStickyProvider.clear(chat)
    }

    fun useAfterSwitch(chat: Preferences, routing: FavoriteModelObject) {
        val previous = overrideFor(chat, routing.endpointId, routing.modelId)
        if (previous != null && gson.fromJson(chat.getChatRoutingOverride(), com.google.gson.JsonObject::class.java)
                ?.get("quickProviderList")?.asBoolean == true) {
            useQuickSettings(chat, routing.copy().apply { favoriteProviders = previous.favoriteProviders })
        } else {
            use(chat, routing)
        }
    }

    /** The chat uses [routing] without changing any favorite. */
    fun use(chat: Preferences, routing: FavoriteModelObject) {
        chat.setChatRoutingOverride(encode(routing))
        org.teslasoft.assistant.providers.PreferredStickyProvider.clear(chat)
    }

    /** The raw stored override, for carrying into a new chat. */
    fun storedOverride(chat: Preferences): String = chat.getChatRoutingOverride()

    /** Carries a stored override (from [storedOverride]) into [chat]. */
    fun restoreOverride(chat: Preferences, json: String) {
        chat.setChatRoutingOverride(if (json.isNotBlank() && decode(json) != null) json else "")
    }

    /** True when [routing] tries a provider the favorite does not hold. */
    fun isTrial(favorite: FavoriteModelObject, routing: FavoriteModelObject): Boolean =
        routing.routingType == FavoriteModelObject.ROUTING_ONLY &&
            routing.selectedProvider.isNotBlank() &&
            !routing.selectedProvider.equals(favorite.selectedProvider, ignoreCase = true) &&
            !favorite.isFavoriteProvider(routing.selectedProvider)

    /** True when the two hold the same routing choices. */
    @Suppress("SENSELESS_COMPARISON", "USELESS_CAST")
    fun sameRouting(a: FavoriteModelObject, b: FavoriteModelObject): Boolean =
        ((a.routingType as String?)?.takeIf { it.isNotBlank() } ?: FavoriteModelObject.ROUTING_AUTOMATIC) ==
            ((b.routingType as String?)?.takeIf { it.isNotBlank() } ?: FavoriteModelObject.ROUTING_AUTOMATIC) &&
            ((a.selectedProvider as String?) ?: "").equals((b.selectedProvider as String?) ?: "", ignoreCase = true) &&
            a.allowFallbacks == b.allowFallbacks &&
            ((a.providerOrder as List<String>?).orEmpty()) == ((b.providerOrder as List<String>?).orEmpty()) &&
            ((a.ignoredProviders as List<String>?).orEmpty()) == ((b.ignoredProviders as List<String>?).orEmpty()) &&
            ((a.serviceTier as String?)?.takeIf { it.isNotBlank() } ?: FavoriteModelObject.SERVICE_TIER_STANDARD)
                .equals((b.serviceTier as String?)?.takeIf { it.isNotBlank() } ?: FavoriteModelObject.SERVICE_TIER_STANDARD, ignoreCase = true)

    /**
     * Saves a routing choice for [routing]'s model. In a chat, a favorite
     * takes it unless it is a trial; a trial, or any choice for a model that
     * is not a favorite, belongs to [chat] alone and its Recent entry.
     * Without a chat (Memory Assistant and Summarizer settings, which read
     * their routing from the favorite) the favorite stores it, as it always
     * has for those screens.
     */
    fun save(context: Context, chat: Preferences?, routing: FavoriteModelObject) {
        val favorites = FavoriteModelsPreferences.getPreferences(context)
        val favorite = favorites.getFavorite(routing.modelId, routing.endpointId)
        if (chat == null) {
            val target = favorite ?: FavoriteModelObject(routing.modelId, routing.endpointId)
            routing.copyRoutingTo(target)
            if (target.autoSwitchProvider == null && routing.autoSwitchProvider != null) {
                target.autoSwitchProvider = routing.autoSwitchProvider
            }
            favorites.addFavoriteModel(target, carryRecentRouting = false)
            return
        }
        org.teslasoft.assistant.providers.PreferredStickyProvider.clear(chat)
        if (favorite != null && !isTrial(favorite, routing)) {
            routing.copyRoutingTo(favorite)
            if (favorite.autoSwitchProvider == null && routing.autoSwitchProvider != null) {
                favorite.autoSwitchProvider = routing.autoSwitchProvider
            }
            favorites.addFavoriteModel(favorite, carryRecentRouting = false)
            if (overrideFor(chat, routing.endpointId, routing.modelId) != null) clear(chat)
        } else {
            val existingOverride = overrideFor(chat, routing.endpointId, routing.modelId)
            val merged = if (existingOverride != null &&
                (routing.autoSwitchProvider == null || routing.retryPreferredEachTurn == null)
            ) {
                routing.copy().apply {
                    if (autoSwitchProvider == null) autoSwitchProvider = existingOverride.autoSwitchProvider
                    if (retryPreferredEachTurn == null) retryPreferredEachTurn = existingOverride.retryPreferredEachTurn
                }
            } else {
                routing
            }
            use(chat, merged)
            if (merged.routingType == FavoriteModelObject.ROUTING_ONLY) {
                RecentOnlyProvidersStore.get(context)
                    .record(merged.endpointId, merged.modelId, merged.selectedProvider)
            }
        }
        recordRecent(context, routing)
    }

    /** Records the routing a model was used with on its Recent entry. */
    fun recordRecent(context: Context, routing: FavoriteModelObject) {
        val entry = FavoriteModelObject(routing.modelId, routing.endpointId)
        routing.copyRoutingTo(entry)
        entry.autoSwitchProvider = routing.autoSwitchProvider
        runCatching { RecentModelsPreferences(context).recordRouting(entry) }
    }

    private fun encode(routing: FavoriteModelObject): String {
        val stored = FavoriteModelObject(routing.modelId, routing.endpointId)
        routing.copyRoutingTo(stored)
        stored.autoSwitchProvider = routing.autoSwitchProvider
        stored.retryPreferredEachTurn = routing.retryPreferredEachTurn
        return gson.toJson(stored)
    }

    @Suppress("SENSELESS_COMPARISON", "USELESS_CAST")
    private fun decode(json: String): FavoriteModelObject? = try {
        gson.fromJson(json, FavoriteModelObject::class.java)?.takeIf {
            (it.modelId as String?) != null && (it.endpointId as String?) != null
        }?.also {
            if ((it.routingType as String?) == null) it.routingType = FavoriteModelObject.ROUTING_AUTOMATIC
            if ((it.selectedProvider as String?) == null) it.selectedProvider = ""
            if ((it.providerOrder as List<String>?) == null) it.providerOrder = emptyList()
            if ((it.ignoredProviders as List<String>?) == null) it.ignoredProviders = emptyList()
            if ((it.favoriteProviders as List<String>?) == null) it.favoriteProviders = emptyList()
            if ((it.reasoningEffort as String?) == null) it.reasoningEffort = FavoriteModelObject.REASONING_AUTO
            if ((it.serviceTier as String?) == null || it.serviceTier.isBlank()) {
                it.serviceTier = FavoriteModelObject.SERVICE_TIER_STANDARD
            }
        }
    } catch (_: Exception) {
        null
    }
}
