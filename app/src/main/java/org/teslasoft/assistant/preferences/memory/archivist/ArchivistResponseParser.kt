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

package org.teslasoft.assistant.preferences.memory.archivist

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import org.json.JSONObject
import org.teslasoft.assistant.util.edits.ReferencedEdit
import org.teslasoft.assistant.util.edits.ReferencedEdits

/**
 * Parses one Archivist model response into validated draft proposals (pure —
 * unit-tested in app/src/test). This layer is the gate between whatever the
 * model emitted and what may enter the store, per the owner rules and the
 * July 8 2026 addendum:
 *
 * - Only memory drafts and model-rule drafts come through. Every other field —
 *   protection/handling (retired), companion or persona content, modes,
 *   directives, card placements, provenance, importance, titles, and the legacy
 *   free-text `type`/`kind` — is simply not read. Unsupported extras are ignored
 *   safely, never stored.
 * - A memory's Type is the user-owned Type system: the suggestion is the stable
 *   id of one current Type, read from `type_id` (never the legacy `kind`).
 * - A row missing required content or carrying an unknown scope is DROPPED and
 *   counted. An absent or unrecognized Type id is NOT a drop (canonical recovery
 *   plan §5.2): it becomes No Type at the filing layer — the memory text is
 *   never discarded because the Type was blank or unknown.
 */
object ArchivistResponseParser {

    val SCOPES = setOf("global", "real_life", "companion", "project", "world", "campaign", "rp_character")

    /** Defensive bound per conversation so a runaway model can't flood the
     *  Pending queue; overflow is counted in [Parsed.dropped] and prevents
     *  the section from being checkpointed. */
    const val MAX_MEMORIES_PER_CONVERSATION = 40
    const val MAX_RULES_PER_CONVERSATION = 5
    private const val MAX_TAGS_PER_MEMORY = 8
    private const val MAX_TARGET_REFS_PER_MEMORY = 5
    private const val MAX_RELATED_MEMORY_REFS = 10

    data class DraftMemory(
        val content: String,
        val scope: String,
        /** The model's Memory Type suggestion: the stable id of ONE current
         *  user-owned Type, or null for No Type. The filing layer validates it
         *  against the live Type list — an unknown or absent id becomes No Type
         *  and never drops the proposal. This is NOT the legacy `kind` string. */
        val typeIdSuggestion: String?,
        val tags: List<String>,
        /** Legacy free-text target name retained only for parser compatibility.
         * Production Stage-C requests normalize supplied aliases into
         * [targetIds] and never resolve this display text by guessing. */
        val targetName: String?,
        /** Stable ids normalized only from request-local target aliases that
         * were actually supplied for this request and match [scope]. */
        val targetIds: List<String> = emptyList(),
        /** Stable Active-memory ids normalized only from supplied M aliases.
         * Stage D consumes these review hints; Stage C validates and carries
         * them without mutating any existing memory. */
        val relatedExistingMemoryIds: List<String> = emptyList(),
        /** True when the model returned a missing, stale, or wrong-kind target
         * reference. The proposal remains untargeted for human placement; it
         * can never silently fall through to a different target. */
        val unresolvedTargetReference: Boolean = false,
        /** The exact stamped scene of the request that produced this draft. */
        val scene: ArchivistSceneContext? = null,
        val companionCategory: String = "history",
        val citedMessages: List<Long> = emptyList()
    )

    data class DraftRule(val text: String)

    /** One proposed lore book entry (Step 1.7, Lorebook Memories analysis
     *  type): the [content] to inject and the [triggers] that fire it. */
    data class DraftLoreEntry(
        val content: String,
        val triggers: List<String>
    )

    data class ParsedLore(
        val entries: List<DraftLoreEntry>,
        /** Rows rejected by validation or the defensive bounds. */
        val dropped: Int
    )

    /** Defensive bounds for the lorebook path, mirroring the memory bounds. */
    const val MAX_LORE_ENTRIES_PER_CONVERSATION = 40
    private const val MAX_TRIGGERS_PER_ENTRY = 12

