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

package org.teslasoft.assistant.reasoning

import android.content.Context
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.usage.TokenPricingCatalogClient
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Pure server-metadata parsing and resolution for first-party endpoints whose
 * OpenAI-compatible `/models` lists omit thinking metadata (Google AI Studio
 * and OpenAI).
 *
 * Two server sources work together with no hardcoded rolling model list:
 *  1. OpenRouter's public `/api/v1/models` directory (fetched without
 *     credentials, matching how `TokenPricingCatalogClient` reads first-party
 *     pricing) supplies exact published `reasoning.supported_efforts` and
 *     `mandatory` flags for listed `google/<model>` and `openai/<model>` IDs.
 *  2. Google's own native `GET /v1beta/models` endpoint (authenticated only to
 *     `generativelanguage.googleapis.com` with `x-goog-api-key`) publishes
 *     `thinking: boolean` for every live Google AI Studio model — including
 *     brand-new previews not yet listed on OpenRouter and non-thinking models
 *     that should show as Not Supported.
 */
object FirstPartyReasoningCatalog {

    enum class NativeThinking {
        /** Server explicitly returned `"thinking": true`. */
        SUPPORTED,
        /** Server explicitly returned `"thinking": false`. */
        UNSUPPORTED_EXPLICIT,
        /** Server omitted `"thinking"` in a list where other models reported `"thinking": true` (proto3 false). */
        OMITTED_IN_THINKING_CATALOG
    }

    private val GEMINI_BASELINE_EFFORTS = listOf(
        ReasoningEffort.LOW,
        ReasoningEffort.MEDIUM,
        ReasoningEffort.HIGH
    )

    /** Parse one or more Google native `/v1beta/models` (or `/v1beta/models/{id}`)
     * JSON bodies into a map keyed by lowercase bare model ID (without `"models/"`). */
    fun parseGoogleNativeModels(pages: List<String>): Map<String, NativeThinking> {
        val entries = ArrayList<JsonObject>()
        for (body in pages) {
            if (body.isBlank()) continue
            val root = try {
                JsonParser.parseString(body).takeIf { it.isJsonObject }?.asJsonObject
            } catch (_: Exception) {
                null
            } ?: continue
            val models = root.get("models")?.takeIf { it.isJsonArray }?.asJsonArray
            if (models != null) {
                for (element in models) {
                    element?.takeIf { it.isJsonObject }?.asJsonObject?.let(entries::add)
                }
            } else if (root.has("name") || root.has("baseModelId")) {
                entries.add(root)
            }
        }
        if (entries.isEmpty()) return emptyMap()

        val anyExplicitThinkingTrue = entries.any { booleanOrNull(it, "thinking") == true }
        val byExactName = LinkedHashMap<String, NativeThinking>()
        val byBaseModel = LinkedHashMap<String, NativeThinking>()

        for (entry in entries) {
            val thinkingFlag = booleanOrNull(entry, "thinking")
            val state = when {
                thinkingFlag == true -> NativeThinking.SUPPORTED
                thinkingFlag == false -> NativeThinking.UNSUPPORTED_EXPLICIT
                anyExplicitThinkingTrue -> NativeThinking.OMITTED_IN_THINKING_CATALOG
                else -> null
            } ?: continue

            val nameKey = stringOrNull(entry, "name")?.removePrefix("models/")?.lowercase()
            val baseKey = stringOrNull(entry, "baseModelId")?.removePrefix("models/")?.lowercase()
            if (!nameKey.isNullOrBlank()) {
                byExactName[nameKey] = preferStrongerNativeState(byExactName[nameKey], state)
            }
            if (!baseKey.isNullOrBlank()) {
                byBaseModel[baseKey] = preferStrongerNativeState(byBaseModel[baseKey], state)
            }
        }
        val merged = LinkedHashMap<String, NativeThinking>(byBaseModel.size + byExactName.size)
        merged.putAll(byBaseModel)
        merged.putAll(byExactName)
        return merged
    }

