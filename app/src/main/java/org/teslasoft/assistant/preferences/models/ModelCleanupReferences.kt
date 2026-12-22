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

package org.teslasoft.assistant.preferences.models

import android.content.Context
import org.json.JSONArray
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.DedicatedModelRouting
import org.teslasoft.assistant.preferences.FavoriteModelsPreferences
import org.teslasoft.assistant.preferences.ModelPickerScope
import org.teslasoft.assistant.preferences.RecentModelsPreferences
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.tts.SavedTtsSource
import org.teslasoft.assistant.preferences.tts.SavedTtsSourcesPreferences

/** Current local references used to reconcile a saved cleanup report. */
data class ModelCleanupReferences(
    val favorites: Set<ModelIdentity>,
    val ruleTargetsByRuleId: Map<String, Set<ModelIdentity>>,
    val legacyRuleTargetCount: Int,
    /** False when local saved data could not be read conclusively. */
    val isComplete: Boolean = true,
    val ttsTargets: Set<ModelIdentity> = emptySet(),
    val ttsReadable: Boolean = true,
    val recentTargets: Set<ModelIdentity> = emptySet(),
    /** The model each background job (Summarizer, Memory Scanner) is set to use. */
    val selectedTargets: Map<ModelPickerScope, ModelIdentity> = emptyMap()
) {
    val ruleTargets: Set<ModelIdentity> get() = ruleTargetsByRuleId.values.flatten().toSet()
    val textTargets: Set<ModelIdentity> get() = favorites + ruleTargets + recentTargets + selectedTargets.values
    val allTargets: Set<ModelIdentity> get() = textTargets + ttsTargets

    internal fun withTtsSources(result: Result<List<SavedTtsSource>>): ModelCleanupReferences =
        result.fold(
            onSuccess = { sources -> copy(ttsTargets = sources.map {
                ModelIdentity(it.endpointId, it.modelId)
            }.toSet()) },
            onFailure = { copy(isComplete = false, ttsReadable = false) }
        )
}

object ModelCleanupReferencesLoader {
    fun load(context: Context): ModelCleanupReferences {
        var complete = true
        // Every job's favorites and Recent list (chat, Summarizer, Memory
        // Scanner): a model that is gone is gone for all of them.
        val favorites = try {
            ModelPickerScope.entries
                .filter { it != ModelPickerScope.IMAGE_GENERATION }
                .flatMap { FavoriteModelsPreferences.getPreferences(context, it).getFavoriteModels() }
                .mapNotNull { item ->
                    val endpointId = item["endpointId"].orEmpty()
                    val modelId = item["modelId"].orEmpty()
                    if (endpointId.isBlank() || modelId.isBlank()) null
                    else ModelIdentity(endpointId, modelId)
                }
                .toSet()
        } catch (_: Exception) {
            complete = false
            emptySet()
        }

        val recentTargets = try {
            val endpointIds = ApiEndpointPreferences.getApiEndpointPreferences(context)
                .getApiEndpointsList(context).map { it.id }.toSet()
            ModelPickerScope.entries
                .filter { it != ModelPickerScope.IMAGE_GENERATION }
                .flatMap { RecentModelsPreferences(context, it).models() }
                .filter { it.endpointId in endpointIds }
                .map { ModelIdentity(it.endpointId, it.modelId) }.toSet()
        } catch (_: Exception) {
            complete = false
            emptySet()
        }

        val byRule = LinkedHashMap<String, Set<ModelIdentity>>()
        var legacyCount = 0
        if (MemoryStore.isProvisioned(context)) {
            try {
                val store = MemoryStore.getInstance(context)
                store.migrateUnambiguousLegacyModelTargets()
                store.ruleBooks.all().forEach { book -> byRule[book.id] = book.models.toSet() }
                store.getModelRules().forEach { rule ->
                    byRule[rule.ruleId] = ModelIdentityCodec.decode(rule.modelTargetsJson).toSet()
                    legacyCount += try {
                        JSONArray(rule.modelStringsJson).length()
                    } catch (_: Exception) {
                        0
                    }
                }
            } catch (_: Exception) {
                complete = false
            }
        }
        val selected = ModelPickerScope.entries.filter { it.isDedicated }.mapNotNull { scope ->
            val routing = DedicatedModelRouting.of(scope)
            val endpointId = routing.endpointId(context)
            val modelId = routing.modelId(context)
            if (endpointId.isBlank() || modelId.isBlank()) null else scope to ModelIdentity(endpointId, modelId)
        }.toMap()
        return ModelCleanupReferences(
            favorites, byRule, legacyCount, complete, recentTargets = recentTargets, selectedTargets = selected
        )
            .withTtsSources(SavedTtsSourcesPreferences.getPreferences(context).load())
    }
}