    data class Parsed(
        val memories: List<DraftMemory>,
        val rules: List<DraftRule>,
        /** Rows rejected by validation or the defensive bounds. */
        val dropped: Int,
        /** Edits to this scan's working drafts, exactly as returned; Kotlin
         *  validates every reference before anything changes (Stage 6B.1). */
        val draftEdits: List<RawDraftEdit> = emptyList(),
        /** Working-draft references the model asked to withdraw, as returned. */
        val withdrawnDrafts: List<String> = emptyList(),
        /** "Already covered" entries exactly as returned (Stage 6B.3); the
         *  caller validates every message number and memory reference. */
        val alreadyCovered: List<RawCovered> = emptyList()
    )

    /** One returned "already covered" entry before validation: the message
     *  numbers where something was repeated and the M reference of the
     *  existing memory that covers it. */
    data class RawCovered(val messages: List<Long>, val memoryRef: String)

    /** Defensive bound on "already covered" entries in one response. */
    const val MAX_COVERED_PER_RESPONSE = 40

    /** One returned working-draft edit before validation: the references it
     *  names, its complete new prose, and an optional Type and tags. */
    data class RawDraftEdit(
        override val refs: List<String>,
        override val content: String,
        /** A new Type id, or null to keep the draft's Type. */
        val typeId: String?,
        /** New tags, or null (absent or empty) to keep the draft's tags. */
        val tags: List<String>?,
        val citedMessages: List<Long> = emptyList()
    ) : ReferencedEdit

    /** Defensive bounds on working-draft operations in one response. */
    const val MAX_DRAFT_EDITS_PER_RESPONSE = 40

    fun parse(raw: String): Parsed = parse(raw, null)

    /** Parse and normalize one response against the exact request-local alias
     * maps used for that call. Unknown aliases are never treated as ids or
     * resolved by display-name guessing. */
    fun parse(raw: String, protocol: ArchivistRequestProtocol?): Parsed {
        return parseObject(JSONObject(extractJsonObject(raw)), protocol)
    }

    private val streams = setOf("memories", "model_rules", "draft_edits", "withdrawn_drafts", "already_covered")

    /** Android JSONObject silently overwrites repeated keys and accepts trailing
     * values. Check the wire envelope before normalizing any rows. */
    internal fun checkEnvelope(raw: String, allowed: Set<String>) {
        val names = HashSet<String>()
        JsonReader(raw.reader()).use { reader ->
            reader.setStrictness(Strictness.STRICT)
            reader.beginObject()
            while (reader.hasNext()) {
                val name = reader.nextName()
                require(name in allowed && names.add(name) && reader.peek() == JsonToken.BEGIN_ARRAY)
                reader.skipValue()
            }
            reader.endObject()
            require(names.isNotEmpty() && reader.peek() == JsonToken.END_DOCUMENT)
        }
    }

    /** The live scanner requires an all-or-retry response. The standalone
     * parser can still inspect individual rejected rows in recorded data. */
    internal fun complete(
        raw: String, protocol: ArchivistRequestProtocol, messageNumbers: Set<Long>?
    ): Parsed {
        val json = JSONObject(extractJsonObject(raw))
        val parsed = parseObject(json, protocol)
        try {
            checkEnvelope(raw, streams)
            require(parsed.dropped == 0)
            require(parsed.memories.all { draft ->
                !draft.unresolvedTargetReference && (draft.scope != "companion" ||
                    (draft.targetIds.size == 1 && draft.targetIds.single() == protocol.scene.companionId))
            })
            val covered = json.optJSONArray("already_covered")
            require(parsed.alreadyCovered.size == (covered?.length() ?: 0))
            parsed.alreadyCovered.forEachIndexed { index, entry ->
                require(entry.memoryRef in protocol.memoryIdByAlias)
                require(entry.messages.size == covered!!.getJSONObject(index).getJSONArray("messages").length())
                require(messageNumbers == null || entry.messages.all { it in messageNumbers })
            }
            require(parsed.draftEdits.size == (json.optJSONArray("draft_edits")?.length() ?: 0))
            require(parsed.withdrawnDrafts.size == (json.optJSONArray("withdrawn_drafts")?.length() ?: 0))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // A malformed sibling must not make valid rows disappear on repair.
            if (json.keys().asSequence().any { (json.optJSONArray(it)?.length() ?: 0) > 0 }) {
                val validCoverage = parsed.alreadyCovered.filter { claim ->
                    claim.memoryRef in protocol.memoryIdByAlias &&
                        (messageNumbers == null || claim.messages.all { it in messageNumbers })
                }
                throw PartialResponse(parsed.copy(alreadyCovered = validCoverage),
                    json.optJSONArray("memories")?.length() ?: 0, json.optJSONArray("model_rules")?.length() ?: 0)
            }
            throw e
        }
        return parsed
    }

