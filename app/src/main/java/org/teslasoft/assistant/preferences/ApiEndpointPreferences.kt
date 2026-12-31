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
import android.content.SharedPreferences
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.preferences.includes.ImageCapabilityMetadata
import org.teslasoft.assistant.preferences.includes.ImageCapabilityProvider
import org.teslasoft.assistant.providers.ModelSupportedParametersStore
import org.teslasoft.assistant.reasoning.EndpointReasoningCapability
import org.teslasoft.assistant.reasoning.EndpointReasoningCapabilityIndex
import org.teslasoft.assistant.reasoning.ReasoningProviderPath
import org.teslasoft.assistant.imagegen.ToolCapabilityStore
import org.teslasoft.assistant.preferences.backup.portable.ModelEndpointPortableCodec
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.includes.ImageCapabilityStore
import org.teslasoft.assistant.providers.RecentOnlyProvidersStore
import org.teslasoft.assistant.reasoning.ReasoningCapabilityStore
import org.teslasoft.assistant.reasoning.RejectedReasoningLevelStore
import org.teslasoft.assistant.util.StableId

class ApiEndpointPreferences private constructor(
    private val state: ModelEndpointStateGenerationStore,
    private val secrets: SecretStore
) {
    companion object {
        private var apiEndpointPreferences: ApiEndpointPreferences? = null

        fun getApiEndpointPreferences(context: Context): ApiEndpointPreferences {
            if (apiEndpointPreferences == null) {
                apiEndpointPreferences = ApiEndpointPreferences(
                    ModelEndpointStateGenerationStore.get(context),
                    EncryptedSecretStore(context.applicationContext)
                )
            }
            return apiEndpointPreferences!!
        }

        internal fun resetForTest() {
            apiEndpointPreferences = null
        }

        /** Test seam: inject in-memory definition/favorite preferences and secrets. */
        internal fun createForTest(
            preferences: SharedPreferences,
            secrets: SecretStore,
            legacyFavoritePreferences: SharedPreferences = preferences
        ): ApiEndpointPreferences = ApiEndpointPreferences(
            ModelEndpointStateGenerationStore.createForTest(preferences, legacyFavoritePreferences),
            secrets
        )
    }

    /** API keys remain encrypted and keyed only by the endpoint's stable id. */
    interface SecretStore {
        fun get(key: String): String
        fun set(key: String, value: String)
    }

    private class EncryptedSecretStore(private val appContext: Context) : SecretStore {
        override fun get(key: String): String =
            EncryptedPreferences.getEncryptedPreference(appContext, "api_endpoint", key)
        override fun set(key: String, value: String) =
            EncryptedPreferences.setEncryptedPreference(appContext, "api_endpoint", key, value)
    }

    private var listeners: ArrayList<OnApiEndpointChangeListener> = ArrayList()

    fun getRejectedTtsVoices(endpointId: String): Set<String> =
        state.read()?.endpoints?.firstOrNull { it.id == endpointId }
            ?.rejectedTtsVoices?.toSet().orEmpty()

    fun rejectTtsVoice(endpointId: String, voiceId: String) {
        if (voiceId.isBlank()) return
        val updated = state.update { current ->
            current.copy(endpoints = current.endpoints.map { endpoint ->
                if (endpoint.id == endpointId) endpoint.copy(
                    rejectedTtsVoices = (endpoint.rejectedTtsVoices + voiceId).distinct().sorted()
                ) else endpoint
            })
        }
        if (updated) notifyChanged()
    }

    fun getApiEndpoint(context: Context, id: String): ApiEndpointObject = getApiEndpoint(id)

    internal fun getApiEndpoint(id: String): ApiEndpointObject {
        val endpoint = state.read()?.endpoints?.firstOrNull { it.id == id }
        return endpoint?.toObject(secrets.get(id + "_api_key"))
            ?: ApiEndpointObject("", "", secrets.get(id + "_api_key"), id = id)
    }

    fun deleteApiEndpoint(context: Context, id: String) {
        deleteApiEndpoint(id)
        // Its favorites go with it, so their recent Only-mode providers do too.
        RecentOnlyProvidersStore.get(context).clearEndpoint(id)
        runCatching { RecentModelsPreferences(context).removeEndpoint(id) }
        // The Summarizer's and Memory Scanner's own lists, too. Their
        // favorites hide the profile's models at once; this also removes them
        // from storage.
        for (scope in ModelPickerScope.entries.filter { it != ModelPickerScope.CHAT }) {
            RecentOnlyProvidersStore.get(context, scope).clearEndpoint(id)
            runCatching { RecentModelsPreferences(context, scope).removeEndpoint(id) }
            runCatching {
                val favorites = FavoriteModelsPreferences.getPreferences(context, scope)
                favorites.setFavoriteModels(favorites.getFavoriteModels())
            }
        }
        org.teslasoft.assistant.providers.ModelSupportedParametersStore.get(context).clearEndpoint(id)
    }

    internal fun deleteApiEndpoint(id: String) = deleteApiEndpoint(id, deleteCredential = true)

    /** Portable restore removes only the non-secret definition. */
    internal fun deleteApiEndpointDefinition(id: String) =
        deleteApiEndpoint(id, deleteCredential = false)

    private fun deleteApiEndpoint(id: String, deleteCredential: Boolean) {
        check(state.updateEndpoint(afterActivation = {
            catalogs.remove(id)
            if (deleteCredential) secrets.set(id + "_api_key", "null")
        }) { current ->
            current.copy(
                endpoints = current.endpoints.filterNot { it.id == id },
                favorites = current.favorites.filterNot { it["endpointId"] == id }
            )
        }) { "Unable to publish endpoint deletion" }
        notifyChanged()
    }

    fun setApiEndpoint(context: Context, endpoint: ApiEndpointObject): String = setApiEndpoint(endpoint)

    /** Save the complete non-secret definition atomically, then update its credential. */
    internal fun setApiEndpoint(endpoint: ApiEndpointObject): String =
        setApiEndpoint(endpoint, writeCredential = true, exactPortableIdentity = false)

    /** Portable writes never read, overwrite, move, or delete a credential. */
    internal fun setApiEndpointDefinition(endpoint: ApiEndpointObject): String =
        setApiEndpoint(endpoint, writeCredential = false, exactPortableIdentity = true)

    private fun setApiEndpoint(
        endpoint: ApiEndpointObject,
        writeCredential: Boolean,
        exactPortableIdentity: Boolean
    ): String {
        val id = StableId.resolve(endpoint.id, "ep-")
        endpoint.id = id
        check(state.updateEndpoint(afterActivation = {
            if (writeCredential) {
                if (catalogs.containsKey(id) && secrets.get(id + "_api_key") != endpoint.apiKey) {
                    catalogs.remove(id)
                }
                secrets.set(id + "_api_key", endpoint.apiKey)
            }
        }) { current ->
            val previous = current.endpoints.firstOrNull { it.id == id }
            val identity = if (exactPortableIdentity) {
                endpoint.identity
            } else if (previous?.identity == ApiEndpointObject.IDENTITY_OPENROUTER ||
                ApiEndpointObject.isRecognizedOpenRouterUrl(endpoint.host)
            ) {
                ApiEndpointObject.IDENTITY_OPENROUTER
            } else {
                ApiEndpointObject.IDENTITY_GENERIC
            }
            endpoint.identity = identity
            val replacement = endpoint.toPortable(identity, previous?.rejectedTtsVoices.orEmpty())
            val endpoints = current.endpoints.toMutableList()
            val index = endpoints.indexOfFirst { it.id == id }
            if (index >= 0) endpoints[index] = replacement else endpoints.add(replacement)
            current.copy(endpoints = endpoints)
        }) { "Unable to publish endpoint definition" }
        notifyChanged()
        return id
    }

    fun editEndpoint(context: Context, label: String, endpoint: ApiEndpointObject) {
        setApiEndpoint(endpoint)
    }

    fun migrateFromLegacyEndpoint(context: Context) {
        if (getApiEndpointsList().isEmpty()) {
            val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            val host = sp.getString("custom_host", "https://api.openai.com/v1/")!!
            val apiKey = EncryptedPreferences.getEncryptedPreference(context, "api", "api_key")
            setApiEndpoint(
                ApiEndpointObject(
                    "Default", host, apiKey, id = ApiEndpointObject.DEFAULT_ENDPOINT_ID
                )
            )
        }
    }

    fun getApiEndpointsList(context: Context): ArrayList<ApiEndpointObject> = getApiEndpointsList()

    /** Only public display metadata is needed to populate the routing menu. */
    internal fun routingProfiles(): List<Pair<String, String>> =
        state.read()?.endpoints.orEmpty()
            .map { it.id to it.label.ifBlank { it.host } }

    internal fun getApiEndpointsList(): ArrayList<ApiEndpointObject> = ArrayList(
        state.read()?.endpoints.orEmpty().map { endpoint ->
            endpoint.toObject(secrets.get(endpoint.id + "_api_key"))
        }
    )

    private data class SamplingDefaults(
        val generation: String, val endpointId: String, val values: Map<String, Float>, val streaming: Boolean?
    )

    // Resolve missing chat fields against a verified snapshot without reading a
    // credential or decoding the entire generation for each of the four controls.
    @Volatile private var samplingDefaults: SamplingDefaults? = null

    internal fun samplingDefault(id: String, key: String): Float? = defaultsFor(id)?.values?.get(key)

    internal fun streamingDefault(id: String): Boolean? = defaultsFor(id)?.streaming

    private fun defaultsFor(id: String): SamplingDefaults? {
        samplingDefaults?.let {
            if (it.endpointId == id && state.isActive(it.generation)) return it
        }
        val snapshot = state.catalogSnapshot() ?: return null
        val endpoint = snapshot.data.endpoints.firstOrNull { it.id == id } ?: return null
        val values = mapOf(
            "temperature" to endpoint.temperature.toFloat(),
            "topP" to endpoint.topP.toFloat(),
            "frequency_penalty" to endpoint.frequencyPenalty.toFloat(),
            "presence_penalty" to endpoint.presencePenalty.toFloat()
        )
        return SamplingDefaults(snapshot.id, id, values, endpoint.streamingDefault).also { samplingDefaults = it }
    }

    fun getMaxTokens(context: Context, id: String): Int = getMaxTokens(id)

    internal fun getMaxTokens(id: String): Int =
        state.read()?.endpoints?.firstOrNull { it.id == id }?.maxTokens
            ?: ApiEndpointObject.DEFAULT_MAX_TOKENS

    fun getImageCapabilityByModel(id: String): String =
        state.read()?.endpoints?.firstOrNull { it.id == id }?.imageCapabilityByModel.orEmpty()

    internal fun setRejectedTtsVoices(id: String, voiceIds: Set<String>) {
        val updated = state.update { current ->
            current.copy(endpoints = current.endpoints.map { endpoint ->
                if (endpoint.id == id) endpoint.copy(
                    rejectedTtsVoices = voiceIds.filter(String::isNotBlank).distinct().sorted()
                ) else endpoint
            })
        }
        if (updated) notifyChanged()
    }

    fun setImageCapabilityByModel(id: String, capabilityJson: String) {
        updateImageCapabilityByModel(id) { capabilityJson }
    }

    internal fun updateImageCapabilityByModel(id: String, transform: (String) -> String): String? =
        updateCapabilities(id) { endpoint ->
            val updated = transform(endpoint.imageCapabilityByModel).takeUnless {
                it.isBlank() || it == ImageCapabilityStore.EMPTY
            }.orEmpty()
            if (updated == endpoint.imageCapabilityByModel) null
            else endpoint.copy(imageCapabilityByModel = updated) to updated
        }

    internal fun updatePdfCapabilityByModel(id: String, transform: (String) -> String): String? =
        updateCapabilities(id) { endpoint ->
            val updated = transform(endpoint.pdfCapabilityByModel).takeUnless {
                it.isBlank() || it == org.teslasoft.assistant.preferences.includes.PdfCapabilityStore.EMPTY
            }.orEmpty()
            if (updated == endpoint.pdfCapabilityByModel) null
            else endpoint.copy(pdfCapabilityByModel = updated) to updated
        }

    internal fun updateToolCapabilityByModel(id: String, transform: (String) -> String): String? =
        updateCapabilities(id) { endpoint ->
            val updated = transform(endpoint.toolCapabilityByModel).takeUnless {
                it.isBlank() || it == ToolCapabilityStore.EMPTY
            }.orEmpty()
            if (updated == endpoint.toolCapabilityByModel) null
            else endpoint.copy(toolCapabilityByModel = updated) to updated
        }

    internal fun updateReasoningCapabilityByModel(id: String, transform: (String) -> String): String? =
        updateCapabilities(id) { endpoint ->
            val updated = transform(endpoint.reasoningCapabilityByModel).takeUnless {
                it.isBlank() || it == ReasoningCapabilityStore.EMPTY
            }.orEmpty()
            if (updated == endpoint.reasoningCapabilityByModel) null
            else endpoint.copy(reasoningCapabilityByModel = updated) to updated
        }

    /** Persist updated reasoning capabilities only when the target endpoint
     * still has the exact same id, host, auth type, identity, and API key that
     * were verified before an asynchronous metadata fetch. */
    internal fun updateReasoningCapabilityForVerifiedEndpoint(
        expected: ApiEndpointObject,
        transform: (String) -> String
    ): String? {
        val id = expected.id
        if (id.isBlank()) return null
        if (secrets.get(id + "_api_key") != expected.apiKey) return null
        var result: String? = null
        val updated = state.update { current ->
            if (secrets.get(id + "_api_key") != expected.apiKey) return@update current
            var changed = false
            val endpoints = current.endpoints.map { endpoint ->
                if (endpoint.id != id ||
                    endpoint.host != expected.host ||
                    endpoint.authType != expected.authType ||
                    endpoint.identity != expected.identity
                ) {
                    endpoint
                } else {
                    val next = transform(endpoint.reasoningCapabilityByModel).takeUnless {
                        it.isBlank() || it == ReasoningCapabilityStore.EMPTY
                    }.orEmpty()
                    if (next == endpoint.reasoningCapabilityByModel) {
                        endpoint
                    } else {
                        changed = true
                        result = next
                        endpoint.copy(reasoningCapabilityByModel = next)
                    }
                }
            }
            if (changed) current.copy(endpoints = endpoints) else current
        }
        if (updated && result != null) notifyChanged()
        return if (updated) result else null
    }

    internal fun updateImageAndReasoningCapabilities(
        id: String,
        transform: (image: String, reasoning: String) -> Pair<String, String>
    ): Pair<String, String>? = updateCapabilities(id) { endpoint ->
        val (rawImage, rawReasoning) = transform(
            endpoint.imageCapabilityByModel,
            endpoint.reasoningCapabilityByModel
        )
        val image = rawImage.takeUnless { it.isBlank() || it == ImageCapabilityStore.EMPTY }.orEmpty()
        val reasoning = rawReasoning.takeUnless { it.isBlank() || it == ReasoningCapabilityStore.EMPTY }.orEmpty()
        if (image == endpoint.imageCapabilityByModel && reasoning == endpoint.reasoningCapabilityByModel) null
        else endpoint.copy(
            imageCapabilityByModel = image,
            reasoningCapabilityByModel = reasoning
        ) to (image to reasoning)
    }

    private fun <T> updateCapabilities(
        id: String,
        transform: (ModelEndpointPortableCodec.Endpoint) -> Pair<ModelEndpointPortableCodec.Endpoint, T>?
    ): T? {
        if (id.isBlank()) return null
        var result: T? = null
        val updated = state.update { current ->
            var changed = false
            val endpoints = current.endpoints.map { endpoint ->
                if (endpoint.id != id) endpoint
                else {
                    val pair = transform(endpoint)
                    if (pair == null) endpoint
                    else {
                        changed = true
                        result = pair.second
                        pair.first
                    }
                }
            }
            if (changed) current.copy(endpoints = endpoints) else current
        }
        if (updated && result != null) notifyChanged()
        return if (updated) result else null
    }

    fun getApiEndpointByUrlOrNull(context: Context, url: String): ApiEndpointObject? =
        getApiEndpointsList().firstOrNull { it.host == url }

    // Register before network I/O. A newer request for the same profile wins
    // even across two dialogs. The registry holds neither credentials nor views.
    private val catalogs = ConcurrentHashMap<String, Any>()

    internal fun beginCatalog(endpoint: ApiEndpointObject) = CatalogRequest(endpoint)

    internal class CatalogResult(
        val endpoint: ApiEndpointObject,
        val index: EndpointReasoningCapabilityIndex,
        val generation: String,
        val changed: Boolean
    )

    internal inner class CatalogRequest(endpoint: ApiEndpointObject) {
        private val id = endpoint.id
        private val host = endpoint.host
        private val auth = endpoint.authType
        private val identity = endpoint.identity
        private val key = endpoint.apiKey
        private val reasoning = endpoint.reasoningCapabilityByModel
        private val image = endpoint.imageCapabilityByModel
        private val token = Any().also { catalogs[id] = it }

        fun finish() { catalogs.remove(id, token) }

        fun accepts(result: CatalogResult) = catalogs[id] === token && state.isActive(result.generation)

        private fun matches(profile: ModelEndpointPortableCodec.Endpoint) =
            profile.id == id && profile.host == host && profile.authType == auth && profile.identity == identity

        private fun resultFor(
            profile: ModelEndpointPortableCodec.Endpoint,
            generation: String,
            changed: Boolean
        ): CatalogResult {
            val endpointObject = profile.toObject(key)
            return CatalogResult(
                endpointObject,
                EndpointReasoningCapability.index(
                    profile.reasoningCapabilityByModel,
                    ReasoningProviderPath.forEndpoint(host, endpointObject.hasOpenRouterCatalogAuthority())
                ),
                generation, changed
            )
        }

        suspend fun refresh(body: String, parameters: ModelSupportedParametersStore): CatalogResult? {
            val result = withContext(Dispatchers.IO) {
                val valid = { isActive && catalogs[id] === token && secrets.get(id + "_api_key") == key }
                if (!valid()) return@withContext null
                val snapshot = state.catalogSnapshot() ?: return@withContext null
                val original = snapshot.data.endpoints.firstOrNull(::matches) ?: return@withContext null
                if (!original.toObject(key).hasOpenRouterCatalogAuthority()) return@withContext null

                // A settings edit or another capability source may have
                // changed these fields while the network request was in flight.
                if (original.reasoningCapabilityByModel != reasoning || original.imageCapabilityByModel != image) {
                    return@withContext resultFor(original, snapshot.id, false)
                }
                val refresh = EndpointReasoningCapability.refreshFromOpenRouterCatalog(
                    original.reasoningCapabilityByModel, body
                )
                val images = ImageCapabilityMetadata.capabilitiesFromResponse(body, ImageCapabilityProvider.OPENROUTER)
                val updated = if (refresh == null) original else original.copy(
                    reasoningCapabilityByModel = refresh.capabilityJson.takeUnless { it == ReasoningCapabilityStore.EMPTY }.orEmpty(),
                    imageCapabilityByModel = images?.let {
                        ImageCapabilityStore.refreshMetadata(original.imageCapabilityByModel, it)
                            .takeUnless { json -> json == ImageCapabilityStore.EMPTY }.orEmpty()
                    } ?: original.imageCapabilityByModel
                )
                val encoded = parameters.prepareCatalog(body)
                val desired = snapshot.data.copy(endpoints = snapshot.data.endpoints.map {
                    if (it.id == id) updated else it
                })
                val published = state.publishCatalog(snapshot, desired, valid) {
                    if (encoded != null) parameters.publishCatalog(id, encoded)
                }
                // A racing edit or failed activation must never put speculative
                // capabilities on screen. Use the verified winner if still ours.
                if (!valid()) return@withContext null
                if (published != null) resultFor(updated, published, published != snapshot.id)
                else {
                    val active = state.catalogSnapshot() ?: return@withContext null
                    val winner = active.data.endpoints.firstOrNull(::matches) ?: return@withContext null
                    resultFor(winner, active.id, false)
                }
            } ?: return null
            if (!accepts(result)) return null
            if (result.changed) notifyChanged()
            return result
        }

        suspend fun refreshFirstPartyReasoning(
            updates: Map<String, org.teslasoft.assistant.reasoning.ReasoningCapability>,
            liveModelIds: Set<String>? = null
        ): CatalogResult? {
            if (updates.isEmpty() && liveModelIds == null) return null
            val result = withContext(Dispatchers.IO) {
                val valid = { isActive && catalogs[id] === token && secrets.get(id + "_api_key") == key }
                if (!valid()) return@withContext null
                val snapshot = state.catalogSnapshot() ?: return@withContext null
                val original = snapshot.data.endpoints.firstOrNull(::matches) ?: return@withContext null
                val endpointObject = original.toObject(key)
                if (endpointObject.hasOpenRouterCatalogAuthority()) return@withContext null
                if (!org.teslasoft.assistant.reasoning.FirstPartyReasoningCatalogClient.supportsServerDiscovery(endpointObject)) {
                    return@withContext null
                }

                val merged = ReasoningCapabilityStore.setAll(original.reasoningCapabilityByModel, updates)
                val finalJson = if (liveModelIds != null) {
                    ReasoningCapabilityStore.retainOnly(merged, liveModelIds)
                } else {
                    merged
                }
                val normalized = finalJson.takeUnless { it == ReasoningCapabilityStore.EMPTY }.orEmpty()
                val updated = if (normalized == original.reasoningCapabilityByModel) {
                    original
                } else {
                    original.copy(reasoningCapabilityByModel = normalized)
                }
                val desired = snapshot.data.copy(endpoints = snapshot.data.endpoints.map {
                    if (it.id == id) updated else it
                })
                val published = state.publishCatalog(snapshot, desired, valid) {}
                if (!valid()) return@withContext null
                if (published != null) resultFor(updated, published, published != snapshot.id)
                else {
                    val active = state.catalogSnapshot() ?: return@withContext null
                    val winner = active.data.endpoints.firstOrNull(::matches) ?: return@withContext null
                    resultFor(winner, active.id, false)
                }
            } ?: return null
            if (!accepts(result)) return null
            if (result.changed) notifyChanged()
            return result
        }
    }

    private fun notifyChanged() {
        listeners.forEach { it.onApiEndpointChange() }
    }

    fun interface OnApiEndpointChangeListener {
        fun onApiEndpointChange()
    }

    private fun ModelEndpointPortableCodec.Endpoint.toObject(apiKey: String) = ApiEndpointObject(
        label = label,
        host = host,
        apiKey = apiKey,
        chatEndpoint = chatEndpoint,
        authType = authType,
        model = model,
        temperature = temperature.toFloat(),
        topP = topP.toFloat(),
        frequencyPenalty = frequencyPenalty.toFloat(),
        presencePenalty = presencePenalty.toFloat(),
        maxTokens = maxTokens,
        endSeparator = endSeparator,
        prefix = prefix,
        provider = provider,
        connectTimeoutSeconds = connectTimeoutSeconds,
        responseTimeoutSeconds = responseTimeoutSeconds,
        id = id,
        contextWindowTokens = contextWindowTokens,
        contextWindowModelId = contextWindowModelId,
        imageCapabilityByModel = imageCapabilityByModel,
        toolCapabilityByModel = toolCapabilityByModel,
        providerDiscoveryPath = providerDiscoveryPath,
        identity = identity,
        reasoningCapabilityByModel = reasoningCapabilityByModel,
        reasoningRejectedLevelsByModel = reasoningRejectedLevelsByModel,
        speechEndpoint = speechEndpoint,
        streamingDefault = streamingDefault,
        pdfCapabilityByModel = pdfCapabilityByModel
    )

    private fun ApiEndpointObject.toPortable(
        storedIdentity: String,
        rejectedVoices: List<String>
    ): ModelEndpointPortableCodec.Endpoint {
        val contextWindow = contextWindowTokens?.takeIf {
            it > 0
        }
        return ModelEndpointPortableCodec.Endpoint(
            id = id,
            label = label,
            host = host,
            chatEndpoint = chatEndpoint,
            speechEndpoint = speechEndpoint,
            authType = authType,
            model = model,
            temperature = temperature.toDouble(),
            topP = topP.toDouble(),
            frequencyPenalty = frequencyPenalty.toDouble(),
            presencePenalty = presencePenalty.toDouble(),
            maxTokens = maxTokens,
            endSeparator = endSeparator,
            prefix = prefix,
            provider = provider,
            connectTimeoutSeconds = ApiEndpointObject.coerceConnectTimeoutSeconds(connectTimeoutSeconds),
            responseTimeoutSeconds = ApiEndpointObject.coerceResponseTimeoutSeconds(responseTimeoutSeconds),
            contextWindowTokens = contextWindow,
            contextWindowModelId = "",
            imageCapabilityByModel = imageCapabilityByModel.takeUnless {
                it.isBlank() || it == ImageCapabilityStore.EMPTY
            }.orEmpty(),
            pdfCapabilityByModel = pdfCapabilityByModel.takeUnless {
                it.isBlank() || it == org.teslasoft.assistant.preferences.includes.PdfCapabilityStore.EMPTY
            }.orEmpty(),
            toolCapabilityByModel = toolCapabilityByModel.takeUnless {
                it.isBlank() || it == ToolCapabilityStore.EMPTY
            }.orEmpty(),
            reasoningCapabilityByModel = reasoningCapabilityByModel.takeUnless {
                it.isBlank() || it == ReasoningCapabilityStore.EMPTY
            }.orEmpty(),
            reasoningRejectedLevelsByModel = reasoningRejectedLevelsByModel.takeUnless {
                it.isBlank() || it == RejectedReasoningLevelStore.EMPTY
            }.orEmpty(),
            providerDiscoveryPath = providerDiscoveryPath,
            identity = storedIdentity,
            streamingDefault = streamingDefault,
            rejectedTtsVoices = rejectedVoices
        )
    }
}
