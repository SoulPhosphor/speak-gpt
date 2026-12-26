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

package org.teslasoft.assistant.preferences.memory

/**
 * In-memory model of the companion memory store (schema v1.11).
 *
 * These classes mirror the SQLite shape in `Memory System/sqlite_table_plan.md`:
 * fields the tables store as JSON text columns are kept here as raw JSON
 * strings (arrays/objects in schema shape), NOT expanded into nested classes —
 * the store persists them verbatim and only later phases (enforcer, Archivist)
 * reach inside them. Keeping them opaque here means the codec, the store, and
 * the export format can never drift apart on fields the app doesn't yet
 * interpret. No Android imports: this file and MemorySeedCodec are pure Kotlin
 * so the JSON round-trip is unit-testable on the JVM.
 */

data class OwnerProfile(
    val portrait: String,
    val standingContext: String?,
    val updatedAt: String?
)

data class NameHistoryEntry(
    val name: String,
    val effectiveFrom: String,
    val effectiveUntil: String?
)

data class CompanionRecord(
    val companionId: String,
    val currentName: String,
    val essence: String,
    val relationshipNotes: String?,
    val memoryParticipation: String,      // full | global_only | none
    val hardLimitsJson: String,           // JSON array of strings
    val appCharacterId: String?,          // the persona's STABLE id (survives rename); may dangle after persona delete
    val mirrorText: String?,              // one-way app -> store snapshot for drift detection
    val mirrorSyncedAt: String?,
    val modelAdaptationsJson: String,     // JSON array of {model_tag, notes}
    val createdAt: String,
    val status: String,                   // draft | active | resting | retired
    val nameHistory: List<NameHistoryEntry>,
    /** 'user' (default), 'seed' (bundled/example template), 'archivist' (future
     *  proposals). Machine-readable record source — 'seed' is gated out of
     *  retrieval and targeted by the purge (seed-safety audit, July 2026). */
    val origin: String = "user"
)

data class EntityRecord(
    val entityId: String,
    val kind: String,
    val name: String,
    val aliasesJson: String,              // JSON array of strings
    val summary: String,
    val status: String?,
    val importance: Int,
    val lastTouched: String?,
    val origin: String = "user"
)

data class WorldRecord(
    val worldId: String,
    val name: String,
    // `premise` and `rules` are DORMANT pre-card columns (owner ruling July 7
    // 2026, spec §8a: the new cards never show, map, or migrate the old
    // free-text blocks). The world core (spec §6c, Zone 1) lives in the
    // fresh v7/v8 columns below: cosmology + premiseVibe + magicRules.
    val premise: String,
    val rules: String?,
    val cosmology: String? = null,
    val premiseVibe: String? = null,
    val magicRules: String? = null,
    val companionIdsJson: String,         // JSON array of companion ids
    val status: String,                   // active | dormant | ended | archived (v7)
    val createdAt: String?
)

data class UserPersonaRecord(
    val personaId: String,
    val name: String,
    val presentation: String,
    val status: String,                   // active | archived
    val createdAt: String?,
    // Profile Images (DB v15): bare hash of the assigned image, or null for
    // none. The catalog/files live in profile_images.db; this only references.
    val imageRef: String? = null,
    // v16: the user-authored one-liner shown as the My Personas list-row
    // subtitle. null/blank means the row shows no subtitle.
    val shortDescription: String? = null,
    // v32: the name shown beside the user's chat messages while this Glamour
    // is active. null/blank means the Default Displayed Username applies.
    val displayName: String? = null,
    // v32: this Glamour's chat-name style overrides (Name Style screen). Each
    // is null to inherit the default user name style; see ChatNameStyle.
    val nameFontId: String? = null,
    val nameSizeSp: Int? = null,
    val nameFontStyle: String? = null
)

data class RoleplayCharacterRecord(
    val roleplayCharacterId: String,
    val name: String,
    val playedBy: String,                 // 'user' or a companion_id
    val description: String,              // pre-3.6 free-text definition (kept; the card fields below supersede it)
    val arc: String?,                     // Archivist-maintained story-so-far
    val worldsPlayedJson: String,         // JSON array of world ids
    val status: String,                   // active | archived
    val createdAt: String?,
    // User RP-character card Zone 1 (roleplay_cards_and_tags_spec §6a, DB v7):
    // the always-injected core. Multi-line, no length caps (spec §6 ruling).
    val species: String? = null,
    val charClass: String? = null,        // column `char_class`; UI label "Class"
    val corePersonality: String? = null,
    val physicalDescription: String? = null,
    val goalsDrives: String? = null,
    // Profile Images (DB v15): bare hash of the assigned image, or null for
    // none. The catalog/files live in profile_images.db; this only references.
    val imageRef: String? = null,
    // v32: this character's chat-name style overrides (Name Style screen).
    // Each is null to inherit the default user name style; see ChatNameStyle.
    val nameFontId: String? = null,
    val nameSizeSp: Int? = null,
    val nameFontStyle: String? = null
)

/**
 * A campaign: one roleplay continuity (playthrough) inside a world. The same
 * world can host several campaigns and the same character can live several
 * separate existences in it, so a campaign is the continuity bucket that keeps
 * their game-state facts from bleeding together (integration plan 📌 amendment).
 * `storySoFar` is Archivist-maintained (proposal-bound, like a roleplay arc).
 */
