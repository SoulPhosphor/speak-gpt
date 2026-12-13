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

import org.teslasoft.assistant.preferences.memory.read
import org.teslasoft.assistant.preferences.memory.MemoryConfiguration
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.lorebook.LoreBookMatch
import org.teslasoft.assistant.preferences.memory.CampaignRecord
import org.teslasoft.assistant.preferences.memory.CardEntryRecord
import org.teslasoft.assistant.preferences.memory.CardType
import org.teslasoft.assistant.preferences.memory.CompanionRecord
import org.teslasoft.assistant.preferences.memory.MemoryCompanionSync
import org.teslasoft.assistant.preferences.memory.ImportanceRanking
import org.teslasoft.assistant.preferences.memory.MemoryLog
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.memory.PartyMemberRecord
import org.teslasoft.assistant.preferences.memory.RetrievableMemory
import org.teslasoft.assistant.preferences.memory.RetrievalPolicy
import org.teslasoft.assistant.preferences.memory.RetrievalScope
import org.teslasoft.assistant.preferences.memory.RoleplayCharacterRecord
import org.teslasoft.assistant.preferences.memory.ScoredMemory
import org.teslasoft.assistant.preferences.memory.WorldRecord
import org.teslasoft.assistant.preferences.memory.context.ApiContextAssistant
import org.teslasoft.assistant.preferences.memory.context.ContextAssistance
import org.teslasoft.assistant.preferences.memory.context.CodeBasedAssistant
import org.teslasoft.assistant.preferences.memory.context.HelperFailure
import org.teslasoft.assistant.preferences.memory.context.ContextAssistant
import org.teslasoft.assistant.preferences.memory.librarian.RecallDiagnostics
import org.teslasoft.assistant.preferences.memory.librarian.Librarian
import org.teslasoft.assistant.preferences.memory.librarian.RetrievalDocument
import org.teslasoft.assistant.preferences.memory.librarian.VectorMath

/**
 * The guarding half of the runtime: assembles the per-turn memory system
 * message behind the app's single generation funnel. The caller (ChatActivity)
 * gates on the memory engine tier, the per-chat kill switch, and store
 * existence; everything in here may throw, and the caller degrades to the
 * classic lorebook path (never block generation).
 *
 * Stage 3.4 (owner_approved_rules, July 6 2026) reduced assembly to what the
 * rules allow into a prompt: memories retrieved by relevance — with Instruction
 * memories rendered as context rules — the user's hand-written lore notes
 * (which outrank memories), and the scene. The retired machinery (standing
 * packet with owner portrait and directives, modes and mode detection,
 * per-companion hard-limits and model-adaptation renders, entity summaries,
 * always-load memories) is GONE from assembly: always-on material is card /
 * system-prompt text the user writes (law 4), what the system knows about the
 * user is Preference/Fact memories retrieved like everything else, and people
 * in the user's life are ordinary memories, not entities (§15). The store
 * tables underneath stay dormant; nothing here reads them any more.
 *
 * Returns the FULL extra system message including the lore notes section, so
 * the caller injects exactly one of {enforcer message, classic lore message}.
 */
class Enforcer private constructor(private val appContext: Context) {

    companion object {
        @Volatile private var instance: Enforcer? = null

        fun getInstance(context: Context): Enforcer =
            instance ?: synchronized(this) {
                instance ?: Enforcer(context.applicationContext).also { instance = it }
            }

        /** Recent-context window for the retrieval query (spec: the message
         *  plus a short rolling summary of the last few turns). */
        val RECENT_CONTEXT_TURNS get() = MemoryConfiguration.EMBEDDING_GEMMA.processing.savedMemory.recentContextTurns
        val RECENT_CONTEXT_CHARS_PER_TURN get() = MemoryConfiguration.EMBEDDING_GEMMA.processing.savedMemory.recentContextCharsPerTurn

        /**
         * Former cooldown length. Neither memories nor card entries have a
         * cooldown any more (dynamic_memory_plan.md A.6, steps 1.11 and D26):
         * the memory block is rebuilt every message and not kept in the chat
         * history, so holding an entry back hid it from the AI. Kept only for
         * the existing card-cooldown assembly-log line, which no longer fires.
         */
        const val COOLDOWN_TURNS = 10

        private const val META_CONTRADICTION_FLAGS = "enforcer.contradiction_flags"
        private val MAX_CONTRADICTION_FLAGS get() = MemoryConfiguration.EMBEDDING_GEMMA.processing.diagnostics.maxContradictionFlags
    }