    /** Extract OpenRouter's published reasoning capabilities for one first-party
     * author (`"google"` or `"openai"`), keyed by lowercase bare model ID. */
    fun parseOpenRouterAuthorCapabilities(
        catalogJson: String?,
        author: String
    ): Map<String, ReasoningCapability> {
        if (catalogJson.isNullOrBlank() || author.isBlank()) return emptyMap()
        val data = try {
            JsonParser.parseString(catalogJson)
                .takeIf { it.isJsonObject }?.asJsonObject
                ?.get("data")?.takeIf { it.isJsonArray }?.asJsonArray
        } catch (_: Exception) {
            null
        } ?: return emptyMap()

        val prefix = "${author.trim().lowercase()}/"
        val byId = LinkedHashMap<String, ReasoningCapability>()
        val bySlug = LinkedHashMap<String, ReasoningCapability>()

        for (element in data) {
            val item = element?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val id = stringOrNull(item, "id")?.lowercase()
            val slug = stringOrNull(item, "canonical_slug")?.lowercase()
            val matchesId = id != null && id.startsWith(prefix) && id.length > prefix.length
            val matchesSlug = slug != null && slug.startsWith(prefix) && slug.length > prefix.length
            if (!matchesId && !matchesSlug) continue

            val parsed = OpenRouterReasoningCapability.fromModelEntry(item) ?: continue
            val adapted = parsed.copy(
                // Direct Chat Completions endpoints do not expose OpenRouter's
                // normalized visible-reasoning stream by default.
                canReturnVisibleReasoning = false,
                source = CapabilitySource.PROVIDER_METADATA
            )
            if (matchesId) {
                byId[id!!.substring(prefix.length)] = adapted
            }
            if (matchesSlug) {
                bySlug.putIfAbsent(slug!!.substring(prefix.length), adapted)
            }
        }
        val merged = LinkedHashMap<String, ReasoningCapability>(bySlug.size + byId.size)
        merged.putAll(bySlug)
        merged.putAll(byId)
        return merged
    }

    /** Combine server metadata from Google native `/v1beta/models` and OpenRouter's
     * public `/api/v1/models` directory for [modelIds] on [providerPath]. */
    fun resolveCapabilities(
        modelIds: Collection<String>,
        providerPath: ReasoningProviderPath,
        googleNativeThinking: Map<String, NativeThinking> = emptyMap(),
        openRouterByBareId: Map<String, ReasoningCapability> = emptyMap(),
        existingStoreJson: String? = null
    ): Map<String, ReasoningCapability> {
        if (providerPath != ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE &&
            providerPath != ReasoningProviderPath.OPENAI
        ) {
            return emptyMap()
        }
        val updates = LinkedHashMap<String, ReasoningCapability>()
        for (rawId in modelIds) {
            val modelId = rawId.trim()
            if (modelId.isEmpty()) continue
            val bareKey = if (providerPath == ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE) {
                modelId.removePrefix("models/").lowercase()
            } else {
                modelId.lowercase()
            }
            val orCap = lookupOpenRouterCapability(bareKey, openRouterByBareId)
            val native = if (providerPath == ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE) {
                lookupNativeThinking(bareKey, googleNativeThinking)
            } else {
                null
            }
            val previouslyObservedVisible = EndpointReasoningCapability
                .storedCapabilityFor(existingStoreJson, modelId, providerPath)
                .canReturnVisibleReasoning

            val resolved = resolveSingle(
                modelId = modelId,
                providerPath = providerPath,
                native = native,
                orCap = orCap,
                openRouterAvailable = openRouterByBareId.isNotEmpty(),
                previouslyObservedVisible = previouslyObservedVisible
            )
            if (resolved != null) {
                updates[modelId] = resolved
            }
        }
        return updates
    }

    private val VERSION_OR_PREVIEW_SUFFIX = Regex(
        "^(.*?)(?:-(?:latest|exp|experimental|preview(?:-\\d{2,4}-\\d{2}(?:-\\d{2})?)?|\\d{4}-\\d{2}-\\d{2}|\\d{8}|\\d{3}))+$"
    )

    private fun candidateCatalogKeys(bareKey: String): List<String> {
        val keys = ArrayList<String>(4)
        keys.add(bareKey)
        val stem = VERSION_OR_PREVIEW_SUFFIX.matchEntire(bareKey)?.groupValues?.getOrNull(1)
            ?.takeIf { it.isNotBlank() && it != bareKey }
        if (stem != null) {
            keys.add(stem)
            val previewKey = "$stem-preview"
            if (previewKey != bareKey) keys.add(previewKey)
        } else {
            keys.add("$bareKey-preview")
        }
        return keys
    }