    /** Only held across one repair. Neither this object nor its rows leave the executor. */
    internal class PartialResponse(
        private val first: Parsed, private val memories: Int, private val rules: Int
    ) : IllegalArgumentException("Incomplete scanner response") {
        val counts = "memories=$memories, rules=$rules, rejected=${first.dropped}"

        fun preservedBy(next: Parsed): Boolean {
            if (next.memories.size < memories || next.rules.size < rules) return false
            if (next.memories.isEmpty() && next.rules.isEmpty() && next.draftEdits.isEmpty() &&
                next.withdrawnDrafts.isEmpty() && next.alreadyCovered.isEmpty()) return false
            return first.memories.all { original ->
                next.memories.any { repaired ->
                    original.content == repaired.content && original.scope == repaired.scope &&
                        (original.unresolvedTargetReference || original.targetIds == repaired.targetIds) &&
                        original.companionCategory == repaired.companionCategory &&
                        repaired.relatedExistingMemoryIds.containsAll(original.relatedExistingMemoryIds)
                }
            } && next.rules.containsAll(first.rules) &&
                next.draftEdits.containsAll(first.draftEdits) &&
                next.withdrawnDrafts.containsAll(first.withdrawnDrafts) &&
                next.alreadyCovered.containsAll(first.alreadyCovered)
        }
    }

    private fun parseObject(json: JSONObject, protocol: ArchivistRequestProtocol?): Parsed {
        var dropped = 0

        val memories = ArrayList<DraftMemory>()
        val memArray = json.optJSONArray("memories")
        if (memArray != null) {
            for (i in 0 until memArray.length()) {
                val o = memArray.optJSONObject(i)
                if (o == null) { dropped++; continue }
                val content = (o.opt("content") as? String)?.trim().orEmpty()
                val scope = o.optString("scope").trim().lowercase()
                // The Type suggestion is the stable id of a current Type, optional
                // and never a gate: an absent or unrecognized id becomes No Type at
                // filing — it does not drop the proposal. Unsupported legacy fields
                // (a free-text "type"/"kind", "provenance", "card", ...) are simply
                // ignored, never parsed.
                val typeIdSuggestion = o.optString("type_id").trim().ifEmpty { null }
                if (content.isEmpty() || scope !in SCOPES) {
                    dropped++; continue
                }
                if (memories.size >= MAX_MEMORIES_PER_CONVERSATION) { dropped++; continue }
                val tags = readTags(o).orEmpty()

                val returnedTargetRefs = readRefs(
                    o, "target_refs", "target_ref", MAX_TARGET_REFS_PER_MEMORY
                )
                val resolvedTargets = ArrayList<String>()
                var unresolvedTarget = false
                if (protocol != null) {
                    val roleplayScope = org.teslasoft.assistant.preferences.memory.MemoryTargetRules.isRoleplayScope(scope)
                    for (ref in returnedTargetRefs) {
                        if (roleplayScope && org.teslasoft.assistant.preferences.memory.MemoryTargetRules.isUnlinkedToken(ref)) {
                            continue
                        }
                        val target = protocol.targetByAlias[ref]
                        if (target == null || target.kind != scope) {
                            unresolvedTarget = true
                        } else if (target.stableId !in resolvedTargets) {
                            resolvedTargets.add(target.stableId)
                        }
                    }
                    // Preserve the established Companion behavior without a
                    // name guess: when this request supplied exactly the
                    // stamped companion target, companion scope resolves to
                    // that stable id even if the model omitted the optional
                    // array. No other named scope receives an implicit target.
                    if (scope == "companion" && returnedTargetRefs.isEmpty()) {
                        protocol.targets.singleOrNull {
                            it.target.kind == "companion" &&
                                it.target.stableId == protocol.scene.companionId
                        }?.target?.stableId?.let { resolvedTargets.add(it) }
                    }
                }
                val legacyTargetName = o.optString("target").trim().ifEmpty { null }
                if (protocol != null && legacyTargetName != null && returnedTargetRefs.isEmpty()) {
                    // Explicit "unlinked" on a roleplay scope is an allowed unlinked draft;
                    // any other display name is untrusted data, not a stable reference.
                    val explicitUnlinked = org.teslasoft.assistant.preferences.memory.MemoryTargetRules.isRoleplayScope(scope) &&
                        org.teslasoft.assistant.preferences.memory.MemoryTargetRules.isUnlinkedToken(legacyTargetName)
                    if (!explicitUnlinked) unresolvedTarget = true
                }

                val relatedIds = ArrayList<String>()
                if (protocol != null) {
                    for (ref in readRefs(
                        o, "related_existing_memory_refs", "related_existing_memory_ref",
                        MAX_RELATED_MEMORY_REFS
                    )) {
                        protocol.memoryIdByAlias[ref]?.let { id ->
                            if (id !in relatedIds) relatedIds.add(id)
                        }
                    }
                }
                memories.add(
                    DraftMemory(
                        content = content,
                        scope = scope,
                        typeIdSuggestion = typeIdSuggestion,
                        companionCategory = if (scope == "companion" && o.optString("companion_category") == "profile") "profile" else "history",
                        tags = tags,
                        targetName = legacyTargetName,
                        targetIds = resolvedTargets,
                        relatedExistingMemoryIds = relatedIds,
                        unresolvedTargetReference = unresolvedTarget,
                        citedMessages = citations(o),
                        scene = protocol?.scene
                    )
                )
            }
        }

        val rules = ArrayList<DraftRule>()
        val ruleArray = json.optJSONArray("model_rules")
        if (ruleArray != null) {
            for (i in 0 until ruleArray.length()) {
                val o = ruleArray.optJSONObject(i)
                val text = (o?.opt("text") as? String)?.trim().orEmpty()
                if (text.isEmpty()) { dropped++; continue }
                if (rules.size >= MAX_RULES_PER_CONVERSATION) { dropped++; continue }
                rules.add(DraftRule(text))
            }
        }

        val operations = readDraftOperations(json)
        return Parsed(memories, rules, dropped, operations.first, operations.second, readCovered(json))
    }