data class CampaignRecord(
    val campaignId: String,
    val name: String,                     // the user-facing continuity name
    val worldId: String?,
    val roleplayCharacterId: String?,     // the user's character in this campaign
    val companionId: String?,             // the DM/GM companion running it
    val status: String,                   // active | paused | ended | archived
    val storySoFar: String?,              // pre-3.6 free-text summary (kept; the Plot Ledger card section supersedes it)
    val createdAt: String?,
    // Campaign card Zone 1 (roleplay_cards_and_tags_spec §6d, DB v7): "the
    // bookmark" — Quest Anchor (main objective + optional side-objective
    // lines, one multi-line field) and Active Scene (location + condition).
    // User-maintained, session-end updates only (no-mid-conversation-writes
    // law); never written by any automatic process.
    val questAnchor: String? = null,
    val activeScene: String? = null,
    /** Linked party members (spec §4: campaigns LINK party members — join,
     *  not ownership). Backed by campaign_party_members; carried on the
     *  record for export/import only. [MemoryStore.upsertCampaign] does NOT
     *  write this list (so pre-3.6 save paths can't wipe links) — use the
     *  dedicated link/unlink methods. */
    val partyMemberIds: List<String> = emptyList()
)

/**
 * A project (owner_approved_rules §4): a plain user-defined named bucket a
 * memory can be scoped to. Nothing more elaborate — name it, rename it,
 * archive it.
 */
data class ProjectRecord(
    val projectId: String,
    val name: String,
    val status: String,                   // active | archived
    val createdAt: String?,
    val updatedAt: String?
)

/* -------------------------------------------------------------------------
 * Roleplay cards + tags (Stage 3.6a, roleplay_cards_and_tags_spec.md).
 * Card content lives in card-owned tables, NEVER in memories rows; retrieval
 * over it is trigger-matched, never embedded (the embeddings index stays
 * memories-only). Nothing here ships pre-populated — fresh means empty.
 * ------------------------------------------------------------------------- */

/** Card types that own Zone 2 entries and can carry roleplay tags. */
object CardType {
    const val RP_CHARACTER = "rp_character"   // user roleplay character (spec §6a)
    const val PARTY_MEMBER = "party_member"   // NPC party member (spec §6b)
    const val WORLD = "world"                 // spec §6c
    const val CAMPAIGN = "campaign"           // spec §6d
}

/**
 * Canonical Zone 2 section keys (roleplay_cards_and_tags_spec §6). These are
 * storage keys, not labels — the user-facing section names come from
 * strings.xml in the card editors (3.6b) and must match the spec word for
 * word. Section names are the trigger units; the world card's GROUP headers
 * (Geography, Species & Culture, History & Lore, Organized Groups,
 * Religions & Pantheons, Notable NPCs) are visual organization only and are
 * mapped in UI code, never stored and never triggering (owner ruling §6c).
 */
object CardSections {
    // User RP-character + NPC party-member cards (§6a/§6b — same six).
    const val ABILITIES = "abilities"                    // Type: innate|trained|class_feature|spell|other
    const val INVENTORY = "inventory"                    // Type: mundane|magical|quest|weapon|armor|other; quantity required
    const val RELATIONSHIPS = "relationships"            // Relationship: ally|enemy|family|mentor|rival|member|other
    const val TRAITS = "traits"                          // Type: fear|like|dislike; name is the trigger word
    const val BACKSTORY = "backstory"                    // Title (required) + Description (required)
    const val LANGUAGES = "languages"

    // World card (§6c). Geography is parent-chained: settlements carry a
    // region parent, points of interest a settlement-or-region parent.
    const val REGIONS = "regions"
    const val SETTLEMENTS = "settlements"
    const val POINTS_OF_INTEREST = "points_of_interest"
    const val RACES_SPECIES = "races_species"
    const val LANGUAGES_SCRIPTS = "languages_scripts"
    const val HISTORICAL_EVENTS = "historical_events"
    const val ARCANE_KNOWLEDGE = "arcane_knowledge"
    const val ORGANIZATIONS_GUILDS = "organizations_guilds"
    const val BANDS_THREATS = "bands_threats"
    const val DEITIES = "deities"
    const val FAITHS = "faiths"
    const val SACRED_ARTIFACTS = "sacred_artifacts"
    const val HISTORICAL_FIGURES = "historical_figures"
    const val AUTHORITY_FIGURES = "authority_figures"
    const val SERVICE_NPCS = "service_npcs"
    const val ALLIES = "allies"
    const val ANTAGONISTS = "antagonists"

    // Campaign card (§6d).
    const val CAMPAIGN_CAST = "campaign_cast"            // overlay (worldEntryId set) or campaign-native
    const val CAMPAIGN_LOCATIONS = "campaign_locations"  // scene-state overlays over world geography
    const val PLOT_LEDGER = "plot_ledger"                // title is the trigger; recency-boosted
    const val RELIQUARY = "reliquary"                    // plot items: holder + narrative significance
    const val NOTES = "notes"                            // freeform don't-forget entries