    data class TurnInput(
        val chatId: String,
        /** The app persona id ("" = none) — resolves to a companion via app_character_id. */
        val personaId: String,
        val userMessage: String,
        /** Short rolling summary of the last few turns, built by the caller. */
        val recentContext: String,
        val modelTag: String,
        /** The lorebook entries this message sends, exactly as the caller
         *  sends them in their own request layer. They are only compared
         *  with retrieved memories: a memory repeating one is dropped. They
         *  are not rendered here and use none of the Memory Space. */
        val sentLore: List<LoreBookMatch>,
        val worldId: String?,
        /** Quick Settings Campaign selection (Stage 3.0) — the owner-chosen
         *  explicit signal that this chat is inside that playthrough. */
        val campaignId: String?,
        val roleplayCharacterId: String?,
        val userPersonaId: String?,
        /** Quick Settings Project selection — a ranking boost, never a gate
         *  (owner_approved_rules §4 rev 3). */
        val projectId: String?,
        val manualMemoryIds: List<String> = emptyList(),
        val automaticMemoryEnabled: Boolean = true,
        /** The chat's earlier user messages with text, newest first, for
         *  context assistance. */
        val earlierUserMessages: List<String> = emptyList(),
        /** False in Experimental Mode, whose messages stay independent: no
         *  context assistance runs and nothing is carried or remembered. */
        val useContextAssistance: Boolean = true,
        /** Receives the step that records this message in context assistance,
         *  to run only once the message is actually sent. Null runs it at once. */
        val deferContextCommit: ((() -> Unit) -> Unit)? = null,
        /** The chat's earlier user and AI messages with text, oldest first,
         *  for the API helper (conversation_recall_plan.md M.4 item 1). */
        val conversation: List<ContextAssistant.Turn> = emptyList(),
        /** True while hands-free voice is running (the helper's shorter time
         *  allowance, M.4 item 3). */
        val handsFree: Boolean = false,
        /** Told after each API helper call, once the message is actually sent
         *  (with the context commit): null when it worked, else why it gave
         *  nothing. Not called for other methods. */
        val onContextHelperOutcome: ((HelperFailure?) -> Unit)? = null,
        val onRecallContext: ((org.teslasoft.assistant.conversation.recall.RecallContext) -> Unit)? = null
    )

    /** The rendered prompt and the exact final memory selection behind it. */
    data class AssemblyResult(
        val prompt: String,
        val memoryIds: List<String>,
        val snapshots: List<org.teslasoft.assistant.preferences.memory.ActiveMemoryReference> = emptyList()
    )

    /**
     * Assemble this turn's memory system message, or null when the memory
     * system has nothing to add and the caller should run the classic lore
     * path (companion opted out, or the assembly came out empty).
     */
    fun assembleTurn(input: TurnInput): String? = assembleTurnWithAttribution(input)?.prompt