    /** The "already_covered" entries: each needs a memory reference and at
     *  least one whole, positive message number. */
    private fun readCovered(json: JSONObject): List<RawCovered> {
        val arr = json.optJSONArray("already_covered") ?: return emptyList()
        val out = ArrayList<RawCovered>()
        for (i in 0 until arr.length()) {
            if (out.size >= MAX_COVERED_PER_RESPONSE) break
            val o = arr.optJSONObject(i) ?: continue
            val ref = o.optString("memory_ref").trim()
            if (ref.isEmpty()) continue
            val numbers = LinkedHashSet<Long>()
            o.optJSONArray("messages")?.let { m ->
                for (k in 0 until m.length()) {
                    val n = when (val v = m.opt(k)) {
                        is Number -> v.toDouble().takeIf { it == Math.floor(it) }?.toLong()
                        is String -> v.trim().toLongOrNull()
                        else -> null
                    }
                    if (n != null && n > 0) numbers.add(n)
                }
            }
            if (numbers.isNotEmpty()) out.add(RawCovered(numbers.toList(), ref))
        }
        return out
    }

    /**
     * The working-draft operations of a targeted draft-edit repair response
     * (Stage 6B.1): only "draft_edits" and "withdrawn_drafts" are read.
     * Throws when the response holds no JSON object.
     */
    fun parseDraftOperations(raw: String): Pair<List<RawDraftEdit>, List<String>> =
        readDraftOperations(JSONObject(extractJsonObject(raw)))

    // An invalid citation invalidates the support, never the proposed memory.
    private fun citations(row: JSONObject): List<Long> {
        val numbers = row.optJSONArray("messages") ?: return emptyList()
        if (numbers.length() !in 1..WorkingDrafts.MAX_SOURCES_PER_DRAFT) return emptyList()
        return List(numbers.length()) { index ->
            when (val number = numbers.opt(index)) {
                is Int -> number.toLong()
                is Long -> number
                else -> return emptyList()
            }
        }.distinct()
    }