    private fun lookupOpenRouterCapability(
        bareKey: String,
        openRouterByBareId: Map<String, ReasoningCapability>
    ): ReasoningCapability? {
        if (openRouterByBareId.isEmpty()) return null
        for (candidate in candidateCatalogKeys(bareKey)) {
            openRouterByBareId[candidate]?.let { return it }
        }
        return null
    }

    private fun lookupNativeThinking(
        bareKey: String,
        googleNativeThinking: Map<String, NativeThinking>
    ): NativeThinking? {
        if (googleNativeThinking.isEmpty()) return null
        for (candidate in candidateCatalogKeys(bareKey)) {
            googleNativeThinking[candidate]?.let { return it }
        }
        return null
    }

    private fun resolveSingle(
        modelId: String,
        providerPath: ReasoningProviderPath,
        native: NativeThinking?,
        orCap: ReasoningCapability?,
        openRouterAvailable: Boolean,
        previouslyObservedVisible: Boolean
    ): ReasoningCapability? {
        if (native == NativeThinking.UNSUPPORTED_EXPLICIT) {
            return ReasoningCapability.ABSENT.copy(source = CapabilitySource.PROVIDER_METADATA)
        }

        if (orCap != null && orCap.support == ReasoningSupport.KNOWN) {
            if (orCap.effortConfigurable || orCap.canDisableReasoning || orCap.effortsAuthoritative) {
                return orCap.copy(
                    canReturnVisibleReasoning = previouslyObservedVisible,
                    source = CapabilitySource.PROVIDER_METADATA
                )
            }
            // A generic reasoning flag says nothing about which controls exist.
            // Keep the direct endpoint's known controls until a structured list arrives.
            val adapter = DirectProviderReasoningKnowledge.fromModelId(modelId, providerPath)
            if (adapter != null && (adapter.effortConfigurable || adapter.canDisableReasoning)) {
                return adapter.copy(
                    canReturnVisibleReasoning = adapter.canReturnVisibleReasoning || previouslyObservedVisible
                )
            }
            if (providerPath == ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE &&
                native == NativeThinking.SUPPORTED
            ) {
                return geminiNativeFallbackCapability(modelId, openRouterAvailable, previouslyObservedVisible)
            }
            return orCap.copy(
                canReturnVisibleReasoning = previouslyObservedVisible,
                source = CapabilitySource.PROVIDER_METADATA
            )
        }

        if (providerPath == ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE &&
            native == NativeThinking.SUPPORTED
        ) {
            return geminiNativeFallbackCapability(modelId, openRouterAvailable, previouslyObservedVisible)
        }

        if (orCap != null && orCap.support == ReasoningSupport.ABSENT) {
            return ReasoningCapability.ABSENT.copy(source = CapabilitySource.PROVIDER_METADATA)
        }

        if (providerPath == ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE &&
            native == NativeThinking.OMITTED_IN_THINKING_CATALOG
        ) {
            return ReasoningCapability.ABSENT.copy(source = CapabilitySource.PROVIDER_METADATA)
        }

        return null
    }

    private fun geminiNativeFallbackCapability(
        modelId: String,
        openRouterAvailable: Boolean,
        previouslyObservedVisible: Boolean
    ): ReasoningCapability {
        // If OpenRouter was unreachable, allow documented legacy adapter
        // knowledge (e.g. Gemini 2.5 Flash disableability) to refine the ladder.
        val offlineRefinement = if (!openRouterAvailable) {
            DirectProviderReasoningKnowledge.fromModelId(
                modelId,
                ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE
            )
        } else {
            null
        }
        return ReasoningCapability(
            support = ReasoningSupport.KNOWN,
            effortConfigurable = true,
            supportedEfforts = offlineRefinement?.supportedEfforts ?: GEMINI_BASELINE_EFFORTS,
            canDisableReasoning = offlineRefinement?.canDisableReasoning ?: false,
            canReturnVisibleReasoning = previouslyObservedVisible,
            tokenBudgetSupported = false,
            source = CapabilitySource.PROVIDER_METADATA,
            effortsAuthoritative = false,
            reasoningMandatory = false
        )
    }