    /**
     * Assemble the prompt while retaining only entries that survive every
     * eligibility, deduplication, cooldown, and budget gate. Callers use these
     * ids for the per-response Active Memories viewer.
     */
    fun assembleTurnWithAttribution(input: TurnInput): AssemblyResult? {
        val store = MemoryStore.getInstance(appContext)
        val notes = ArrayList<String>()
        val manualMemories = ManualMemoryPriority.resolve(input.manualMemoryIds) {
            store.memoryForAttachment(it, input.personaId)
        }
            .map { toAssembled(it, 1f, 1f) }
        if (!input.automaticMemoryEnabled) return manualOnlyAssembly(input, manualMemories)

        // Operating defaults: only the neutral retrieval_policy, and only into
        // an EMPTY policy row. No default modes are provisioned — the app
        // pre-authors no memory content (owner_approved_rules.md §15).
        try {
            if (store.provisionOperatingDefaults(DefaultOperatingData.DEFAULT_POLICY_JSON)) {
                MemoryLog.log(appContext, "Enforcer", "info", "Retrieval policy provisioned")
            }
        } catch (e: Exception) {
            notes.add("defaults provisioning failed: ${e.message}")
        }

        val configuration = MemoryConfiguration.read(appContext,
            policyJson = try { store.getRetrievalPolicyJson() } catch (_: Exception) { null }, notes = notes)
        val policy = configuration.preferences.savedMemory

        // Companion resolution — auto-creating the record when the persona has
        // none yet, so a chat with a persona ALWAYS resolves to a companion.
        // Draft companions are never assembled (the memory query enforces it
        // for memories; this enforces it for the scope anchor).
        // memory_participation: 'none' -> the store contributes nothing for
        // this companion; 'global_only' -> the companion branch stays out of
        // the eligibility query.
        var companion: CompanionRecord? = input.personaId.takeIf { it.isNotEmpty() }?.let {
            MemoryCompanionSync.ensureCompanionForPersona(appContext, it)
        }
        if (companion?.status == "draft") companion = null
        if (companion != null && companion.memoryParticipation == "none") {
            return manualOnlyAssembly(input, manualMemories)
        }
        val scopeCompanionId =
            if (companion != null && companion.memoryParticipation == "full") companion.companionId else null

        // Campaign wiring (Stage 3.0, precedence re-ruled in 3.6c — spec
        // §2/§8b): a selected campaign's OWN links are the facts; there is no
        // per-chat override, so the campaign's world/character take precedence
        // over any leftover chat-level pick (which Quick Settings now shows as
        // a display, not a selector). Chat-level picks apply only where the
        // campaign has no link of its own — or when no campaign is selected.
        // A dangling campaign id degrades to "none".
        val campaign = input.campaignId?.takeIf { it.isNotBlank() }?.let {
            try { store.getCampaign(it) } catch (_: Exception) { null }
        }
        val worldId = campaign?.worldId ?: input.worldId?.takeIf { it.isNotBlank() }
        val roleplayCharacterId =
            campaign?.roleplayCharacterId ?: input.roleplayCharacterId?.takeIf { it.isNotBlank() }

        // D8: prefs are truth, app_state is the derived mirror (best effort).
        try {
            store.updateAppState(
                companion?.companionId, worldId,
                roleplayCharacterId,
                input.userPersonaId?.takeIf { it.isNotBlank() }
            )
        } catch (_: Exception) { /* mirror only; never blocks a turn */ }

        val librarian = Librarian.getInstance(appContext)
        val prefs = Preferences.getPreferences(appContext, input.chatId)
        val useImportanceRatings = prefs.getUseImportanceRatings()

        // §3 (rev 3): companion memories in roleplay need an explicit door —
        // the narrator/GM match (the selected campaign's GM companion IS the
        // chat's active companion) or the global "Allow active companion
        // memories in roleplay" toggle (default OFF). Two independent paths;
        // the toggle does not require narrator status.
        val narratorMatch = campaign != null && campaign.companionId != null &&
            campaign.companionId == companion?.companionId
        val companionInRoleplayAllowed =
            narratorMatch || prefs.getAllowCompanionMemoriesInRoleplay()

        // The seven-category eligibility context (Stage 3.1) — the store query
        // is the single gate; ranking (Stage 3.2) only orders what's eligible.
        val retrievalScope = RetrievalScope(
            companionId = scopeCompanionId,
            worldId = worldId,
            campaignId = campaign?.campaignId,
            roleplayCharacterId = roleplayCharacterId,
            allowCompanionInRoleplay = companionInRoleplayAllowed
        )

        // Retrieval: the librarian's search inherits the eligibility gates in the
        // store query. The per-memory always-load flag is retired
        // (owner_approved_rules §10): nothing is force-injected every turn.
        // Over-fetch (counterplan §10 A.2): a ranked candidate POOL, not a
        // final list — the lore-overlap and character-budget removals below
        // backfill from it, so a filtered candidate does not silently shrink
        // the prompt.
        // Search with the user's latest message alone. Recent turns glued onto
        // the search text raised every memory's similarity and pulled in
        // unrelated memories (dynamic_memory_plan.md A.4).
        val query = input.userMessage
        // Fetch one candidate MORE than the walk below may examine: the walk
        // never looks past its scan cap, and the extra row is what lets the
        // selection tell "relevance exhausted" apart from "cap reached with
        // relevant candidates still waiting".
        val scanCap = RetrievalBackfill.scanCap(policy.maxMemories, configuration.processing.savedMemory.candidateScanMargin)
        var retrievalDiag: Librarian.RetrievalDiagnostics? = null
        val projectId = input.projectId?.takeIf { it.isNotBlank() }
        val turnSearch: Librarian.Turn? = try {
            librarian.searchTurn(retrievalScope, query, scanCap + 1, projectId) { d -> retrievalDiag = d }
        } catch (e: Exception) {
            notes.add("retrieval failed: ${e.message}")
            null
        }
        val ownScored = turnSearch?.ranked.orEmpty()

        // Context assistance (conversation_recall_plan.md G.9b): the message's
        // own results stay first and unchanged; assistance only adds
        // candidates after them, and they go through the same selection below.
        val assistant = if (input.useContextAssistance) ContextAssistance.forSettings(appContext, prefs)
        else ContextAssistant.Off
        var helperQueryUsed = false
        var recallHelperQuery: String? = null
        val added: List<ScoredMemory> = turnSearch?.result?.let { own ->
            try {
                val assistance = assistant.assist(ContextAssistant.Input(
                    chatId = input.chatId,
                    modelTag = librarian.activeTag(),
                    own = own,
                    eligible = turnSearch.eligible,
                    earlierUserMessages = input.earlierUserMessages,
                    searchEarlier = { text ->
                        librarian.searchTurn(retrievalScope, text, scanCap + 1, projectId).result
                    },
                    message = query,
                    conversation = input.conversation,
                    handsFree = input.handsFree,
                    queryFits = { text -> librarian.fitsMessageLimit(text) },
                    queryTokenLimit = librarian.messageTokenLimit()
                ))
                val commit: () -> Unit = {
                    assistance.commit()
                    if (assistant is ApiContextAssistant) input.onContextHelperOutcome?.invoke(assistance.failure)
                }
                input.deferContextCommit?.invoke(commit) ?: commit()
                when (val out = assistance.output) {
                    is ContextAssistant.Output.Nothing -> emptyList()
                    is ContextAssistant.Output.Carry -> out.memories
                    is ContextAssistant.Output.Query -> {
                        helperQueryUsed = true
                        recallHelperQuery = out.text
                        librarian.searchTurn(retrievalScope, out.text, scanCap + 1, projectId).ranked
                    }
                }
            } catch (_: Exception) {
                // Assistance only adds candidates; on failure the message is
                // sent with its own results, as with the helper off.
                emptyList()
            }
        }.orEmpty()
        input.onRecallContext?.invoke(org.teslasoft.assistant.conversation.recall.RecallContext(
            helperQuery = recallHelperQuery,
            memorySubjectChanged = turnSearch?.result?.let { CodeBasedAssistant.confident(it).isNotEmpty() }
        ))
        val (poolScored, addedIds) = ContextAssistant.candidates(ownScored, added)
        // The debug view marks memories carried by On-device (Code-Based)
        // subject tracking; what an API helper query found is not carried.
        val carriedIds = if (helperQueryUsed) emptySet() else addedIds
        val topMatchIds = turnSearch?.result?.whole?.explanations
            ?.filter { it.passedTopMatch }?.map { it.memory.memoryId }?.toSet().orEmpty()
        val manualIds = manualMemories.map { it.memoryId }.toSet()
        val pool = poolScored.filterNot { it.memory.memoryId in manualIds }
            .map { toAssembled(it.memory, it.score, it.similarity) }

        // The lorebook entries this message sends. The caller sends them in
        // their own request layer, with the same limits on every way of
        // sending (LorebookLimits); here they are only compared with the
        // memories, and take none of the Memory Space.
        val loreNotes = input.sentLore.map { LoreNote(it.entry.label, it.entry.content) }

        // The turn clock, used to record which memories and card entries
        // reached the prompt. Neither has a cooldown: the memory block is
        // rebuilt every message and is not kept in the chat history, so
        // suppressing a relevant entry hid it from the AI
        // (dynamic_memory_plan.md A.6). A clock failure is noted in the log.
        var turn: Long? = null
        try {
            turn = store.nextTurnNumber(input.chatId)
        } catch (e: Exception) {
            notes.add("cooldown unavailable this turn: ${e.message}")
        }

        // Near-duplicate suppression (coexistence rule): a retrieved memory
        // that duplicates an injected lore entry is dropped — user-authored
        // wins — and the pair is recorded via flagContradictions (silent
        // disagreement between the tiers is the one thing never allowed).
        // Those flags are write-only today; see flagContradictions for the
        // details. Both sides reuse vectors instead of re-embedding every turn
        // (counterplan Step 1.4): the memory's own stored index vector is read
        // once for the whole pool in a scoped query, and each lore note's
        // vector is cached by content + model tag. When either is unavailable
        // (partial index, no model) the deterministic word-overlap fallback
        // still runs, so suppression never silently stops.
        val loreVectors: List<Pair<LoreNote, FloatArray?>> =
            if (loreNotes.isEmpty() || pool.isEmpty()) emptyList()
            else loreNotes.map { note -> note to librarian.embedLoreCached("${note.label}: ${note.content}") }
        val anyLoreVector = loreVectors.any { it.second != null }
        val poolVectors: Map<String, ByteArray> =
            if (loreVectors.isEmpty() || !anyLoreVector) emptyMap()
            else librarian.activeTag()?.let { tag ->
                try { store.embeddingsForMemories(pool.map { it.memoryId }, RetrievalDocument.effectiveKey(tag)) }
                catch (_: Exception) { emptyMap<String, ByteArray>() }
            } ?: emptyMap()
        fun loreDupOf(mem: AssembledMemory): LoreNote? {
            if (loreVectors.isEmpty()) return null
            // Titles are retired (§3.1): compare on memory content only.
            val memText = mem.content
            val memVec = poolVectors[mem.memoryId]?.let { VectorMath.fromBlob(it) }
            return loreVectors.firstOrNull { (note, loreVec) ->
                if (memVec != null && loreVec != null) {
                    VectorMath.cosine(memVec, loreVec) >= configuration.calibration.savedMemory.semanticDuplicateThreshold
                } else {
                    NearDuplicate.isTextNearDup(memText, "${note.label}: ${note.content}", configuration.processing.savedMemory.duplicateJaccardThreshold)
                }
            }?.first
        }

        // The memory selection walk itself runs AFTER the direct card budget
        // below, because the character budget participates in it.

        // The active cards this turn (3.6d): the resolved world, campaign,
        // user character, and the campaign's linked party members. Fetched
        // once and shared by the cores (Zone 1) and the retrieval pass
        // (Zone 2). Any failure degrades to "no cards this turn", never an
        // error — same contract as everything else here.
        val world = worldId?.let { try { store.getWorld(it) } catch (_: Exception) { null } }
        val character = roleplayCharacterId?.let {
            try { store.getRoleplayCharacter(it) } catch (_: Exception) { null }
        }
        val party: List<PartyMemberRecord> = campaign?.let {
            try { store.partyMembersForCampaign(it.campaignId) } catch (_: Exception) { emptyList() }
        } ?: emptyList()

        // Zone 2 card retrieval (3.6d): trigger-matched, never embedded.
        // Entry names, section names and auto-trigger tag names fire against
        // the user message; tag-sharing siblings become one-hop pull-along
        // candidates. Dead/enemy party members' entries stay reachable here
        // even though their cores don't inject (§4).
        var cardDirect: List<CardRetrieval.Fired> = emptyList()
        var cardPull: List<CardRetrieval.Fired> = emptyList()
        var cardEntriesById: Map<String, CardEntryRecord> = emptyMap()
        var entryTags: Map<String, List<String>> = emptyMap()
        // Card entries no longer have a cooldown; this stays empty. It still
        // feeds the existing card-cooldown assembly-log line, which is left in
        // place until the owner approves removing it.
        val cardCooled = ArrayList<Pair<String, Long>>()
        try {
            val activeCards = ArrayList<Pair<String, String>>()
            world?.let { activeCards.add(CardType.WORLD to it.worldId) }
            campaign?.let { activeCards.add(CardType.CAMPAIGN to it.campaignId) }
            character?.let { activeCards.add(CardType.RP_CHARACTER to it.roleplayCharacterId) }
            party.forEach { activeCards.add(CardType.PARTY_MEMBER to it.partyMemberId) }
            if (activeCards.isNotEmpty()) {
                val entries = activeCards.flatMap { (type, id) -> store.entriesForCard(type, id) }
                if (entries.isNotEmpty()) {
                    cardEntriesById = entries.associateBy { it.entryId }
                    val allLinks = store.cardEntryTagLinks()
                    entryTags = entries.associate { it.entryId to (allLinks[it.entryId] ?: emptyList()) }
                    val tagsById = store.getAllRpTags().associateBy { it.tagId }
                    val fired = CardRetrieval.fire(input.userMessage, entries, tagsById, entryTags)
                    // No cooldown: card entries ride the same per-message
                    // memory block, which is not kept in the chat history, so
                    // holding back a fired entry hid it from the AI.
                    cardDirect = fired.direct
                    cardPull = fired.pullAlong
                }
            }
        } catch (e: Exception) {
            notes.add("card retrieval failed: ${e.message}")
            cardDirect = emptyList()
            cardPull = emptyList()
        }

        fun assembleCard(f: CardRetrieval.Fired): AssembledCardEntry = AssembledCardEntry(
            entryId = f.entry.entryId,
            sectionLabel = CardRetrieval.SECTION_LABELS[f.entry.section] ?: f.entry.section,
            name = f.entry.name,
            body = CardRetrieval.composeBody(f.entry, cardEntriesById),
            connectedTo = CardRetrieval.connectedNames(f.entry, cardEntriesById.values.toList(), entryTags)
        )

        fun cardCost(a: AssembledCardEntry): Int =
            a.name.length + a.body.length + a.connectedTo.sumOf { it.length }

        // Budget (3.6d): user-authored material outranks system memories
        // (§12.1) — lore notes and DIRECTLY fired card entries charge the
        // budget first and memories absorb the squeeze; speculative
        // pull-alongs come last, into whatever the kept memories left over,
        // so a broad tag can never flood the prompt (§3). Every cut is logged.
        val cardCut = ArrayList<Pair<String, String>>()
        val directKept = ArrayList<Pair<AssembledCardEntry, String>>()
        var directChars = 0
        val manualChars = manualMemories.sumOf(PromptAssembler::memoryCost)
        val directAvailable = (policy.memorySpace - manualChars).coerceAtLeast(0)
        for (f in cardDirect) {
            val a = assembleCard(f)
            val cost = cardCost(a)
            if (directChars + cost > directAvailable && directKept.isNotEmpty()) {
                cardCut.add(a.name to "over budget (fired by ${f.reason})")
            } else if (cost > directAvailable) {
                cardCut.add(a.name to "over budget (fired by ${f.reason})")
            } else {
                directKept.add(a to f.reason)
                directChars += cost
            }
        }

        // Memory selection with backfill (counterplan §10 A.2): consume the
        // ranked pool until top-K memories survive lore overlap AND the
        // character budget — a removal of either kind frees its slot for the
        // next ranked candidate — or relevance is exhausted, or the scan cap
        // is reached. Filter order per candidate: the lore near-duplicate
        // check (may embed), then the budget fit, so an oversized memory is
        // skipped in favour of smaller lower-ranked ones instead of ending
        // the list (never truncated — atomic or absent).
        val suppressed = ArrayList<Pair<AssembledMemory, LoreNote>>()
        val budgetCut = ArrayList<AssembledMemory>()
        val memoryAvailable = (policy.memorySpace - directChars).coerceAtLeast(0)
        // Explicit attachments reserve both count and character room before auto-fill.
        // They stay whole even above the retrieval budget; request-capacity checks
        // still measure the complete final prompt before dispatch.
        var memoryChars = manualChars
        val selection = if (memoryChars >= memoryAvailable && pool.isNotEmpty()) {
            notes.add("no character budget remains for memories after lore and card entries")
            RetrievalBackfill.Selection(emptyList<AssembledMemory>(), 0, false)
        } else {
            RetrievalBackfill.select(
                pool,
                ManualMemoryPriority.remainingSlots(policy.maxMemories, manualMemories.size),
                scanCap,
                isMandatory = {
                    // A matching +3 memory is added past Maximum Memories
                    // however it was found: by the whole message or by a
                    // section of a long message (owner rule).
                    ImportanceRanking.isMandatory(it.importance.toDouble(), useImportanceRatings)
                }
            ) { mem ->
                val dup = loreDupOf(mem)
                if (dup != null) {
                    suppressed.add(mem to dup)
                    false
                } else {
                    val cost = PromptAssembler.memoryCost(mem)
                    if (memoryChars + cost > memoryAvailable) {
                        budgetCut.add(mem)
                        false
                    } else {
                        memoryChars += cost
                        true
                    }
                }
            }
        }
        val kept = manualMemories + selection.kept
        if (selection.scanCapReached) {
            notes.add(
                "candidate scan cap ($scanCap) reached before ${policy.maxMemories} memories survived filtering"
            )
        }
        if (suppressed.isNotEmpty()) flagContradictions(store, suppressed, configuration.processing.diagnostics.maxContradictionFlags)

        // Per-source retrieval summary for the debug log (counterplan Step 1.4):
        // how many memories were eligible, how many carried a current vector,
        // which ranking path actually ran, how many were injected, and the
        // deterministic reason each omitted one was dropped. Stable ids sit on
        // the injected/cut lines below.
        retrievalDiag?.let { d ->
            val mode = RecallDiagnostics.mode(d.hasModel, d.semantic, d.withVector, d.eligible)
            notes.add(RecallDiagnostics.summary(d.eligible, pool.size, mode, kept.size, budgetCut.size, suppressed.size))
        }

        var pullRemaining = (memoryAvailable - memoryChars).coerceAtLeast(0)
        val pullKept = ArrayList<Pair<AssembledCardEntry, String>>()
        for (f in cardPull) {
            val a = assembleCard(f)
            val cost = cardCost(a)
            if (cost <= pullRemaining) {
                pullKept.add(a to f.reason)
                pullRemaining -= cost
            } else {
                cardCut.add(a.name to "over budget (${f.reason})")
            }
        }
        val cardsFinal = directKept + pullKept

        // Stamp what actually reached the prompt so the next turns suppress it.
        if (turn != null && kept.isNotEmpty()) {
            try {
                store.recordInjections(
                    input.chatId, MemoryStore.COOLDOWN_SOURCE_MEMORY, kept.map { it.memoryId }, turn
                )
            } catch (e: Exception) {
                notes.add("cooldown stamp failed: ${e.message}")
            }
        }
        if (turn != null && cardsFinal.isNotEmpty()) {
            try {
                store.recordInjections(
                    input.chatId, MemoryStore.COOLDOWN_SOURCE_CARD_ENTRY,
                    cardsFinal.map { it.first.entryId }, turn
                )
            } catch (e: Exception) {
                notes.add("card cooldown stamp failed: ${e.message}")
            }
        }

        // Scene (3.6d): user persona presentation plus the Zone 1 cores in
        // the FIXED order — world core → campaign bookmark → user character
        // core → alive/incapacitated party cores → the dead/enemy roster
        // line. Cores are cooldown-exempt. Missing records degrade to an
        // emptier scene, never an error.
        val scene = buildScene(store, input, world, campaign, character, party)

        val components = AssemblyComponents(
            memories = kept,
            scene = scene,
            cardEntries = cardsFinal.map { it.first }
        )
        val rendered = PromptAssembler.render(components)

        // The room this turn stood in, for the debug view (§12.4: eligibility
        // defines the room; the ladder only orders what is in it).
        val eligibility = if (retrievalScope.isRoleplay) {
            val companionDoor = when {
                scopeCompanionId == null -> "no companion"
                narratorMatch -> "companion memories via narrator/GM"
                companionInRoleplayAllowed -> "companion memories via global toggle"
                else -> "companion memories blocked"
            }
            listOfNotNull(
                "roleplay",
                worldId?.let { "world" },
                campaign?.let { "campaign \"${it.name}\"" },
                roleplayCharacterId?.let { "rp character" },
                companionDoor
            ).joinToString(", ")
        } else {
            "ordinary chat" +
                (if (scopeCompanionId != null) ", companion" else "") +
                (input.projectId?.takeIf { it.isNotBlank() }?.let { ", project" } ?: "")
        }

        AssemblyLog.record(
            AssemblyLog.Record(
                timestamp = System.currentTimeMillis(),
                userMessage = input.userMessage,
                companionName = companion?.currentName,
                eligibility = eligibility,
                injected = kept.map {
                    AssemblyLog.Line(
                        memLogLabel(it),
                        "score %.3f sim %.3f%s%s%s%s · %s".format(
                            it.score, it.similarity,
                            if (it.isProtected) " [protected]" else "",
                            if (it.isInstruction) " [instruction rule]" else "",
                            if (it.memoryId in carriedIds) " [carried from earlier subject]" else "",
                            if (it.memoryId in topMatchIds) " [+3 top match]" else "",
                            it.memoryId
                        )
                    )
                } + cardsFinal.map { (a, reason) ->
                    AssemblyLog.Line("card: ${a.name}", "§${a.sectionLabel} — fired by $reason")
                },
                cut = budgetCut.map { AssemblyLog.Line(memLogLabel(it), "over budget (score %.3f) · %s".format(it.score, it.memoryId)) } +
                    suppressed.map { (m, l) -> AssemblyLog.Line(memLogLabel(m), "near-duplicate of lore \"${l.label}\" — flagged · ${m.memoryId}") } +
                    cardCooled.map { (name, ago) ->
                        AssemblyLog.Line("card: $name", "cooldown — injected $ago turn(s) ago, refreshes after $COOLDOWN_TURNS")
                    } +
                    cardCut.map { (name, why) -> AssemblyLog.Line("card: $name", why) },
                loreNotes = loreNotes.map { it.label },
                scene = scene.takeIf { !it.isEmpty }?.let { s ->
                    listOfNotNull(
                        s.cores.takeIf { it.isNotEmpty() }?.let { cores ->
                            "cores: " + cores.joinToString("; ") { it.heading }
                        },
                        s.rosterLine,
                        s.userPersonaPresentation?.let { "persona set" }
                    ).joinToString(", ")
                },
                notes = notes
            ), configuration.processing.diagnostics.maxAssemblyRecords
        )
        return rendered.takeIf { it.isNotBlank() }?.let {
            AssemblyResult(
                prompt = it,
                memoryIds = kept.map { memory -> memory.memoryId },
                snapshots = snapshots(kept)
            )
        }
    }