    val CHARACTER_SECTIONS = listOf(ABILITIES, INVENTORY, RELATIONSHIPS, TRAITS, BACKSTORY, LANGUAGES)
    val WORLD_SECTIONS = listOf(
        REGIONS, SETTLEMENTS, POINTS_OF_INTEREST, RACES_SPECIES, LANGUAGES_SCRIPTS,
        HISTORICAL_EVENTS, ARCANE_KNOWLEDGE, ORGANIZATIONS_GUILDS, BANDS_THREATS,
        DEITIES, FAITHS, SACRED_ARTIFACTS, HISTORICAL_FIGURES, AUTHORITY_FIGURES,
        SERVICE_NPCS, ALLIES, ANTAGONISTS
    )
    val CAMPAIGN_SECTIONS = listOf(CAMPAIGN_CAST, CAMPAIGN_LOCATIONS, PLOT_LEDGER, RELIQUARY, NOTES)

    fun sectionsFor(cardType: String): List<String> = when (cardType) {
        CardType.RP_CHARACTER, CardType.PARTY_MEMBER -> CHARACTER_SECTIONS
        CardType.WORLD -> WORLD_SECTIONS
        CardType.CAMPAIGN -> CAMPAIGN_SECTIONS
        else -> emptyList()
    }
}

/**
 * An NPC party member (spec §4/§6b): a top-level roster card, linked into
 * campaigns via campaign_party_members (join, not ownership — an NPC travels
 * between campaigns without rebuild). Structurally the user character card
 * plus Speech Style and the four-state fiction Status; leanness is the
 * user's choice, never a cap. `status` gates Zone 1 injection (3.6d):
 * alive/incapacitated inject the full core, dead/enemy drop to the generated
 * campaign roster line. Death is a status change, NEVER a delete (§4).
 * `archived` is the separate card-lifecycle flag for the §5 Archive section.
 */
data class PartyMemberRecord(
    val partyMemberId: String,
    val name: String,
    val species: String? = null,
    val charClass: String? = null,
    val corePersonality: String? = null,
    val physicalDescription: String? = null,
    val goalsDrives: String? = null,
    val speechStyle: String? = null,      // NPC-only Zone 1 field; empty = nothing injected
    val status: String = "alive",         // alive | incapacitated | dead | enemy
    val archived: Boolean = false,
    val createdAt: String,
    val updatedAt: String? = null
)

/**
 * One Zone 2 card entry (spec §6): a named, individually-retrievable row in
 * a card's section. One polymorphic table serves all four card types — the
 * retrieval machinery is section-agnostic (named entries in containers).
 * Only the columns a section defines are used; the rest stay null:
 *  - entryKind: the per-section Type/Relationship dropdown value (§6a/§6b)
 *  - quantity: Inventory only (required there, enforced in the editor)
 *  - parentEntryId: geography parent chain (§6c) — a settlement's region, a
 *    point of interest's settlement-or-region
 *  - worldEntryId: campaign overlay link (§6d) — cast/location entries that
 *    overlay a world card entry (the world holds the timeless definition,
 *    the campaign holds what this story did to it)
 *  - partyMemberId: the §6c promotion pointer — a world NPC entry that
 *    graduated to a party-member card points at it and stays lightweight
 *    lore (the card is the source of truth, never two competing versions)
 *  - holder / significance: Reliquary (§6d)
 *  - castIdentity / castDisposition / castStatus: Campaign Cast (§6d) —
 *    identity is the one-phrase line on campaign-native NPCs
 *  - locationCondition / locationChanges: Campaign Locations (§6d)
 * The reference columns are deliberately soft (no FK): §5 rules that
 * surviving references to a gone card render "(archived card)" /
 * "(deleted card)" instead of vanishing, so a dangling id plus its
 * deleted_ids tombstone is the intended representation, not corruption.
 */
data class CardEntryRecord(
    val entryId: String,
    val cardType: String,                 // CardType value
    val cardId: String,
    val section: String,                  // CardSections key
    val name: String,                     // the entry name/title — the trigger word
    val description: String? = null,
    val entryKind: String? = null,
    val quantity: Int? = null,
    val parentEntryId: String? = null,
    val worldEntryId: String? = null,
    val partyMemberId: String? = null,
    val holder: String? = null,
    val significance: String? = null,
    val castIdentity: String? = null,
    val castDisposition: String? = null,
    val castStatus: String? = null,
    val locationCondition: String? = null,
    val locationChanges: String? = null,
    val createdAt: String,
    val updatedAt: String? = null
)

/** Roleplay tag-link target types (spec §3): the polymorphic link table
 *  reaches card entries, whole cards, and roleplay-scoped memories. */
object RpTagTargetType {
    const val CARD_ENTRY = "card_entry"
    const val RP_CHARACTER = CardType.RP_CHARACTER
    const val PARTY_MEMBER = CardType.PARTY_MEMBER
    const val WORLD = CardType.WORLD
    const val CAMPAIGN = CardType.CAMPAIGN
    const val MEMORY = "memory"

    val ALL = setOf(CARD_ENTRY, RP_CHARACTER, PARTY_MEMBER, WORLD, CAMPAIGN, MEMORY)
}

/**
 * A roleplay-realm tag (spec §3): ONE shared pool across the whole roleplay
 * module, and ONLY the roleplay module — the REALM WALL is structural.
 * Real-life memory tags live in memories.tags_json and never enter these
 * tables; identical words on the two sides never link. `autoTrigger` is the
 * per-tag switch (default ON): OFF turns the tag browse/organize-only —
 * message-text matching stops, but the human tag view, the "connected to:"
 * line and one-hop pull-along all keep working (owner ruling July 7). The
 * app NEVER auto-flips it. No starter tags ship, ever.
 */