    private fun preferStrongerNativeState(
        existing: NativeThinking?,
        candidate: NativeThinking
    ): NativeThinking = when {
        existing == null -> candidate
        existing == NativeThinking.SUPPORTED || candidate == NativeThinking.SUPPORTED -> NativeThinking.SUPPORTED
        existing == NativeThinking.UNSUPPORTED_EXPLICIT || candidate == NativeThinking.UNSUPPORTED_EXPLICIT ->
            NativeThinking.UNSUPPORTED_EXPLICIT
        else -> candidate
    }

    private fun stringOrNull(obj: JsonObject, key: String): String? = try {
        obj.get(key)?.takeUnless { it.isJsonNull }?.takeIf { it.isJsonPrimitive }
            ?.asString?.trim()?.ifBlank { null }
    } catch (_: Exception) {
        null
    }

    private fun booleanOrNull(obj: JsonObject, key: String): Boolean? = try {
        obj.get(key)?.takeUnless { it.isJsonNull }?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }
            ?.asBoolean
    } catch (_: Exception) {
        null
    }
}

/**
 * Fetches and caches live server reasoning metadata for first-party endpoints
 * (Google AI Studio and OpenAI). Private chat content is never sent, and API
 * keys are never sent outside the endpoint's exact verified origin.
 */
object FirstPartyReasoningCatalogClient {

    internal interface Fetcher {
        suspend fun fetchGoogleNativePages(endpoint: ApiEndpointObject, singleModelId: String?): List<String>
        suspend fun fetchOpenRouterPublicCatalog(forceRefresh: Boolean): String?
    }

    internal data class Preload(
        val googleNativeThinking: Map<String, FirstPartyReasoningCatalog.NativeThinking>,
        val openRouterByBareId: Map<String, ReasoningCapability>
    )

    private const val GOOGLE_NATIVE_HOST = "generativelanguage.googleapis.com"
    private const val GOOGLE_NATIVE_CACHE_TTL_MS = 10L * 60 * 1000
    private const val SINGLE_MODEL_REFRESH_TTL_MS = 10L * 60 * 1000
    private const val MAX_NATIVE_PAGES = 20
    private const val MAX_BODY_BYTES = 4 * 1024 * 1024
    private val VALID_GEMINI_MODEL_SEGMENT = Regex("^[A-Za-z0-9._-]+$")

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    private data class CachedNative(val fetchedAtMs: Long, val pages: List<String>)

    private val googleNativeCache = ConcurrentHashMap<String, CachedNative>()
    private val singleModelRefreshTimestamps = ConcurrentHashMap<String, Long>()

    @Volatile
    internal var fetcherForTest: Fetcher? = null

    internal fun clearCachesForTest() {
        googleNativeCache.clear()
        singleModelRefreshTimestamps.clear()
        fetcherForTest = null
    }

    /** True for first-party endpoints whose reasoning capabilities can be
     * discovered dynamically from official/public model-catalog servers. */
    fun supportsServerDiscovery(endpoint: ApiEndpointObject?): Boolean {
        if (endpoint == null || endpoint.hasOpenRouterCatalogAuthority()) return false
        return when (ReasoningProviderPath.forEndpoint(endpoint.host, false)) {
            ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE,
            ReasoningProviderPath.OPENAI -> true
            else -> false
        }
    }

    /** True when [endpoint]/[modelId] does not yet have authoritative server
     * metadata cached (or holds only a non-authoritative Google native fallback
     * whose refresh cooldown has elapsed). */
    fun needsServerRefresh(endpoint: ApiEndpointObject?, modelId: String?): Boolean {
        if (!supportsServerDiscovery(endpoint) || modelId.isNullOrBlank()) return false
        val target = endpoint ?: return false
        if (target.id.isBlank()) return false
        if (target.apiKey.isBlank() && fetcherForTest == null) return false
        val providerPath = ReasoningProviderPath.forEndpoint(target.host, false)
        val stored = EndpointReasoningCapability.storedCapabilityFor(
            target.reasoningCapabilityByModel,
            modelId,
            providerPath
        )
        if (stored.source == CapabilitySource.PROVIDER_METADATA &&
            (stored.support == ReasoningSupport.ABSENT || stored.effortsAuthoritative)
        ) {
            return false
        }
        val key = "${target.id}|${modelId.trim().lowercase()}"
        val lastAttempt = singleModelRefreshTimestamps[key]
        if (lastAttempt != null && System.currentTimeMillis() - lastAttempt < SINGLE_MODEL_REFRESH_TTL_MS) {
            return false
        }
        return true
    }

