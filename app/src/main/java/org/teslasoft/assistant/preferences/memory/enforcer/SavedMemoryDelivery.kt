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

package org.teslasoft.assistant.preferences.memory.enforcer

import android.content.Context
import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.ChatRole
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.memory.ActiveMemoryReference
import org.teslasoft.assistant.preferences.memory.MemoryCompanionSync
import org.teslasoft.assistant.preferences.memory.MemoryRecord
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.memory.RetrievableMemory
import org.teslasoft.assistant.preferences.memory.RetrievalScope

/**
 * Lives with a frozen chat request (including through capacity/vision prompts
 * and tool-approval waits) so saved memories are re-checked against live store
 * and chat settings immediately before dispatch.
 *
 *  - Automatic memories that were edited during a wait are refreshed with their
 *    current text; ones that were deleted, archived, superseded, drafted, moved
 *    out of scope, or disabled (chat memory off or companion participation None)
 *    are dropped.
 *  - Manually attached memories remain allowed when superseded (explicit user
 *    choice), refresh on edits, and fail preparation/dispatch when deleted,
 *    archived, or drafted.
 */
class SavedMemoryDelivery(
    val prompt: String? = null,
    val chatId: String = "",
    val manualMemoryIds: List<String> = emptyList(),
    val automaticMemories: List<AssembledMemory> = emptyList(),
    val manualMemories: List<AssembledMemory> = emptyList(),
    val scene: SceneContext = SceneContext(),
    val cardEntries: List<AssembledCardEntry> = emptyList(),
    val references: List<ActiveMemoryReference> = emptyList()
) {
    companion object {
        val EMPTY = SavedMemoryDelivery()

        fun replaceMemoryReferences(
            existing: List<ActiveMemoryReference>,
            updatedMemoryRefs: List<ActiveMemoryReference>
        ): List<ActiveMemoryReference> {
            val nonMemory = existing.filterNot { it.source == ActiveMemoryReference.SOURCE_MEMORY }
            return updatedMemoryRefs + nonMemory
        }
    }

    /** Live state snapshot read right before dispatch. */
    data class LiveState(
        val automaticAllowed: Boolean,
        val eligibleAutomatic: Map<String, RetrievableMemory>,
        val loadManual: (String) -> MemoryRecord?,
        val typeNames: Map<String, String>,
        val fallbackTypeLabel: String
    )

    sealed class Revalidation {
        object Unchanged : Revalidation()
        data class Updated(
            val prompt: String?,
            val memoryReferences: List<ActiveMemoryReference>,
            val delivery: SavedMemoryDelivery
        ) : Revalidation()
        data class InvalidManual(val reason: String) : Revalidation()
    }

    val hasContent: Boolean get() = prompt != null

    /** Replace or remove this delivery's exact system message inside [messages]. */
    fun applyTo(messages: List<ChatMessage>, newPrompt: String?): List<ChatMessage> {
        val old = prompt ?: return messages
        val idx = messages.indexOfFirst { it.role == ChatRole.System && it.content == old }
        if (idx < 0) return messages
        val out = ArrayList<ChatMessage>(messages.size)
        for (i in messages.indices) {
            if (i == idx) {
                if (!newPrompt.isNullOrBlank()) {
                    out.add(ChatMessage(role = ChatRole.System, content = newPrompt))
                }
            } else {
                out.add(messages[i])
            }
        }
        return out
    }

    /** Pure-Kotlin revalidation core for JVM tests and Android dispatch paths. */
    fun revalidateWith(live: LiveState): Revalidation {
        if (prompt == null && manualMemoryIds.isEmpty() && automaticMemories.isEmpty()) {
            return Revalidation.Unchanged
        }
        val resolvedManual = try {
            ManualMemoryPriority.resolve(manualMemoryIds, live.loadManual)
                .map { ManualMemoryPriority.assemble(it, 1f, 1f) }
        } catch (e: Exception) {
            return Revalidation.InvalidManual(e.message ?: "A selected memory is no longer available.")
        }

        val resolvedAutomatic = if (!live.automaticAllowed) {
            emptyList()
        } else {
            val manualIds = resolvedManual.map { it.memoryId }.toSet()
            automaticMemories.mapNotNull { prev ->
                if (prev.memoryId in manualIds) null
                else live.eligibleAutomatic[prev.memoryId]?.let { current ->
                    ManualMemoryPriority.assemble(current, prev.score, prev.similarity)
                }
            }
        }

        val effectiveScene = if (live.automaticAllowed) scene else SceneContext()
        val effectiveCards = if (live.automaticAllowed) cardEntries else emptyList()
        val kept = resolvedManual + resolvedAutomatic
        val rendered = PromptAssembler.render(
            AssemblyComponents(
                memories = kept,
                scene = effectiveScene,
                cardEntries = effectiveCards
            )
        ).takeIf { it.isNotBlank() }

        val newRefs = kept.map {
            ActiveMemoryReference(
                source = ActiveMemoryReference.SOURCE_MEMORY,
                id = it.memoryId,
                sentLabel = live.typeNames[it.typeId] ?: live.fallbackTypeLabel,
                sentText = PromptAssembler.renderMemoryLine(it)
            )
        }

        if (rendered == prompt && newRefs == references) {
            return Revalidation.Unchanged
        }

        val updated = SavedMemoryDelivery(
            prompt = rendered,
            chatId = chatId,
            manualMemoryIds = manualMemoryIds,
            automaticMemories = resolvedAutomatic,
            manualMemories = resolvedManual,
            scene = effectiveScene,
            cardEntries = effectiveCards,
            references = newRefs
        )
        return Revalidation.Updated(rendered, newRefs, updated)
    }

    /** Re-checks live Preferences and MemoryStore right before dispatch. */
    fun revalidate(context: Context): Revalidation {
        if (prompt == null && manualMemoryIds.isEmpty() && automaticMemories.isEmpty()) {
            return Revalidation.Unchanged
        }
        val app = context.applicationContext
        if (!MemoryStore.isProvisioned(app)) {
            return if (manualMemoryIds.isNotEmpty()) {
                Revalidation.InvalidManual("A selected memory is no longer available.")
            } else {
                Revalidation.Updated(null, emptyList(), EMPTY)
            }
        }
        val store = MemoryStore.getInstance(app)
        val prefs = Preferences.getPreferences(app, chatId)
        val personaId = prefs.getPersonaId()
        val chatMemoryOn = prefs.getChatMemoryEnabled()
        var companion = personaId.takeIf { it.isNotEmpty() }?.let {
            try { MemoryCompanionSync.ensureCompanionForPersona(app, it) } catch (_: Exception) { null }
        }
        if (companion?.status == "draft") companion = null
        val participationNone = companion != null && companion.memoryParticipation == "none"
        val automaticAllowed = chatMemoryOn && !participationNone

        val eligibleMap: Map<String, RetrievableMemory> = if (!automaticAllowed) {
            emptyMap()
        } else {
            val scopeCompanionId =
                if (companion != null && companion.memoryParticipation == "full") companion.companionId else null
            val campaignId = prefs.getChatCampaignId()?.takeIf { it.isNotBlank() }
            val campaign = campaignId?.let { try { store.getCampaign(it) } catch (_: Exception) { null } }
            val worldId = campaign?.worldId ?: prefs.getChatWorldId()?.takeIf { it.isNotBlank() }
            val roleplayCharacterId =
                campaign?.roleplayCharacterId ?: prefs.getChatRoleplayCharacterId()?.takeIf { it.isNotBlank() }
            val narratorMatch = campaign != null && campaign.companionId != null &&
                campaign.companionId == companion?.companionId
            val allowCompanionInRoleplay = narratorMatch || prefs.getAllowCompanionMemoriesInRoleplay()
            val scope = RetrievalScope(
                companionId = scopeCompanionId,
                worldId = worldId,
                campaignId = campaign?.campaignId,
                roleplayCharacterId = roleplayCharacterId,
                allowCompanionInRoleplay = allowCompanionInRoleplay
            )
            store.activeMemoriesForScope(scope, includeShared = true).associateBy { it.memoryId }
        }

        val typeNames = try {
            store.getMemoryTypes().associate { it.typeId to it.name }
        } catch (_: Exception) { emptyMap() }

        return revalidateWith(
            LiveState(
                automaticAllowed = automaticAllowed,
                eligibleAutomatic = eligibleMap,
                loadManual = { id -> store.memoryForAttachment(id, personaId) },
                typeNames = typeNames,
                fallbackTypeLabel = app.getString(R.string.mem_type_none)
            )
        )
    }
}