data class RpTagRecord(
    val tagId: String,
    val name: String,
    val autoTrigger: Boolean = true,
    val createdAt: String? = null,
    /** (targetType, targetId) links — carried for export/import; live link
     *  edits go through the store's link/unlink methods. */
    val targets: List<Pair<String, String>> = emptyList()
)

/* -------------------------------------------------------------------------
 * Model rules (owner_approved_rules §11, Revision 6): user-written patches
 * for a specific AI model's habits. New targets use the stable endpoint id +
 * exact model id returned by that endpoint. [modelStringsJson] remains only
 * for conservatively preserved legacy fuzzy targets; the editor exposes them
 * so the user can replace them instead of silently guessing. Tags organize
 * rules for the human
 * (tap a tag → every rule that carries it), a separate pool that never
 * decides what injects — the endpoint/model targets do that. Injection is automatic
 * and ON by default; a global default + per-chat toggle gate it. A rule with
 * status='draft' is a Phase 6 Archivist suggestion awaiting review.
 * ------------------------------------------------------------------------- */

data class ModelRuleRecord(
    val ruleId: String,
    val text: String,
    /** JSON array of pre-Revision-6 fuzzy model strings. New rules never add
     *  values here; unresolved old values stay visible and editable. */
    val modelStringsJson: String,
    val status: String,                   // draft | active (drafts arrive with Phase 6 filing)
    /** The model string of the chat a draft was filed from (Phase 6). It is a
     *  review hint only; the user chooses an exact endpoint/model target on
     *  accept. Null for hand-written rules. */
    val sourceModelString: String? = null,
    val createdAt: String,
    val updatedAt: String? = null,
    /** JSON array of exact endpoint/model identities (see ModelIdentityCodec). */
    val modelTargetsJson: String = "[]"
)

/** Result of removing unavailable exact targets without breaking multi-model rules. */
data class ModelRuleTargetRemoval(
    val removedTargets: Int,
    val updatedRules: Int,
    val deletedRules: Int
)

/** A model-rule tag — a plain organizing label, no colors. Its own pool,
 *  distinct from memory tags and the roleplay tag realm. */
data class ModelRuleTagRecord(
    val tagId: String,
    val name: String,
    val createdAt: String
)

/** rule ↔ tag link, carried in backups so tagging survives export/import. */
data class ModelRuleTagLink(
    val ruleId: String,
    val tagId: String
)

data class ChangeLogEntry(
    val at: String,
    val actor: String,                    // user | archivist | companion | system
    val action: String,
    val note: String?,
    val priorStateJson: String?           // device-local undo snapshot; not exported
)

/**
 * A user-owned Memory Type (canonical recovery plan §5, Phase 1). Types are a
 * human-owned category system with a stable internal id, so a rename edits
 * only [name] and every associated memory reflects it without rewriting the
 * memory rows. The five starter Types ship seeded ([MemoryTypeMigration]);
 * the user may add, rename, or delete their own. A memory carries zero or one
 * Type via [MemoryRecord.typeId]; No Type is a valid state.
 */
data class MemoryTypeRecord(
    val typeId: String,
    val name: String,
    val createdAt: String
)

/** Owners stay in memory_companions. A reader never becomes an owner. */
data class CompanionSharing(
    val category: String = "history",
    val audience: String = "private",
    val readers: List<String> = emptyList()
) {
    fun normalized() = CompanionSharing(
        if (category == "profile") "profile" else "history",
        audience.takeIf { it == "selected" || it == "all" } ?: "private",
        if (audience == "selected") readers.filter { it.isNotBlank() }.distinct().sorted() else emptyList()
    )
}

data class MemoryRecord(
    val memoryId: String,
    // Primary scope category (owner_approved_rules §1/§2): global | real_life |
    // companion | project | world | campaign | rp_character. Targets ride the
    // link columns below (companion via memory_companions).
    val scope: String,
    // The user-owned Type id ([typeId], below) is the sole Type authority
    // (§5). Legacy kind values are translated to Type at import. Optional
    // user-owned browser titles are stored independently from retrieval.
    val content: String,
    val embeddingText: String?,
    val tagsJson: String,                 // JSON array of strings
    val importance: Int,
    /** Named target scopes are multi-select (owner_approved_rules §2): a memory
     *  may belong to several worlds/campaigns/RP characters/projects at once
     *  (join-table backed, like [companionIds]). Retrieval eligibility reads
     *  these join tables too (Stage 3.1); the store still mirrors the first of
     *  each into the legacy single columns for the teardown paths — that
     *  mirror is internal and not exposed. */
    val worldIds: List<String>,
    val roleplayCharacterIds: List<String>,
    val campaignIds: List<String>,
    val projectIds: List<String>,
    val protectionJson: String?,          // schema protection object, verbatim
    val modeHintsJson: String,            // JSON array of mode ids
    val createdAt: String,
    val updatedAt: String?,
    val status: String,                   // draft | active | archived | superseded
    val supersedes: String?,
    val companionIds: List<String>,       // memory_companions join rows
    val entityRefs: List<String>,         // memory_entities join rows
    val changeLog: List<ChangeLogEntry>,
    val origin: String = "user",
    val suggestedCardType: String? = null,
    val suggestedCardId: String? = null,
    val suggestedSection: String? = null,
    val typeId: String? = null,
    /** Optional user-written browser label; not part of retrieval. */
    val title: String = "",
    /** Optional user-written note on how the AI should treat this memory
     *  (owner decision, November 10 2026). Sent with the memory; never part
     *  of search. Empty = no vibe. */
    val vibe: String = "",
    /** Where the memory came from (development plan M.3). Filled only by
     *  [MemoryStore.exportData] and backup parsing so sources ride the memory
     *  backup; ordinary reads load them separately with
     *  [MemoryStore.memorySources]. Never sent to a model or embedded. */
    val sources: List<MemorySource> = emptyList(),
    val sharing: CompanionSharing = CompanionSharing(),
    val importantDate: MemoryDate? = null
)