    private fun readDraftOperations(json: JSONObject): Pair<List<RawDraftEdit>, List<String>> {
        val edits = ArrayList<RawDraftEdit>()
        json.optJSONArray("draft_edits")?.let { arr ->
            for (i in 0 until arr.length()) {
                if (edits.size >= MAX_DRAFT_EDITS_PER_RESPONSE) break
                val o = arr.optJSONObject(i) ?: continue
                // Every named reference is kept: a combination is checked
                // whole, never cut down to a different operation.
                val refs = readRefs(o, "replaces", "replace", Int.MAX_VALUE)
                edits.add(
                    RawDraftEdit(
                        refs = refs,
                        content = (o.opt("content") as? String)?.trim().orEmpty(),
                        // A copied example's blank Type or empty tags never
                        // clear what the draft already has.
                        typeId = o.optString("type_id").trim().ifEmpty { null }?.takeIf { it != "null" },
                        tags = readTags(o)?.takeIf { it.isNotEmpty() },
                        citedMessages = citations(o)
                    )
                )
            }
        }
        val withdrawn = ArrayList<String>()
        json.optJSONArray("withdrawn_drafts")?.let { arr ->
            for (i in 0 until arr.length()) {
                if (withdrawn.size >= MAX_DRAFT_EDITS_PER_RESPONSE) break
                val ref = arr.optString(i).trim()
                if (ref.isNotEmpty() && ref !in withdrawn) withdrawn.add(ref)
            }
        }
        return edits to withdrawn
    }

    /** A proposal's tags, trimmed, de-duplicated and bounded; null when the
     *  object has no "tags" field. */
    private fun readTags(o: JSONObject): List<String>? {
        val arr = o.optJSONArray("tags") ?: return null
        val tags = ArrayList<String>()
        for (t in 0 until arr.length()) {
            val tag = arr.optString(t).trim()
            if (tag.isNotEmpty() && tag.length <= 64 &&
                tags.none { it.equals(tag, ignoreCase = true) } &&
                tags.size < MAX_TAGS_PER_MEMORY
            ) tags.add(tag)
        }
        return tags
    }

    private fun readRefs(
        o: JSONObject,
        arrayKey: String,
        singleKey: String,
        limit: Int
    ): List<String> {
        val out = ArrayList<String>()
        o.optJSONArray(arrayKey)?.let { arr ->
            for (i in 0 until arr.length()) {
                val ref = arr.optString(i).trim()
                if (ref.isNotEmpty() && ref !in out && out.size < limit) out.add(ref)
            }
        }
        if (out.size < limit) {
            val single = o.optString(singleKey).trim()
            if (single.isNotEmpty() && single !in out) out.add(single)
        }
        return out
    }

    /**
     * Parse one model response in the Lorebook Memories analysis type (Step
     * 1.7). Only lore book entries come through. An entry missing content OR
     * every trigger keyword is DROPPED and counted — a lore book entry with no
     * trigger could never fire, so it is never coerced into a keywordless
     * entry. Same gate philosophy as [parse].
     */
    fun parseLore(raw: String): ParsedLore {
        val json = JSONObject(extractJsonObject(raw))
        var dropped = 0
        val entries = ArrayList<DraftLoreEntry>()
        val arr = json.optJSONArray("entries")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i)
                if (o == null) { dropped++; continue }
                val content = o.optString("content").trim()
                if (content.isEmpty()) { dropped++; continue }
                val triggers = ArrayList<String>()
                o.optJSONArray("triggers")?.let { t ->
                    for (k in 0 until t.length()) {
                        val kw = t.optString(k).trim()
                        if (kw.isNotEmpty() && kw.length <= 128 &&
                            triggers.none { it.equals(kw, ignoreCase = true) } &&
                            triggers.size < MAX_TRIGGERS_PER_ENTRY
                        ) triggers.add(kw)
                    }
                }
                // A lore book entry with no trigger keyword can never fire —
                // reject it rather than file a dead entry.
                if (triggers.isEmpty()) { dropped++; continue }
                if (entries.size >= MAX_LORE_ENTRIES_PER_CONVERSATION) { dropped++; continue }
                entries.add(DraftLoreEntry(content, triggers))
            }
        }
        return ParsedLore(entries, dropped)
    }

    /** Models often wrap JSON in prose or a markdown fence; take the outermost
     *  object. Throws (caller catches per conversation) when there is none. */
    private fun extractJsonObject(raw: String): String = ReferencedEdits.jsonObjectIn(raw)
}
