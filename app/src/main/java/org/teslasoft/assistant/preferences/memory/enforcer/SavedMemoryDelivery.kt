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
import java.time.LocalDate
import org.teslasoft.assistant.preferences.memory.MemoryDate
import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.ChatRole
import kotlinx.coroutines.CancellationException
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.memory.ActiveMemoryReference
import org.teslasoft.assistant.preferences.memory.MemoryCompanionSync
import org.teslasoft.assistant.preferences.memory.MemoryRecord
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.memory.RetrievableMemory
import org.teslasoft.assistant.preferences.memory.RetrievalScope
import org.teslasoft.assistant.preferences.memory.ScoredMemory
import org.teslasoft.assistant.preferences.memory.context.CodeBasedAssistant
import org.teslasoft.assistant.preferences.memory.librarian.Librarian

/**
 * Lives with a frozen chat request (including through capacity/vision prompts
 * and tool-approval waits) so saved memories are re-checked against live store
 * and chat settings immediately before dispatch.
 *
 *  - Automatic memories whose searchable text did not change stay eligible
 *    without re-searching; ones whose searchable text changed during a wait are
 *    re-verified against the original selection query (or carried subject
 *    anchor) and dropped unless they still pass relevance selection. Ones that
 *    were deleted, archived, superseded, drafted, moved out of scope, or
 *    disabled (chat memory off or companion participation None) are dropped.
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
    val references: List<ActiveMemoryReference> = emptyList(),
    val automaticSnapshots: Map<String, SearchableSnapshot> = emptyMap(),
    val selectionQueries: List<String> = emptyList(),
    val carriedAnchorQuery: String? = null,
    val carriedMemoryIds: Set<String> = emptySet(),
    val selectedProjectId: String? = null,
    val scanCap: Int = 16,
    val datePrefix: String? = null,
    val watchDates: Boolean = false
) {
    /** Revision of an automatic memory's searchable text at selection time. */
    data class SearchableSnapshot(
        val content: String,
        val embeddingText: String?,
        val tagsJson: String
    ) {
        fun matches(current: RetrievableMemory): Boolean =
            content == current.content &&
                (embeddingText ?: "") == (current.embeddingText ?: "") &&
                tagsJson == current.tagsJson

        companion object {
            fun of(memory: RetrievableMemory): SearchableSnapshot =
                SearchableSnapshot(memory.content, memory.embeddingText, memory.tagsJson)
        }
    }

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
        val fallbackTypeLabel: String,
        val today: LocalDate = LocalDate.now(),
        val shareToday: Boolean = false,
        val dateReminders: Boolean = false,
        val projectIds: Set<String> = emptySet(),
        /** Recheck changed searchable text against its original query. */
        val reverifyEditedAutomatic: (RetrievableMemory) -> ScoredMemory? = { null }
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

    // An empty selection can acquire its first reminder while a request waits.
    val hasContent: Boolean get() = prompt != null || datePrefix != null || watchDates

    fun applyTo(messages: List<ChatMessage>, update: Revalidation.Updated): List<ChatMessage> {
        val out = applyTo(messages, update.prompt).toMutableList()
        if (datePrefix != null) {
            val old = out.indexOfFirst { it.role == ChatRole.System && it.content == datePrefix }
            if (old >= 0) out.removeAt(old)
        }
        update.delivery.datePrefix?.let { prefix ->
            val at = out.indexOfFirst { it.role != ChatRole.System }.let { if (it < 0) out.size else it }
            out.add(at, ChatMessage(role = ChatRole.System, content = prefix))
        }
        return out
    }

    /** Replace or remove this delivery's exact system message inside [messages]. */
    fun applyTo(messages: List<ChatMessage>, newPrompt: String?): List<ChatMessage> {
        val old = prompt
        if (old == null) {
            // A due memory can move back to normal retrieval during a wait.
            if (newPrompt.isNullOrBlank()) return messages
            val at = messages.indexOfLast { it.role == ChatRole.User }
            return messages.toMutableList().apply {
                add(if (at < 0) size else at, ChatMessage(role = ChatRole.System, content = newPrompt))
            }
        }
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
        val resolvedManual = try {
            ManualMemoryPriority.resolve(manualMemoryIds, live.loadManual)
                .map { ManualMemoryPriority.assemble(it, 1f, 1f, live.today) }
        } catch (e: Exception) {
            return Revalidation.InvalidManual(e.message ?: "A selected memory is no longer available.")
        }

        val updatedSnapshots = LinkedHashMap<String, SearchableSnapshot>()
        val resolvedAutomatic = if (!live.automaticAllowed) {
            emptyList()
        } else {
            val manualIds = resolvedManual.map { it.memoryId }.toSet()
            automaticMemories.mapNotNull { prev ->
                if (prev.memoryId in manualIds) {
                    null
                } else {
                    val current = live.eligibleAutomatic[prev.memoryId] ?: return@mapNotNull null
                    val prevSnap = automaticSnapshots[prev.memoryId]
                    val searchableUnchanged = if (prevSnap != null) {
                        prevSnap.matches(current)
                    } else {
                        prev.content == current.attribution + current.content
                    }
                    if (searchableUnchanged) {
                        updatedSnapshots[current.memoryId] = SearchableSnapshot.of(current)
                        ManualMemoryPriority.assemble(current, prev.score, prev.similarity, live.today)
                    } else {
                        val fresh = live.reverifyEditedAutomatic(current) ?: return@mapNotNull null
                        updatedSnapshots[current.memoryId] = SearchableSnapshot.of(current)
                        ManualMemoryPriority.assemble(current, fresh.score, fresh.similarity, live.today)
                    }
                }
            }
        }

        val effectiveScene = if (live.automaticAllowed) scene else SceneContext()
        val effectiveCards = if (live.automaticAllowed) cardEntries else emptyList()
        val reminders = if (live.automaticAllowed && live.dateReminders) {
            live.eligibleAutomatic.values.filter {
                (it.scope != "project" || it.memoryId in live.projectIds) &&
                    it.importantDate?.timing(live.today)?.due == true
            }.map { ManualMemoryPriority.assemble(it, 1f, 1f, live.today) }
        } else emptyList()
        val prefix = buildList {
            if (live.shareToday) add(MemoryDate.header(live.today))
            reminders.forEach { add(PromptAssembler.renderMemoryLine(it)) }
        }.joinToString("\n").ifEmpty { null }
        val dueIds = reminders.mapTo(HashSet()) { it.memoryId }
        val kept = (resolvedManual + resolvedAutomatic).filterNot { it.memoryId in dueIds }
        val rendered = PromptAssembler.render(
            AssemblyComponents(
                memories = kept,
                scene = effectiveScene,
                cardEntries = effectiveCards
            )
        ).takeIf { it.isNotBlank() }

        val newRefs = (reminders + kept).map {
            ActiveMemoryReference(
                source = ActiveMemoryReference.SOURCE_MEMORY,
                id = it.memoryId,
                sentLabel = live.typeNames[it.typeId] ?: live.fallbackTypeLabel,
                sentText = PromptAssembler.renderMemoryLine(it)
            )
        }

        if (prefix == datePrefix && rendered == prompt && newRefs == references &&
            resolvedAutomatic == automaticMemories && resolvedManual == manualMemories) {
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
            references = newRefs,
            automaticSnapshots = updatedSnapshots,
            selectionQueries = selectionQueries,
            carriedAnchorQuery = carriedAnchorQuery,
            carriedMemoryIds = carriedMemoryIds.intersect(updatedSnapshots.keys),
            selectedProjectId = selectedProjectId,
            scanCap = scanCap,
            datePrefix = prefix,
            watchDates = true
        )
        return Revalidation.Updated(rendered, newRefs, updated)
    }

    /** Re-checks live Preferences and MemoryStore right before dispatch. */
    fun revalidate(context: Context): Revalidation {
        val app = context.applicationContext
        val prefs = Preferences.getPreferences(app, chatId)
        val roleplay = prefs.getChatWorldId().isNotBlank() || prefs.getChatCampaignId().isNotBlank() ||
            prefs.getChatRoleplayCharacterId().isNotBlank()
        val shareToday = !roleplay && prefs.getShareToday()
        if (!MemoryStore.isProvisioned(app) || (!prefs.getChatMemoryEnabled() && manualMemoryIds.isEmpty())) {
            return if (manualMemoryIds.isNotEmpty()) {
                Revalidation.InvalidManual("A selected memory is no longer available.")
            } else {
                revalidateWith(LiveState(false, emptyMap(), { null }, emptyMap(), "", shareToday = shareToday))
            }
        }
        val store = MemoryStore.getInstance(app)
        val personaId = prefs.getPersonaId()
        val chatMemoryOn = prefs.getChatMemoryEnabled()
        var companion = personaId.takeIf { it.isNotEmpty() }?.let {
            MemoryCompanionSync.ensureCompanionForPersona(app, it)
        }
        if (companion?.status == "draft") companion = null
        val participationNone = companion != null && companion.memoryParticipation == "none"
        val automaticAllowed = chatMemoryOn && !participationNone

        var liveScope: RetrievalScope? = null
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
            liveScope = scope
            store.activeMemoriesForScope(scope, includeShared = true,
                datedOnly = automaticMemories.isEmpty()).associateBy { it.memoryId }
        }

        val typeNames = if (eligibleMap.isEmpty() && manualMemoryIds.isEmpty()) emptyMap() else try {
            store.getMemoryTypes().associate { it.typeId to it.name }
        } catch (_: Exception) { emptyMap() }

        // Lazily re-run relevance selection only if an automatic memory's
        // searchable text actually changed during the wait.
        var reverifyLoaded = false
        var directMatchesById: Map<String, ScoredMemory> = emptyMap()
        var carriedMatchesById: Map<String, ScoredMemory> = emptyMap()
        fun reverifyEdited(current: RetrievableMemory): ScoredMemory? {
            if (!reverifyLoaded) {
                reverifyLoaded = true
                val scope = liveScope ?: return null
                val directQueries = selectionQueries.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                val anchor = carriedAnchorQuery?.trim()?.takeIf { it.isNotEmpty() }
                if (directQueries.isEmpty() && anchor == null) return null
                try {
                    val librarian = Librarian.getInstance(app)
                    val topK = (scanCap + 1).coerceAtLeast(16)
                    val directMap = LinkedHashMap<String, ScoredMemory>()
                    var turn: Librarian.Turn? = null
                    for (q in directQueries) {
                        val ranked = if (turn == null) {
                            turn = librarian.searchTurn(scope, q, topK, selectedProjectId)
                            turn.ranked
                        } else {
                            turn.searchAgain(q, topK)?.ranked.orEmpty()
                        }
                        for (scored in ranked) {
                            val existing = directMap[scored.memory.memoryId]
                            if (existing == null || scored.score > existing.score) {
                                directMap[scored.memory.memoryId] = scored
                            }
                        }
                    }
                    directMatchesById = directMap
                    if (anchor != null && carriedMemoryIds.isNotEmpty()) {
                        val anchorResult = if (turn == null) {
                            librarian.searchTurn(scope, anchor, topK, selectedProjectId).result
                        } else {
                            turn.searchAgain(anchor, topK)
                        }
                        val standout = org.teslasoft.assistant.preferences.memory.MemoryConfiguration
                            .forTag(librarian.activeTag()).calibration.savedMemory.confidentSubjectStandout
                        carriedMatchesById = anchorResult
                            ?.let { CodeBasedAssistant.confident(it, standout).associateBy { s -> s.memory.memoryId } }
                            .orEmpty()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    directMatchesById = emptyMap()
                    carriedMatchesById = emptyMap()
                }
            }
            return directMatchesById[current.memoryId]
                ?: if (current.memoryId in carriedMemoryIds) carriedMatchesById[current.memoryId] else null
        }

        return revalidateWith(
            LiveState(
                automaticAllowed = automaticAllowed,
                eligibleAutomatic = eligibleMap,
                loadManual = { id -> store.memoryForAttachment(id, personaId) },
                typeNames = typeNames,
                fallbackTypeLabel = app.getString(R.string.mem_type_none),
                shareToday = shareToday,
                dateReminders = !roleplay && automaticAllowed && store.getMemoryHandlingPreferences().dateReminders,
                projectIds = prefs.getChatProjectId().takeIf { it.isNotBlank() }?.let(store::memoryIdsForProject).orEmpty(),
                reverifyEditedAutomatic = ::reverifyEdited
            )
        )
    }
}