data class ModeRecord(
    val modeId: String,
    val name: String,
    val purpose: String?,
    val signalsJson: String,              // JSON array
    val respondJson: String,              // JSON array
    val avoidJson: String,                // JSON array
    val transitionNote: String?,
    val overridesJson: String,            // JSON array of mode ids
    val scope: String,                    // 'global' or 'companion'
    val companionIdsJson: String,         // JSON array
    val origin: String = "user"
)

data class DirectiveRecord(
    val directiveId: String,
    val text: String,
    val rationale: String?,
    val appliesToJson: String,            // JSON array; empty = all companions
    val priority: Int,
    val origin: String = "user"
)

data class ArchivistSettingsRecord(
    val runTrigger: String,               // schema calls this 'trigger' (SQL keyword)
    val harvestGenerosity: String,
    val autonomyJson: String,             // JSON object of category -> auto|propose
    val notes: String?
)

/**
 * Memory Handling Preferences (memory plan Phase 2, D.12, D44). One stored
 * row in `memory_handling_preferences`; a store without that row uses
 * [DEFAULT]. The setting travels with every memory backup.
 */
data class MemoryHandlingPreferences(
    /** Delete moves an in-use memory to Archived instead of removing it
     *  permanently (D44, Owner 2026-11-17: on by default). */
    val deleteMovesToArchived: Boolean,
    val dateReminders: Boolean = true
) {
    companion object {
        val DEFAULT = MemoryHandlingPreferences(deleteMovesToArchived = true)
    }
}

data class ProposalRecord(
    val proposalId: String,
    val targetType: String,
    val targetId: String?,
    val summary: String,
    val proposedChangeJson: String?,      // schema 'proposed_change', any shape, verbatim
    val rationale: String?,
    val status: String,                   // pending | accepted | rejected
    val createdAt: String,
    val resolvedAt: String?
)

/**
 * One Archivist analysis run (Phase 6, DB v11) — the storage behind the
 * Memory Assistant's "Recent Memory Analysis" list
 * (`Memory System/memory_assistant_design.md` §4). Device-local operational
 * history, like embeddings: never exported, no tombstones. transcript ids are
 * kept so a run can be re-fed by Rerun; memory ids so "deleted since this
 * run" can be computed against the current store.
 */
data class ArchivistRunRecord(
    val runId: String,
    val startedAt: String,
    val finishedAt: String?,
    /** running | complete | failed. 'running' (DB v17) IS the durable
     *  active-run record (counterplan §4(a)): it is written when a run
     *  starts, marks the one API run allowed to be live, and is what the
     *  startup/next-run reconcile finalizes as interrupted when the process
     *  died mid-run. Never shown in the Recent Memory Analysis list. */
    val status: String,
    val chatIdsJson: String,              // JSON array: chat ids analyzed
    val transcriptIdsJson: String,        // JSON array: transcript rows fed
    val memoryIdsJson: String,            // JSON array: draft memory ids created
    val ruleIdsJson: String,              // JSON array: model-rule draft ids created
    val foundCount: Int,
    val failedChatIdsJson: String,        // JSON array: chats whose analysis failed (stay pending)
    val error: String?,
    /** Display outcome for the Recent Memory Analysis row (DB v12,
     *  archivist_status_wording_spec.md): completed | full_failed |
     *  partial_failed | nothing | no_new | interrupted. Null on legacy rows —
     *  derived from counts then. */
    val outcome: String? = null,
    /** Dominant [ArchivistFailure] key when the run (fully or partially)
     *  failed; picks the on-screen reason sentence. */
    val failureReason: String? = null,
    /** Which transport owns the run (DB v17): 'api' today. Reserved so a
     *  future computer review package can claim rows under its own record —
     *  the startup reconcile auto-releases only dead 'api' claims
     *  (counterplan §4(a)); an exported package's claims wait for import,
     *  cancel, or replacement. */
    val transport: String = "api",
    /** Which analysis type produced this run (DB v19, Step 1.7): 'associative'
     *  (saved-memory drafts) or 'lorebook' (keyword-triggered lore book entry
     *  suggestions). Stored at run begin and preserved through progress,
     *  completion, failure, and process-death reconciliation so the Recent
     *  Memory Analysis list and Rerun use the run's OWN type, never whatever
     *  the picker currently shows. Legacy rows default to 'associative'. */
    val analysisType: String = "associative",
    /** Stage 6A: null while live or finished; "paused" (waits for the
     *  user's Resume) or "interrupted" (resumes after the next chat reply)
     *  while the run is suspended with its progress kept. */
    val suspended: String? = null,
    /** analyze | chat | rerun | rescan: how the run was started. */
    val runKind: String = "analyze",
    /** The last completed percentage, shown while the run is suspended. */
    val progressPercent: Int? = null,
    /** JSON array of the message ranges this run finished reading, each
     *  {"chat": id, "start": [anchors], "end": [anchors]}: what a Rerun
     *  reads again. Message UUIDs only, never text. */
    val sourceRangesJson: String = "[]"
)