    /** An explicit attachment remains usable with automatic recall switched off. */
    private fun snapshots(memories: List<AssembledMemory>): List<org.teslasoft.assistant.preferences.memory.ActiveMemoryReference> {
        val types = try { MemoryStore.getInstance(appContext).getMemoryTypes().associate { it.typeId to it.name } }
            catch (_: Exception) { emptyMap() }
        return memories.map {
            org.teslasoft.assistant.preferences.memory.ActiveMemoryReference(
                org.teslasoft.assistant.preferences.memory.ActiveMemoryReference.SOURCE_MEMORY,
                it.memoryId, types[it.typeId] ?: appContext.getString(org.teslasoft.assistant.R.string.mem_type_none),
                PromptAssembler.renderMemoryLine(it))
        }
    }

    private fun manualOnlyAssembly(input: TurnInput, memories: List<AssembledMemory>): AssemblyResult? {
        if (memories.isEmpty()) return null
        val prompt = PromptAssembler.render(AssemblyComponents(memories = memories))
        return AssemblyResult(prompt, memories.map { it.memoryId }, snapshots(memories))
    }

    /* ------------------------------------------------------------------ */
    /* helpers                                                             */
    /* ------------------------------------------------------------------ */

    /**
     * The Zone 1 cores in the work order's FIXED sequence (3.6d): world core
     * → campaign bookmark → user character core → alive/incapacitated
     * party-member cores, then the generated §6b roster line for dead/enemy
     * members. Field labels are the spec §6 names; ONLY card fields render —
     * the dormant pre-card premise/rules/description/arc text never reaches
     * a prompt (owner ruling, spec §8a). Blank fields are omitted, so a lean
     * core stays lean.
     */
    private fun buildScene(
        store: MemoryStore,
        input: TurnInput,
        world: WorldRecord?,
        campaign: CampaignRecord?,
        character: RoleplayCharacterRecord?,
        party: List<PartyMemberRecord>
    ): SceneContext {
        val presentation = input.userPersonaId?.takeIf { it.isNotBlank() }?.let {
            try { store.getUserPersona(it)?.presentation } catch (_: Exception) { null }
        }

        fun field(label: String, value: String?): CoreField? =
            value?.trim()?.takeIf { it.isNotEmpty() }?.let { CoreField(label, it) }

        val cores = ArrayList<CardCore>()
        world?.let {
            cores.add(
                CardCore(
                    "World: ${it.name}",
                    listOfNotNull(
                        field("Premise / Vibe", it.premiseVibe),
                        field("Cosmology", it.cosmology),
                        field("Magic Rules", it.magicRules)
                    )
                )
            )
        }
        campaign?.let {
            cores.add(
                CardCore(
                    "Campaign: ${it.name}",
                    listOfNotNull(
                        field("Quest Anchor", it.questAnchor),
                        field("Active Scene", it.activeScene)
                    )
                )
            )
        }
        character?.let {
            cores.add(
                CardCore(
                    "They are playing: ${it.name}",
                    listOfNotNull(
                        field("Species", it.species),
                        field("Class", it.charClass),
                        field("Core Personality", it.corePersonality),
                        field("Physical Description", it.physicalDescription),
                        field("Goals & Drives", it.goalsDrives)
                    )
                )
            )
        }
        // Status gates NPC cores (§6b): alive/incapacitated inject in full;
        // dead/enemy drop to the roster line but stay reachable via Zone 2.
        for (m in party.filter { it.status == "alive" || it.status == "incapacitated" }) {
            cores.add(
                CardCore(
                    "Party member: ${m.name}",
                    listOfNotNull(
                        field("Species", m.species),
                        field("Class", m.charClass),
                        field("Core Personality", m.corePersonality),
                        field("Physical Description", m.physicalDescription),
                        field("Goals & Drives", m.goalsDrives),
                        field("Speech Style", m.speechStyle),
                        // Always injected so the narrator knows how to treat
                        // the character (§6b).
                        field("Status", m.status.replaceFirstChar { it.uppercase() })
                    )
                )
            )
        }
        val gone = party.filter { it.status == "dead" || it.status == "enemy" }
        val rosterLine = gone.takeIf { it.isNotEmpty() }
            ?.joinToString("; ") { "${it.name} — ${it.status}" }
            ?.let { "No longer with the party: $it" }

        return SceneContext(
            userPersonaPresentation = presentation,
            cores = cores,
            rosterLine = rosterLine
        )
    }

