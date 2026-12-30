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

package org.teslasoft.assistant.preferences.dto

import com.google.gson.annotations.SerializedName

/**
 * A favorited model, scoped to the endpoint profile it was starred under.
 *
 * [routingType] is the preferred model-provider routing for this favorite
 * (OpenRouter): the memory of how the user wants this model routed rides on
 * the favorite itself, so removing the favorite also removes that memory
 * (owner ruling — favorites are the housekeeping unit for provider choices).
 * A model that is not a favorite keeps no routing memory; it reads back as
 * [ROUTING_AUTOMATIC]. Kept at the END of the constructor so existing
 * positional callers stay valid.
 */
class FavoriteModelObject(
    @SerializedName("modelId") var modelId: String,
    @SerializedName("endpointId") var endpointId: String,
    @SerializedName("routingType") var routingType: String = ROUTING_AUTOMATIC,
    /** Provider slug chosen in Only mode (empty = none chosen). */
    @SerializedName("selectedProvider") var selectedProvider: String = "",
    /** Preferred mode: whether the API may fall back to other providers when
     *  the preferred ones fail. Defaults on. */
    @SerializedName("allowFallbacks") var allowFallbacks: Boolean = true,
    /** Preferred mode: provider slugs in priority order (first = most
     *  preferred; the owner's "lower is less preferred"). Slugs currently
     *  unavailable for the model STAY stored in position (they return when the
     *  provider does) but must be filtered out of the API order payload at
     *  request time. */
    @SerializedName("providerOrder") var providerOrder: List<String> = emptyList(),
    /** Provider slugs the user marked Ignore in the chart. Applies in
     *  automatic and preferred modes; not sent in Only mode. Unavailable
     *  slugs stay stored but must be filtered out of the API ignore payload
     *  at request time. */
    @SerializedName("ignoredProviders") var ignoredProviders: List<String> = emptyList(),
    /** This favorite's saved default reasoning effort (chat-redesign-plan.md
     *  §7.4/§7.9). Stored independently from provider routing — a model may
     *  support routing, reasoning, both, or neither. Default [REASONING_AUTO]:
     *  send no explicit effort and let the provider/model default apply. A
     *  favorite saved before reasoning existed reads back as [REASONING_AUTO].
     *  Kept near the END of the constructor so existing positional callers stay
     *  valid. */
    @SerializedName("reasoningEffort") var reasoningEffort: String = REASONING_AUTO,
    /** This favorite's saved Show Reasoning preference (§7.4/§7.9). Controls
     *  whether available provider-supplied reasoning is requested/returned for
     *  display; it never disables the model's reasoning. Default On (true). */
    @SerializedName("showReasoning") var showReasoning: Boolean = true,
    /** This favorite's saved sampling parameters (Model Parameters screen).
     *  They belong to the model, so selecting the model applies them to the
     *  chat regardless of provider routing. Each is null until the user saves
     *  parameters for this model at least once; a favorite saved before this
     *  feature existed — or one the user never opened Model Parameters for —
     *  reads back all-null, meaning "no saved parameters" and so leaves the
     *  chat's own values untouched on selection. All five are written together
     *  by a save, so in practice they are all set or all null. Kept at the END
     *  of the constructor so existing positional callers stay valid. */
    @SerializedName("streaming") var streaming: Boolean? = null,
    @SerializedName("temperature") var temperature: Float? = null,
    @SerializedName("topP") var topP: Float? = null,
    @SerializedName("frequencyPenalty") var frequencyPenalty: Float? = null,
    @SerializedName("presencePenalty") var presencePenalty: Float? = null,
    /** Providers the user marked Favorite for this model on Choose Provider
     *  (in the order they were marked). They fill the provider dropdown on the
     *  model's Favorites row and are starred in Quick Settings. Never filled in
     *  automatically. Kept at the END of the constructor so existing positional
     *  callers stay valid. */
    @SerializedName("favoriteProviders") var favoriteProviders: List<String> = emptyList(),
    /** Whether an unavailable provider during a chat automatically switches to
     *  the next provider underneath the last active in [favoriteProviders].
     *  Null means unset (treated as off at runtime; inherits the global Model
     *  Picker Settings default when configuring providers). Kept at the END of
     *  the constructor so existing positional callers stay valid. */
    @SerializedName("autoSwitchProvider") var autoSwitchProvider: Boolean? = null,
    /** Optional per-model maximum response tokens override (Model Profile screen).
     *  Null means inherit from the model's API endpoint profile. Kept at the END
     *  of the constructor so existing positional callers stay valid. */
    @SerializedName("maxTokens") var maxTokens: Int? = null,
    /** First-party inference service tier ("standard", "flex", "priority") for
     *  endpoints such as Google AI Studio and OpenAI. Kept at the END of the
     *  constructor so existing positional callers stay valid. */
    @SerializedName("serviceTier") var serviceTier: String = SERVICE_TIER_STANDARD,
    /** Preferred mode: when true, if the #1 preferred provider failed earlier
     *  in a chat, try it again on each turn. When false/null (default), the chat
     *  stays on the last working provider for the rest of the calendar day.
     *  Kept at the END of the constructor so existing positional callers stay valid. */
    @SerializedName("retryPreferredEachTurn") var retryPreferredEachTurn: Boolean? = null
) {
    /** An independent copy, so a caller can change routing for one use
     *  without touching the stored favorite. */
    @Suppress("SENSELESS_COMPARISON", "USELESS_CAST")
    fun copy(): FavoriteModelObject = FavoriteModelObject(
        modelId,
        endpointId,
        (routingType as String?)?.takeIf { it.isNotBlank() } ?: ROUTING_AUTOMATIC,
        (selectedProvider as String?) ?: "",
        allowFallbacks,
        (providerOrder as List<String>?)?.toList().orEmpty(),
        (ignoredProviders as List<String>?)?.toList().orEmpty(),
        (reasoningEffort as String?)?.takeIf { it.isNotBlank() } ?: REASONING_AUTO,
        showReasoning,
        streaming, temperature, topP, frequencyPenalty, presencePenalty,
        (favoriteProviders as List<String>?)?.toList().orEmpty(),
        autoSwitchProvider, maxTokens,
        (serviceTier as String?)?.takeIf { it.isNotBlank() } ?: SERVICE_TIER_STANDARD,
        retryPreferredEachTurn
    )

    /** True when [slug] is one of this model's favorite providers. */
    fun isFavoriteProvider(slug: String): Boolean =
        slug.isNotBlank() && favoriteProviders.any { it.equals(slug, ignoreCase = true) }

    /** Copies this object's routing choices onto [target]. */
    @Suppress("SENSELESS_COMPARISON", "USELESS_CAST")
    fun copyRoutingTo(target: FavoriteModelObject) {
        target.routingType = (routingType as String?)?.takeIf { it.isNotBlank() } ?: ROUTING_AUTOMATIC
        target.selectedProvider = (selectedProvider as String?) ?: ""
        target.allowFallbacks = allowFallbacks
        target.providerOrder = (providerOrder as List<String>?)?.toList().orEmpty()
        target.ignoredProviders = (ignoredProviders as List<String>?)?.toList().orEmpty()
        target.serviceTier = (serviceTier as String?)?.takeIf { it.isNotBlank() } ?: SERVICE_TIER_STANDARD
    }

    /** Copies the sampling parameters (null = none saved) onto [target]. */
    fun copySamplingTo(target: FavoriteModelObject) {
        target.streaming = streaming
        target.temperature = temperature
        target.topP = topP
        target.frequencyPenalty = frequencyPenalty
        target.presencePenalty = presencePenalty
        target.maxTokens = maxTokens
    }

    /** True when this favorite carries user-saved sampling parameters. A save
     *  writes all of them, so any one being present means the set is present. */
    fun hasSamplingParameters(): Boolean =
        temperature != null || topP != null || frequencyPenalty != null ||
            presencePenalty != null || streaming != null || maxTokens != null

    companion object {
        /** Provider chooses each turn; no specific provider is remembered. The
         *  default for every model, favorite or not. */
        const val ROUTING_AUTOMATIC = "automatic"

        /** Use the chosen provider when possible, automatic backups still on. */
        const val ROUTING_PREFERRED = "preferred"

        /** Only the chosen provider; no automatic fallback. */
        const val ROUTING_ONLY = "only"

        /** Default service tier for first-party endpoints (Google AI Studio, OpenAI). */
        const val SERVICE_TIER_STANDARD = "standard"

        /** Default saved reasoning effort: send no explicit effort and allow
         *  the provider/model default to apply (§7.9). Matches
         *  ReasoningEffort.AUTO.serialized; kept here as a string constant so
         *  this DTO carries no dependency on the reasoning package. */
        const val REASONING_AUTO = "auto"
    }
}