/**
 * One pending Lorebook Memory suggestion (Step 1.7). A Memory Assistant run in
 * the "Lorebook Memories" analysis type proposes keyword-triggered lore book
 * entries — the [content] to inject and its [triggers] — which land here for
 * review in the Lorebooks Pending area. [assignedLorebookId] is the destination
 * book the user picks at review time (null until assigned); approval writes a
 * real LoreBookEntry into that book and consumes this row. [sourceChatId] is
 * the rename-safe provenance anchor used for rejection dedup, matching the
 * memory-draft path.
 */
data class LorebookSuggestionRecord(
    val suggestionId: String,
    val runId: String?,
    val content: String,
    val triggers: List<String>,
    val sourceChatId: String?,
    val sourceChatName: String?,
    val assignedLorebookId: String? = null,
    val createdAt: String
)

/**
 * A transcript row as it appears in a memory backup made before Stage 6A.
 * New backups never contain transcripts: the original chat is the only
 * source of conversation text. Rows read from an older backup are used only
 * by ScanSourceMigration to map earlier scan progress and message scope onto
 * the restored chats, then their text is deleted.
 */
data class TranscriptRecord(
    val transcriptId: String,
    val chatId: String?,
    val companionId: String?,             // nullable: chats can run with no persona selected
    val worldId: String?,
    val roleplayCharacterId: String?,
    val userPersonaId: String?,
    /** Typed scene context completed in DB v17 (counterplan §4(e)): campaign
     *  and project stamped at capture beside the existing world/character/
     *  persona columns. Null on rows captured before v17 and on backfilled
     *  history — never inferred after the fact. */
    val campaignId: String? = null,
    val projectId: String? = null,
    val source: String,                   // live | imported
    val startedAt: String?,
    val endedAt: String?,
    val content: String,
    val modelTag: String?,
    val quickSettingsJson: String?,
    val reviewStatus: String,             // pending | processed | excluded
    val processedAt: String?,
    /** Claim seal (DB v17, counterplan §4(a)): the run id that selected this
     *  row for analysis. A claimed row is frozen — new turns start a new row
     *  — and only the claiming run may mark it processed. Null = unclaimed.
     *  Device-local operational state, never exported. */
    val claimRunId: String? = null
)

/**
 * Stage-B durable eligibility state. There is exactly one row per captured
 * chat. [lastTranscriptId] is meaningful only together with [lastStartedAt];
 * the pair is the chronological bookmark. [skippedTranscriptIds] contains
 * terminal rows beyond an earlier pending gap, snapshotted during cutover (or
 * intentionally excluded later) so legacy transcript review columns never
 * regain runtime authority. [archivePaused] is the reversible Archive switch;
 * it blocks selection without moving the boundary or consuming waiting rows.
 */
data class AnalysisChatBookmark(
    val chatId: String,
    val lastStartedAt: String?,
    val lastTranscriptId: String?,
    val skippedTranscriptIds: List<String> = emptyList(),
    val archivePaused: Boolean = false,
    val updatedAt: String
)

/**
 * Stage 6A scan progress for one chat (memory development plan M.2): the
 * bookmark (high-water mark) as message UUID anchors, empty when nothing has
 * been scanned. [needsFullRescan] marks a chat whose earlier progress could
 * not be migrated; it is rescanned in full automatically (owner decision,
 * Stage 6A question 1). [claimRunId] is the run holding the chat.
 */
data class ScanChatProgress(
    val chatId: String,
    val bookmarkAnchors: List<String>,
    val needsFullRescan: Boolean = false,
    val claimRunId: String? = null,
    val updatedAt: String = ""
)

/** One frozen chat range inside a run: the messages after [startAnchors]
 *  up to and including [endAnchors], and the validated reading position
 *  ([org.teslasoft.assistant.preferences.memory.scan.ScanCheckpoint]). */
data class ScanRangeRecord(
    val rangeId: String,
    val runId: String,
    val chatId: String,
    val ordinal: Int,
    val kind: String,
    val startAnchors: List<String>,
    val endAnchors: List<String>,
    val checkpointJson: String? = null
) {
    companion object {
        const val KIND_SCAN = "scan"
        const val KIND_RERUN = "rerun"
    }
}

/** A chat the Memory Scanner Tool screen reports on. */
data class ScanReport(val chatId: String, val kind: String, val createdAt: String) {
    companion object {
        const val DAMAGE_REPAIRED = "damage_repaired"
        const val DAMAGE_NOT_REPAIRED = "damage_not_repaired"
        const val FULL_RESCAN_COMPLETED = "full_rescan_completed"
        const val FULL_RESCAN_FAILED = "full_rescan_failed"
    }
}

/** A row of the legacy transcript store, read only by the Stage 6A
 *  migration before its text is deleted. */