    private fun toAssembled(m: RetrievableMemory, score: Float, similarity: Float): AssembledMemory =
        ManualMemoryPriority.assemble(m, score, similarity)

    /** A short label for a memory in the diagnostic assembly log. Titles are
     *  retired (§3.1), so the label is a first-line content preview — never a
     *  title; the full memory id is already appended to each line's detail. */
    private fun memLogLabel(m: AssembledMemory): String =
        m.content.substringBefore('\n').trim().take(48).ifEmpty { m.memoryId }

    /** Persist suppressed memory↔lore pairs — a silent disagreement between the
     *  user's hand-written lore and a retrieved memory is the one thing the
     *  coexistence rule never allows, so the pair is recorded when the memory
     *  is dropped in the lore note's favour.
     *
     *  NOTE (corrected July 2026): these flags are currently WRITE-ONLY. No
     *  code reads or clears `enforcer.contradiction_flags` — the earlier claim
     *  that the Phase 6 Archivist "reads and clears this list" was never true
     *  (the built Archivist does not touch it). The list only accumulates,
     *  bounded to MAX_CONTRADICTION_FLAGS (newest kept). A consumer — surfacing
     *  the disagreements and a lifecycle for retiring resolved ones — is future
     *  work; until it exists nothing here changes contradiction behaviour. */
    private fun flagContradictions(store: MemoryStore, pairs: List<Pair<AssembledMemory, LoreNote>>, maximumFlags: Int = MAX_CONTRADICTION_FLAGS) {
        try {
            val arr = try {
                JSONArray(store.getMeta(META_CONTRADICTION_FLAGS) ?: "[]")
            } catch (_: Exception) { JSONArray() }
            for ((mem, lore) in pairs) {
                arr.put(
                    JSONObject()
                        .put("at", MemoryStore.nowIso())
                        .put("memory_id", mem.memoryId)
                        .put("lore_label", lore.label)
                )
            }
            // Cap: keep the newest entries.
            val trimmed = JSONArray()
            val start = (arr.length() - maximumFlags).coerceAtLeast(0)
            for (i in start until arr.length()) trimmed.put(arr.get(i))
            store.setMeta(META_CONTRADICTION_FLAGS, trimmed.toString())
        } catch (e: Exception) {
            MemoryLog.log(appContext, "Enforcer", "error", "Contradiction flagging failed: ${e.message}")
        }
    }
}