    /** Prefetch server metadata sources for [endpoint] concurrently with a
     * catalog load so View All does not incur an extra sequential round-trip. */
    internal suspend fun preload(
        endpoint: ApiEndpointObject,
        forceNativeRefresh: Boolean = false,
        singleModelId: String? = null
    ): Preload = withContext(Dispatchers.IO) {
        if (!supportsServerDiscovery(endpoint)) {
            return@withContext Preload(emptyMap(), emptyMap())
        }
        if (endpoint.apiKey.isBlank() && fetcherForTest == null) {
            return@withContext Preload(emptyMap(), emptyMap())
        }
        val providerPath = ReasoningProviderPath.forEndpoint(endpoint.host, false)
        val author = when (providerPath) {
            ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE -> "google"
            ReasoningProviderPath.OPENAI -> "openai"
            else -> return@withContext Preload(emptyMap(), emptyMap())
        }
        coroutineScope {
            val nativeDeferred: kotlinx.coroutines.Deferred<Map<String, FirstPartyReasoningCatalog.NativeThinking>>? =
                if (providerPath == ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE) {
                    async {
                        try {
                            val pages = fetchGoogleNativePages(endpoint, forceNativeRefresh, singleModelId)
                            FirstPartyReasoningCatalog.parseGoogleNativeModels(pages)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            emptyMap()
                        }
                    }
                } else {
                    null
                }
            val openRouterDeferred = async {
                try {
                    val body = fetchOpenRouterPublicCatalog(forceRefresh = false)
                    FirstPartyReasoningCatalog.parseOpenRouterAuthorCapabilities(body, author)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyMap()
                }
            }
            Preload(
                googleNativeThinking = nativeDeferred?.await().orEmpty(),
                openRouterByBareId = openRouterDeferred.await()
            )
        }
    }

    /** Resolve capabilities for [modelIds] using a completed [Preload]. */
    internal fun resolveWithPreload(
        endpoint: ApiEndpointObject,
        modelIds: Collection<String>,
        preload: Preload
    ): Map<String, ReasoningCapability> {
        if (!supportsServerDiscovery(endpoint) || modelIds.isEmpty()) return emptyMap()
        val providerPath = ReasoningProviderPath.forEndpoint(endpoint.host, false)
        return FirstPartyReasoningCatalog.resolveCapabilities(
            modelIds = modelIds,
            providerPath = providerPath,
            googleNativeThinking = preload.googleNativeThinking,
            openRouterByBareId = preload.openRouterByBareId,
            existingStoreJson = endpoint.reasoningCapabilityByModel
        )
    }

    /** Fetch server reasoning metadata for [modelId] on [endpoint] and persist
     * it only if the endpoint's identity, host, auth type, and key are still
     * unchanged after the network wait. Returns true when stored capabilities
     * changed. */
    suspend fun refreshSingleModel(
        context: Context,
        endpoint: ApiEndpointObject,
        modelId: String
    ): Boolean {
        val trimmedModel = modelId.trim()
        if (!supportsServerDiscovery(endpoint) || trimmedModel.isEmpty() || endpoint.id.isBlank()) {
            return false
        }
        if (endpoint.apiKey.isBlank() && fetcherForTest == null) return false

        val refreshKey = "${endpoint.id}|${trimmedModel.lowercase()}"
        val preload = preload(endpoint, forceNativeRefresh = false, singleModelId = trimmedModel)
        if (preload.googleNativeThinking.isNotEmpty() || preload.openRouterByBareId.isNotEmpty()) {
            singleModelRefreshTimestamps[refreshKey] = System.currentTimeMillis()
        }
        val updates = resolveWithPreload(endpoint, listOf(trimmedModel), preload)
        if (updates.isEmpty()) return false

        val persisted = withContext(Dispatchers.IO) {
            ApiEndpointPreferences.getApiEndpointPreferences(context.applicationContext)
                .updateReasoningCapabilityForVerifiedEndpoint(endpoint) { current ->
                    ReasoningCapabilityStore.setAll(current, updates)
                }
        }
        return persisted != null
    }

    private suspend fun fetchOpenRouterPublicCatalog(forceRefresh: Boolean): String? {
        fetcherForTest?.let { return it.fetchOpenRouterPublicCatalog(forceRefresh) }
        return TokenPricingCatalogClient.fetchOpenRouterPublicCatalogAsync(forceRefresh)
    }