data class LegacyTranscript(
    val transcriptId: String,
    val chatId: String,
    val companionId: String?,
    val worldId: String?,
    val roleplayCharacterId: String?,
    val userPersonaId: String?,
    val campaignId: String?,
    val projectId: String?,
    val source: String,
    val startedAt: String?,
    val content: String,
    val claimRunId: String?,
    val reviewStatus: String = "pending"
)

/** One validated, encrypted, temporary output from an in-flight chat range.
 * It exists only so later chunks and interruption recovery have a truthful
 * candidate boundary; it is never exported or copied into a memory. */
data class StagedAnalysisCandidate(
    val stream: String,
    val targetType: String?,
    val targetId: String?,
    val candidateHash: String,
    val payloadJson: String
)

data class CommittedChatOutputs(
    val memoryIds: List<String>,
    val ruleIds: List<String>,
    val lorebookSuggestionIds: List<String>
)

data class MemoryHistoryLink(val newId: String, val oldId: String, val at: String, val recordsRetirement: Boolean = true)

data class MemoryStoreData(
    val schemaVersion: String,
    val ownerProfile: OwnerProfile?,
    val companions: List<CompanionRecord>,
    val entities: List<EntityRecord>,
    val memories: List<MemoryRecord>,
    val modes: List<ModeRecord>,
    val directives: List<DirectiveRecord>,
    val worlds: List<WorldRecord>,
    val userPersonas: List<UserPersonaRecord>,
    val roleplayCharacters: List<RoleplayCharacterRecord>,
    val archivistSettings: ArchivistSettingsRecord?,
    val proposals: List<ProposalRecord>,
    val retrievalPolicyJson: String?,     // whole retrieval_policy object, verbatim
    val transcripts: List<TranscriptRecord>,
    val campaigns: List<CampaignRecord> = emptyList(),
    val projects: List<ProjectRecord> = emptyList(),
    // Roleplay cards + tags (Stage 3.6a) — ride every backup so the
    // Reset-memories "save a backup first" path can never lose a card.
    val partyMembers: List<PartyMemberRecord> = emptyList(),
    val cardEntries: List<CardEntryRecord> = emptyList(),
    val rpTags: List<RpTagRecord> = emptyList(),
    // Model rules (rules §11 Revision 6) — user-authored, so they
    // ride every backup like everything else the user typed in.
    val modelRules: List<ModelRuleRecord> = emptyList(),
    val modelRuleTags: List<ModelRuleTagRecord> = emptyList(),
    val modelRuleTagLinks: List<ModelRuleTagLink> = emptyList(),
    // User-owned Memory Types (canonical recovery plan §5, Phase 1). Ride every
    // backup so a restore preserves the user's category system and each
    // memory's type_id resolves to a real Type after import. Absent in
    // pre-Phase-1 backups → the store keeps its seeded starter Types.
    val memoryTypes: List<MemoryTypeRecord> = emptyList(),
    // Stage-B bookmarks travel with transcript backups. Claims and frozen
    // ranges remain device-local, but the permanent reviewed boundary must
    // survive restore or already-terminal history would become eligible again.
    /** Legacy bookmarks from a backup made before Stage 6A: read only to
     *  migrate them, never written. */
    val analysisBookmarks: List<AnalysisChatBookmark> = emptyList(),
    /** Stage 6A bookmarks (message UUID anchors, no text). Temporary scan
     *  state (claims, ranges, working drafts) is never exported. */
    val scanProgress: List<ScanChatProgress> = emptyList(),
    // Memory Handling Preferences (memory plan Phase 2). Null when the store
    // has never saved them, or the backup predates them: the defaults apply.
    val memoryHandlingPreferences: MemoryHandlingPreferences? = null,
    val pendingReviews: List<PendingReview> = emptyList(),
    val memoryHistoryLinks: List<MemoryHistoryLink> = emptyList()
)

/**
 * The conversation context every retrieval is scoped to (Stage 3.1, rules
 * §1/§3/§4 rev 3). Built by the enforcer from the chat's Quick Settings
 * selections; consumed by [MemoryStore.activeMemoriesForScope] — the single
 * eligibility gate — so scope isolation stays enforced IN THE QUERY.
 *
 * The great split (law 1) is [isRoleplay]: ANY roleplay selection (world,
 * campaign, or RP character) puts the chat in fiction, where real-life and
 * project memories are blocked and companion memories need an explicit door
 * ([allowCompanionInRoleplay] — the narrator/GM match or the global toggle).
 */
data class RetrievalScope(
    /** The chat's active companion, already participation-filtered by the
     *  caller (null = no companion branch at all). */
    val companionId: String?,
    val worldId: String?,
    val campaignId: String?,
    val roleplayCharacterId: String?,
    val allowCompanionInRoleplay: Boolean = false
) {
    val isRoleplay: Boolean
        get() = worldId != null || campaignId != null || roleplayCharacterId != null

    companion object {
        /** Scope-less context (debug search, index tooling): ordinary chat,
         *  no companion — global + real-life + project memories only. */
        val NONE = RetrievalScope(null, null, null, null)
    }
}

/**
 * A memory as the librarian sees it: enough to embed, score, and render a
 * retrieval result, without loading joins/change-log the way [MemoryRecord]
 * does. `embeddingText` is an optional condensed hint that rides along in the
 * memory-doc-v2 retrieval documents; it never replaces the current content.
 */
