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

package org.teslasoft.assistant.preferences.backup.portable

import android.content.Context
import java.io.File
import org.teslasoft.assistant.preferences.ModelEndpointStateGenerationStore
import org.teslasoft.assistant.preferences.ModelPickerScope

/** Creates the credential-free Model & Endpoint Settings artifact. */
object ModelEndpointPortableBackup {
    sealed class Result {
        data class Ok(val endpointCount: Int, val favoriteCount: Int) : Result()
        data object Failed : Result()
    }

    /** The same projection feeds the artifact and its change check. Never includes credentials. */
    internal fun capture(context: Context): ModelEndpointPortableCodec.Data {
        val appContext = context.applicationContext
        val stored = requireNotNull(ModelEndpointStateGenerationStore.get(appContext).read())
        return stored.copy(
            recents = RecentModelsBackup.forEndpoints(
                RecentModelsBackup.capture(appContext), stored.endpoints.mapTo(HashSet()) { it.id }
            ),
            summarizer = DedicatedModelsBackup.forEndpoints(
                DedicatedModelsBackup.capture(appContext, ModelPickerScope.SUMMARIZER),
                stored.endpoints.mapTo(HashSet()) { it.id }
            ),
            memoryScanner = DedicatedModelsBackup.forEndpoints(
                DedicatedModelsBackup.capture(appContext, ModelPickerScope.MEMORY_SCANNER),
                stored.endpoints.mapTo(HashSet()) { it.id }
            ),
            imageGeneration = DedicatedModelsBackup.forEndpoints(
                DedicatedModelsBackup.capture(appContext, ModelPickerScope.IMAGE_GENERATION),
                stored.endpoints.mapTo(HashSet()) { it.id }
            ),
            memoryContextHelper = DedicatedModelsBackup.forEndpoints(
                DedicatedModelsBackup.capture(appContext, ModelPickerScope.MEMORY_CONTEXT_HELPER),
                stored.endpoints.mapTo(HashSet()) { it.id }
            )
        )
    }

    fun write(context: Context, out: File): Result = try {
        val data = capture(context)
        val json = ModelEndpointPortableCodec.encode(data)
        out.writeText(json, Charsets.UTF_8)
        Result.Ok(data.endpoints.size, data.favorites.size)
    } catch (_: Exception) {
        Result.Failed
    }
}