    private suspend fun fetchGoogleNativePages(
        endpoint: ApiEndpointObject,
        forceRefresh: Boolean,
        singleModelId: String?
    ): List<String> {
        fetcherForTest?.let { return it.fetchGoogleNativePages(endpoint, singleModelId) }
        val origin = endpoint.host.trim().toHttpUrlOrNull() ?: return emptyList()
        if (origin.scheme != "https" || !origin.host.equals(GOOGLE_NATIVE_HOST, ignoreCase = true)) {
            return emptyList()
        }
        if (endpoint.apiKey.isBlank()) return emptyList()

        val cacheKey = "${origin.scheme}://${origin.host}:${origin.port}|${sha256(endpoint.apiKey)}"
        val now = System.currentTimeMillis()
        val cached = googleNativeCache[cacheKey]
        val listPages = if (!forceRefresh && cached != null && now - cached.fetchedAtMs < GOOGLE_NATIVE_CACHE_TTL_MS) {
            cached.pages
        } else {
            val pages = ArrayList<String>()
            var pageToken: String? = null
            val visitedTokens = HashSet<String?>()
            var pageCount = 0
            while (pageCount < MAX_NATIVE_PAGES && visitedTokens.add(pageToken)) {
                val url = origin.newBuilder()
                    .encodedPath("/v1beta/models")
                    .query(null)
                    .addQueryParameter("pageSize", "1000")
                    .apply { if (!pageToken.isNullOrBlank()) addQueryParameter("pageToken", pageToken) }
                    .build()
                val body = getGoogleNative(origin, url, endpoint.apiKey) ?: break
                pages.add(body)
                pageCount++
                pageToken = nextPageToken(body)
                if (pageToken.isNullOrBlank()) break
            }
            if (pages.isNotEmpty()) {
                googleNativeCache[cacheKey] = CachedNative(System.currentTimeMillis(), pages)
            }
            pages
        }

        if (singleModelId.isNullOrBlank()) return listPages
        val bareModel = singleModelId.trim().removePrefix("models/")
        if (!VALID_GEMINI_MODEL_SEGMENT.matches(bareModel)) return listPages
        val parsed = FirstPartyReasoningCatalog.parseGoogleNativeModels(listPages)
        if (parsed.containsKey(bareModel.lowercase())) return listPages

        // Fallback for unlisted/preview aliases: query GET /v1beta/models/{model}.
        val singleUrl = origin.newBuilder()
            .encodedPath("/v1beta/models")
            .addPathSegment(bareModel)
            .query(null)
            .build()
        val singleBody = getGoogleNative(origin, singleUrl, endpoint.apiKey) ?: return listPages
        return listPages + singleBody
    }

    private suspend fun getGoogleNative(
        origin: HttpUrl,
        target: HttpUrl,
        apiKey: String
    ): String? {
        // Strict same-origin guard so the API key never leaves Google's host.
        if (target.scheme != origin.scheme || target.host != origin.host || target.port != origin.port) {
            return null
        }
        val request = Request.Builder()
            .url(target)
            .header("Accept", "application/json")
            .header("x-goog-api-key", apiKey)
            .get()
            .build()
        return suspendCancellableCoroutine { continuation ->
            val call = httpClient.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWith(Result.success(null))
                }

                override fun onResponse(call: Call, response: Response) {
                    val body = try {
                        response.use { res ->
                            if (!res.isSuccessful) return@use null
                            val stream = res.body?.byteStream() ?: return@use null
                            val out = ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            stream.use { input ->
                                while (true) {
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    if (out.size() + count > MAX_BODY_BYTES) return@use null
                                    out.write(buffer, 0, count)
                                }
                            }
                            out.toString(Charsets.UTF_8.name())
                        }
                    } catch (_: Exception) {
                        null
                    }
                    if (continuation.isActive) continuation.resumeWith(Result.success(body))
                }
            })
        }
    }

    private fun nextPageToken(body: String): String? = try {
        JsonParser.parseString(body).takeIf { it.isJsonObject }?.asJsonObject
            ?.get("nextPageToken")?.takeUnless { it.isJsonNull }
            ?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.ifBlank { null }
    } catch (_: Exception) {
        null
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}