data class RetrievableMemory(
    val memoryId: String,
    val scope: String,
    val content: String,
    val embeddingText: String?,
    val importance: Int,
    val createdAt: String,
    val worldId: String?,
    // Phase 4 (enforcer): a protected memory must be structurally inseparable
    // from its handling, so the retrieval row carries the protection object with
    // it — the assembler never has to re-query (and can therefore never "forget"
    // the HANDLE WITH CARE line).
    val protectionJson: String? = null,
    // The user-owned Type id is the SOLE Type authority: an Instruction-Type
    // memory (typeId == MemoryTypeMigration.INSTRUCTION_TYPE_ID) renders as a
    // handling rule (law 5). The legacy title/kind/provenance columns are
    // quarantined out of the runtime retrieval object entirely (Phase 2 review,
    // item R4) — they are never selected, so they cannot enter ranking,
    // assembly, matching, embedding text, or the prompt.
    val typeId: String? = null,
    val tagsJson: String = "[]",
    // Phase A (counterplan §5.5): freshness ranks by the last edit, not only
    // creation — a corrected memory must outrank its obsolete peers.
    val updatedAt: String? = null,
    /** The memory's vibe, sent with it to the AI. Never used for matching. */
    val vibe: String = "",
    val attribution: String = "",
    val importantDate: MemoryDate? = null
)

/**
 * The minimum a memory needs to be re-embedded for a Possible Match comparison
 * (Step 1.5). Archived and superseded memories carry NO stored vector (the
 * archive rule drops it when a memory leaves active), so the finder regenerates
 * one on demand from these fields — the same semantic document the active index
 * is built from — purely for comparison. Nothing here is ever persisted or made
 * eligible for chat retrieval.
 */
data class MemoryComparisonDoc(
    val memoryId: String,
    val content: String,
    val embeddingText: String?,
    val tagsJson: String
)

/** A scored retrieval hit for the debug view and (later) the enforcer packet. */
data class ScoredMemory(
    val memory: RetrievableMemory,
    val similarity: Float,
    val score: Float
)

/** Per-record-type added/skipped tallies from an import, for the user-facing summary. */
/**
 * One import case that genuinely needs the user's intent (MemoryIdImport cases
 * 4 and 5), captured as STRUCTURED data for a future resolution UI — never as
 * user-facing text here. The incoming record is persisted separately (the store
 * writes it to `import_conflicts`, keyed by [conflictId]); this row names the
 * pieces a UI would need to fetch and offer a choice between.
 */
data class ImportConflict(
    val conflictId: String,
    val kind: String,               // "version" (case 4) | "restore" (case 5)
    val existingMemoryId: String,   // the live-or-deleted memory already on record
    val incomingMemoryId: String    // the incoming record's original id
)

/**
 * A cross-reference (a supersedes pointer, a proposal target, or a roleplay-tag
 * target) that was DROPPED during a repair import because its old memory id was
 * ambiguous — it could have meant the existing memory or a newly remapped
 * incoming one. Retained as a diagnostic; the reference is not written.
 */
data class SkippedReference(
    val refKind: String,            // "supersedes" | "proposal_target" | "rp_tag_target"
    val ownerId: String?,           // the record that held the reference, when known
    val oldTargetId: String         // the ambiguous memory id it pointed at
)

data class ImportReport(
    val added: LinkedHashMap<String, Int> = LinkedHashMap(),
    val skipped: LinkedHashMap<String, Int> = LinkedHashMap(),
    // Structured, non-user-facing detail of the id-hardening outcomes:
    //  - [repaired]: memories imported under a freshly minted id (a subset of
    //    [added] — they were still added to the library, just with a new id).
    //  - [conflicts]: cases 4/5 deferred to the user (nothing written yet).
    //  - [skippedReferences]: ambiguous cross-references dropped during repair.
    // None of these is rendered into user-facing text here; wording for them is
    // an unapproved product decision left to a future UI.
    val repaired: LinkedHashMap<String, Int> = LinkedHashMap(),
    val conflicts: MutableList<ImportConflict> = ArrayList(),
    val skippedReferences: MutableList<SkippedReference> = ArrayList()
) {
    fun addAdded(type: String, n: Int = 1) { added[type] = (added[type] ?: 0) + n }
    fun addSkipped(type: String, n: Int = 1) { skipped[type] = (skipped[type] ?: 0) + n }
    fun addRepaired(type: String, n: Int = 1) { repaired[type] = (repaired[type] ?: 0) + n }
    fun addConflict(c: ImportConflict) { conflicts.add(c) }
    fun addSkippedReference(r: SkippedReference) { skippedReferences.add(r) }

    fun summary(): String {
        val a = added.filterValues { it > 0 }.entries.joinToString(", ") { "${it.value} ${it.key}" }
        val s = skipped.filterValues { it > 0 }.entries.joinToString(", ") { "${it.value} ${it.key}" }
        // Only the pre-existing Added/Skipped lines are user-facing. The repair,
        // conflict, and dropped-reference outcomes are carried as structured data
        // (above) with NO invented wording until the owner approves the copy.
        val parts = ArrayList<String>()
        if (a.isNotEmpty()) parts.add("Added: $a")
        if (s.isNotEmpty()) parts.add("Skipped (already present): $s")
        return if (parts.isEmpty()) "Nothing to import." else parts.joinToString(". ")
    }
}
