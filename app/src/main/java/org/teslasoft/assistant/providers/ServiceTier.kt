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

import com.google.gson.JsonParser
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject

/**
 * First-party inference service tiers supported via OpenAI-compatible
 * `service_tier` request payloads (Google AI Studio / Gemini API and OpenAI).
 */
enum class ServiceTier(val serialized: String) {
    STANDARD("standard"),
    FLEX("flex"),
    PRIORITY("priority");

    /** Wire value for the `service_tier` JSON field, or null when the default
     *  standard tier should be used (omitted so standard-only models never fail). */
    fun requestValue(): String? = when (this) {
        STANDARD -> null
        FLEX -> "flex"
        PRIORITY -> "priority"
    }

    /** Exact multiplier over Standard token rates, or null when the tier's
     *  surcharge varies by model and must not be guessed. */
    fun pricingMultiplier(): Double? = when (this) {
        STANDARD -> 1.0
        FLEX -> 0.5
        PRIORITY -> null
    }

    companion object {
        val ALL = listOf(STANDARD, FLEX, PRIORITY)

        fun fromSerialized(raw: String?): ServiceTier = when (raw?.trim()?.lowercase()) {
            "flex" -> FLEX
            "priority" -> PRIORITY
            else -> STANDARD
        }
    }
}

/** First-party endpoints that expose Standard / Flex / Priority service tiers
 *  in place of multi-provider routing. */
enum class ServiceTierProvider(val hosts: Set<String>) {
    GOOGLE_AI_STUDIO(setOf("generativelanguage.googleapis.com")),
    OPENAI(setOf("api.openai.com"));

    companion object {
        fun forEndpoint(endpoint: ApiEndpointObject?): ServiceTierProvider? {
            if (endpoint == null || endpoint.isOpenRouterRouting()) return null
            return forUrl(endpoint.host)
        }

        fun forUrl(url: String?): ServiceTierProvider? {
            val host = url?.toHttpUrlOrNull()?.host?.lowercase() ?: return null
            return entries.firstOrNull { host in it.hosts }
        }

        fun supportsServiceTier(endpoint: ApiEndpointObject?): Boolean = forEndpoint(endpoint) != null
    }
}

/** Injects or clears `service_tier` on an outgoing Chat Completions JSON body. */
object ServiceTierRequestSerializer {
    fun augmentChatBody(bodyJson: String, tier: ServiceTier): String {
        val root = try {
            JsonParser.parseString(bodyJson).takeIf { it.isJsonObject }?.asJsonObject
        } catch (_: Exception) {
            null
        } ?: return bodyJson
        if (!root.has("messages")) return bodyJson
        val wireValue = tier.requestValue()
        if (wireValue == null) {
            if (!root.has("service_tier")) return bodyJson
            root.remove("service_tier")
        } else {
            root.addProperty("service_tier", wireValue)
        }
        return root.toString()
    }
}
