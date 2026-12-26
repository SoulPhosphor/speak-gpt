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

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteOpenHelper
import org.teslasoft.assistant.preferences.backup.BackupType
import org.teslasoft.assistant.preferences.backup.CorruptionErrorHandlers
import org.teslasoft.assistant.preferences.backup.DatabaseDegradedException
import org.teslasoft.assistant.preferences.backup.DatabaseHealthState
import org.teslasoft.assistant.preferences.backup.DirectDatabaseRestoreCoordinator
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.chatnavigation.ChatListIndex
import org.teslasoft.assistant.preferences.FavoriteModelsPreferences
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.models.ModelIdentity
import org.teslasoft.assistant.preferences.models.ModelIdentityCodec
import org.teslasoft.assistant.preferences.models.LegacyModelTargetResolver
import org.teslasoft.assistant.preferences.memory.matching.ScannerComparisonCache
import org.teslasoft.assistant.util.Hash
import java.time.Instant
import java.util.UUID

/**
 * The companion memory store: a SEPARATE SQLCipher database
 * (companion_memory.db), NOT an extension of lorebook.db — lorebooks stay the
 * independent low-RAM tier.
 *
 * THIS FILE — [onCreate] for a fresh install, [onUpgrade] for every
 * migration since — is the authoritative source of truth for the live
 * schema, not `Memory System/sqlite_table_plan.md`. That document is the
 * pre-revision v1.11 baseline and is kept for historical reference only
 * (see its own banner); the schema has diverged from it extensively since,
 * well beyond the four deviations once tracked here. Most notably, the
 * Phase 1/2 memory-system rework (`external_memory_analysis_counterplan.md`,
 * Revision 24, binding-clarified by `revision_25_binding_clarifications.md`)
 * retired `memories.title`, `memories.kind` and its fixed six-value Type
 * enumeration, and every permanent `memories.provenance_*`/`source_chat_id`
 * field (DB v21, v24, v25) in favor of user-owned Types (`memory_types` +
 * `memories.type_id`), 0-5 importance defaulting to neutral 0, and no
 * permanent provenance at all. `rejected_drafts.chat_key` was dropped the
 * same way in v26 — content-hash dedup never needed source-chat identity.
 *
 * Migrations: SQLiteOpenHelper's version drives onUpgrade; meta.db_migration
 * mirrors the applied number for exports/diagnostics. Always bump both, always
 * additive steps, never edit old blocks (same rule as LoreBookStore).
 */
class MemoryStore private constructor(context: Context, password: ByteArray, databaseName: String = DATABASE_NAME) :
    SQLiteOpenHelper(
        context.applicationContext, databaseName, password, null, DATABASE_VERSION, 0,
        // Explicit corruption handler (Build Phase 3): the library DEFAULT
        // deletes a corrupt database file; ours flags the store degraded and
        // preserves the file for quarantine + repair. Never pass null here.
        CorruptionErrorHandlers.Cipher(context, BackupType.MEMORY),
        null, true
    ) {

    private val appContext = context.applicationContext

    companion object {
        /** The exact-wording hash a discarded suggestion is remembered by
         *  (`rejected_drafts.content_hash`). */
        fun draftRejectionHash(content: String): String {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(content.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        const val DATABASE_NAME = "companion_memory.db"
        private const val DATABASE_VERSION = 43

        // Freshness-cooldown source types (rules §10 / Stage 3.3): the
        // composite key (chat_id, source_type, entry_id) keeps ids from
        // different tables from colliding — 'memory' rows are memories;
        // 'card_entry' is the Stage 3.6 roleplay-card Zone 2 entries
        // (card_entries rows; replaces the never-written 'ledger' value the
        // superseded six-section-ledger plan had reserved). Card CORES are
        // always-injected and cooldown-exempt (§10), so they never appear
        // in the cooldown table at all.
        const val COOLDOWN_SOURCE_MEMORY = "memory"
        const val COOLDOWN_SOURCE_CARD_ENTRY = "card_entry"

        // meta keys
        const val META_SCHEMA_VERSION = "schema_version"
        const val META_DB_MIGRATION = "db_migration"
        // Count of grandfathered non-canonical associative ids found at the v30
        // migration. Observability only — the ids themselves are preserved.
        const val META_NONCANONICAL_MEMORY_IDS = "noncanonical_memory_ids"
        const val META_SEED_IMPORTED_AT = "seed_imported_at"
        const val META_BOOTSTRAP_DONE = "bootstrap_done"
        const val META_AUTO_EXPORT_ENABLED = "auto_export_enabled"
        const val META_LAST_AUTO_EXPORT_AT = "last_auto_export_at"
        const val META_INDEX_MODEL_TAG = "index_model_tag"
        const val META_BACKFILL_DONE = "backfill_done"
        /** One-way Stage-B authority switch. The bookmark runtime is allowed
         *  to read eligibility only after this marker and every initial
         *  bookmark were committed in the same migration transaction. */
        const val META_ASSOCIATIVE_BOOKMARK_CUTOVER = "associative_bookmark_cutover_v1"
        /** "pending" from the v37 upgrade (or an older backup's restore)
         *  until ScanSourceMigration has moved every chat off the legacy
         *  transcript store; "complete" afterwards and on fresh installs. */
        const val META_SCAN_SOURCE_MIGRATION = "scan_source_migration_v1"
        const val SUSPENDED_PAUSED = "paused"
        const val SUSPENDED_INTERRUPTED = "interrupted"

        // A scoped vector load passes the eligible memory ids as bound
        // parameters; chunk them so the IN(...) list stays well under
        // SQLite's ~999 bound-variable ceiling (one slot is the model tag).
        private const val EMBEDDING_ID_CHUNK = 400
        // Set once the one-time purge of pre-written origin='system' modes has
        // run (owner_approved_rules.md §15 — the app pre-authors no modes).
        const val META_SYSTEM_MODES_PURGED = "system_modes_purged"

        // Companion & Roleplay Backup restore pivot (companion-roleplay-
        // backup-plan.md §6.3): while a restore is applying, its token is
        // written into meta INSIDE the replace transaction, so the token is
        // durable if and only if that transaction committed. The startup
        // recovery journal compares its own token against this row to decide
        // whether an interrupted restore rolls forward (token present) or
        // back (absent). Cleared when the restore, or its recovery, finishes.
        const val META_COMPANION_RESTORE_TOKEN = "companion_roleplay_restore_token"

        // The §2.4 record sets of the Companion & Roleplay Backup, in a
        // parents-before-children order (inserts run in this order; deletes in
        // reverse). Defined once in the pure format object so the codec, the
        // validator, and this store can never disagree about what the backup
        // carries. rp_tag_links rows whose target is a memory are NOT part of
        // the backup — see exportRoleplayTables/replaceRoleplayTables.
        val ROLEPLAY_BACKUP_TABLES: List<String> =
            org.teslasoft.assistant.preferences.backup.companion
                .CompanionBackupFormat.ROLEPLAY_TABLES

        // A transcript row past this size closes and a new row opens: keeps the
        // per-turn parse-append-write affordable and Archivist inputs bounded.
        private const val MAX_TRANSCRIPT_CHARS = 200_000

        @Volatile
        private var instance: MemoryStore? = null

        @Volatile
        private var libraryLoaded = false

        fun getInstance(context: Context): MemoryStore {
            if (DirectDatabaseRestoreCoordinator.blocksStore(
                    context.applicationContext, BackupType.MEMORY
                )
            ) {
                throw IllegalStateException("Memory store recovery is still pending")
            }
            // Degraded gate (Database Health Build Phase 3, §15.2a): once
            // damage is CONFIRMED the store is genuinely OFF — reads and
            // writes both — until a repair/restore succeeds, because reading
            // a corrupt SQLite file is itself unsafe. Checked before the
            // cached instance too, so a reference obtained pre-confirmation
            // stops being handed out the moment the flag is set. Same failure
            // envelope as the locked-key IllegalStateException below, so
            // every existing best-effort call site degrades identically.
            if (DatabaseHealthState.isDegraded(context.applicationContext, BackupType.MEMORY) &&
                !DirectDatabaseRestoreCoordinator.allowsRecoveryOpen(BackupType.MEMORY)
            ) {
                throw DatabaseDegradedException(BackupType.MEMORY)
            }
            return instance ?: synchronized(this) {
                instance ?: run {
                    if (!libraryLoaded) {
                        System.loadLibrary("sqlcipher")
                        libraryLoaded = true
                    }
                    val appContext = context.applicationContext
                    val key = DatabaseKeys.getOrCreate(appContext, DatabaseKeys.KEY_MEMORY, isProvisioned(appContext))
                        ?: throw IllegalStateException(
                            "Memory store key unavailable (database exists but its key could not be read)"
                        )
                    MemoryStore(appContext, key).also {
                        it.reportsToChatList = true
                        instance = it
                        // Opening may have recovered interrupted scans or
                        // migrated data; the chat list reads every status again.
                        ChatListIndex.memoryChangedForAll(appContext)
                    }
                }
            }
        }

        /**
         * Close and forget the cached helper so the database FILE can be
         * replaced underneath (repair swap / restore / fresh start —
         * DatabaseRepairManager only). The next [getInstance] reopens against
         * whatever file then exists.
         */
        fun invalidateInstance() {
            synchronized(this) {
                // The file is being replaced; the chat list reads every status again.
                instance?.takeIf { it.reportsToChatList }?.let { ChatListIndex.memoryChangedForAll(it.appContext) }
                try { instance?.close() } catch (_: Exception) { }
                instance = null
            }
        }

        /** True once the database file exists — used to keep hooks and startup
         *  housekeeping from creating the store before the user opts in. */
        fun isProvisioned(context: Context): Boolean =
            context.getDatabasePath(DATABASE_NAME).exists()

        fun nowIso(): String = Instant.now().toString()

        /** The legacy transcript tables, recreated only to hold an older
         *  backup's rows until ScanSourceMigration maps and deletes them. */
        fun createLegacyScanTables(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS transcripts (" +
                    "transcript_id TEXT PRIMARY KEY, chat_id TEXT, companion_id TEXT, world_id TEXT, " +
                    "roleplay_character_id TEXT, user_persona_id TEXT, campaign_id TEXT, project_id TEXT, " +
                    "source TEXT NOT NULL DEFAULT 'live', started_at TEXT, ended_at TEXT, " +
                    "content TEXT NOT NULL, model_tag TEXT, quick_settings_json TEXT, " +
                    "review_status TEXT NOT NULL DEFAULT 'pending', processed_at TEXT, claim_run_id TEXT)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS analysis_chat_bookmarks (" +
                    "chat_id TEXT PRIMARY KEY, last_started_at TEXT, last_transcript_id TEXT, " +
                    "skipped_transcript_ids_json TEXT NOT NULL DEFAULT '[]', " +
                    "archive_paused INTEGER NOT NULL DEFAULT 0, updated_at TEXT NOT NULL)"
            )
        }

        fun markScanSourceMigrationPending(db: SQLiteDatabase) {
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_SCAN_SOURCE_MIGRATION, "pending")
            )
        }

        fun newId(prefix: String): String = prefix + UUID.randomUUID().toString()

        /**
         * Open an ISOLATED store on a caller-named database file with a
         * caller-supplied key — for instrumentation tests only, so a test can
         * exercise onCreate/onUpgrade/import/deletion against a throwaway file
         * without touching the real singleton or the real companion_memory.db.
         * Production code must always use [getInstance].
         */
        @androidx.annotation.VisibleForTesting
        fun openForTest(context: Context, databaseName: String, password: ByteArray): MemoryStore {
            if (!libraryLoaded) {
                System.loadLibrary("sqlcipher")
                libraryLoaded = true
            }
            return MemoryStore(context.applicationContext, password, databaseName)
        }
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        // The v4 migration rebuilds the `memories` table (and v7 the `worlds`
        // table) to relax CHECK constraints (SQLite cannot loosen a CHECK with
        // ALTER, so the table is recreated). Dropping a parent table while
        // foreign keys are ON would fire ON DELETE CASCADE on its child tables
        // and wipe them; the PRAGMA can't be toggled inside onUpgrade's
        // transaction, so we disable enforcement here (onConfigure runs before
        // that transaction) whenever an older schema is about to be migrated,
        // and re-enable it in onOpen. Fresh installs (version 0) and
        // already-migrated stores keep FKs on.
        val migratingOlder = db.version in 1 until DATABASE_VERSION
        db.setForeignKeyConstraintsEnabled(!migratingOlder)
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        // Restore enforcement after any FK-off migration (see onConfigure).
        if (!db.isReadOnly) db.setForeignKeyConstraintsEnabled(true)
        purgeSystemModesOnce(db)
    }

    /**
     * One-time removal of the five pre-written origin='system' modes that older
     * builds provisioned (owner_approved_rules.md §15 — no AI pre-authors memory
     * content; the modes machinery stays dormant and empty until the user fills
     * it). User-authored modes (origin='user') are untouched. Guarded by a meta
     * flag so it runs once, and wrapped so a failure never blocks store open —
     * the flag stays unset and the purge simply retries on the next open.
     */
    private fun purgeSystemModesOnce(db: SQLiteDatabase) {
        try {
            val alreadyPurged = db.rawQuery(
                "SELECT 1 FROM meta WHERE key = ?", arrayOf(META_SYSTEM_MODES_PURGED)
            ).use { it.moveToFirst() }
            if (alreadyPurged) return

            db.delete("modes", "origin = ?", arrayOf("system"))
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_SYSTEM_MODES_PURGED, nowIso())
            )
        } catch (_: Exception) {
            // Best-effort: leave the flag unset so the next open retries.
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")

        db.execSQL(
            "CREATE TABLE app_state (" +
                "id INTEGER PRIMARY KEY CHECK (id = 1), " +
                "active_companion_id TEXT, " +
                "active_world_id TEXT, " +
                "active_roleplay_character_id TEXT, " +
                "active_user_persona_id TEXT)"
        )

        db.execSQL(
            "CREATE TABLE owner_profile (" +
                "id INTEGER PRIMARY KEY CHECK (id = 1), " +
                "portrait TEXT NOT NULL, " +
                "standing_context TEXT, " +
                "updated_at TEXT)"
        )

        db.execSQL(
            "CREATE TABLE companions (" +
                "companion_id TEXT PRIMARY KEY, " +
                "current_name TEXT NOT NULL, " +
                "essence TEXT NOT NULL, " +
                "relationship_notes TEXT, " +
                "memory_participation TEXT NOT NULL DEFAULT 'full' CHECK (memory_participation IN ('full','global_only','none')), " +
                "hard_limits_json TEXT NOT NULL DEFAULT '[]', " +
                "app_character_id TEXT, " +
                "base_personality_mirror_text TEXT, " +
                "base_personality_mirror_synced_at TEXT, " +
                "model_adaptations_json TEXT DEFAULT '[]', " +
                "created_at TEXT NOT NULL, " +
                "status TEXT NOT NULL CHECK (status IN ('draft','active','resting','retired')), " +
                "origin TEXT NOT NULL DEFAULT 'user')"
        )

        db.execSQL(
            "CREATE TABLE companion_name_history (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "companion_id TEXT NOT NULL REFERENCES companions(companion_id) ON DELETE CASCADE, " +
                "name TEXT NOT NULL, " +
                "effective_from TEXT NOT NULL, " +
                "effective_until TEXT)"
        )

        db.execSQL(
            "CREATE TABLE entities (" +
                "entity_id TEXT PRIMARY KEY, " +
                "kind TEXT NOT NULL, " +
                "name TEXT NOT NULL, " +
                "aliases_json TEXT DEFAULT '[]', " +
                "summary TEXT NOT NULL, " +
                "status TEXT, " +
                "importance INTEGER DEFAULT 3, " +
                "last_touched TEXT, " +
                "origin TEXT NOT NULL DEFAULT 'user')"
        )

        // World card Zone 1 (spec §6c) lives in cosmology (v7) +
        // premise_vibe + magic_rules (v8, FRESH per the owner's July 7
        // ruling, spec §8a: cards never reuse the old free-text blocks).
        // premise/rules are dormant pre-card columns kept only so old
        // backups still import. 'archived' status added in v7 for the §5
        // Archive sections.
        db.execSQL(
            "CREATE TABLE worlds (" +
                "world_id TEXT PRIMARY KEY, " +
                "name TEXT NOT NULL, " +
                "premise TEXT NOT NULL, " +
                "rules TEXT, " +
                "cosmology TEXT, " +
                "premise_vibe TEXT, " +
                "magic_rules TEXT, " +
                "companion_ids_json TEXT DEFAULT '[]', " +
                "status TEXT NOT NULL CHECK (status IN ('active','dormant','ended','archived')), " +
                "created_at TEXT)"
        )

        // image_ref (v15): bare Profile Images hash, or NULL for none. Only
        // references profile_images.db; opening the memory store never touches
        // that catalog.
        // short_description (v16): the user-authored one-liner shown as the My
        // Personas list-row subtitle. NULL/blank means the row has no subtitle.
        db.execSQL(
            "CREATE TABLE user_personas (" +
                "persona_id TEXT PRIMARY KEY, " +
                "name TEXT NOT NULL, " +
                "presentation TEXT NOT NULL, " +
                "status TEXT NOT NULL CHECK (status IN ('active','archived')), " +
                "created_at TEXT, " +
                "image_ref TEXT, " +
                "short_description TEXT, " +
                // v32: display name and chat-name style overrides; NULL inherits.
                "display_name TEXT, " +
                "name_font_id TEXT, " +
                "name_size_sp INTEGER, " +
                "name_font_style TEXT)"
        )

        // The five Zone 1 card columns (species..goals_drives) are the spec
        // §6a user RP-character core (v7); description/arc/played_by predate
        // the card system and stay for existing data.
        db.execSQL(
            "CREATE TABLE roleplay_characters (" +
                "roleplay_character_id TEXT PRIMARY KEY, " +
                "name TEXT NOT NULL, " +
                "played_by TEXT NOT NULL, " +
                "description TEXT NOT NULL, " +
                "arc TEXT, " +
                "worlds_played_json TEXT DEFAULT '[]', " +
                "status TEXT NOT NULL CHECK (status IN ('active','archived')), " +
                "created_at TEXT, " +
                "species TEXT, " +
                "char_class TEXT, " +
                "core_personality TEXT, " +
                "physical_description TEXT, " +
                "goals_drives TEXT, " +
                // image_ref (v15): bare Profile Images hash, or NULL for none.
                "image_ref TEXT, " +
                // v32: chat-name style overrides; NULL inherits the default.
                "name_font_id TEXT, " +
                "name_size_sp INTEGER, " +
                "name_font_style TEXT)"
        )

        // Campaign (roleplay continuity) layer — integration plan 📌 amendment.
        // Created before `memories` so the memories.campaign_id foreign key
        // resolves. Additive for existing installs (onUpgrade v3).
        // quest_anchor + active_scene (v7) are the campaign card's Zone 1
        // "bookmark" (spec §6d) — user-maintained, session-end updates only.
        db.execSQL(
            "CREATE TABLE campaigns (" +
                "campaign_id TEXT PRIMARY KEY, " +
                "name TEXT NOT NULL, " +
                "world_id TEXT REFERENCES worlds(world_id), " +
                "roleplay_character_id TEXT REFERENCES roleplay_characters(roleplay_character_id), " +
                "companion_id TEXT REFERENCES companions(companion_id), " +
                "status TEXT NOT NULL CHECK (status IN ('active','paused','ended','archived')), " +
                "story_so_far TEXT, " +
                "created_at TEXT, " +
                "quest_anchor TEXT, " +
                "active_scene TEXT)"
        )

        // Projects (owner_approved_rules §4): user-defined named buckets a memory
        // can be scoped to. Created before `memories` so the project_id FK
        // resolves. Additive for existing installs (onUpgrade v4).
        db.execSQL(
            "CREATE TABLE projects (" +
                "project_id TEXT PRIMARY KEY, " +
                "name TEXT NOT NULL, " +
                "status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active','archived')), " +
                "created_at TEXT, " +
                "updated_at TEXT)"
        )

        // The user-owned Memory Types table (§5) is defined here, immediately
        // before `memories`, because memories.type_id references it.
        db.execSQL(
            // User-owned Memory Types (canonical recovery plan §5, Phase 1):
            // a human-owned category system with a stable internal id. Rename
            // edits only `name`; every memory's type_id keeps resolving. Seeded
            // once with the five starter Types (Fact/Preference/Event/Status/
            // Instruction); Lore is deliberately not a Type. A memory carries
            // zero or one Type (memories.type_id, nullable = No Type).
            "CREATE TABLE memory_types (" +
                "type_id TEXT PRIMARY KEY, " +
                "name TEXT NOT NULL, " +
                "created_at TEXT NOT NULL)"
        )

        db.execSQL(
            "CREATE TABLE memories (" +
                "memory_id TEXT PRIMARY KEY, " +
                "scope TEXT NOT NULL CHECK (scope IN ('global','real_life','companion','project','world','campaign','rp_character')), " +
                // User-owned Type (§5): nullable = No Type. The retired legacy
                // kind is gone; legacy values map to a Type at import.
                // The optional browser title was restored in v33.
                "type_id TEXT REFERENCES memory_types(type_id), " +
                "title TEXT NOT NULL DEFAULT '', " +
                // The optional per-memory vibe, added in v34.
                "vibe TEXT NOT NULL DEFAULT '', " +
                "content TEXT NOT NULL, " +
                "embedding_text TEXT, " +
                "tags_json TEXT DEFAULT '[]', " +
                // Optional importance 0–5 (§7): 0 = neutral, the default for
                // new memories. Existing values are preserved across migration.
                "importance INTEGER NOT NULL DEFAULT 0, " +
                "always_load INTEGER NOT NULL DEFAULT 0, " +
                "world_id TEXT REFERENCES worlds(world_id), " +
                "roleplay_character_id TEXT REFERENCES roleplay_characters(roleplay_character_id), " +
                "campaign_id TEXT REFERENCES campaigns(campaign_id), " +
                "project_id TEXT REFERENCES projects(project_id), " +
                "protection_json TEXT, " +
                "mode_hints_json TEXT DEFAULT '[]', " +
                "created_at TEXT NOT NULL, " +
                "updated_at TEXT, " +
                "status TEXT NOT NULL CHECK (status IN ('draft','active','archived','superseded')), " +
                "supersedes TEXT REFERENCES memories(memory_id), " +
                "origin TEXT NOT NULL DEFAULT 'user', " +
                "suggested_card_type TEXT, " +
                "suggested_card_id TEXT, " +
                "suggested_section TEXT)"
        )

        db.execSQL(
            "CREATE TABLE memory_companions (" +
                "memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                "companion_id TEXT NOT NULL REFERENCES companions(companion_id), " +
                "PRIMARY KEY (memory_id, companion_id))"
        )

        createSharing(db)
        db.execSQL(
            "CREATE TABLE memory_entities (" +
                "memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                "entity_id TEXT NOT NULL REFERENCES entities(entity_id), " +
                "PRIMARY KEY (memory_id, entity_id))"
        )

        // Named target scopes are multi-select (owner_approved_rules §2): a memory
        // may belong to several worlds/campaigns/RP characters/projects at once,
        // mirroring memory_companions. These join tables are the SOURCE OF TRUTH
        // for ownership — the editor, the scoped-browser doors, the retrieval
        // eligibility query (Stage 3.1) AND (since the July 8 2026 owner ruling,
        // `roleplay_memory_deletion_fix.md`) the target teardown paths all read
        // them. The single memories.world_id/campaign_id/roleplay_character_id/
        // project_id columns remain as a "primary target" mirror (the first
        // selected), display-only; teardowns reassign it to a surviving owner
        // and never trust it to decide what gets deleted.
        db.execSQL(
            "CREATE TABLE memory_worlds (" +
                "memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                "world_id TEXT NOT NULL REFERENCES worlds(world_id), " +
                "PRIMARY KEY (memory_id, world_id))"
        )
        db.execSQL(
            "CREATE TABLE memory_campaigns (" +
                "memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                "campaign_id TEXT NOT NULL REFERENCES campaigns(campaign_id), " +
                "PRIMARY KEY (memory_id, campaign_id))"
        )
        db.execSQL(
            "CREATE TABLE memory_roleplay_characters (" +
                "memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                "roleplay_character_id TEXT NOT NULL REFERENCES roleplay_characters(roleplay_character_id), " +
                "PRIMARY KEY (memory_id, roleplay_character_id))"
        )
        db.execSQL(
            "CREATE TABLE memory_projects (" +
                "memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                "project_id TEXT NOT NULL REFERENCES projects(project_id), " +
                "PRIMARY KEY (memory_id, project_id))"
        )

        // Possible Match resolution history (Step 1.5): one new memory may
        // supersede SEVERAL checked old memories (owner ruling), so the single
        // memories.supersedes column cannot be the source of truth. This
        // many-to-many table records "new_memory_id superseded old_memory_id".
        // BOTH sides cascade on delete, so a superseded memory the user later
        // deletes permanently takes its history rows with it and never blocks
        // the delete (the legacy supersedes column, a plain reference, is
        // separately nulled out in deleteMemoryTx).
        db.execSQL(
            "CREATE TABLE memory_supersessions (" +
                "new_memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                "old_memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                "at TEXT NOT NULL, " +
                "PRIMARY KEY (new_memory_id, old_memory_id))"
        )

        // Stage-D review routing. These validated Archivist relationships live
        // outside the memory object and disappear when the Pending draft is
        // accepted/deleted. They are hints only; deterministic and semantic
        // Possible Match checks still run and retain priority.
        db.execSQL(
            "CREATE TABLE memory_possible_match_hints (" +
                "draft_memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                "existing_memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                "created_at TEXT NOT NULL, " +
                "PRIMARY KEY (draft_memory_id, existing_memory_id))"
        )

        db.execSQL(
            "CREATE TABLE change_log (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "memory_id TEXT REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                "at TEXT NOT NULL, " +
                "actor TEXT NOT NULL CHECK (actor IN ('user','archivist','companion','system')), " +
                "action TEXT NOT NULL, " +
                "note TEXT, " +
                "prior_state_json TEXT)"
        )

        db.execSQL(
            "CREATE TABLE modes (" +
                "mode_id TEXT PRIMARY KEY, " +
                "name TEXT NOT NULL, " +
                "purpose TEXT, " +
                "signals_json TEXT NOT NULL, " +
                "respond_json TEXT NOT NULL, " +
                "avoid_json TEXT NOT NULL, " +
                "transition_note TEXT, " +
                "overrides_json TEXT DEFAULT '[]', " +
                "scope TEXT NOT NULL DEFAULT 'global', " +
                "companion_ids_json TEXT DEFAULT '[]', " +
                "origin TEXT NOT NULL DEFAULT 'user')"
        )

        db.execSQL(
            "CREATE TABLE directives (" +
                "directive_id TEXT PRIMARY KEY, " +
                "text TEXT NOT NULL, " +
                "rationale TEXT, " +
                "applies_to_json TEXT DEFAULT '[]', " +
                "priority INTEGER DEFAULT 3, " +
                "origin TEXT NOT NULL DEFAULT 'user')"
        )

        db.execSQL(
            "CREATE TABLE archivist_settings (" +
                "id INTEGER PRIMARY KEY CHECK (id = 1), " +
                "run_trigger TEXT NOT NULL, " +
                "harvest_generosity TEXT NOT NULL, " +
                "autonomy_json TEXT NOT NULL, " +
                "notes TEXT)"
        )

        db.execSQL(
            "CREATE TABLE proposals (" +
                "proposal_id TEXT PRIMARY KEY, " +
                "target_type TEXT NOT NULL, " +
                "target_id TEXT, " +
                "summary TEXT NOT NULL, " +
                "proposed_change_json TEXT, " +
                "rationale TEXT, " +
                "status TEXT NOT NULL CHECK (status IN ('pending','accepted','rejected')), " +
                "created_at TEXT NOT NULL, " +
                "resolved_at TEXT)"
        )

        createScanTables(db)

        // Rejected drafts (Phase 6, DB v14; rekeyed DB v17; chat_key dropped
        // DB v26): deleting a Memory Assistant draft rejects it — a rerun must
        // not refile the exact same draft. Specific by design: exact content
        // hash, never broad similarity suppression. No source-chat identity
        // (§3.2). Device-local, never exported.
        db.execSQL(
            "CREATE TABLE rejected_drafts (" +
                "content_hash TEXT PRIMARY KEY, " +
                "deleted_at TEXT NOT NULL)"
        )

        // Archivist run history (Phase 6, DB v11): powers the Memory
        // Assistant's "Recent Memory Analysis" list and its Rerun action.
        // Device-local operational data — never exported (like embeddings),
        // no tombstones. Since DB v17 a 'running' row IS the durable
        // active-run record (counterplan §4(a)): written when a run starts,
        // finalized on completion, reconciled to failed/interrupted at the
        // next startup or run if the process died mid-run. transport is
        // 'api' today; reserved for the future computer review package,
        // whose claims the reconcile must NOT auto-release.
        db.execSQL(
            "CREATE TABLE archivist_runs (" +
                "run_id TEXT PRIMARY KEY, " +
                "started_at TEXT NOT NULL, " +
                "finished_at TEXT, " +
                "status TEXT NOT NULL CHECK (status IN ('running','complete','failed')), " +
                "chat_ids_json TEXT NOT NULL DEFAULT '[]', " +
                "transcript_ids_json TEXT NOT NULL DEFAULT '[]', " +
                "memory_ids_json TEXT NOT NULL DEFAULT '[]', " +
                "rule_ids_json TEXT NOT NULL DEFAULT '[]', " +
                "found_count INTEGER NOT NULL DEFAULT 0, " +
                "failed_chat_ids_json TEXT NOT NULL DEFAULT '[]', " +
                "error TEXT, " +
                "outcome TEXT, " +
                "failure_reason TEXT, " +
                "transport TEXT NOT NULL DEFAULT 'api', " +
                "analysis_type TEXT NOT NULL DEFAULT 'associative', " +
                "suspended TEXT, " +
                "run_kind TEXT NOT NULL DEFAULT 'analyze', " +
                "progress_percent INTEGER, " +
                "source_ranges_json TEXT NOT NULL DEFAULT '[]')"
        )

        // Minimal temporary analysis-run storage (canonical recovery plan
        // §8.10, Phase 1 item 14). This is NOT a provenance subsystem: it holds
        // only what is needed to finish or safely recover a run — the frozen
        // end marker, effective policy, budgets, chunk progress — and is
        // cleared after successful filing or explicit cancellation. It is
        // device-local, never embedded, never exported, and never copied into a
        // Pending or saved memory. `filed` flips true only once the run's
        // consolidated candidates are safely in Pending and the bookmark
        // advanced; an unfiled row is an interrupted run whose candidates are
        // discarded on the next startup (see AnalysisRunReconciler).
        db.execSQL(
            "CREATE TABLE analysis_run_state (" +
                "run_id TEXT PRIMARY KEY, " +
                "chat_id TEXT, " +
                "frozen_end_marker TEXT, " +
                "effective_policy_json TEXT, " +
                "processing_method TEXT, " +
                "prompt_profile TEXT, " +
                "chunk_setting TEXT, " +
                "budgets_json TEXT, " +
                "chunk_ordinal INTEGER NOT NULL DEFAULT 0, " +
                "chunk_success_json TEXT NOT NULL DEFAULT '[]', " +
                "retry_count INTEGER NOT NULL DEFAULT 0, " +
                "filed INTEGER NOT NULL DEFAULT 0, " +
                "created_at TEXT NOT NULL, " +
                "updated_at TEXT)"
        )

        // Temporary validated candidates for an in-flight run (§8.10): held
        // outside visible Pending until the whole frozen range succeeds, so a
        // failed final chunk cannot leave a half-analysis in Pending. target_type
        // /target_id let a companion deletion atomically discard candidates aimed
        // at that companion (Phase 1 item 15). candidate_hash is the exact-dup
        // key. Cleared with its run; never exported.
        db.execSQL(
            "CREATE TABLE analysis_candidates (" +
                "candidate_id TEXT PRIMARY KEY, " +
                "run_id TEXT NOT NULL REFERENCES analysis_run_state(run_id) ON DELETE CASCADE, " +
                "stream TEXT NOT NULL DEFAULT 'general', " +
                "target_type TEXT, " +
                "target_id TEXT, " +
                "candidate_hash TEXT, " +
                "chunk_ordinal INTEGER NOT NULL DEFAULT 0, " +
                "candidate_ordinal INTEGER NOT NULL DEFAULT 0, " +
                "payload_json TEXT NOT NULL, " +
                "created_at TEXT NOT NULL)"
        )

        // Durable companion-deletion markers (DB v22, review finding 3). A row
        // here means "a confirmed companion deletion was requested but not yet
        // proven complete." The shared deletion service writes the marker BEFORE
        // running the cascade and clears it only on success, so a cascade that
        // fails or is interrupted (e.g. the best-effort persona-delete hook,
        // where the app persona is already gone and the flow cannot block) leaves
        // a durable marker the reconcile retries. No FK to companions: the marker
        // must outlive the companion row it is deleting. Device-local.
        db.execSQL(
            "CREATE TABLE pending_companion_deletions (" +
                "companion_id TEXT PRIMARY KEY, " +
                "requested_at TEXT NOT NULL)"
        )

        // Generated Pending drafts (DB v23). A row here means "this Pending draft
        // was produced by the Memory Assistant / computer analysis" — separate,
        // non-memory bookkeeping so deleting it can record a content rejection
        // (so a rerun does not refile the exact proposal) WITHOUT stamping any
        // source/route metadata on the memory object itself. Manual Pending
        // creation is never marked here, so it is never misclassified as a
        // rejection. Device-local; cascades away with the memory it references.
        db.execSQL(
            "CREATE TABLE generated_pending_drafts (" +
                "memory_id TEXT PRIMARY KEY REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                "created_at TEXT NOT NULL)"
        )

        // Lorebook suggestions (Step 1.7, DB v18): a Memory Assistant run in
        // "Lorebook Memories" analysis type files its proposed keyword-triggered
        // lore book entries here instead of as memory drafts. Lives in the same
        // database as transcripts/archivist_runs so a suggestion is filed and
        // its source conversation marked processed under the run's own
        // durability, exactly like a memory draft. Reviewed in the Lorebooks
        // Pending area; nothing reaches a real lore book until the user approves
        // an individual suggestion (which writes a LoreBookEntry and consumes
        // the row). assigned_lorebook_id is the destination the user picked at
        // review time (NULL until assigned). Device-local operational data.
        db.execSQL(
            "CREATE TABLE lorebook_suggestions (" +
                "suggestion_id TEXT PRIMARY KEY, " +
                "run_id TEXT, " +
                "content TEXT NOT NULL, " +
                "triggers_json TEXT NOT NULL DEFAULT '[]', " +
                "source_chat_id TEXT, " +
                "source_chat_name TEXT, " +
                "assigned_lorebook_id TEXT, " +
                "created_at TEXT NOT NULL)"
        )

        // Rejected lorebook suggestions (Step 1.7, DB v18): deleting a pending
        // lore book suggestion rejects it, so a rerun of the same conversation
        // does not refile the exact same suggestion. Mirrors rejected_drafts —
        // exact content hash + the source chat id (rename-safe). Never exported.
        db.execSQL(
            "CREATE TABLE rejected_lore_suggestions (" +
                "content_hash TEXT NOT NULL, " +
                "chat_key TEXT NOT NULL, " +
                "deleted_at TEXT NOT NULL, " +
                "PRIMARY KEY (content_hash, chat_key))"
        )

        db.execSQL(
            "CREATE TABLE retrieval_policy (" +
                "id INTEGER PRIMARY KEY CHECK (id = 1), " +
                "policy_json TEXT NOT NULL)"
        )

        db.execSQL(
            "CREATE TABLE embeddings (" +
                "memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                "embedding_model TEXT NOT NULL, " +
                "vector BLOB NOT NULL, " +
                "embedded_at TEXT NOT NULL, " +
                "PRIMARY KEY (memory_id, embedding_model))"
        )

        db.execSQL(
            "CREATE TABLE deleted_ids (" +
                "record_type TEXT NOT NULL, " +
                "record_id TEXT NOT NULL, " +
                "deleted_at TEXT NOT NULL, " +
                // The deleted record's immutable birth timestamp (v30). Lets a
                // genuine RESTORE of the deleted memory (created_at matches) be
                // told apart from a DIFFERENT memory trying to reuse the freed
                // id (created_at differs). Nullable: tombstones written before
                // v30 carry no birth timestamp (unknown).
                "created_at TEXT, " +
                "PRIMARY KEY (record_type, record_id))"
        )

        // Merge-import identity conflicts that need the user's intent (v31,
        // MemoryIdImport cases 4/5). Structured only — NO user-facing text. A
        // future UI reads these to let the user choose between the current
        // memory (loaded live by existing_memory_id) and the imported one
        // (rebuilt from incoming_json). 'version' = same memory changed;
        // 'restore' = a previously deleted memory is in the import.
        db.execSQL(
            "CREATE TABLE import_conflicts (" +
                "conflict_id TEXT PRIMARY KEY, " +
                "kind TEXT NOT NULL CHECK (kind IN ('version','restore')), " +
                "existing_memory_id TEXT NOT NULL, " +
                "incoming_memory_id TEXT NOT NULL, " +
                "incoming_json TEXT NOT NULL, " +
                "created_at TEXT NOT NULL)"
        )

        // Freshness cooldown (rules §10 / Stage 3.3): when each entry was last
        // injected, per chat, persisted so suppression survives process death.
        // No FK to memories — entry_id may point at other tables per
        // source_type (the 3.6 ledger), and a stale row is harmless (the
        // delete/edit paths clear them anyway). chat_turn_counters is the
        // per-chat monotonic turn clock the cooldown is measured against.
        db.execSQL(
            "CREATE TABLE injection_cooldowns (" +
                "chat_id TEXT NOT NULL, " +
                "source_type TEXT NOT NULL, " +
                "entry_id TEXT NOT NULL, " +
                "last_injected_turn INTEGER NOT NULL, " +
                "last_injected_at TEXT, " +
                "PRIMARY KEY (chat_id, source_type, entry_id))"
        )
        db.execSQL(
            "CREATE TABLE chat_turn_counters (" +
                "chat_id TEXT PRIMARY KEY, " +
                "turn INTEGER NOT NULL)"
        )

        // Roleplay cards + tags (Stage 3.6a, roleplay_cards_and_tags_spec.md).
        // Card content lives HERE, never in memories rows; retrieval over it is
        // trigger-matched, never embedded (the embeddings table stays
        // memories-only). Nothing ships pre-populated — no sample cards, no
        // starter tags, ever.

        // NPC party members (spec §4/§6b): a top-level roster; campaigns LINK
        // members via the join table (join, not ownership). `status` is the
        // four-state fiction status that gates Zone 1 injection; `archived` is
        // the separate card-lifecycle flag for the §5 Archive section.
        db.execSQL(
            "CREATE TABLE party_members (" +
                "party_member_id TEXT PRIMARY KEY, " +
                "name TEXT NOT NULL, " +
                "species TEXT, " +
                "char_class TEXT, " +
                "core_personality TEXT, " +
                "physical_description TEXT, " +
                "goals_drives TEXT, " +
                "speech_style TEXT, " +
                "status TEXT NOT NULL DEFAULT 'alive' CHECK (status IN ('alive','incapacitated','dead','enemy')), " +
                "archived INTEGER NOT NULL DEFAULT 0, " +
                "created_at TEXT NOT NULL, " +
                "updated_at TEXT)"
        )
        db.execSQL(
            "CREATE TABLE campaign_party_members (" +
                "campaign_id TEXT NOT NULL REFERENCES campaigns(campaign_id), " +
                "party_member_id TEXT NOT NULL REFERENCES party_members(party_member_id), " +
                "PRIMARY KEY (campaign_id, party_member_id))"
        )

        // Zone 2 card entries (spec §6): one polymorphic table for all four
        // card types — the retrieval machinery is section-agnostic (named
        // entries in containers); only the columns a section defines are used
        // (see CardEntryRecord). The parent/world-entry/party-member reference
        // columns are deliberately soft (no FK): §5 rules that surviving
        // references to a gone card render "(archived card)"/"(deleted card)"
        // instead of vanishing, so a dangling id plus its deleted_ids
        // tombstone is the intended representation, not corruption.
        db.execSQL(
            "CREATE TABLE card_entries (" +
                "entry_id TEXT PRIMARY KEY, " +
                "card_type TEXT NOT NULL CHECK (card_type IN ('rp_character','party_member','world','campaign')), " +
                "card_id TEXT NOT NULL, " +
                "section TEXT NOT NULL, " +
                "name TEXT NOT NULL, " +
                "description TEXT, " +
                "entry_kind TEXT, " +
                "quantity INTEGER, " +
                "parent_entry_id TEXT, " +
                "world_entry_id TEXT, " +
                "party_member_id TEXT, " +
                "holder TEXT, " +
                "significance TEXT, " +
                "cast_identity TEXT, " +
                "cast_disposition TEXT, " +
                "cast_status TEXT, " +
                "location_condition TEXT, " +
                "location_changes TEXT, " +
                "created_at TEXT NOT NULL, " +
                "updated_at TEXT)"
        )

        // The roleplay-realm tag pool (spec §3): ONE pool for the whole
        // roleplay module and ONLY the roleplay module — real-life memory tags
        // stay in memories.tags_json; the realm wall is structural. Tag names
        // are deduplicated case-insensitively in code (getOrCreateRpTag), not
        // by a UNIQUE constraint, so an import can name-match instead of
        // failing. auto_trigger defaults ON; OFF = browse/organize-only.
        db.execSQL(
            "CREATE TABLE rp_tags (" +
                "tag_id TEXT PRIMARY KEY, " +
                "name TEXT NOT NULL, " +
                "auto_trigger INTEGER NOT NULL DEFAULT 1, " +
                "created_at TEXT)"
        )
        // Polymorphic links: a tag can point at a memory, a card entry, or a
        // whole card (the bridge between the two storage cabinets).
        db.execSQL(
            "CREATE TABLE rp_tag_links (" +
                "tag_id TEXT NOT NULL REFERENCES rp_tags(tag_id) ON DELETE CASCADE, " +
                "target_type TEXT NOT NULL CHECK (target_type IN ('card_entry','rp_character','party_member','world','campaign','memory')), " +
                "target_id TEXT NOT NULL, " +
                "PRIMARY KEY (tag_id, target_type, target_id))"
        )

        // Model rules (owner_approved_rules §11 Revision 6): user-written
        // patches for specific endpoint/model identities. Exact targets live
        // in model_targets_json; model_strings_json preserves unresolved
        // pre-Revision-6 fuzzy strings only. Each rule also carries any number of
        // tags (organizing labels, own pool). status='draft' = a Phase 6
        // Archivist suggestion awaiting review. Starts EMPTY: rules are hand-
        // written or arrive as Phase 6 drafts; tags are created inline.
        db.execSQL(
            "CREATE TABLE model_rules (" +
                "rule_id TEXT PRIMARY KEY, " +
                "text TEXT NOT NULL, " +
                "model_strings_json TEXT NOT NULL DEFAULT '[]', " +
                "model_targets_json TEXT NOT NULL DEFAULT '[]', " +
                "status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('draft','active')), " +
                "source_model_string TEXT, " +
                "created_at TEXT NOT NULL, " +
                "updated_at TEXT)"
        )
        db.execSQL(
            "CREATE TABLE model_rule_tags (" +
                "tag_id TEXT PRIMARY KEY, " +
                "name TEXT NOT NULL, " +
                "created_at TEXT NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE model_rule_tag_links (" +
                "rule_id TEXT NOT NULL, " +
                "tag_id TEXT NOT NULL, " +
                "PRIMARY KEY (rule_id, tag_id))"
        )

        db.execSQL("CREATE INDEX idx_memories_status ON memories(status)")
        db.execSQL("CREATE INDEX idx_memories_type ON memories(type_id)")
        db.execSQL("CREATE INDEX idx_analysis_candidates_target ON analysis_candidates(target_type, target_id)")
        db.execSQL("CREATE INDEX idx_analysis_candidates_run ON analysis_candidates(run_id)")
        db.execSQL("CREATE INDEX idx_memories_always_load ON memories(always_load) WHERE always_load = 1")
        db.execSQL("CREATE INDEX idx_memories_world ON memories(world_id)")
        db.execSQL("CREATE INDEX idx_memories_rp_character ON memories(roleplay_character_id)")
        db.execSQL("CREATE INDEX idx_memories_campaign ON memories(campaign_id)")
        db.execSQL("CREATE INDEX idx_memories_project ON memories(project_id)")
        db.execSQL("CREATE INDEX idx_memcomp_companion ON memory_companions(companion_id)")
        db.execSQL("CREATE INDEX idx_memworlds_world ON memory_worlds(world_id)")
        db.execSQL("CREATE INDEX idx_memcampaigns_campaign ON memory_campaigns(campaign_id)")
        db.execSQL("CREATE INDEX idx_memrpchars_rp ON memory_roleplay_characters(roleplay_character_id)")
        db.execSQL("CREATE INDEX idx_memprojects_project ON memory_projects(project_id)")
        db.execSQL("CREATE INDEX idx_supersessions_old ON memory_supersessions(old_memory_id)")
        db.execSQL("CREATE INDEX idx_possible_match_hints_existing ON memory_possible_match_hints(existing_memory_id)")
        db.execSQL("CREATE INDEX idx_changelog_memory ON change_log(memory_id)")
        createMemorySourcesTable(db)
        createMemoryHandlingPreferencesTable(db)
        ScannerComparisonCache.createTables(db)
        db.execSQL("CREATE INDEX idx_proposals_pending ON proposals(status) WHERE status = 'pending'")
        db.execSQL("CREATE INDEX idx_card_entries_card ON card_entries(card_type, card_id)")
        db.execSQL("CREATE INDEX idx_cpm_member ON campaign_party_members(party_member_id)")
        db.execSQL("CREATE INDEX idx_rp_tag_links_target ON rp_tag_links(target_type, target_id)")
        RuleBooks.create(db)
        db.execSQL("CREATE INDEX idx_model_rules_status ON model_rules(status)")
        db.execSQL("CREATE INDEX idx_model_rule_tag_links_tag ON model_rule_tag_links(tag_id)")

        val now = nowIso()
        db.execSQL("INSERT INTO meta (key, value) VALUES (?, ?)", arrayOf(META_SCHEMA_VERSION, "1.11.0"))
        addDateColumns(db)
        // A fresh install is created at the latest schema, so db_migration
        // starts at the current DATABASE_VERSION (never re-runs onUpgrade steps).
        PendingReviewStorage.create(db)
        db.execSQL("INSERT INTO meta (key, value) VALUES (?, ?)", arrayOf(META_DB_MIGRATION, DATABASE_VERSION.toString()))
        db.execSQL(
            "INSERT INTO meta (key, value) VALUES (?, ?)",
            arrayOf(META_SCAN_SOURCE_MIGRATION, "complete")
        )
        db.execSQL("INSERT INTO app_state (id) VALUES (1)")
        // Archivist defaults mirror the public template: memory work automatic,
        // anything touching rules or identity proposed.
        db.execSQL(
            "INSERT INTO archivist_settings (id, run_trigger, harvest_generosity, autonomy_json, notes) VALUES (1, ?, ?, ?, ?)",
            arrayOf(
                "manual", "generous",
                "{\"facts_and_episodes\":\"auto\",\"corrections\":\"auto\",\"pattern_harvest\":\"auto\"," +
                    "\"protection_marking\":\"auto\",\"relationship_notes\":\"auto\"," +
                    "\"companion_essence_and_limits\":\"propose\",\"modes_and_directives\":\"propose\"," +
                    "\"owner_profile\":\"propose\",\"archivist_settings\":\"propose\"}",
                "Defaults created at first launch ($now); a seed import replaces these."
            )
        )
        // Seed the starter Memory Types once (§5.1). Fresh installs get them
        // here; upgraded installs get them in the v21 migration block, and the
        // Inside Joke Type in the v34 block.
        seedStarterMemoryTypes(db, now)
    }

    /**
     * Insert the starter Memory Types (§5.1) if they are not already
     * present. Idempotent (INSERT OR IGNORE on the stable ids), so it is safe
     * to call from both onCreate and the v21 migration, and a re-run never
     * duplicates or overwrites a Type the user has since renamed. Types the
     * user later deletes are NOT re-seeded — the starter list is a one-time
     * convenience, not a permanent ontology.
     */
    private fun seedStarterMemoryTypes(db: SQLiteDatabase, now: String) {
        for (t in MemoryTypeMigration.STARTER_TYPES) {
            db.execSQL(
                "INSERT OR IGNORE INTO memory_types (type_id, name, created_at) VALUES (?, ?, ?)",
                arrayOf(t.typeId, t.name, now)
            )
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 is the first shipped schema; future migrations are additive steps
        // gated on oldVersion, each ending with an update of meta.db_migration.
        if (oldVersion < 2) {
            // v2 (July 2026): machine-readable record origin ('user' default;
            // 'archivist' reserved for Phase 6 proposals) so later phases can
            // tell user records from archivist-proposed ones. Rows predating
            // the column default to 'user'. (Kept as an already-shipped
            // migration; the app no longer bundles or auto-loads any seed
            // data — memories come only from real conversations and imports.)
            for (table in listOf("memories", "companions", "entities", "modes", "directives")) {
                db.execSQL("ALTER TABLE $table ADD COLUMN origin TEXT NOT NULL DEFAULT 'user'")
            }
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "2")
            )
        }
        if (oldVersion < 3) {
            // v3 (July 2026, Phase 5): the Campaign (roleplay continuity) layer.
            // A new campaigns table plus a nullable memories.campaign_id so
            // game-state facts key to one playthrough. Additive; existing
            // memories default to campaign_id NULL (real-life / non-campaign).
            db.execSQL(
                "CREATE TABLE campaigns (" +
                    "campaign_id TEXT PRIMARY KEY, " +
                    "name TEXT NOT NULL, " +
                    "world_id TEXT REFERENCES worlds(world_id), " +
                    "roleplay_character_id TEXT REFERENCES roleplay_characters(roleplay_character_id), " +
                    "companion_id TEXT REFERENCES companions(companion_id), " +
                    "status TEXT NOT NULL CHECK (status IN ('active','paused','ended','archived')), " +
                    "story_so_far TEXT, " +
                    "created_at TEXT)"
            )
            db.execSQL("ALTER TABLE memories ADD COLUMN campaign_id TEXT REFERENCES campaigns(campaign_id)")
            db.execSQL("CREATE INDEX idx_memories_campaign ON memories(campaign_id)")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "3")
            )
        }
        if (oldVersion < 4) {
            // v4 (July 2026, Phase 5 Stage 2): the memory record restructure —
            // scope categories, Type, projects, statuses (owner_approved_rules
            // §§1–9). New scope values and a 'draft' status require loosening the
            // `memories` CHECK constraints, which SQLite can't do with ALTER, so
            // the table is rebuilt. Foreign keys are OFF here (see onConfigure),
            // so dropping `memories` does not cascade-delete its child rows; the
            // same memory_ids are re-inserted, leaving the children valid.
            db.execSQL(
                "CREATE TABLE projects (" +
                    "project_id TEXT PRIMARY KEY, " +
                    "name TEXT NOT NULL, " +
                    "status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('active','archived')), " +
                    "created_at TEXT, " +
                    "updated_at TEXT)"
            )

            db.execSQL(
                "CREATE TABLE memories_new (" +
                    "memory_id TEXT PRIMARY KEY, " +
                    "scope TEXT NOT NULL CHECK (scope IN ('global','real_life','companion','project','world','campaign','rp_character')), " +
                    "kind TEXT NOT NULL, " +
                    "title TEXT NOT NULL, " +
                    "content TEXT NOT NULL, " +
                    "embedding_text TEXT, " +
                    "tags_json TEXT DEFAULT '[]', " +
                    "importance INTEGER NOT NULL DEFAULT 3, " +
                    "always_load INTEGER NOT NULL DEFAULT 0, " +
                    "world_id TEXT REFERENCES worlds(world_id), " +
                    "roleplay_character_id TEXT REFERENCES roleplay_characters(roleplay_character_id), " +
                    "campaign_id TEXT REFERENCES campaigns(campaign_id), " +
                    "project_id TEXT REFERENCES projects(project_id), " +
                    "protection_json TEXT, " +
                    "mode_hints_json TEXT DEFAULT '[]', " +
                    "provenance_source TEXT, " +
                    "provenance_confidence TEXT, " +
                    "provenance_noted_on TEXT, " +
                    "provenance_context TEXT, " +
                    "created_at TEXT NOT NULL, " +
                    "updated_at TEXT, " +
                    "status TEXT NOT NULL CHECK (status IN ('draft','active','archived','superseded')), " +
                    "supersedes TEXT REFERENCES memories(memory_id), " +
                    "origin TEXT NOT NULL DEFAULT 'user')"
            )

            // Migrate rows. Type: unrecognized kind -> 'fact' (single user; owner
            // approved this lossy simplicity). Scope: companion-scoped rows stay
            // companion; otherwise a campaign/world/rp link promotes the row to
            // that specific category; plain global stays global. project_id is
            // NULL for every pre-existing row (no project scope existed before).
            db.execSQL(
                "INSERT INTO memories_new (memory_id, scope, kind, title, content, embedding_text, " +
                    "tags_json, importance, always_load, world_id, roleplay_character_id, campaign_id, " +
                    "project_id, protection_json, mode_hints_json, provenance_source, provenance_confidence, " +
                    "provenance_noted_on, provenance_context, created_at, updated_at, status, supersedes, origin) " +
                    "SELECT memory_id, " +
                    "CASE " +
                    "WHEN scope = 'companion' THEN 'companion' " +
                    "WHEN campaign_id IS NOT NULL THEN 'campaign' " +
                    "WHEN roleplay_character_id IS NOT NULL THEN 'rp_character' " +
                    "WHEN world_id IS NOT NULL THEN 'world' " +
                    "WHEN scope = 'global' THEN 'global' " +
                    "ELSE 'global' END, " +
                    "CASE WHEN kind IN ('fact','preference','event','status','instruction','lore') THEN kind ELSE 'fact' END, " +
                    "title, content, embedding_text, tags_json, importance, always_load, world_id, " +
                    "roleplay_character_id, campaign_id, NULL, protection_json, mode_hints_json, " +
                    "provenance_source, provenance_confidence, provenance_noted_on, provenance_context, " +
                    "created_at, updated_at, status, supersedes, origin FROM memories"
            )

            db.execSQL("DROP TABLE memories")
            db.execSQL("ALTER TABLE memories_new RENAME TO memories")

            // Recreate the indexes that lived on the old memories table, plus the
            // new project index.
            db.execSQL("CREATE INDEX idx_memories_status ON memories(status)")
            db.execSQL("CREATE INDEX idx_memories_always_load ON memories(always_load) WHERE always_load = 1")
            db.execSQL("CREATE INDEX idx_memories_world ON memories(world_id)")
            db.execSQL("CREATE INDEX idx_memories_rp_character ON memories(roleplay_character_id)")
            db.execSQL("CREATE INDEX idx_memories_campaign ON memories(campaign_id)")
            db.execSQL("CREATE INDEX idx_memories_project ON memories(project_id)")

            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "4")
            )
        }
        if (oldVersion < 5) {
            // v5 (July 2026, Phase 5 Stage 2): named target scopes become
            // multi-select (owner_approved_rules §2). New join tables mirror
            // memory_companions; the single columns stay as the primary-target
            // mirror. Existing memories are backfilled from those columns so
            // every current link survives as a (single-element) target set.
            db.execSQL(
                "CREATE TABLE memory_worlds (" +
                    "memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                    "world_id TEXT NOT NULL REFERENCES worlds(world_id), " +
                    "PRIMARY KEY (memory_id, world_id))"
            )
            db.execSQL(
                "CREATE TABLE memory_campaigns (" +
                    "memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                    "campaign_id TEXT NOT NULL REFERENCES campaigns(campaign_id), " +
                    "PRIMARY KEY (memory_id, campaign_id))"
            )
            db.execSQL(
                "CREATE TABLE memory_roleplay_characters (" +
                    "memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                    "roleplay_character_id TEXT NOT NULL REFERENCES roleplay_characters(roleplay_character_id), " +
                    "PRIMARY KEY (memory_id, roleplay_character_id))"
            )
            db.execSQL(
                "CREATE TABLE memory_projects (" +
                    "memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                    "project_id TEXT NOT NULL REFERENCES projects(project_id), " +
                    "PRIMARY KEY (memory_id, project_id))"
            )
            db.execSQL("INSERT INTO memory_worlds (memory_id, world_id) SELECT memory_id, world_id FROM memories WHERE world_id IS NOT NULL")
            db.execSQL("INSERT INTO memory_campaigns (memory_id, campaign_id) SELECT memory_id, campaign_id FROM memories WHERE campaign_id IS NOT NULL")
            db.execSQL("INSERT INTO memory_roleplay_characters (memory_id, roleplay_character_id) SELECT memory_id, roleplay_character_id FROM memories WHERE roleplay_character_id IS NOT NULL")
            db.execSQL("INSERT INTO memory_projects (memory_id, project_id) SELECT memory_id, project_id FROM memories WHERE project_id IS NOT NULL")
            db.execSQL("CREATE INDEX idx_memworlds_world ON memory_worlds(world_id)")
            db.execSQL("CREATE INDEX idx_memcampaigns_campaign ON memory_campaigns(campaign_id)")
            db.execSQL("CREATE INDEX idx_memrpchars_rp ON memory_roleplay_characters(roleplay_character_id)")
            db.execSQL("CREATE INDEX idx_memprojects_project ON memory_projects(project_id)")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "5")
            )
        }
        if (oldVersion < 6) {
            // v6 (July 2026, Stage 3.3): the freshness cooldown — a persisted
            // record of when each entry last reached a prompt, per chat, plus
            // the per-chat turn clock it is measured against. Purely additive.
            db.execSQL(
                "CREATE TABLE injection_cooldowns (" +
                    "chat_id TEXT NOT NULL, " +
                    "source_type TEXT NOT NULL, " +
                    "entry_id TEXT NOT NULL, " +
                    "last_injected_turn INTEGER NOT NULL, " +
                    "last_injected_at TEXT, " +
                    "PRIMARY KEY (chat_id, source_type, entry_id))"
            )
            db.execSQL(
                "CREATE TABLE chat_turn_counters (" +
                    "chat_id TEXT PRIMARY KEY, " +
                    "turn INTEGER NOT NULL)"
            )
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "6")
            )
        }
        if (oldVersion < 7) {
            // v7 (July 2026, Stage 3.6a): the roleplay card + tag layer
            // (roleplay_cards_and_tags_spec.md §6, rescoped Stage 3.6 of the
            // RAG engine work order). Additive except the `worlds` rebuild:
            // its status CHECK gains 'archived' (for the §5 Archive sections),
            // which SQLite can't loosen with ALTER — same recipe as v4,
            // foreign keys are OFF during the migration (onConfigure) so the
            // drop doesn't cascade into campaigns/memories/memory_worlds/
            // transcripts; the same world_ids are re-inserted. (v7 originally
            // mapped premise/rules onto the spec's Premise-Vibe/Magic-Rules
            // fields — SUPERSEDED by the owner's July 7 ruling, spec §8a:
            // v8 adds fresh premise_vibe/magic_rules columns and the old
            // columns go dormant. The SQL below is unchanged history.)
            db.execSQL(
                "CREATE TABLE worlds_new (" +
                    "world_id TEXT PRIMARY KEY, " +
                    "name TEXT NOT NULL, " +
                    "premise TEXT NOT NULL, " +
                    "rules TEXT, " +
                    "cosmology TEXT, " +
                    "companion_ids_json TEXT DEFAULT '[]', " +
                    "status TEXT NOT NULL CHECK (status IN ('active','dormant','ended','archived')), " +
                    "created_at TEXT)"
            )
            db.execSQL(
                "INSERT INTO worlds_new (world_id, name, premise, rules, cosmology, companion_ids_json, status, created_at) " +
                    "SELECT world_id, name, premise, rules, NULL, companion_ids_json, status, created_at FROM worlds"
            )
            db.execSQL("DROP TABLE worlds")
            db.execSQL("ALTER TABLE worlds_new RENAME TO worlds")

            // User RP-character card Zone 1 (spec §6a) — additive columns; the
            // pre-card description/arc columns stay untouched.
            for (column in listOf("species", "char_class", "core_personality", "physical_description", "goals_drives")) {
                db.execSQL("ALTER TABLE roleplay_characters ADD COLUMN $column TEXT")
            }

            // Campaign card Zone 1 "bookmark" (spec §6d).
            db.execSQL("ALTER TABLE campaigns ADD COLUMN quest_anchor TEXT")
            db.execSQL("ALTER TABLE campaigns ADD COLUMN active_scene TEXT")

            // NPC party-member roster + campaign links (spec §4/§6b).
            db.execSQL(
                "CREATE TABLE party_members (" +
                    "party_member_id TEXT PRIMARY KEY, " +
                    "name TEXT NOT NULL, " +
                    "species TEXT, " +
                    "char_class TEXT, " +
                    "core_personality TEXT, " +
                    "physical_description TEXT, " +
                    "goals_drives TEXT, " +
                    "speech_style TEXT, " +
                    "status TEXT NOT NULL DEFAULT 'alive' CHECK (status IN ('alive','incapacitated','dead','enemy')), " +
                    "archived INTEGER NOT NULL DEFAULT 0, " +
                    "created_at TEXT NOT NULL, " +
                    "updated_at TEXT)"
            )
            db.execSQL(
                "CREATE TABLE campaign_party_members (" +
                    "campaign_id TEXT NOT NULL REFERENCES campaigns(campaign_id), " +
                    "party_member_id TEXT NOT NULL REFERENCES party_members(party_member_id), " +
                    "PRIMARY KEY (campaign_id, party_member_id))"
            )

            // Zone 2 card entries — one polymorphic table for all four card
            // types; reference columns are soft by design (see onCreate).
            db.execSQL(
                "CREATE TABLE card_entries (" +
                    "entry_id TEXT PRIMARY KEY, " +
                    "card_type TEXT NOT NULL CHECK (card_type IN ('rp_character','party_member','world','campaign')), " +
                    "card_id TEXT NOT NULL, " +
                    "section TEXT NOT NULL, " +
                    "name TEXT NOT NULL, " +
                    "description TEXT, " +
                    "entry_kind TEXT, " +
                    "quantity INTEGER, " +
                    "parent_entry_id TEXT, " +
                    "world_entry_id TEXT, " +
                    "party_member_id TEXT, " +
                    "holder TEXT, " +
                    "significance TEXT, " +
                    "cast_identity TEXT, " +
                    "cast_disposition TEXT, " +
                    "cast_status TEXT, " +
                    "location_condition TEXT, " +
                    "location_changes TEXT, " +
                    "created_at TEXT NOT NULL, " +
                    "updated_at TEXT)"
            )

            // The roleplay-realm tag pool + polymorphic links (spec §3).
            // Starts EMPTY — no starter tags, ever.
            db.execSQL(
                "CREATE TABLE rp_tags (" +
                    "tag_id TEXT PRIMARY KEY, " +
                    "name TEXT NOT NULL, " +
                    "auto_trigger INTEGER NOT NULL DEFAULT 1, " +
                    "created_at TEXT)"
            )
            db.execSQL(
                "CREATE TABLE rp_tag_links (" +
                    "tag_id TEXT NOT NULL REFERENCES rp_tags(tag_id) ON DELETE CASCADE, " +
                    "target_type TEXT NOT NULL CHECK (target_type IN ('card_entry','rp_character','party_member','world','campaign','memory')), " +
                    "target_id TEXT NOT NULL, " +
                    "PRIMARY KEY (tag_id, target_type, target_id))"
            )

            db.execSQL("CREATE INDEX idx_card_entries_card ON card_entries(card_type, card_id)")
            db.execSQL("CREATE INDEX idx_cpm_member ON campaign_party_members(party_member_id)")
            db.execSQL("CREATE INDEX idx_rp_tag_links_target ON rp_tag_links(target_type, target_id)")

            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "7")
            )
        }
        if (oldVersion < 8) {
            // v8 (July 2026, pre-3.6b): fresh world-core columns. The owner
            // ruled (spec §8a) that the new cards must NOT reuse or migrate
            // the old free-text blocks, superseding v7's premise/rules
            // mapping — so Premise/Vibe and Magic Rules get their own empty
            // columns and the old premise/rules go dormant (kept only so old
            // backups still import). Deliberately NO data copy.
            db.execSQL("ALTER TABLE worlds ADD COLUMN premise_vibe TEXT")
            db.execSQL("ALTER TABLE worlds ADD COLUMN magic_rules TEXT")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "8")
            )
        }
        if (oldVersion < 9) {
            // v9 (July 2026, Stage 4): model rules (owner_approved_rules §11).
            // Purely additive; both tables start empty — the user creates
            // every profile, and rule drafts arrive only with Phase 6 filing.
            // profile_id NULL = the "Needs review" (unassigned) section.
            db.execSQL(
                "CREATE TABLE model_rule_profiles (" +
                    "profile_id TEXT PRIMARY KEY, " +
                    "nickname TEXT NOT NULL, " +
                    "model_strings_json TEXT NOT NULL DEFAULT '[]', " +
                    "created_at TEXT NOT NULL, " +
                    "updated_at TEXT)"
            )
            db.execSQL(
                "CREATE TABLE model_rules (" +
                    "rule_id TEXT PRIMARY KEY, " +
                    "profile_id TEXT REFERENCES model_rule_profiles(profile_id), " +
                    "text TEXT NOT NULL, " +
                    "status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('draft','active')), " +
                    "source_model_string TEXT, " +
                    "created_at TEXT NOT NULL, " +
                    "updated_at TEXT)"
            )
            db.execSQL("CREATE INDEX idx_model_rules_profile ON model_rules(profile_id)")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "9")
            )
        }
        if (oldVersion < 10) {
            // v10 (July 2026, Stage 4 redesign, §11 Revision 5): the owner
            // replaced the profile/group model with a model-string-primary +
            // tags model. The v9 tables never shipped a way to create data
            // (no UI, no Phase 6 filing), so this rebuild simply drops them and
            // creates the new shape — no data to preserve. model_rules gains
            // model_strings_json and loses profile_id; model_rule_profiles is
            // dropped; model_rule_tags + model_rule_tag_links are added.
            db.execSQL("DROP INDEX IF EXISTS idx_model_rules_profile")
            db.execSQL("DROP TABLE IF EXISTS model_rules")
            db.execSQL("DROP TABLE IF EXISTS model_rule_profiles")
            db.execSQL(
                "CREATE TABLE model_rules (" +
                    "rule_id TEXT PRIMARY KEY, " +
                    "text TEXT NOT NULL, " +
                    "model_strings_json TEXT NOT NULL DEFAULT '[]', " +
                    "status TEXT NOT NULL DEFAULT 'active' CHECK (status IN ('draft','active')), " +
                    "source_model_string TEXT, " +
                    "created_at TEXT NOT NULL, " +
                    "updated_at TEXT)"
            )
            db.execSQL(
                "CREATE TABLE model_rule_tags (" +
                    "tag_id TEXT PRIMARY KEY, " +
                    "name TEXT NOT NULL, " +
                    "created_at TEXT NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE model_rule_tag_links (" +
                    "rule_id TEXT NOT NULL, " +
                    "tag_id TEXT NOT NULL, " +
                    "PRIMARY KEY (rule_id, tag_id))"
            )
            db.execSQL("CREATE INDEX idx_model_rules_status ON model_rules(status)")
            db.execSQL("CREATE INDEX idx_model_rule_tag_links_tag ON model_rule_tag_links(tag_id)")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "10")
            )
        }
        if (oldVersion < 11) {
            // v11 (July 2026, Phase 6): Archivist run history. Purely
            // additive; starts empty — rows are written only by real analysis
            // runs. See the onCreate comment for what it powers.
            db.execSQL(
                "CREATE TABLE archivist_runs (" +
                    "run_id TEXT PRIMARY KEY, " +
                    "started_at TEXT NOT NULL, " +
                    "finished_at TEXT, " +
                    "status TEXT NOT NULL CHECK (status IN ('complete','failed')), " +
                    "chat_ids_json TEXT NOT NULL DEFAULT '[]', " +
                    "transcript_ids_json TEXT NOT NULL DEFAULT '[]', " +
                    "memory_ids_json TEXT NOT NULL DEFAULT '[]', " +
                    "rule_ids_json TEXT NOT NULL DEFAULT '[]', " +
                    "found_count INTEGER NOT NULL DEFAULT 0, " +
                    "failed_chat_ids_json TEXT NOT NULL DEFAULT '[]', " +
                    "error TEXT)"
            )
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "11")
            )
        }
        if (oldVersion < 12) {
            // v12 (July 2026, Phase 6): the status/failure wording spec needs
            // each run row to carry its display outcome and dominant failure
            // reason (archivist_status_wording_spec.md). Additive.
            db.execSQL("ALTER TABLE archivist_runs ADD COLUMN outcome TEXT")
            db.execSQL("ALTER TABLE archivist_runs ADD COLUMN failure_reason TEXT")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "12")
            )
        }
        if (oldVersion < 13) {
            // v13 (July 2026, Phase 6): Archivist card-placement suggestions
            // (phase6_card_suggestions_and_icons_design.md §2/§7 + the July 8
            // evening rulings). A roleplay DRAFT may carry a proposed card +
            // section, pre-selecting the Add-to-Card / Link dropdowns and
            // giving the row its outline treatment. Draft-only metadata: it
            // is cleared when the draft is accepted without a card and dies
            // with the row on convert/delete; never exported. Additive.
            db.execSQL("ALTER TABLE memories ADD COLUMN suggested_card_type TEXT")
            db.execSQL("ALTER TABLE memories ADD COLUMN suggested_card_id TEXT")
            db.execSQL("ALTER TABLE memories ADD COLUMN suggested_section TEXT")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "13")
            )
        }
        if (oldVersion < 14) {
            // v14 (July 2026, Phase 6): rejected-draft tracking (owner
            // preference, round-3 rulings). Deleting a Memory Assistant
            // DRAFT counts as rejecting it: rerunning the same analysis must
            // not immediately recreate the exact same draft. Rejection is
            // deliberately SPECIFIC — exact title+content hash, scoped to
            // the source conversation — never a broad similarity rule that
            // could swallow useful memories. Device-local, never exported,
            // emptied by Reset memories. Additive.
            db.execSQL(
                "CREATE TABLE rejected_drafts (" +
                    "content_hash TEXT NOT NULL, " +
                    "chat_key TEXT NOT NULL, " +
                    "deleted_at TEXT NOT NULL, " +
                    "PRIMARY KEY (content_hash, chat_key))"
            )
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "14")
            )
        }
        if (oldVersion < 15) {
            // v15 (July 2026, Profile Images): a My Persona and a user-side
            // Roleplay Character may each reference a saved Profile Image by
            // its bare hash. The image catalog/files live in the separate
            // unencrypted profile_images.db — this only stores the reference.
            // NULL means no image. Additive.
            db.execSQL("ALTER TABLE user_personas ADD COLUMN image_ref TEXT")
            db.execSQL("ALTER TABLE roleplay_characters ADD COLUMN image_ref TEXT")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "15")
            )
        }

        if (oldVersion < 16) {
            // v16 (July 2026, Profile Images phase 8): a My Persona carries a
            // short description shown as its list-row subtitle. The editor's
            // Short Description field existed before this column and was
            // discarded on save; it now persists here. NULL means none.
            // Additive.
            db.execSQL("ALTER TABLE user_personas ADD COLUMN short_description TEXT")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "16")
            )
        }

        if (oldVersion < 17) {
            // v17 (July 2026, external-memory counterplan Step 1.3): run
            // integrity and rename-safe rejection identity.
            //
            // transcripts: campaign_id/project_id complete the typed scene
            // context stamped at capture (§4(e)); existing rows stay NULL —
            // scene identity is never inferred after the fact. claim_run_id
            // is the analysis claim seal (§4(a)); NULL = unclaimed.
            db.execSQL("ALTER TABLE transcripts ADD COLUMN campaign_id TEXT")
            db.execSQL("ALTER TABLE transcripts ADD COLUMN project_id TEXT")
            db.execSQL("ALTER TABLE transcripts ADD COLUMN claim_run_id TEXT")
            // memories: the source chat id of learned-from-chat records —
            // the rename-safe rejected-draft anchor (§4(c)). Legacy rows
            // stay NULL; deletion falls back to hashing the filing-time
            // chat name in provenance_context (exactly as reliable as the
            // old behavior, no worse).
            db.execSQL("ALTER TABLE memories ADD COLUMN source_chat_id TEXT")
            // archivist_runs: allow status 'running' (the durable active-run
            // record) and add the claim transport. SQLite cannot loosen a
            // CHECK with ALTER, so the table is rebuilt (same pattern as v4/
            // v7; FKs are off during migration via onConfigure).
            db.execSQL(
                "CREATE TABLE archivist_runs_v17 (" +
                    "run_id TEXT PRIMARY KEY, " +
                    "started_at TEXT NOT NULL, " +
                    "finished_at TEXT, " +
                    "status TEXT NOT NULL CHECK (status IN ('running','complete','failed')), " +
                    "chat_ids_json TEXT NOT NULL DEFAULT '[]', " +
                    "transcript_ids_json TEXT NOT NULL DEFAULT '[]', " +
                    "memory_ids_json TEXT NOT NULL DEFAULT '[]', " +
                    "rule_ids_json TEXT NOT NULL DEFAULT '[]', " +
                    "found_count INTEGER NOT NULL DEFAULT 0, " +
                    "failed_chat_ids_json TEXT NOT NULL DEFAULT '[]', " +
                    "error TEXT, " +
                    "outcome TEXT, " +
                    "failure_reason TEXT, " +
                    "transport TEXT NOT NULL DEFAULT 'api')"
            )
            db.execSQL(
                "INSERT INTO archivist_runs_v17 (run_id, started_at, finished_at, status, " +
                    "chat_ids_json, transcript_ids_json, memory_ids_json, rule_ids_json, " +
                    "found_count, failed_chat_ids_json, error, outcome, failure_reason) " +
                    "SELECT run_id, started_at, finished_at, status, chat_ids_json, " +
                    "transcript_ids_json, memory_ids_json, rule_ids_json, found_count, " +
                    "failed_chat_ids_json, error, outcome, failure_reason FROM archivist_runs"
            )
            db.execSQL("DROP TABLE archivist_runs")
            db.execSQL("ALTER TABLE archivist_runs_v17 RENAME TO archivist_runs")
            // rejected_drafts: rekey from the mutable chat NAME to the chat
            // id (§4(c)). Chat ids are the SHA-256 of the name, so existing
            // rows convert exactly; a rename before this migration already
            // defeated the old key, so nothing is lost that was not already
            // lost. OR REPLACE guards the (content_hash, chat_key) PK.
            val rekey = ArrayList<Pair<String, String>>()
            db.rawQuery(
                "SELECT DISTINCT chat_key FROM rejected_drafts WHERE chat_key != ''",
                emptyArray<String>()
            ).use {
                while (it.moveToNext()) {
                    val old = it.getString(0) ?: continue
                    rekey.add(old to Hash.hash(old))
                }
            }
            for ((old, new) in rekey) {
                db.execSQL(
                    "UPDATE OR REPLACE rejected_drafts SET chat_key = ? WHERE chat_key = ?",
                    arrayOf(new, old)
                )
            }
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "17")
            )
        }
        if (oldVersion < 18) {
            // v18 (Step 1.7): the Lorebook Memories analysis type. A run in
            // that mode files keyword-triggered lore book entry suggestions
            // into lorebook_suggestions (reviewed in the Lorebooks Pending
            // area) instead of memory drafts; rejected_lore_suggestions is the
            // rename-safe rejection anchor so a rerun never refiles a deleted
            // suggestion. Both additive; existing installs get empty tables.
            db.execSQL(
                "CREATE TABLE lorebook_suggestions (" +
                    "suggestion_id TEXT PRIMARY KEY, " +
                    "run_id TEXT, " +
                    "content TEXT NOT NULL, " +
                    "triggers_json TEXT NOT NULL DEFAULT '[]', " +
                    "source_chat_id TEXT, " +
                    "source_chat_name TEXT, " +
                    "assigned_lorebook_id TEXT, " +
                    "created_at TEXT NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE rejected_lore_suggestions (" +
                    "content_hash TEXT NOT NULL, " +
                    "chat_key TEXT NOT NULL, " +
                    "deleted_at TEXT NOT NULL, " +
                    "PRIMARY KEY (content_hash, chat_key))"
            )
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "18")
            )
        }
        if (oldVersion < 19) {
            // v19 (Step 1.7): each run row records which analysis type produced
            // it — 'associative' (saved-memory drafts) or 'lorebook' (keyword-
            // triggered lore book entry suggestions). The Recent Memory Analysis
            // list and Rerun read the run's OWN type instead of the picker's
            // current selection, so a Lorebook run always reads back as one and a
            // rerun never silently converts. Additive; every pre-existing run
            // predates the Lorebook type and is therefore 'associative'.
            db.execSQL("ALTER TABLE archivist_runs ADD COLUMN analysis_type TEXT NOT NULL DEFAULT 'associative'")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "19")
            )
        }
        if (oldVersion < 20) {
            // v20 (Step 1.5): Possible Match resolution history. One new memory
            // may supersede SEVERAL checked old memories (owner ruling), which
            // the single memories.supersedes column cannot represent. Additive;
            // existing installs get an empty table and keep any legacy single
            // supersedes pointer untouched. Both foreign keys cascade on delete
            // so a superseded memory stays permanently deletable.
            db.execSQL(
                "CREATE TABLE memory_supersessions (" +
                    "new_memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                    "old_memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                    "at TEXT NOT NULL, " +
                    "PRIMARY KEY (new_memory_id, old_memory_id))"
            )
            db.execSQL("CREATE INDEX idx_supersessions_old ON memory_supersessions(old_memory_id)")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "20")
            )
        }
        if (oldVersion < 21) {
            // v21 (Phase 1: Storage Compatibility, canonical recovery plan §5,
            // §7, §8.10). Non-destructive: no memory is deleted and every row's
            // values (importance, targets, lifecycle, timestamps, the legacy
            // kind/title baggage) are preserved. The memories table is rebuilt
            // only to change column DEFAULTS and add type_id, so an upgraded
            // store ends up schema-identical to a fresh v21 install.
            val now = nowIso()

            // 1) User-owned Memory Types, seeded with the five starters (§5.1).
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS memory_types (" +
                    "type_id TEXT PRIMARY KEY, " +
                    "name TEXT NOT NULL, " +
                    "created_at TEXT NOT NULL)"
            )
            seedStarterMemoryTypes(db, now)

            // 2) Rebuild `memories` so an upgraded database has the SAME schema
            //    as a fresh v21 install: add type_id, set importance DEFAULT 0
            //    (so new memories default to neutral 0 on both fresh and upgraded
            //    stores, never the legacy 3), and give the retired title/kind
            //    columns an inert '' default. Foreign keys are OFF during this
            //    migration (see onConfigure), so dropping `memories` does not
            //    cascade-delete its child rows; the same memory_ids are
            //    re-inserted, leaving embeddings, target joins, supersessions,
            //    and change-log rows valid — the v4/v7 precedent. Every existing
            //    row is copied verbatim: importance, title, kind, scope, targets,
            //    lifecycle, and timestamps are preserved unchanged.
            db.execSQL(
                "CREATE TABLE memories_new (" +
                    "memory_id TEXT PRIMARY KEY, " +
                    "scope TEXT NOT NULL CHECK (scope IN ('global','real_life','companion','project','world','campaign','rp_character')), " +
                    "kind TEXT NOT NULL DEFAULT '', " +
                    "type_id TEXT REFERENCES memory_types(type_id), " +
                    "title TEXT NOT NULL DEFAULT '', " +
                    "content TEXT NOT NULL, " +
                    "embedding_text TEXT, " +
                    "tags_json TEXT DEFAULT '[]', " +
                    "importance INTEGER NOT NULL DEFAULT 0, " +
                    "always_load INTEGER NOT NULL DEFAULT 0, " +
                    "world_id TEXT REFERENCES worlds(world_id), " +
                    "roleplay_character_id TEXT REFERENCES roleplay_characters(roleplay_character_id), " +
                    "campaign_id TEXT REFERENCES campaigns(campaign_id), " +
                    "project_id TEXT REFERENCES projects(project_id), " +
                    "protection_json TEXT, " +
                    "mode_hints_json TEXT DEFAULT '[]', " +
                    "provenance_source TEXT, " +
                    "provenance_confidence TEXT, " +
                    "provenance_noted_on TEXT, " +
                    "provenance_context TEXT, " +
                    "created_at TEXT NOT NULL, " +
                    "updated_at TEXT, " +
                    "status TEXT NOT NULL CHECK (status IN ('draft','active','archived','superseded')), " +
                    "supersedes TEXT REFERENCES memories(memory_id), " +
                    "origin TEXT NOT NULL DEFAULT 'user', " +
                    "suggested_card_type TEXT, " +
                    "suggested_card_id TEXT, " +
                    "suggested_section TEXT, " +
                    "source_chat_id TEXT)"
            )
            // Copy every row, computing type_id from the legacy kind: recognized
            // starter kinds map to their seeded Type id; legacy `lore` and any
            // unrecognized or blank kind become type_id = NULL (No Type). This
            // CASE mirrors MemoryTypeMigration.typeIdForLegacyKind exactly.
            db.execSQL(
                "INSERT INTO memories_new (memory_id, scope, kind, title, content, embedding_text, " +
                    "tags_json, importance, always_load, world_id, roleplay_character_id, campaign_id, " +
                    "project_id, protection_json, mode_hints_json, provenance_source, provenance_confidence, " +
                    "provenance_noted_on, provenance_context, created_at, updated_at, status, supersedes, " +
                    "origin, suggested_card_type, suggested_card_id, suggested_section, source_chat_id, type_id) " +
                    "SELECT memory_id, scope, kind, title, content, embedding_text, " +
                    "tags_json, importance, always_load, world_id, roleplay_character_id, campaign_id, " +
                    "project_id, protection_json, mode_hints_json, provenance_source, provenance_confidence, " +
                    "provenance_noted_on, provenance_context, created_at, updated_at, status, supersedes, " +
                    "origin, suggested_card_type, suggested_card_id, suggested_section, source_chat_id, " +
                    "CASE lower(trim(kind)) " +
                    "WHEN 'fact' THEN 'mtype-fact' " +
                    "WHEN 'preference' THEN 'mtype-preference' " +
                    "WHEN 'event' THEN 'mtype-event' " +
                    "WHEN 'status' THEN 'mtype-status' " +
                    "WHEN 'instruction' THEN 'mtype-instruction' " +
                    "ELSE NULL END " +
                    "FROM memories"
            )
            db.execSQL("DROP TABLE memories")
            db.execSQL("ALTER TABLE memories_new RENAME TO memories")
            // Recreate the indexes that lived on memories, plus the new type index.
            db.execSQL("CREATE INDEX idx_memories_status ON memories(status)")
            db.execSQL("CREATE INDEX idx_memories_type ON memories(type_id)")
            db.execSQL("CREATE INDEX idx_memories_always_load ON memories(always_load) WHERE always_load = 1")
            db.execSQL("CREATE INDEX idx_memories_world ON memories(world_id)")
            db.execSQL("CREATE INDEX idx_memories_rp_character ON memories(roleplay_character_id)")
            db.execSQL("CREATE INDEX idx_memories_campaign ON memories(campaign_id)")
            db.execSQL("CREATE INDEX idx_memories_project ON memories(project_id)")

            // 4) Minimal temporary analysis-run storage (§8.10). Empty until the
            //    archiver rework populates it; present now so companion deletion
            //    can already cascade temporary candidates.
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS analysis_run_state (" +
                    "run_id TEXT PRIMARY KEY, " +
                    "chat_id TEXT, " +
                    "frozen_end_marker TEXT, " +
                    "effective_policy_json TEXT, " +
                    "processing_method TEXT, " +
                    "prompt_profile TEXT, " +
                    "chunk_setting TEXT, " +
                    "budgets_json TEXT, " +
                    "chunk_ordinal INTEGER NOT NULL DEFAULT 0, " +
                    "chunk_success_json TEXT NOT NULL DEFAULT '[]', " +
                    "retry_count INTEGER NOT NULL DEFAULT 0, " +
                    "filed INTEGER NOT NULL DEFAULT 0, " +
                    "created_at TEXT NOT NULL, " +
                    "updated_at TEXT)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS analysis_candidates (" +
                    "candidate_id TEXT PRIMARY KEY, " +
                    "run_id TEXT NOT NULL REFERENCES analysis_run_state(run_id) ON DELETE CASCADE, " +
                    "stream TEXT NOT NULL DEFAULT 'general', " +
                    "target_type TEXT, " +
                    "target_id TEXT, " +
                    "candidate_hash TEXT, " +
                    "payload_json TEXT NOT NULL, " +
                    "created_at TEXT NOT NULL)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_analysis_candidates_target ON analysis_candidates(target_type, target_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_analysis_candidates_run ON analysis_candidates(run_id)")

            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "21")
            )
        }
        if (oldVersion < 22) {
            // v22 (Phase 2 review finding 3): a durable companion-deletion marker.
            // Additive only — a new table, no existing data touched. Lets a
            // confirmed companion deletion whose cascade failed or was interrupted
            // be reliably retried instead of silently left incomplete.
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS pending_companion_deletions (" +
                    "companion_id TEXT PRIMARY KEY, " +
                    "requested_at TEXT NOT NULL)"
            )
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "22")
            )
        }
        if (oldVersion < 23) {
            // v23 (Phase 2 review): separate non-memory bookkeeping that marks a
            // Pending draft as Memory Assistant / computer generated, so deleting
            // it records a content rejection without any source metadata on the
            // memory object. Additive only.
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS generated_pending_drafts (" +
                    "memory_id TEXT PRIMARY KEY REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                    "created_at TEXT NOT NULL)"
            )
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "23")
            )
        }
        if (oldVersion < 24) {
            // v24 (Phase 2): drop the five retired provenance/chat-identity
            // columns from the memories table. SQLite does not support DROP
            // COLUMN on older versions — rebuild the table without them.
            // Data in those columns is discarded (no code reads them anymore).
            db.execSQL(
                "CREATE TABLE memories_v24 (" +
                    "memory_id TEXT PRIMARY KEY, " +
                    "scope TEXT NOT NULL CHECK (scope IN ('global','real_life','companion','project','world','campaign','rp_character')), " +
                    "kind TEXT NOT NULL DEFAULT '', " +
                    "type_id TEXT REFERENCES memory_types(type_id), " +
                    "title TEXT NOT NULL DEFAULT '', " +
                    "content TEXT NOT NULL, " +
                    "embedding_text TEXT, " +
                    "tags_json TEXT DEFAULT '[]', " +
                    "importance INTEGER NOT NULL DEFAULT 0, " +
                    "always_load INTEGER NOT NULL DEFAULT 0, " +
                    "world_id TEXT REFERENCES worlds(world_id), " +
                    "roleplay_character_id TEXT REFERENCES roleplay_characters(roleplay_character_id), " +
                    "campaign_id TEXT REFERENCES campaigns(campaign_id), " +
                    "project_id TEXT REFERENCES projects(project_id), " +
                    "protection_json TEXT, " +
                    "mode_hints_json TEXT DEFAULT '[]', " +
                    "created_at TEXT NOT NULL, " +
                    "updated_at TEXT, " +
                    "status TEXT NOT NULL CHECK (status IN ('draft','active','archived','superseded')), " +
                    "supersedes TEXT REFERENCES memories(memory_id), " +
                    "origin TEXT NOT NULL DEFAULT 'user', " +
                    "suggested_card_type TEXT, " +
                    "suggested_card_id TEXT, " +
                    "suggested_section TEXT)"
            )
            db.execSQL(
                "INSERT INTO memories_v24 (memory_id, scope, kind, type_id, title, content, embedding_text, " +
                    "tags_json, importance, always_load, world_id, roleplay_character_id, campaign_id, " +
                    "project_id, protection_json, mode_hints_json, created_at, updated_at, status, supersedes, " +
                    "origin, suggested_card_type, suggested_card_id, suggested_section) " +
                    "SELECT memory_id, scope, kind, type_id, title, content, embedding_text, " +
                    "tags_json, importance, always_load, world_id, roleplay_character_id, campaign_id, " +
                    "project_id, protection_json, mode_hints_json, created_at, updated_at, status, supersedes, " +
                    "origin, suggested_card_type, suggested_card_id, suggested_section FROM memories"
            )
            db.execSQL("DROP TABLE memories")
            db.execSQL("ALTER TABLE memories_v24 RENAME TO memories")
            db.execSQL("CREATE INDEX idx_memories_status ON memories(status)")
            db.execSQL("CREATE INDEX idx_memories_type ON memories(type_id)")
            db.execSQL("CREATE INDEX idx_memories_always_load ON memories(always_load) WHERE always_load = 1")
            db.execSQL("CREATE INDEX idx_memories_world ON memories(world_id)")
            db.execSQL("CREATE INDEX idx_memories_rp_character ON memories(roleplay_character_id)")
            db.execSQL("CREATE INDEX idx_memories_campaign ON memories(campaign_id)")
            db.execSQL("CREATE INDEX idx_memories_project ON memories(project_id)")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "24")
            )
        }
        if (oldVersion < 25) {
            // v25: drop the retired legacy `kind` and `title` columns. Their
            // behavior was already fully retired (kind → user-owned type_id in
            // v21; titles never generated, shown, embedded, ranked, or exported
            // since Phase 1) — this removes the last physical trace so nothing
            // in the schema can suggest the old features back into existence.
            // Rebuild-and-copy per the v4/v7/v21/v24 precedent; every kept
            // column is copied verbatim, no memory row is deleted.
            db.execSQL(
                "CREATE TABLE memories_v25 (" +
                    "memory_id TEXT PRIMARY KEY, " +
                    "scope TEXT NOT NULL CHECK (scope IN ('global','real_life','companion','project','world','campaign','rp_character')), " +
                    "type_id TEXT REFERENCES memory_types(type_id), " +
                    "content TEXT NOT NULL, " +
                    "embedding_text TEXT, " +
                    "tags_json TEXT DEFAULT '[]', " +
                    "importance INTEGER NOT NULL DEFAULT 0, " +
                    "always_load INTEGER NOT NULL DEFAULT 0, " +
                    "world_id TEXT REFERENCES worlds(world_id), " +
                    "roleplay_character_id TEXT REFERENCES roleplay_characters(roleplay_character_id), " +
                    "campaign_id TEXT REFERENCES campaigns(campaign_id), " +
                    "project_id TEXT REFERENCES projects(project_id), " +
                    "protection_json TEXT, " +
                    "mode_hints_json TEXT DEFAULT '[]', " +
                    "created_at TEXT NOT NULL, " +
                    "updated_at TEXT, " +
                    "status TEXT NOT NULL CHECK (status IN ('draft','active','archived','superseded')), " +
                    "supersedes TEXT REFERENCES memories(memory_id), " +
                    "origin TEXT NOT NULL DEFAULT 'user', " +
                    "suggested_card_type TEXT, " +
                    "suggested_card_id TEXT, " +
                    "suggested_section TEXT)"
            )
            db.execSQL(
                "INSERT INTO memories_v25 (memory_id, scope, type_id, content, embedding_text, " +
                    "tags_json, importance, always_load, world_id, roleplay_character_id, campaign_id, " +
                    "project_id, protection_json, mode_hints_json, created_at, updated_at, status, supersedes, " +
                    "origin, suggested_card_type, suggested_card_id, suggested_section) " +
                    "SELECT memory_id, scope, type_id, content, embedding_text, " +
                    "tags_json, importance, always_load, world_id, roleplay_character_id, campaign_id, " +
                    "project_id, protection_json, mode_hints_json, created_at, updated_at, status, supersedes, " +
                    "origin, suggested_card_type, suggested_card_id, suggested_section FROM memories"
            )
            db.execSQL("DROP TABLE memories")
            db.execSQL("ALTER TABLE memories_v25 RENAME TO memories")
            db.execSQL("CREATE INDEX idx_memories_status ON memories(status)")
            db.execSQL("CREATE INDEX idx_memories_type ON memories(type_id)")
            db.execSQL("CREATE INDEX idx_memories_always_load ON memories(always_load) WHERE always_load = 1")
            db.execSQL("CREATE INDEX idx_memories_world ON memories(world_id)")
            db.execSQL("CREATE INDEX idx_memories_rp_character ON memories(roleplay_character_id)")
            db.execSQL("CREATE INDEX idx_memories_campaign ON memories(campaign_id)")
            db.execSQL("CREATE INDEX idx_memories_project ON memories(project_id)")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "25")
            )
        }
        if (oldVersion < 26) {
            // v26: drop the retired chat_key column from rejected_drafts.
            // Source-chat identity was retired for rejection dedup back in
            // Phase 1 (§3.2) — chat_key had stood empty (or, on an
            // in-between device, holding only pre-Phase-1 legacy values)
            // ever since; this removes the last physical trace, matching the
            // memories.kind/title cleanup in v25. Rejections are collapsed
            // to one row per content_hash, keeping the most recent
            // deleted_at for any hash that had rows under several old keys.
            db.execSQL(
                "CREATE TABLE rejected_drafts_v26 (" +
                    "content_hash TEXT PRIMARY KEY, " +
                    "deleted_at TEXT NOT NULL)"
            )
            db.execSQL(
                "INSERT INTO rejected_drafts_v26 (content_hash, deleted_at) " +
                    "SELECT content_hash, MAX(deleted_at) FROM rejected_drafts GROUP BY content_hash"
            )
            db.execSQL("DROP TABLE rejected_drafts")
            db.execSQL("ALTER TABLE rejected_drafts_v26 RENAME TO rejected_drafts")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "26")
            )
        }
        if (oldVersion < 27) {
            // Stage B: reconcile stale API claims BEFORE deriving the initial
            // per-chat bookmarks. Otherwise a dead run could make a pending
            // row look temporarily unavailable while the one-way cutover is
            // being fixed in place.
            val now = nowIso()
            db.execSQL(
                "UPDATE transcripts SET claim_run_id = NULL WHERE claim_run_id IN (" +
                    "SELECT run_id FROM archivist_runs WHERE status = 'running' AND transport = 'api')"
            )
            db.execSQL(
                "UPDATE archivist_runs SET status = 'failed', outcome = 'interrupted', " +
                    "failure_reason = 'interrupted', finished_at = ?, " +
                    "error = 'process ended before bookmark migration' " +
                    "WHERE status = 'running' AND transport = 'api'",
                arrayOf(now)
            )
            db.execSQL(
                "UPDATE transcripts SET claim_run_id = NULL WHERE claim_run_id LIKE 'run-%' " +
                    "AND claim_run_id NOT IN (SELECT run_id FROM archivist_runs)"
            )
            db.execSQL(
                "CREATE TABLE analysis_chat_bookmarks (" +
                    "chat_id TEXT PRIMARY KEY, " +
                    "last_started_at TEXT, " +
                    "last_transcript_id TEXT, " +
                    "skipped_transcript_ids_json TEXT NOT NULL DEFAULT '[]', " +
                    "archive_paused INTEGER NOT NULL DEFAULT 0 CHECK (archive_paused IN (0,1)), " +
                    "updated_at TEXT NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE analysis_chat_ranges (" +
                    "range_id TEXT PRIMARY KEY, " +
                    "run_id TEXT NOT NULL, " +
                    "chat_id TEXT NOT NULL, " +
                    "frozen_end_started_at TEXT, " +
                    "frozen_end_transcript_id TEXT NOT NULL, " +
                    "status TEXT NOT NULL DEFAULT 'running' CHECK (status IN ('running','committed')), " +
                    "created_at TEXT NOT NULL, " +
                    "updated_at TEXT, " +
                    "UNIQUE(run_id, chat_id))"
            )
            db.execSQL(
                "CREATE INDEX idx_transcripts_chat_order ON transcripts(chat_id, started_at, transcript_id)"
            )
            db.execSQL("CREATE INDEX idx_analysis_chat_ranges_run ON analysis_chat_ranges(run_id)")

            initializeBookmarkCutoverTx(db, replaceExisting = true)
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "27")
            )
        }
        if (oldVersion < 28) {
            // Stage D: keep AI-supplied existing-memory relationships as
            // separate Pending-review hints, never as permanent memory data.
            db.execSQL(
                "CREATE TABLE memory_possible_match_hints (" +
                    "draft_memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                    "existing_memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                    "created_at TEXT NOT NULL, " +
                    "PRIMARY KEY (draft_memory_id, existing_memory_id))"
            )
            db.execSQL(
                "CREATE INDEX idx_possible_match_hints_existing " +
                    "ON memory_possible_match_hints(existing_memory_id)"
            )
            db.execSQL(
                "ALTER TABLE analysis_candidates ADD COLUMN chunk_ordinal INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "ALTER TABLE analysis_candidates ADD COLUMN candidate_ordinal INTEGER NOT NULL DEFAULT 0"
            )
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) " +
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "28")
            )
        }
        if (oldVersion < 29) {
            // Model Rules identity redesign: exact endpoint/model pairs live in
            // their own column. The old fuzzy strings remain untouched as
            // legacy targets until an unambiguous local identity is known or
            // the user replaces them in the editor.
            db.execSQL(
                "ALTER TABLE model_rules ADD COLUMN model_targets_json TEXT NOT NULL DEFAULT '[]'"
            )
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) " +
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "29")
            )
        }
        if (oldVersion < 30) {
            // Memory-id hardening. The tombstone gains the deleted record's
            // birth timestamp so a restore of a deleted memory can be told apart
            // from a different memory reusing its freed id. Existing tombstones
            // keep created_at = NULL (unknown birth). Already-valid ids are
            // preserved verbatim — this step NEVER rewrites an id. Any existing
            // non-canonical associative id is grandfathered; we only count them
            // into a meta marker so the condition is observable without changing
            // data (owner ruling: preserve existing identities, do not rewrite).
            // deleted_ids exists on real devices, but guard for any install that
            // reached here without it, then add created_at only if missing.
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS deleted_ids (" +
                    "record_type TEXT NOT NULL, record_id TEXT NOT NULL, " +
                    "deleted_at TEXT NOT NULL, created_at TEXT, " +
                    "PRIMARY KEY (record_type, record_id))"
            )
            if (!hasColumn(db, "deleted_ids", "created_at")) {
                db.execSQL("ALTER TABLE deleted_ids ADD COLUMN created_at TEXT")
            }
            var nonCanonical = 0
            db.query("memories", arrayOf("memory_id"), null, null, null, null, null).use {
                while (it.moveToNext()) {
                    val id = it.getString(0)
                    if (!MemoryId.isCanonical(id, MemoryId.Type.ASSOCIATIVE)) nonCanonical++
                }
            }
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) " +
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_NONCANONICAL_MEMORY_IDS, nonCanonical.toString())
            )
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) " +
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "30")
            )
        }
        if (oldVersion < 31) {
            // Merge-import identity conflicts (cases 4/5). Additive new table.
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS import_conflicts (" +
                    "conflict_id TEXT PRIMARY KEY, " +
                    "kind TEXT NOT NULL CHECK (kind IN ('version','restore')), " +
                    "existing_memory_id TEXT NOT NULL, " +
                    "incoming_memory_id TEXT NOT NULL, " +
                    "incoming_json TEXT NOT NULL, " +
                    "created_at TEXT NOT NULL)"
            )
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) " +
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "31")
            )
        }
        if (oldVersion < 32) {
            // v32: a Glamour's Display Name, plus per-Glamour and per-Roleplay
            // Character chat-name style overrides (Name Style screen). Additive;
            // existing rows and older backups leave every new column NULL,
            // which means "inherit the default".
            db.execSQL("ALTER TABLE user_personas ADD COLUMN display_name TEXT")
            db.execSQL("ALTER TABLE user_personas ADD COLUMN name_font_id TEXT")
            db.execSQL("ALTER TABLE user_personas ADD COLUMN name_size_sp INTEGER")
            db.execSQL("ALTER TABLE user_personas ADD COLUMN name_font_style TEXT")
            db.execSQL("ALTER TABLE roleplay_characters ADD COLUMN name_font_id TEXT")
            db.execSQL("ALTER TABLE roleplay_characters ADD COLUMN name_size_sp INTEGER")
            db.execSQL("ALTER TABLE roleplay_characters ADD COLUMN name_font_style TEXT")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) " +
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "32")
            )
        }
        if (oldVersion < 33) {
            // Optional user-owned browser labels. Existing memories have no title.
            db.execSQL("ALTER TABLE memories ADD COLUMN title TEXT NOT NULL DEFAULT ''")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) " +
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "33")
            )
        }
        if (oldVersion < 34) {
            // The built-in Inside Joke Type and the optional per-memory vibe
            // (owner decisions, November 10 2026). Additive only: no memory
            // changes Type, and existing memories have no vibe.
            ensureInsideJokeType(db)
            if (!hasColumn(db, "memories", "vibe")) {
                db.execSQL("ALTER TABLE memories ADD COLUMN vibe TEXT NOT NULL DEFAULT ''")
            }
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) " +
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "34")
            )
        }
        if (oldVersion < 35) {
            // Memory provenance (development plan M.3). Additive only:
            // existing memories receive no source rows and no dates, and
            // their creation and edit times are unchanged.
            createMemorySourcesTable(db)
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) " +
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "35")
            )
        }
        if (oldVersion < 36) {
            // Memory Handling Preferences (memory plan Phase 2). Additive
            // only: no row is written, so every existing installation reads
            // the defaults until the user changes the setting.
            createMemoryHandlingPreferencesTable(db)
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) " +
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "36")
            )
        }
        if (oldVersion < 37) {
            // Stage 6A: the chat is the scanner's only source. The new
            // progress tables hold message UUID references only. The legacy
            // transcript tables stay until the startup migration
            // (ScanSourceMigration) has recorded each chat's result; it then
            // drops them. Until it completes no scan runs.
            createScanTables(db)
            db.execSQL("ALTER TABLE archivist_runs ADD COLUMN suspended TEXT")
            db.execSQL("ALTER TABLE archivist_runs ADD COLUMN run_kind TEXT NOT NULL DEFAULT 'analyze'")
            db.execSQL("ALTER TABLE archivist_runs ADD COLUMN progress_percent INTEGER")
            db.execSQL("ALTER TABLE archivist_runs ADD COLUMN source_ranges_json TEXT NOT NULL DEFAULT '[]'")
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) " +
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_SCAN_SOURCE_MIGRATION, "pending")
            )
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) " +
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "37")
            )
        }
        if (oldVersion < 38) {
            // Stage 6B.2 (owner approval 2026-11-22): the scanner comparison
            // cache. Additive only: two empty tables of comparison vectors;
            // nothing existing is read or changed.
            ScannerComparisonCache.createTables(db)
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) " +
                    "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_DB_MIGRATION, "38")
            )
        }
        if (oldVersion < 39) {
            PendingReviewStorage.create(db)
            db.execSQL("INSERT INTO meta(key,value) VALUES (?,?) ON CONFLICT(key) DO UPDATE SET value=excluded.value", arrayOf(META_DB_MIGRATION,"39"))
        }
        if (oldVersion < 40) {
            // Source snapshots are additive. Existing sources remain honest
            // about scan details that were never recorded.
            for (column in listOf("scanner_model", "scanned_at", "conversation_name",
                "conversation_started_at", "conversation_ended_at")) {
                if (!hasColumn(db, "memory_sources", column)) {
                    db.execSQL("ALTER TABLE memory_sources ADD COLUMN $column TEXT")
                }
            }
            // Preserve known scanner authorship on older generated drafts even
            // when their original conversation was never recorded. This source
            // remains attached when the draft becomes active.
            db.execSQL("INSERT INTO memory_sources(source_id,memory_id,kind,attached_at,attached_by) " +
                "SELECT 'src-' || lower(hex(randomblob(16))),m.memory_id,'conversation',m.created_at,'memory_assistant' " +
                "FROM memories m JOIN generated_pending_drafts g ON g.memory_id=m.memory_id " +
                "WHERE NOT EXISTS (SELECT 1 FROM memory_sources s WHERE s.memory_id=m.memory_id)")
            db.execSQL("INSERT INTO meta(key,value) VALUES (?,?) ON CONFLICT(key) DO UPDATE SET value=excluded.value", arrayOf(META_DB_MIGRATION,"40"))
        }
        if (oldVersion < 41) {
            createSharing(db)
            db.execSQL("INSERT OR REPLACE INTO meta(key,value) VALUES (?,?)", arrayOf(META_DB_MIGRATION,"41"))
        }
        if (oldVersion < 42) {
            RuleBooks.create(db)
            db.execSQL("INSERT OR REPLACE INTO meta(key,value) VALUES (?,?)", arrayOf(META_DB_MIGRATION,"42"))
        }
        if (oldVersion < 43) {
            addDateColumns(db)
            db.execSQL("INSERT OR REPLACE INTO meta(key,value) VALUES (?,?)", arrayOf(META_DB_MIGRATION,"43"))
        }
    }

    private fun addDateColumns(db: SQLiteDatabase) {
        if (!hasColumn(db, "memories", "important_date"))
            db.execSQL("ALTER TABLE memories ADD COLUMN important_date TEXT")
        if (!hasColumn(db, "memory_handling_preferences", "date_reminders"))
            db.execSQL("ALTER TABLE memory_handling_preferences ADD COLUMN date_reminders INTEGER NOT NULL DEFAULT 1")
    }

    val ruleBooks = RuleBooks(this)

    private fun createSharing(db: SQLiteDatabase) {
        if (!hasColumn(db, "memories", "companion_category"))
            db.execSQL("ALTER TABLE memories ADD COLUMN companion_category TEXT NOT NULL DEFAULT 'history'")
        if (!hasColumn(db, "memories", "companion_audience"))
            db.execSQL("ALTER TABLE memories ADD COLUMN companion_audience TEXT NOT NULL DEFAULT 'private'")
        db.execSQL("CREATE TABLE IF NOT EXISTS memory_readers (" +
            "memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
            "companion_id TEXT NOT NULL REFERENCES companions(companion_id) ON DELETE CASCADE, " +
            "PRIMARY KEY(memory_id, companion_id))")
        for (event in listOf("INSERT", "DELETE", "UPDATE")) {
            db.execSQL("CREATE TRIGGER IF NOT EXISTS review_readers_$event AFTER $event ON memory_readers " +
                "BEGIN UPDATE meta SET value = CAST(value AS INTEGER) + 1 WHERE key = 'review_library_version'; END")
        }
        db.execSQL("CREATE TRIGGER IF NOT EXISTS review_sharing AFTER UPDATE OF companion_category,companion_audience ON memories " +
            "BEGIN UPDATE meta SET value = CAST(value AS INTEGER) + 1 WHERE key = 'review_library_version'; END")
    }

    private fun sharingFor(db: SQLiteDatabase, c: Cursor, id: String): CompanionSharing {
        val audience = c.getStringOrNull("companion_audience") ?: "private"
        return CompanionSharing(c.getStringOrNull("companion_category") ?: "history", audience,
            if (audience == "selected") readJoin(db, "memory_readers", "companion_id", id) else emptyList()).normalized()
    }

    private fun MemoryRecord.effectiveSharing() =
        if (scope == "companion") sharing.normalized() else CompanionSharing()

    /**
     * Memory Scanner progress (Stage 6A). [scan_chat_progress] is one row
     * per scanned chat: its bookmark as message UUID anchors (empty = nothing
     * scanned yet), whether its earlier progress could not be migrated and a
     * complete rescan is due, and the run holding it. [scan_ranges] is one
     * frozen range per chat inside a run, with its validated reading
     * position. [scan_reports] lists chats the Memory Scanner Tool reports
     * on. None of these hold conversation text, and none are exported.
     */
    private fun createScanTables(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS scan_chat_progress (" +
                "chat_id TEXT PRIMARY KEY, " +
                "bookmark_anchor_ids_json TEXT NOT NULL DEFAULT '[]', " +
                "needs_full_rescan INTEGER NOT NULL DEFAULT 0 CHECK (needs_full_rescan IN (0,1)), " +
                "claim_run_id TEXT, " +
                "updated_at TEXT NOT NULL)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS scan_ranges (" +
                "range_id TEXT PRIMARY KEY, " +
                "run_id TEXT NOT NULL, " +
                "chat_id TEXT NOT NULL, " +
                "ordinal INTEGER NOT NULL DEFAULT 0, " +
                "kind TEXT NOT NULL DEFAULT 'scan' CHECK (kind IN ('scan','rerun')), " +
                "start_anchor_ids_json TEXT NOT NULL DEFAULT '[]', " +
                "end_anchor_ids_json TEXT NOT NULL DEFAULT '[]', " +
                "checkpoint_json TEXT, " +
                "created_at TEXT NOT NULL, " +
                "updated_at TEXT, " +
                "UNIQUE(run_id, chat_id))"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_scan_ranges_run ON scan_ranges(run_id)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS scan_reports (" +
                "chat_id TEXT NOT NULL, " +
                "kind TEXT NOT NULL, " +
                "created_at TEXT NOT NULL, " +
                "PRIMARY KEY (chat_id, kind))"
        )
    }

    /**
     * Memory Handling Preferences (memory plan Phase 2, D.12): a single row,
     * id 1, written only when the user saves a preference. An absent row
     * means [MemoryHandlingPreferences.DEFAULT]. Later phases add their
     * preferences (the Always limit, the fade time) as further columns.
     */
    private fun createMemoryHandlingPreferencesTable(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS memory_handling_preferences (" +
                "id INTEGER PRIMARY KEY CHECK (id = 1), " +
                "delete_moves_to_archived INTEGER NOT NULL DEFAULT 1 " +
                "CHECK (delete_moves_to_archived IN (0, 1)))"
        )
    }

    /**
     * One row per supporting source of a memory (M.3), removed with the
     * memory. Kinds and speakers are validated in code, not by CHECK
     * constraints, so a backup from a later version with a new value still
     * restores. No message text is stored.
     */
    private fun createMemorySourcesTable(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS memory_sources (" +
                "source_id TEXT PRIMARY KEY, " +
                "memory_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, " +
                "kind TEXT NOT NULL, " +
                "chat_id TEXT, " +
                "message_id TEXT, " +
                "speaker TEXT, " +
                "speaker_name TEXT, " +
                "speaker_profile_kind TEXT, " +
                "speaker_profile_id TEXT, " +
                "glamour_id TEXT, " +
                "glamour_name TEXT, " +
                "stated_at TEXT, " +
                "attached_at TEXT NOT NULL, " +
                "attached_by TEXT NOT NULL, " +
                "scanner_model TEXT, scanned_at TEXT, conversation_name TEXT, " +
                "conversation_started_at TEXT, conversation_ended_at TEXT)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_memory_sources_memory ON memory_sources(memory_id)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_memory_sources_chat ON memory_sources(chat_id)")
    }

    /** Adds the built-in Inside Joke Type if it is missing. Idempotent. */
    private fun ensureInsideJokeType(db: SQLiteDatabase) {
        val t = MemoryTypeMigration.STARTER_TYPES.first {
            it.typeId == MemoryTypeMigration.INSIDE_JOKE_TYPE_ID
        }
        db.execSQL(
            "INSERT OR IGNORE INTO memory_types (type_id, name, created_at) VALUES (?, ?, ?)",
            arrayOf(t.typeId, t.name, nowIso())
        )
    }

    /**
     * Derive initial bookmarks from a stable snapshot of the legacy queue and
     * install the one-way cutover marker last. The caller owns the transaction;
     * SQLiteOpenHelper wraps onUpgrade in one, and test/import callers do the
     * same explicitly. If any row fails, neither bookmarks nor the marker can
     * commit, so runtime authority is never ambiguous.
     */
    private fun initializeBookmarkCutoverTx(
        db: SQLiteDatabase,
        replaceExisting: Boolean,
        interruptBeforeMarkerForTest: Boolean = false
    ) {
        db.delete("meta", "key = ?", arrayOf(META_ASSOCIATIVE_BOOKMARK_CUTOVER))
        if (replaceExisting) db.delete("analysis_chat_bookmarks", null, null)

        val rowsByChat = linkedMapOf<String, MutableList<AnalysisBookmark.LegacyRow>>()
        db.query(
            "transcripts",
            arrayOf("chat_id", "transcript_id", "started_at", "review_status"),
            "chat_id IS NOT NULL", null, null, null,
            "chat_id ASC, COALESCE(started_at, '') ASC, transcript_id ASC"
        ).use { c ->
            while (c.moveToNext()) {
                val chatId = c.getString(0) ?: continue
                rowsByChat.getOrPut(chatId) { ArrayList() }.add(
                    AnalysisBookmark.LegacyRow(
                        transcriptId = c.getString(1),
                        startedAt = c.getStringOrNull("started_at"),
                        reviewStatus = c.getString(3)
                    )
                )
            }
        }

        val now = nowIso()
        for ((chatId, rows) in rowsByChat) {
            if (!replaceExisting && rowExists(db, "analysis_chat_bookmarks", "chat_id", chatId)) continue
            val archivePaused = try {
                Preferences.getPreferences(appContext, chatId).isChatExcludedFromMemory()
            } catch (_: Exception) {
                false
            }
            val plan = AnalysisBookmark.planMigration(rows, archivePaused)
            db.insertOrThrow("analysis_chat_bookmarks", null, ContentValues().apply {
                put("chat_id", chatId)
                put("last_started_at", plan.boundary?.startedAt)
                put("last_transcript_id", plan.boundary?.transcriptId)
                put("skipped_transcript_ids_json", stringsToJson(plan.skippedTranscriptIds))
                put("archive_paused", if (archivePaused) 1 else 0)
                put("updated_at", now)
            })
        }

        if (interruptBeforeMarkerForTest) {
            throw IllegalStateException("simulated bookmark migration interruption")
        }

        db.execSQL(
            "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
            arrayOf(META_ASSOCIATIVE_BOOKMARK_CUTOVER, "complete")
        )
    }

    /* ---------------------------------------------------------------------- */
    /* meta + health                                                          */
    /* ---------------------------------------------------------------------- */

    fun getMeta(key: String): String? {
        readableDatabase.rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf(key)).use {
            return if (it.moveToFirst()) it.getString(0) else null
        }
    }

    fun setMeta(key: String, value: String) {
        writableDatabase.execSQL(
            "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
            arrayOf(key, value)
        )
    }

    fun deleteMeta(key: String) {
        writableDatabase.delete("meta", "key = ?", arrayOf(key))
    }

    /** Returns null when healthy, otherwise a short description of what failed. */
    fun integrityCheck(): String? {
        return try {
            readableDatabase.rawQuery("PRAGMA integrity_check", emptyArray<String>()).use {
                if (it.moveToFirst()) {
                    val result = it.getString(0)
                    if (result.equals("ok", ignoreCase = true)) null else result
                } else "integrity_check returned no rows"
            }
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
    }

    /** Row counts for the status screen (label -> count). */
    fun counts(): LinkedHashMap<String, Int> {
        val tables = linkedMapOf(
            "companions" to "companions",
            "memories" to "memories",
            "entities" to "entities",
            "modes" to "modes",
            "directives" to "directives",
            "worlds" to "worlds",
            "user_personas" to "user_personas",
            "roleplay_characters" to "roleplay_characters",
            "campaigns" to "campaigns",
            "proposals" to "proposals"
        )
        val out = LinkedHashMap<String, Int>()
        val db = readableDatabase
        for ((label, table) in tables) {
            db.rawQuery("SELECT COUNT(*) FROM $table", emptyArray<String>()).use {
                out[label] = if (it.moveToFirst()) it.getInt(0) else 0
            }
        }
        return out
    }

    /** Retrieval weights [similarity, importance, recency] from the stored
     *  retrieval_policy, or null to use the librarian's defaults. */
    fun getRetrievalWeights(): DoubleArray? {
        val json = readableDatabase.let { db ->
            db.query("retrieval_policy", arrayOf("policy_json"), "id = 1", null, null, null, null).use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } ?: return null
        return try {
            val w = org.json.JSONObject(json).optJSONObject("weights") ?: return null
            doubleArrayOf(
                w.optDouble("similarity", 0.6),
                w.optDouble("importance", 0.3),
                w.optDouble("recency", 0.1)
            )
        } catch (_: Exception) { null }
    }

    fun recordDeletion(recordType: String, recordId: String, createdAt: String? = null) {
        writableDatabase.execSQL(
            "INSERT OR REPLACE INTO deleted_ids (record_type, record_id, deleted_at, created_at) " +
                "VALUES (?, ?, ?, ?)",
            arrayOf(recordType, recordId, nowIso(), createdAt)
        )
    }

    /* ---------------------------------------------------------------------- */
    /* companions (bootstrap + persona sync support)                          */
    /* ---------------------------------------------------------------------- */

    fun findCompanionByAppCharacterId(appCharacterId: String): CompanionRecord? {
        if (appCharacterId.isBlank()) return null
        readableDatabase.query(
            "companions", null, "app_character_id = ?", arrayOf(appCharacterId), null, null, null
        ).use {
            return if (it.moveToFirst()) readCompanion(it, includeHistory = false) else null
        }
    }

    fun getCompanions(): ArrayList<CompanionRecord> {
        val out = ArrayList<CompanionRecord>()
        readableDatabase.query("companions", null, null, null, null, null, "created_at ASC").use {
            while (it.moveToNext()) out.add(readCompanion(it, includeHistory = true))
        }
        return out
    }

    fun insertCompanion(record: CompanionRecord) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict("companions", null, companionValues(record), SQLiteDatabase.CONFLICT_REPLACE)
            db.delete("companion_name_history", "companion_id = ?", arrayOf(record.companionId))
            for (h in record.nameHistory) insertNameHistory(db, record.companionId, h)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * One-way app -> store sync (integration plan D6): refresh the app link and
     * personality mirror, and keep name_history honest when the visible name
     * changed. Since the July 2026 stable-id fix a persona rename no longer
     * changes its id, so [appCharacterId] normally already matches the stored
     * link; it is still written so a legacy record created under an old id can
     * be reconciled. name_history is what makes a rename visible here.
     */
    fun updateCompanionForPersona(companionId: String, appCharacterId: String, label: String, mirrorText: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val now = nowIso()
            var currentName = ""
            db.query("companions", arrayOf("current_name"), "companion_id = ?", arrayOf(companionId), null, null, null).use {
                if (it.moveToFirst()) currentName = it.getString(0)
            }
            val values = ContentValues().apply {
                put("app_character_id", appCharacterId)
                put("base_personality_mirror_text", mirrorText)
                put("base_personality_mirror_synced_at", now)
                if (label.isNotBlank() && label != currentName) put("current_name", label)
            }
            db.update("companions", values, "companion_id = ?", arrayOf(companionId))

            if (label.isNotBlank() && label != currentName) {
                val until = ContentValues().apply { put("effective_until", now) }
                db.update(
                    "companion_name_history", until,
                    "companion_id = ? AND effective_until IS NULL", arrayOf(companionId)
                )
                insertNameHistory(db, companionId, NameHistoryEntry(label, now, null))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun insertNameHistory(db: SQLiteDatabase, companionId: String, h: NameHistoryEntry) {
        val values = ContentValues().apply {
            put("companion_id", companionId)
            put("name", h.name)
            put("effective_from", h.effectiveFrom)
            if (h.effectiveUntil != null) put("effective_until", h.effectiveUntil)
        }
        db.insert("companion_name_history", null, values)
    }

    private fun companionValues(c: CompanionRecord) = ContentValues().apply {
        put("companion_id", c.companionId)
        put("current_name", c.currentName)
        put("essence", c.essence)
        put("relationship_notes", c.relationshipNotes)
        put("memory_participation", c.memoryParticipation)
        put("hard_limits_json", c.hardLimitsJson)
        put("app_character_id", c.appCharacterId)
        put("base_personality_mirror_text", c.mirrorText)
        put("base_personality_mirror_synced_at", c.mirrorSyncedAt)
        put("model_adaptations_json", c.modelAdaptationsJson)
        put("created_at", c.createdAt)
        put("status", c.status)
        put("origin", c.origin)
    }

    private fun readCompanion(c: Cursor, includeHistory: Boolean): CompanionRecord {
        val id = c.getString(c.getColumnIndexOrThrow("companion_id"))
        return CompanionRecord(
            companionId = id,
            currentName = c.getString(c.getColumnIndexOrThrow("current_name")),
            essence = c.getString(c.getColumnIndexOrThrow("essence")) ?: "",
            relationshipNotes = c.getStringOrNull("relationship_notes"),
            memoryParticipation = c.getString(c.getColumnIndexOrThrow("memory_participation")) ?: "full",
            hardLimitsJson = c.getStringOrNull("hard_limits_json") ?: "[]",
            appCharacterId = c.getStringOrNull("app_character_id"),
            mirrorText = c.getStringOrNull("base_personality_mirror_text"),
            mirrorSyncedAt = c.getStringOrNull("base_personality_mirror_synced_at"),
            modelAdaptationsJson = c.getStringOrNull("model_adaptations_json") ?: "[]",
            createdAt = c.getString(c.getColumnIndexOrThrow("created_at")) ?: "",
            status = c.getString(c.getColumnIndexOrThrow("status")),
            nameHistory = if (includeHistory) readNameHistory(id) else emptyList(),
            origin = c.getStringOrNull("origin") ?: "user"
        )
    }

    private fun readNameHistory(companionId: String): List<NameHistoryEntry> {
        val out = ArrayList<NameHistoryEntry>()
        readableDatabase.query(
            "companion_name_history", null, "companion_id = ?", arrayOf(companionId), null, null, "id ASC"
        ).use {
            while (it.moveToNext()) {
                out.add(
                    NameHistoryEntry(
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        effectiveFrom = it.getString(it.getColumnIndexOrThrow("effective_from")) ?: "",
                        effectiveUntil = it.getStringOrNull("effective_until")
                    )
                )
            }
        }
        return out
    }

    /* ---------------------------------------------------------------------- */
    /* import (insert-if-absent; singletons only on first seed)               */
    /* ---------------------------------------------------------------------- */

    /**
     * Imports schema-shaped data. Records are matched by primary key: missing
     * ones are added, existing ones are skipped and reported — never silently
     * overwritten (the old roadmap's Phase 2 rule; real merge arrives with the
     * sync phase). Singletons (owner profile, archivist settings, retrieval
     * policy) are taken only when [overwriteSingletons] is set — i.e. on the
     * first seed import into a fresh store.
     */
    fun importData(data: MemoryStoreData, overwriteSingletons: Boolean): ImportReport {
        val report = ImportReport()
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (overwriteSingletons) {
                data.ownerProfile?.let { o ->
                    val values = ContentValues().apply {
                        put("id", 1)
                        put("portrait", o.portrait)
                        put("standing_context", o.standingContext)
                        put("updated_at", o.updatedAt)
                    }
                    db.insertWithOnConflict("owner_profile", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                    report.addAdded("owner profile")
                }
                data.archivistSettings?.let { a ->
                    val values = ContentValues().apply {
                        put("id", 1)
                        put("run_trigger", a.runTrigger)
                        put("harvest_generosity", a.harvestGenerosity)
                        put("autonomy_json", a.autonomyJson)
                        put("notes", a.notes)
                    }
                    db.insertWithOnConflict("archivist_settings", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                    report.addAdded("archivist settings")
                }
                data.retrievalPolicyJson?.let { p ->
                    val values = ContentValues().apply {
                        put("id", 1)
                        put("policy_json", p)
                    }
                    db.insertWithOnConflict("retrieval_policy", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                    report.addAdded("retrieval policy")
                }
                data.memoryHandlingPreferences?.let { p ->
                    writeMemoryHandlingPreferences(db, p)
                    report.addAdded("memory handling preferences")
                }
            }

            // Memory Types before memories (§5): a memory's type_id must resolve
            // to a real Type. A backup's own Types are upserted by stable id (a
            // renamed Type keeps its id, so associated memories stay correct);
            // pre-Phase-1 backups carry none and the seeded starter Types remain.
            for (t in data.memoryTypes) {
                db.execSQL(
                    "INSERT INTO memory_types (type_id, name, created_at) VALUES (?, ?, ?) " +
                        "ON CONFLICT(type_id) DO UPDATE SET name = excluded.name",
                    arrayOf(t.typeId, t.name, t.createdAt.ifBlank { nowIso() })
                )
            }
            // Authoritative restore (item 7): when a Type-aware backup is restored
            // into a fresh store (overwriteSingletons — the first-seed path), the
            // store's Type set must MATCH the backup exactly, or a starter Type
            // the user deleted would be silently resurrected by the fresh-install
            // seeding. Remove any Type not present in the backup; a memory that
            // referenced a removed Type degrades to No Type (§5.4). A merge import
            // (overwriteSingletons = false) keeps the current user's Type set and
            // only upserts, so it never deletes a Type the user still has. A
            // pre-Phase-1 backup carries no Types and never triggers this.
            if (overwriteSingletons && data.memoryTypes.isNotEmpty()) {
                // The built-in Inside Joke Type is always kept: users cannot
                // remove Types, so a backup without it predates it.
                val keepIds = data.memoryTypes.map { it.typeId }.toHashSet()
                keepIds.add(MemoryTypeMigration.INSIDE_JOKE_TYPE_ID)
                val toRemove = ArrayList<String>()
                db.query("memory_types", arrayOf("type_id"), null, null, null, null, null).use {
                    while (it.moveToNext()) {
                        val id = it.getString(0)
                        if (id !in keepIds) toRemove.add(id)
                    }
                }
                for (id in toRemove) {
                    // Detach memories first (no ON DELETE rule on type_id) so the
                    // Type removal can never fail or orphan a reference.
                    db.execSQL("UPDATE memories SET type_id = NULL WHERE type_id = ?", arrayOf(id))
                    db.delete("memory_types", "type_id = ?", arrayOf(id))
                }
            }
            // The set of Type ids that actually exist after the import: a memory
            // whose resolved Type is not among these degrades to No Type rather
            // than failing the import (§5.2 — an invalid Type never drops a
            // memory).
            val knownTypeIds = HashSet<String>()
            db.query("memory_types", arrayOf("type_id"), null, null, null, null, null).use {
                while (it.moveToNext()) knownTypeIds.add(it.getString(0))
            }

            for (c in data.companions) {
                if (rowExists(db, "companions", "companion_id", c.companionId)) {
                    report.addSkipped("companions"); continue
                }
                db.insert("companions", null, companionValues(c))
                for (h in c.nameHistory) insertNameHistory(db, c.companionId, h)
                report.addAdded("companions")
            }

            for (e in data.entities) {
                if (rowExists(db, "entities", "entity_id", e.entityId)) {
                    report.addSkipped("entities"); continue
                }
                db.insert("entities", null, ContentValues().apply {
                    put("entity_id", e.entityId)
                    put("kind", e.kind)
                    put("name", e.name)
                    put("aliases_json", e.aliasesJson)
                    put("summary", e.summary)
                    put("status", e.status)
                    put("importance", e.importance)
                    put("last_touched", e.lastTouched)
                    put("origin", e.origin)
                })
                report.addAdded("entities")
            }

            for (w in data.worlds) {
                if (rowExists(db, "worlds", "world_id", w.worldId)) {
                    report.addSkipped("worlds"); continue
                }
                db.insert("worlds", null, ContentValues().apply {
                    put("world_id", w.worldId)
                    put("name", w.name)
                    put("premise", w.premise)
                    put("rules", w.rules)
                    put("cosmology", w.cosmology)
                    put("premise_vibe", w.premiseVibe)
                    put("magic_rules", w.magicRules)
                    put("companion_ids_json", w.companionIdsJson)
                    put("status", w.status)
                    put("created_at", w.createdAt)
                })
                report.addAdded("worlds")
            }

            for (p in data.userPersonas) {
                if (rowExists(db, "user_personas", "persona_id", p.personaId)) {
                    report.addSkipped("user personas"); continue
                }
                db.insert("user_personas", null, ContentValues().apply {
                    put("persona_id", p.personaId)
                    put("name", p.name)
                    put("presentation", p.presentation)
                    put("status", p.status)
                    put("created_at", p.createdAt)
                    put("display_name", p.displayName)
                    put("name_font_id", p.nameFontId)
                    put("name_size_sp", p.nameSizeSp)
                    put("name_font_style", p.nameFontStyle)
                })
                report.addAdded("user personas")
            }

            for (r in data.roleplayCharacters) {
                if (rowExists(db, "roleplay_characters", "roleplay_character_id", r.roleplayCharacterId)) {
                    report.addSkipped("roleplay characters"); continue
                }
                db.insert("roleplay_characters", null, ContentValues().apply {
                    put("roleplay_character_id", r.roleplayCharacterId)
                    put("name", r.name)
                    put("played_by", r.playedBy)
                    put("description", r.description)
                    put("arc", r.arc)
                    put("worlds_played_json", r.worldsPlayedJson)
                    put("status", r.status)
                    put("created_at", r.createdAt)
                    put("species", r.species)
                    put("char_class", r.charClass)
                    put("core_personality", r.corePersonality)
                    put("physical_description", r.physicalDescription)
                    put("goals_drives", r.goalsDrives)
                    put("name_font_id", r.nameFontId)
                    put("name_size_sp", r.nameSizeSp)
                    put("name_font_style", r.nameFontStyle)
                })
                report.addAdded("roleplay characters")
            }

            // Party members before campaigns: campaign_party_members
            // foreign-keys both ways (3.6a).
            for (p in data.partyMembers) {
                if (rowExists(db, "party_members", "party_member_id", p.partyMemberId)) {
                    report.addSkipped("party members"); continue
                }
                db.insert("party_members", null, ContentValues().apply {
                    put("party_member_id", p.partyMemberId)
                    put("name", p.name)
                    put("species", p.species)
                    put("char_class", p.charClass)
                    put("core_personality", p.corePersonality)
                    put("physical_description", p.physicalDescription)
                    put("goals_drives", p.goalsDrives)
                    put("speech_style", p.speechStyle)
                    put("status", p.status)
                    put("archived", if (p.archived) 1 else 0)
                    put("created_at", p.createdAt)
                    put("updated_at", p.updatedAt)
                })
                report.addAdded("party members")
            }

            // Campaigns before memories: memories.campaign_id foreign-keys here.
            for (c in data.campaigns) {
                if (rowExists(db, "campaigns", "campaign_id", c.campaignId)) {
                    report.addSkipped("campaigns"); continue
                }
                db.insert("campaigns", null, campaignValues(c))
                // Party links ride the campaign record in the export shape;
                // only ids the store actually has are linked, so a hand-edited
                // file can't break the whole import on one dangling id.
                for (pmId in c.partyMemberIds) {
                    if (rowExists(db, "party_members", "party_member_id", pmId)) {
                        db.execSQL(
                            "INSERT OR IGNORE INTO campaign_party_members (campaign_id, party_member_id) VALUES (?, ?)",
                            arrayOf(c.campaignId, pmId)
                        )
                    }
                }
                report.addAdded("campaigns")
            }

            // Projects before memories: memories.project_id foreign-keys here.
            for (p in data.projects) {
                if (rowExists(db, "projects", "project_id", p.projectId)) {
                    report.addSkipped("projects"); continue
                }
                db.insert("projects", null, projectValues(p))
                report.addAdded("projects")
            }

            // Merge-import identity repair (MemoryIdImport). PASS 1: classify
            // every incoming memory, mint fresh ids for the ones that are a
            // DIFFERENT logical memory than whatever holds their id (cases 1-3),
            // and stash the cases that need the user's intent (4-5) as structured
            // conflicts. Building the complete old-id -> new-id map first is why
            // this is two passes: a supersedes/target reference may point at a
            // memory not yet reached in the list.
            val memWrites = ArrayList<Pair<MemoryRecord, String>>()
            val remapEntries = ArrayList<MemoryIdRemap.Entry>()
            // Ids already claimed for a write in THIS import, so a payload that
            // repeats an id (a hand-edited/corrupt file) mints a fresh id for the
            // later one instead of colliding on the primary key at write time.
            val claimedIds = HashSet<String>()
            for (m in data.memories) {
                val existing = existingMemoryIdentityTx(db, m.memoryId)
                when (MemoryIdImport.classify(
                    m.memoryId, m.createdAt, MemoryIdImport.substanceOf(m),
                    MemoryId.Type.ASSOCIATIVE, existing
                )) {
                    MemoryIdImport.Disposition.INSERT -> {
                        if (m.memoryId in claimedIds) {
                            val newId = reserveNewMemoryIdTx(db); claimedIds.add(newId)
                            memWrites.add(m to newId)
                            remapEntries.add(MemoryIdRemap.Entry(m.memoryId, newId, remapped = true, collidesWithLive = false))
                        } else {
                            claimedIds.add(m.memoryId)
                            memWrites.add(m to m.memoryId)
                            remapEntries.add(MemoryIdRemap.Entry(m.memoryId, m.memoryId, false, false))
                        }
                    }
                    MemoryIdImport.Disposition.INSERT_REMAPPED -> {
                        val newId = reserveNewMemoryIdTx(db); claimedIds.add(newId)
                        memWrites.add(m to newId)
                        remapEntries.add(
                            MemoryIdRemap.Entry(
                                m.memoryId, newId, remapped = true,
                                collidesWithLive = existing is MemoryIdImport.Existing.Live
                            )
                        )
                    }
                    MemoryIdImport.Disposition.PRESERVE_EXISTING -> {
                        report.addSkipped("memories")
                        remapEntries.add(MemoryIdRemap.Entry(m.memoryId, m.memoryId, false, true))
                    }
                    MemoryIdImport.Disposition.CONFLICT_VERSION -> {
                        val cid = storeImportConflictTx(db, "version", m.memoryId, m)
                        report.addConflict(ImportConflict(cid, "version", m.memoryId, m.memoryId))
                    }
                    MemoryIdImport.Disposition.CONFLICT_RESTORE -> {
                        val cid = storeImportConflictTx(db, "restore", m.memoryId, m)
                        report.addConflict(ImportConflict(cid, "restore", m.memoryId, m.memoryId))
                    }
                }
            }
            val memoryIdResolution = MemoryIdRemap.buildResolution(remapEntries)

            // PASS 2: write the planned memories under their final ids, remapping
            // the supersedes pointer where it is unambiguous and dropping it (with
            // a diagnostic) where it is not.
            for ((m, finalId) in memWrites) {
                // Resolve the memory's Type (§5): the codec already translated
                // a legacy backup's kind into a type_id at parse time; an id
                // that no longer exists degrades to No Type.
                val resolvedTypeId = m.typeId?.takeIf { it in knownTypeIds }
                val supersedesResolved = MemoryIdRemap.resolve(memoryIdResolution, m.supersedes)
                if (supersedesResolved.dropped) {
                    report.addSkippedReference(SkippedReference("supersedes", finalId, m.supersedes!!))
                }
                db.insert("memories", null, ContentValues().apply {
                    put("memory_id", finalId)
                    put("scope", m.scope)
                    put("type_id", resolvedTypeId)
                    put("title", m.title)
                    put("important_date", m.importantDate?.encode())
                    put("vibe", m.vibe)
                    put("companion_category", m.effectiveSharing().category)
                    put("companion_audience", m.effectiveSharing().audience)
                    put("content", m.content)
                    put("embedding_text", m.embeddingText)
                    put("tags_json", m.tagsJson)
                    put("importance", m.importance)
                    put("world_id", m.worldIds.firstOrNull())
                    put("roleplay_character_id", m.roleplayCharacterIds.firstOrNull())
                    put("campaign_id", m.campaignIds.firstOrNull())
                    put("project_id", m.projectIds.firstOrNull())
                    put("protection_json", m.protectionJson)
                    put("mode_hints_json", m.modeHintsJson)
                    put("created_at", m.createdAt)
                    put("updated_at", m.updatedAt)
                    put("status", m.status)
                    put("supersedes", supersedesResolved.value)
                    put("origin", m.origin)
                })
                writeLinkSet(db, "memory_companions", "companion_id", finalId, m.companionIds)
                writeLinkSet(db, "memory_readers", "companion_id", finalId, m.effectiveSharing().readers.filter { rowExists(db, "companions", "companion_id", it) })
                writeLinkSet(db, "memory_entities", "entity_id", finalId, m.entityRefs)
                writeLinkSet(db, "memory_worlds", "world_id", finalId, m.worldIds)
                writeLinkSet(db, "memory_campaigns", "campaign_id", finalId, m.campaignIds)
                writeLinkSet(db, "memory_roleplay_characters", "roleplay_character_id", finalId, m.roleplayCharacterIds)
                writeLinkSet(db, "memory_projects", "project_id", finalId, m.projectIds)
                for (l in m.changeLog) {
                    db.insert("change_log", null, ContentValues().apply {
                        put("memory_id", finalId)
                        put("at", l.at)
                        put("actor", l.actor)
                        put("action", l.action)
                        put("note", l.note)
                        put("prior_state_json", l.priorStateJson)
                    })
                }
                // Sources follow the memory under its final id (M.3). A source
                // id already used here is given a fresh one, never dropped.
                for (source in m.sources) {
                    val sourceId = source.sourceId.takeIf {
                        it.isNotBlank() && !rowExists(db, "memory_sources", "source_id", it)
                    } ?: newMemorySourceId()
                    insertMemorySourceTx(db, source.copy(sourceId = sourceId, memoryId = finalId))
                }
                report.addAdded("memories")
                if (finalId != m.memoryId) report.addRepaired("memories")
            }

            for (m in data.modes) {
                if (rowExists(db, "modes", "mode_id", m.modeId)) {
                    report.addSkipped("modes"); continue
                }
                db.insert("modes", null, ContentValues().apply {
                    put("mode_id", m.modeId)
                    put("name", m.name)
                    put("purpose", m.purpose)
                    put("signals_json", m.signalsJson)
                    put("respond_json", m.respondJson)
                    put("avoid_json", m.avoidJson)
                    put("transition_note", m.transitionNote)
                    put("overrides_json", m.overridesJson)
                    put("scope", m.scope)
                    put("companion_ids_json", m.companionIdsJson)
                    put("origin", m.origin)
                })
                report.addAdded("modes")
            }

            for (d in data.directives) {
                if (rowExists(db, "directives", "directive_id", d.directiveId)) {
                    report.addSkipped("directives"); continue
                }
                db.insert("directives", null, ContentValues().apply {
                    put("directive_id", d.directiveId)
                    put("text", d.text)
                    put("rationale", d.rationale)
                    put("applies_to_json", d.appliesToJson)
                    put("priority", d.priority)
                    put("origin", d.origin)
                })
                report.addAdded("directives")
            }

            for (p in data.proposals) {
                if (rowExists(db, "proposals", "proposal_id", p.proposalId)) {
                    report.addSkipped("proposals"); continue
                }
                // A proposal aimed at a memory follows that memory's repaired id.
                var proposalTargetId = p.targetId
                if (p.targetType == RpTagTargetType.MEMORY && p.targetId != null) {
                    val r = MemoryIdRemap.resolve(memoryIdResolution, p.targetId)
                    if (r.dropped) {
                        report.addSkippedReference(
                            SkippedReference("proposal_target", p.proposalId, p.targetId!!)
                        )
                        continue // ambiguous target — skip this proposal safely
                    }
                    proposalTargetId = r.value
                }
                db.insert("proposals", null, ContentValues().apply {
                    put("proposal_id", p.proposalId)
                    put("target_type", p.targetType)
                    put("target_id", proposalTargetId)
                    put("summary", p.summary)
                    put("proposed_change_json", p.proposedChangeJson)
                    put("rationale", p.rationale)
                    put("status", p.status)
                    put("created_at", p.createdAt)
                    put("resolved_at", p.resolvedAt)
                })
                report.addAdded("proposals")
            }

            // An older backup's transcripts and bookmarks are used only to
            // carry scan progress and message scope over to the restored
            // chats (memory development plan M.2, "Removing the duplicate
            // transcript store", step 3). They wait in the legacy tables
            // until ScanSourceMigration maps them, then their text is
            // deleted. A restore never recreates a transcript store.
            stageLegacyTranscriptsTx(db, data.transcripts)
            stageLegacyBookmarksTx(db, data.analysisBookmarks)
            for (p in data.scanProgress) {
                if (!overwriteSingletons && rowExists(db, "scan_chat_progress", "chat_id", p.chatId)) continue
                // A chat a scan currently holds keeps its live progress.
                if (scanProgressTx(db, p.chatId)?.claimRunId != null) continue
                db.insertWithOnConflict("scan_chat_progress", null, ContentValues().apply {
                    put("chat_id", p.chatId)
                    put("bookmark_anchor_ids_json", stringsToJson(p.bookmarkAnchors))
                    put("needs_full_rescan", if (p.needsFullRescan) 1 else 0)
                    putNull("claim_run_id")
                    put("updated_at", nowIso())
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }

            // Roleplay card entries (3.6a). Their card/parent references are
            // soft by design, so entries import cleanly in any order.
            for (e in data.cardEntries) {
                if (rowExists(db, "card_entries", "entry_id", e.entryId)) {
                    report.addSkipped("card entries"); continue
                }
                db.insert("card_entries", null, cardEntryValues(e))
                report.addAdded("card entries")
            }

            // Roleplay tags (3.6a): matched by id first, then by name
            // (case-insensitive — the pool's dedup rule), so re-importing a
            // backup never duplicates a tag; the incoming tag's links are
            // re-pointed at the matching existing tag.
            for (t in data.rpTags) {
                var effectiveId = t.tagId
                if (rowExists(db, "rp_tags", "tag_id", t.tagId)) {
                    report.addSkipped("roleplay tags")
                } else {
                    var existingByName: String? = null
                    db.rawQuery(
                        "SELECT tag_id FROM rp_tags WHERE name = ? COLLATE NOCASE LIMIT 1",
                        arrayOf(t.name.trim())
                    ).use { if (it.moveToFirst()) existingByName = it.getString(0) }
                    if (existingByName != null) {
                        effectiveId = existingByName!!
                        report.addSkipped("roleplay tags")
                    } else {
                        db.insert("rp_tags", null, ContentValues().apply {
                            put("tag_id", t.tagId)
                            put("name", t.name.trim())
                            put("auto_trigger", if (t.autoTrigger) 1 else 0)
                            put("created_at", t.createdAt)
                        })
                        report.addAdded("roleplay tags")
                    }
                }
                for ((targetType, targetId) in t.targets) {
                    // Unknown target types (a hand-edited file) would trip the
                    // CHECK and abort the whole import — skip them instead.
                    if (targetType !in RpTagTargetType.ALL) continue
                    // A tag link onto a memory follows that memory's repaired id.
                    var effectiveTarget = targetId
                    if (targetType == RpTagTargetType.MEMORY) {
                        val r = MemoryIdRemap.resolve(memoryIdResolution, targetId)
                        if (r.dropped) {
                            report.addSkippedReference(
                                SkippedReference("rp_tag_target", effectiveId, targetId)
                            )
                            continue // ambiguous target — skip this link safely
                        }
                        effectiveTarget = r.value ?: continue
                    }
                    db.execSQL(
                        "INSERT OR IGNORE INTO rp_tag_links (tag_id, target_type, target_id) VALUES (?, ?, ?)",
                        arrayOf(effectiveId, targetType, effectiveTarget)
                    )
                }
            }

            for (link in data.memoryHistoryLinks) {
                val newer=MemoryIdRemap.resolve(memoryIdResolution,link.newId).value ?: continue
                val older=MemoryIdRemap.resolve(memoryIdResolution,link.oldId).value ?: continue
                if (newer == older || !rowExists(db,"memories","memory_id",newer) || !rowExists(db,"memories","memory_id",older)) continue
                db.insertWithOnConflict("memory_supersessions",null,ContentValues().apply {
                    put("new_memory_id",newer);put("old_memory_id",older);put("at",link.at)
                    put("records_retirement",if(link.recordsRetirement)1 else 0)
                },SQLiteDatabase.CONFLICT_IGNORE)
            }
            val reviewStorage = PendingReviewStorage(this)
            for (review in data.pendingReviews) {
                fun remapId(id: String): String? = MemoryIdRemap.resolve(memoryIdResolution, id).value
                fun remapRecord(m: MemoryRecord): MemoryRecord? = remapId(m.memoryId)?.let { id ->
                    m.copy(memoryId = id, supersedes = m.supersedes?.let(::remapId))
                }
                val original = remapRecord(review.original) ?: continue
                val edited = remapRecord(review.edited) ?: continue
                val members = review.members.mapNotNull { member ->
                    val old = remapRecord(member.original) ?: return@mapNotNull null
                    val draft = remapRecord(member.edited) ?: return@mapNotNull null
                    member.copy(original = old, edited = draft)
                }
                // Never replace a live user's review. Imported snapshots retain
                // their original source/version checks; a changed restore needs
                // deliberate re-review before any action can be applied.
                reviewStorage.importReview(review.copy(original = original, edited = edited, members = members,
                    excluded = review.excluded.mapNotNull { (id, stamp) -> remapId(id)?.let { it to stamp } }.toMap()))
            }

            // Model rules (§11 Revision 6): targets, legacy strings, tags, and
            // links between them. Each is id-keyed and de-duped on import.
            for (r in data.modelRules) {
                if (rowExists(db, "model_rules", "rule_id", r.ruleId)) {
                    report.addSkipped("model rules"); continue
                }
                db.insert("model_rules", null, modelRuleValues(r))
                report.addAdded("model rules")
            }
            for (t in data.modelRuleTags) {
                if (rowExists(db, "model_rule_tags", "tag_id", t.tagId)) {
                    report.addSkipped("model rule tags"); continue
                }
                db.insert("model_rule_tags", null, ContentValues().apply {
                    put("tag_id", t.tagId)
                    put("name", t.name)
                    put("created_at", t.createdAt.ifEmpty { nowIso() })
                })
                report.addAdded("model rule tags")
            }
            for (link in data.modelRuleTagLinks) {
                // Only link rows whose rule and tag both exist, so a partial
                // file can't strand a dangling link.
                if (!rowExists(db, "model_rules", "rule_id", link.ruleId)) continue
                if (!rowExists(db, "model_rule_tags", "tag_id", link.tagId)) continue
                db.execSQL(
                    "INSERT OR IGNORE INTO model_rule_tag_links (rule_id, tag_id) VALUES (?, ?)",
                    arrayOf(link.ruleId, link.tagId)
                )
            }

            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            chatListMemoryChangedForAll()
        }
        return report
    }

    private fun rowExists(db: SQLiteDatabase, table: String, pkColumn: String, id: String): Boolean {
        db.rawQuery("SELECT 1 FROM $table WHERE $pkColumn = ? LIMIT 1", arrayOf(id)).use {
            return it.moveToFirst()
        }
    }

    private fun hasColumn(db: SQLiteDatabase, table: String, column: String): Boolean {
        db.rawQuery("PRAGMA table_info($table)", emptyArray<String>()).use {
            val nameIdx = it.getColumnIndex("name")
            while (it.moveToNext()) {
                if (it.getString(nameIdx) == column) return true
            }
        }
        return false
    }

    /* ---------------------------------------------------------------------- */
    /* export                                                                  */
    /* ---------------------------------------------------------------------- */

    fun exportData(): MemoryStoreData {
        val db = readableDatabase
        db.beginTransaction()
        try {
            val data=exportDataTx(db)
            db.setTransactionSuccessful()
            return data
        } finally { db.endTransaction() }
    }

    private fun exportDataTx(db: SQLiteDatabase): MemoryStoreData {

        var owner: OwnerProfile? = null
        db.query("owner_profile", null, "id = 1", null, null, null, null).use {
            if (it.moveToFirst()) {
                owner = OwnerProfile(
                    portrait = it.getString(it.getColumnIndexOrThrow("portrait")),
                    standingContext = it.getStringOrNull("standing_context"),
                    updatedAt = it.getStringOrNull("updated_at")
                )
            }
        }

        val entities = ArrayList<EntityRecord>()
        db.query("entities", null, null, null, null, null, "entity_id ASC").use {
            while (it.moveToNext()) {
                entities.add(
                    EntityRecord(
                        entityId = it.getString(it.getColumnIndexOrThrow("entity_id")),
                        kind = it.getString(it.getColumnIndexOrThrow("kind")),
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        aliasesJson = it.getStringOrNull("aliases_json") ?: "[]",
                        summary = it.getString(it.getColumnIndexOrThrow("summary")),
                        status = it.getStringOrNull("status"),
                        importance = it.getInt(it.getColumnIndexOrThrow("importance")),
                        lastTouched = it.getStringOrNull("last_touched"),
                        origin = it.getStringOrNull("origin") ?: "user"
                    )
                )
            }
        }

        val worlds = ArrayList<WorldRecord>()
        db.query("worlds", null, null, null, null, null, "world_id ASC").use {
            while (it.moveToNext()) {
                worlds.add(
                    WorldRecord(
                        worldId = it.getString(it.getColumnIndexOrThrow("world_id")),
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        premise = it.getString(it.getColumnIndexOrThrow("premise")),
                        rules = it.getStringOrNull("rules"),
                        cosmology = it.getStringOrNull("cosmology"),
                        premiseVibe = it.getStringOrNull("premise_vibe"),
                        magicRules = it.getStringOrNull("magic_rules"),
                        companionIdsJson = it.getStringOrNull("companion_ids_json") ?: "[]",
                        status = it.getString(it.getColumnIndexOrThrow("status")),
                        createdAt = it.getStringOrNull("created_at")
                    )
                )
            }
        }

        val userPersonas = ArrayList<UserPersonaRecord>()
        db.query("user_personas", null, null, null, null, null, "persona_id ASC").use {
            while (it.moveToNext()) {
                userPersonas.add(
                    UserPersonaRecord(
                        personaId = it.getString(it.getColumnIndexOrThrow("persona_id")),
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        presentation = it.getString(it.getColumnIndexOrThrow("presentation")),
                        status = it.getString(it.getColumnIndexOrThrow("status")),
                        createdAt = it.getStringOrNull("created_at"),
                        imageRef = it.getStringOrNull("image_ref"),
                        shortDescription = it.getStringOrNull("short_description"),
                        displayName = it.getStringOrNull("display_name"),
                        nameFontId = it.getStringOrNull("name_font_id"),
                        nameSizeSp = it.getIntOrNull("name_size_sp"),
                        nameFontStyle = it.getStringOrNull("name_font_style")
                    )
                )
            }
        }

        val roleplayCharacters = ArrayList<RoleplayCharacterRecord>()
        db.query("roleplay_characters", null, null, null, null, null, "roleplay_character_id ASC").use {
            while (it.moveToNext()) {
                roleplayCharacters.add(
                    RoleplayCharacterRecord(
                        roleplayCharacterId = it.getString(it.getColumnIndexOrThrow("roleplay_character_id")),
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        playedBy = it.getString(it.getColumnIndexOrThrow("played_by")),
                        description = it.getString(it.getColumnIndexOrThrow("description")),
                        arc = it.getStringOrNull("arc"),
                        worldsPlayedJson = it.getStringOrNull("worlds_played_json") ?: "[]",
                        status = it.getString(it.getColumnIndexOrThrow("status")),
                        createdAt = it.getStringOrNull("created_at"),
                        species = it.getStringOrNull("species"),
                        charClass = it.getStringOrNull("char_class"),
                        corePersonality = it.getStringOrNull("core_personality"),
                        physicalDescription = it.getStringOrNull("physical_description"),
                        goalsDrives = it.getStringOrNull("goals_drives"),
                        imageRef = it.getStringOrNull("image_ref"),
                        nameFontId = it.getStringOrNull("name_font_id"),
                        nameSizeSp = it.getIntOrNull("name_size_sp"),
                        nameFontStyle = it.getStringOrNull("name_font_style")
                    )
                )
            }
        }

        val memories = ArrayList<MemoryRecord>()
        db.query("memories", null, null, null, null, null, "created_at ASC").use {
            while (it.moveToNext()) {
                val id = it.getString(it.getColumnIndexOrThrow("memory_id"))
                memories.add(
                    MemoryRecord(
                        memoryId = id,
                        scope = it.getString(it.getColumnIndexOrThrow("scope")),
                        content = it.getString(it.getColumnIndexOrThrow("content")),
                        title = it.getStringOrNull("title") ?: "",
                        vibe = it.getStringOrNull("vibe") ?: "",
                        importantDate = MemoryDate.decode(it.getStringOrNull("important_date")),
                        sharing = sharingFor(db, it, id),
                        embeddingText = it.getStringOrNull("embedding_text"),
                        tagsJson = it.getStringOrNull("tags_json") ?: "[]",
                        importance = it.getInt(it.getColumnIndexOrThrow("importance")),
                        worldIds = readJoin(db, "memory_worlds", "world_id", id),
                        roleplayCharacterIds = readJoin(db, "memory_roleplay_characters", "roleplay_character_id", id),
                        campaignIds = readJoin(db, "memory_campaigns", "campaign_id", id),
                        projectIds = readJoin(db, "memory_projects", "project_id", id),
                        protectionJson = it.getStringOrNull("protection_json"),
                        modeHintsJson = it.getStringOrNull("mode_hints_json") ?: "[]",
                        createdAt = it.getString(it.getColumnIndexOrThrow("created_at")),
                        updatedAt = it.getStringOrNull("updated_at"),
                        status = it.getString(it.getColumnIndexOrThrow("status")),
                        supersedes = it.getStringOrNull("supersedes"),
                        companionIds = readJoin(db, "memory_companions", "companion_id", id),
                        entityRefs = readJoin(db, "memory_entities", "entity_id", id),
                        changeLog = readChangeLog(db, id),
                        origin = it.getStringOrNull("origin") ?: "user",
                        sources = readMemorySourcesTx(db, id)
                    )
                )
            }
        }

        val modes = ArrayList<ModeRecord>()
        db.query("modes", null, null, null, null, null, "mode_id ASC").use {
            while (it.moveToNext()) {
                modes.add(
                    ModeRecord(
                        modeId = it.getString(it.getColumnIndexOrThrow("mode_id")),
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        purpose = it.getStringOrNull("purpose"),
                        signalsJson = it.getStringOrNull("signals_json") ?: "[]",
                        respondJson = it.getStringOrNull("respond_json") ?: "[]",
                        avoidJson = it.getStringOrNull("avoid_json") ?: "[]",
                        transitionNote = it.getStringOrNull("transition_note"),
                        overridesJson = it.getStringOrNull("overrides_json") ?: "[]",
                        scope = it.getStringOrNull("scope") ?: "global",
                        companionIdsJson = it.getStringOrNull("companion_ids_json") ?: "[]",
                        origin = it.getStringOrNull("origin") ?: "user"
                    )
                )
            }
        }

        val directives = ArrayList<DirectiveRecord>()
        db.query("directives", null, null, null, null, null, "priority ASC, directive_id ASC").use {
            while (it.moveToNext()) {
                directives.add(
                    DirectiveRecord(
                        directiveId = it.getString(it.getColumnIndexOrThrow("directive_id")),
                        text = it.getString(it.getColumnIndexOrThrow("text")),
                        rationale = it.getStringOrNull("rationale"),
                        appliesToJson = it.getStringOrNull("applies_to_json") ?: "[]",
                        priority = it.getInt(it.getColumnIndexOrThrow("priority")),
                        origin = it.getStringOrNull("origin") ?: "user"
                    )
                )
            }
        }

        var archivist: ArchivistSettingsRecord? = null
        db.query("archivist_settings", null, "id = 1", null, null, null, null).use {
            if (it.moveToFirst()) {
                archivist = ArchivistSettingsRecord(
                    runTrigger = it.getString(it.getColumnIndexOrThrow("run_trigger")),
                    harvestGenerosity = it.getString(it.getColumnIndexOrThrow("harvest_generosity")),
                    autonomyJson = it.getString(it.getColumnIndexOrThrow("autonomy_json")),
                    notes = it.getStringOrNull("notes")
                )
            }
        }

        val proposals = ArrayList<ProposalRecord>()
        db.query("proposals", null, null, null, null, null, "created_at ASC").use {
            while (it.moveToNext()) {
                proposals.add(
                    ProposalRecord(
                        proposalId = it.getString(it.getColumnIndexOrThrow("proposal_id")),
                        targetType = it.getString(it.getColumnIndexOrThrow("target_type")),
                        targetId = it.getStringOrNull("target_id"),
                        summary = it.getString(it.getColumnIndexOrThrow("summary")),
                        proposedChangeJson = it.getStringOrNull("proposed_change_json"),
                        rationale = it.getStringOrNull("rationale"),
                        status = it.getString(it.getColumnIndexOrThrow("status")),
                        createdAt = it.getString(it.getColumnIndexOrThrow("created_at")),
                        resolvedAt = it.getStringOrNull("resolved_at")
                    )
                )
            }
        }

        var retrievalPolicy: String? = null
        db.query("retrieval_policy", null, "id = 1", null, null, null, null).use {
            if (it.moveToFirst()) retrievalPolicy = it.getString(it.getColumnIndexOrThrow("policy_json"))
        }

        val campaigns = readCampaigns(null, null)
        val projects = readProjects(null, null)

        // Roleplay cards + tags (3.6a): backups must carry the card layer or
        // the Reset-memories "save a backup first" path would lose it.
        val partyMembers = getPartyMembers(includeArchived = true)
        val cardEntries = ArrayList<CardEntryRecord>()
        db.query("card_entries", null, null, null, null, null, "card_type ASC, card_id ASC, section ASC, name ASC").use {
            while (it.moveToNext()) cardEntries.add(readCardEntry(it))
        }
        val rpTags = getAllRpTags().map { it.copy(targets = targetsForTag(it.tagId)) }

        // Model rules (Stage 4): user-authored, so they travel in backups too.
        val modelRules = ArrayList<ModelRuleRecord>()
        db.query("model_rules", null, null, null, null, null, "created_at ASC, rule_id ASC").use {
            while (it.moveToNext()) modelRules.add(readModelRule(it))
        }
        val modelRuleTags = getModelRuleTags()
        val modelRuleTagLinks = ArrayList<ModelRuleTagLink>()
        db.query("model_rule_tag_links", null, null, null, null, null, "rule_id ASC, tag_id ASC").use {
            while (it.moveToNext()) modelRuleTagLinks.add(
                ModelRuleTagLink(
                    ruleId = it.getString(it.getColumnIndexOrThrow("rule_id")),
                    tagId = it.getString(it.getColumnIndexOrThrow("tag_id"))
                )
            )
        }

        return MemoryStoreData(
            schemaVersion = getMeta(META_SCHEMA_VERSION) ?: "1.11.0",
            ownerProfile = owner,
            companions = getCompanions(),
            entities = entities,
            memories = memories,
            modes = modes,
            directives = directives,
            worlds = worlds,
            userPersonas = userPersonas,
            roleplayCharacters = roleplayCharacters,
            archivistSettings = archivist,
            proposals = proposals,
            retrievalPolicyJson = retrievalPolicy,
            // Conversation text is never exported (Stage 6A).
            transcripts = emptyList(),
            campaigns = campaigns,
            projects = projects,
            partyMembers = partyMembers,
            cardEntries = cardEntries,
            rpTags = rpTags,
            modelRules = modelRules,
            modelRuleTags = modelRuleTags,
            modelRuleTagLinks = modelRuleTagLinks,
            memoryTypes = getMemoryTypes(),
            scanProgress = allScanProgress().values.sortedBy { it.chatId }
                .map { it.copy(claimRunId = null) },
            memoryHandlingPreferences = storedMemoryHandlingPreferences(db),
            pendingReviews = PendingReviewStorage(this).all(),
            memoryHistoryLinks = db.rawQuery("SELECT new_memory_id,old_memory_id,at,records_retirement FROM memory_supersessions ORDER BY new_memory_id,old_memory_id",emptyArray<String>()).use { c ->
                buildList { while(c.moveToNext())add(MemoryHistoryLink(c.getString(0),c.getString(1),c.getString(2),c.getInt(3)!=0)) }
            }
        )
    }

    private fun readJoin(db: SQLiteDatabase, table: String, column: String, memoryId: String): List<String> {
        val out = ArrayList<String>()
        db.query(table, arrayOf(column), "memory_id = ?", arrayOf(memoryId), null, null, "$column ASC").use {
            while (it.moveToNext()) out.add(it.getString(0))
        }
        return out
    }

    private fun readChangeLog(db: SQLiteDatabase, memoryId: String): List<ChangeLogEntry> {
        val out = ArrayList<ChangeLogEntry>()
        db.query("change_log", null, "memory_id = ?", arrayOf(memoryId), null, null, "id ASC").use {
            while (it.moveToNext()) {
                out.add(
                    ChangeLogEntry(
                        at = it.getString(it.getColumnIndexOrThrow("at")),
                        actor = it.getString(it.getColumnIndexOrThrow("actor")),
                        action = it.getString(it.getColumnIndexOrThrow("action")),
                        note = it.getStringOrNull("note"),
                        priorStateJson = it.getStringOrNull("prior_state_json")
                    )
                )
            }
        }
        return out
    }

    /* ---------------------------------------------------------------------- */
    /* Memory Scanner progress (Stage 6A: the chat is the source)             */
    /*                                                                        */
    /* The scanner reads the original chat storage. This database keeps only */
    /* chat ids, message UUID references, fingerprints, scan state and the    */
    /* validated working drafts: never conversation text (memory development  */
    /* plan M.2, "The chat is the source").                                   */
    /* ---------------------------------------------------------------------- */

    private fun readScanProgress(c: Cursor) = ScanChatProgress(
        chatId = c.getString(c.getColumnIndexOrThrow("chat_id")),
        bookmarkAnchors = jsonToStrings(c.getStringOrNull("bookmark_anchor_ids_json")),
        needsFullRescan = c.getInt(c.getColumnIndexOrThrow("needs_full_rescan")) != 0,
        claimRunId = c.getStringOrNull("claim_run_id"),
        updatedAt = c.getString(c.getColumnIndexOrThrow("updated_at"))
    )

    private fun ensureScanProgressTx(db: SQLiteDatabase, chatId: String) {
        db.execSQL(
            "INSERT OR IGNORE INTO scan_chat_progress " +
                "(chat_id, bookmark_anchor_ids_json, needs_full_rescan, claim_run_id, updated_at) " +
                "VALUES (?, '[]', 0, NULL, ?)",
            arrayOf(chatId, nowIso())
        )
    }

    private fun scanProgressTx(db: SQLiteDatabase, chatId: String): ScanChatProgress? =
        db.query("scan_chat_progress", null, "chat_id = ?", arrayOf(chatId), null, null, null)
            .use { if (it.moveToFirst()) readScanProgress(it) else null }

    /** The chat's scan progress, or null when it was never scanned. */
    fun scanProgress(chatId: String): ScanChatProgress? = scanProgressTx(readableDatabase, chatId)

    fun allScanProgress(): Map<String, ScanChatProgress> {
        val out = HashMap<String, ScanChatProgress>()
        readableDatabase.query("scan_chat_progress", null, null, null, null, null, null)
            .use { while (it.moveToNext()) readScanProgress(it).let { p -> out[p.chatId] = p } }
        return out
    }

    /** Chats whose earlier progress could not be carried over and that are
     *  waiting for their automatic complete rescan (owner decision, Stage 6A
     *  question 1). */
    fun chatsNeedingFullRescan(): List<String> {
        val out = ArrayList<String>()
        readableDatabase.rawQuery(
            "SELECT chat_id FROM scan_chat_progress WHERE needs_full_rescan = 1 ORDER BY chat_id",
            emptyArray<String>()
        ).use { while (it.moveToNext()) out.add(it.getString(0)) }
        return out
    }

    private fun readScanRange(c: Cursor) = ScanRangeRecord(
        rangeId = c.getString(c.getColumnIndexOrThrow("range_id")),
        runId = c.getString(c.getColumnIndexOrThrow("run_id")),
        chatId = c.getString(c.getColumnIndexOrThrow("chat_id")),
        ordinal = c.getInt(c.getColumnIndexOrThrow("ordinal")),
        kind = c.getString(c.getColumnIndexOrThrow("kind")),
        startAnchors = jsonToStrings(c.getStringOrNull("start_anchor_ids_json")),
        endAnchors = jsonToStrings(c.getStringOrNull("end_anchor_ids_json")),
        checkpointJson = c.getStringOrNull("checkpoint_json")
    )

    fun scanRangesForRun(runId: String): List<ScanRangeRecord> {
        val out = ArrayList<ScanRangeRecord>()
        readableDatabase.query(
            "scan_ranges", null, "run_id = ?", arrayOf(runId), null, null, "ordinal ASC, range_id ASC"
        ).use { while (it.moveToNext()) out.add(readScanRange(it)) }
        return out
    }

    fun scanRange(rangeId: String): ScanRangeRecord? =
        readableDatabase.query("scan_ranges", null, "range_id = ?", arrayOf(rangeId), null, null, null)
            .use { if (it.moveToFirst()) readScanRange(it) else null }

    /** Chat ids held by suspended (paused or interrupted) runs. */
    fun chatsHeldBySuspendedRuns(): Map<String, String> {
        val out = HashMap<String, String>()
        readableDatabase.rawQuery(
            "SELECT r.chat_id, r.run_id FROM scan_ranges r JOIN archivist_runs a ON a.run_id = r.run_id " +
                "WHERE a.status = 'running' AND a.suspended IS NOT NULL",
            emptyArray<String>()
        ).use { while (it.moveToNext()) out[it.getString(0)] = it.getString(1) }
        return out
    }

    /**
     * Opens a durable run and freezes each requested chat range in one
     * transaction. A scan range claims its chat; the claim is refused (and
     * the range left out) when another run holds the chat or the chat's
     * bookmark moved since the caller read it. A rerun range claims nothing
     * and never moves a bookmark. Returns the ranges actually opened.
     */
    fun beginScanRun(run: ArchivistRunRecord, ranges: List<ScanRangeRecord>): List<ScanRangeRecord> {
        val db = writableDatabase
        val opened = ArrayList<ScanRangeRecord>()
        db.beginTransaction()
        try {
            db.insertWithOnConflict(
                "archivist_runs", null, archivistRunValues(run), SQLiteDatabase.CONFLICT_REPLACE
            )
            for (range in ranges) {
                if (range.kind == ScanRangeRecord.KIND_SCAN) {
                    ensureScanProgressTx(db, range.chatId)
                    val progress = scanProgressTx(db, range.chatId) ?: continue
                    if (progress.claimRunId != null) continue
                    val expectedStart =
                        if (progress.needsFullRescan) emptyList() else progress.bookmarkAnchors
                    if (expectedStart != range.startAnchors) continue
                    db.update("scan_chat_progress", ContentValues().apply {
                        put("claim_run_id", run.runId)
                        put("updated_at", nowIso())
                    }, "chat_id = ? AND claim_run_id IS NULL", arrayOf(range.chatId))
                }
                insertScanRangeTx(db, range)
                opened.add(range)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            chatListMemoryChanged(*ranges.map { it.chatId }.toTypedArray())
        }
        return opened
    }

    private fun insertScanRangeTx(db: SQLiteDatabase, range: ScanRangeRecord) {
        db.insertOrThrow("scan_ranges", null, ContentValues().apply {
            put("range_id", range.rangeId)
            put("run_id", range.runId)
            put("chat_id", range.chatId)
            put("ordinal", range.ordinal)
            put("kind", range.kind)
            put("start_anchor_ids_json", stringsToJson(range.startAnchors))
            put("end_anchor_ids_json", stringsToJson(range.endAnchors))
            put("checkpoint_json", range.checkpointJson)
            put("created_at", nowIso())
        })
        insertCandidateCollectionTx(db, range.rangeId, range.chatId, null)
    }

    private fun insertCandidateCollectionTx(
        db: SQLiteDatabase,
        collectionId: String,
        chatId: String,
        frozenEndMarker: String?
    ) {
        db.insertWithOnConflict(
            "analysis_run_state", null, ContentValues().apply {
                put("run_id", collectionId)
                put("chat_id", chatId)
                put("frozen_end_marker", frozenEndMarker)
                put("processing_method", "api")
                put("chunk_ordinal", 0)
                put("chunk_success_json", "[]")
                put("retry_count", 0)
                put("filed", 0)
                put("created_at", nowIso())
                put("updated_at", nowIso())
            },
            SQLiteDatabase.CONFLICT_IGNORE
        )
    }

    /**
     * Saves one completed section: its validated outputs and the new reading
     * position, together in one transaction, so a resume never repeats a
     * saved section and never skips an unsaved one. Exact identities already
     * staged for this range are not duplicated.
     */
    fun saveScanSection(
        rangeId: String,
        chunkOrdinal: Int,
        candidates: List<StagedAnalysisCandidate>,
        checkpointJson: String,
        /** The range's complete working-draft collection after this section
         *  (Stage 6B.1), replacing the saved one in order; null leaves the
         *  saved memory drafts as they are. */
        workingDrafts: List<StagedAnalysisCandidate>? = null,
        /** A repeat of an already staged candidate: the combined payload to
         *  keep (for example, the repeat's extra tags), or null to keep the
         *  stored one, so a resumed scan files what an uninterrupted one would. */
        mergeRepeat: (stream: String, stored: String, repeat: String) -> String? = { _, _, _ -> null }
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            check(rowExists(db, "scan_ranges", "range_id", rangeId)) { "Scan range is not active" }
            check(rowExists(db, "analysis_run_state", "run_id", rangeId)) {
                "Candidate collection is not active"
            }
            if (workingDrafts != null) {
                db.delete("analysis_candidates", "run_id = ? AND stream = ?", arrayOf(rangeId, "memory"))
                for ((ordinal, draft) in workingDrafts.withIndex()) {
                    db.insertOrThrow("analysis_candidates", null, ContentValues().apply {
                        put("candidate_id", newId("cand-"))
                        put("run_id", rangeId)
                        put("stream", draft.stream)
                        put("target_type", draft.targetType)
                        put("target_id", draft.targetId)
                        put("candidate_hash", draft.candidateHash)
                        put("chunk_ordinal", chunkOrdinal)
                        put("candidate_ordinal", ordinal)
                        put("payload_json", draft.payloadJson)
                        put("created_at", nowIso())
                    })
                }
            }
            for ((candidateOrdinal, candidate) in candidates.withIndex()) {
                val stored = db.rawQuery(
                    "SELECT candidate_id, payload_json FROM analysis_candidates " +
                        "WHERE run_id = ? AND stream = ? AND candidate_hash = ? LIMIT 1",
                    arrayOf(rangeId, candidate.stream, candidate.candidateHash)
                ).use { if (it.moveToFirst()) it.getString(0) to it.getString(1) else null }
                if (stored != null) {
                    val merged = mergeRepeat(candidate.stream, stored.second, candidate.payloadJson)
                    if (merged != null && merged != stored.second) {
                        db.update("analysis_candidates", ContentValues().apply { put("payload_json", merged) },
                            "candidate_id = ?", arrayOf(stored.first))
                    }
                    continue
                }
                db.insertOrThrow("analysis_candidates", null, ContentValues().apply {
                    put("candidate_id", newId("cand-"))
                    put("run_id", rangeId)
                    put("stream", candidate.stream)
                    put("target_type", candidate.targetType)
                    put("target_id", candidate.targetId)
                    put("candidate_hash", candidate.candidateHash)
                    put("chunk_ordinal", chunkOrdinal)
                    put("candidate_ordinal", candidateOrdinal)
                    put("payload_json", candidate.payloadJson)
                    put("created_at", nowIso())
                })
            }
            db.update("analysis_run_state", ContentValues().apply {
                put("chunk_ordinal", chunkOrdinal)
                put("updated_at", nowIso())
            }, "run_id = ?", arrayOf(rangeId))
            db.update("scan_ranges", ContentValues().apply {
                put("checkpoint_json", checkpointJson)
                put("updated_at", nowIso())
            }, "range_id = ?", arrayOf(rangeId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** The staged outputs of a range, in the order they were saved. */
    fun stagedScanCandidates(rangeId: String): List<StagedAnalysisCandidate> {
        val out = ArrayList<StagedAnalysisCandidate>()
        readableDatabase.query(
            "analysis_candidates",
            arrayOf("stream", "target_type", "target_id", "candidate_hash", "payload_json"),
            "run_id = ?", arrayOf(rangeId), null, null,
            "chunk_ordinal ASC, candidate_ordinal ASC, created_at ASC"
        ).use {
            while (it.moveToNext()) {
                out.add(
                    StagedAnalysisCandidate(
                        stream = it.getString(0),
                        targetType = it.getStringOrNull("target_type"),
                        targetId = it.getStringOrNull("target_id"),
                        candidateHash = it.getStringOrNull("candidate_hash") ?: "",
                        payloadJson = it.getString(4)
                    )
                )
            }
        }
        return out
    }

    /**
     * Already-read source changed: the range's working drafts and reading
     * position are discarded and the range starts again from its bookmark.
     * The range itself (its frozen membership) and the claim are kept.
     */
    fun restartScanRange(rangeId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("analysis_candidates", "run_id = ?", arrayOf(rangeId))
            ScannerComparisonCache.clearDrafts(db, rangeId)
            db.update("analysis_run_state", ContentValues().apply {
                put("chunk_ordinal", 0)
                put("updated_at", nowIso())
            }, "run_id = ?", arrayOf(rangeId))
            db.update("scan_ranges", ContentValues().apply {
                putNull("checkpoint_json")
                put("updated_at", nowIso())
            }, "range_id = ?", arrayOf(rangeId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun deleteScanRangeTx(db: SQLiteDatabase, range: ScanRangeRecord) {
        db.delete("analysis_candidates", "run_id = ?", arrayOf(range.rangeId))
        db.delete("analysis_run_state", "run_id = ?", arrayOf(range.rangeId))
        db.delete("scan_ranges", "range_id = ?", arrayOf(range.rangeId))
        db.update("scan_chat_progress", ContentValues().apply {
            putNull("claim_run_id")
            put("updated_at", nowIso())
        }, "chat_id = ? AND claim_run_id = ?", arrayOf(range.chatId, range.runId))
    }

    /** Gives one range up: its working drafts are discarded, its claim is
     *  released, and the chat's bookmark stays where it was. */
    fun releaseScanRange(rangeId: String) {
        val range = scanRange(rangeId) ?: return
        val db = writableDatabase
        db.beginTransaction()
        try {
            deleteScanRangeTx(db, range)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            chatListMemoryChanged(range.chatId)
        }
    }

    /**
     * Moves one range of a suspended run to another run, keeping its working
     * drafts and reading position. Used when the user scans one chat of a
     * paused batch on its own (owner decision, Stage 6A question 7): that
     * chat continues from its checkpoint and the paused batch keeps the rest.
     */
    fun transferScanRange(rangeId: String, toRunId: String, ordinal: Int): ScanRangeRecord? {
        val range = scanRange(rangeId) ?: return null
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.update("scan_ranges", ContentValues().apply {
                put("run_id", toRunId)
                put("ordinal", ordinal)
                put("updated_at", nowIso())
            }, "range_id = ?", arrayOf(rangeId))
            db.update("scan_chat_progress", ContentValues().apply {
                put("claim_run_id", toRunId)
                put("updated_at", nowIso())
            }, "chat_id = ? AND claim_run_id = ?", arrayOf(range.chatId, range.runId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return scanRange(rangeId)
    }

    /** Ends a run for good (finished or cancelled): every range it still
     *  holds is discarded and every claim released. */
    fun releaseScanRun(runId: String) {
        val ranges = scanRangesForRun(runId)
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (range in ranges) deleteScanRangeTx(db, range)
            db.update("scan_chat_progress", ContentValues().apply {
                putNull("claim_run_id")
                put("updated_at", nowIso())
            }, "claim_run_id = ?", arrayOf(runId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            chatListMemoryChanged(*ranges.map { it.chatId }.toTypedArray())
        }
    }

    private fun insertPreparedOutputsTx(
        db: SQLiteDatabase,
        memories: List<MemoryRecord>,
        rules: List<ModelRuleRecord>,
        lorebookSuggestions: List<LorebookSuggestionRecord>,
        relationshipHintsByMemoryId: Map<String, List<String>>,
        sourcesByMemoryId: Map<String, List<MemorySource>> = emptyMap()
    ) {
        for (memory in memories) {
            insertPendingMemoryTx(db, memory, generated = true)
            for (source in sourcesByMemoryId[memory.memoryId].orEmpty()) {
                insertMemorySourceTx(db, source.copy(memoryId = memory.memoryId))
            }
        }
        // Links are written after every memory of the batch exists, so two
        // new suggestions can be linked to each other (Stage 6B.3 pairs).
        for (memory in memories) {
            for (existingId in relationshipHintsByMemoryId[memory.memoryId].orEmpty().distinct()) {
                if (existingId == memory.memoryId ||
                    !rowExists(db, "memories", "memory_id", existingId)
                ) continue
                db.insertWithOnConflict(
                    "memory_possible_match_hints", null, ContentValues().apply {
                        put("draft_memory_id", memory.memoryId)
                        put("existing_memory_id", existingId)
                        put("created_at", nowIso())
                    }, SQLiteDatabase.CONFLICT_IGNORE
                )
            }
        }
        for (rule in rules) db.insertOrThrow("model_rules", null, modelRuleValues(rule))
        for (suggestion in lorebookSuggestions) {
            db.insertOrThrow("lorebook_suggestions", null, ContentValues().apply {
                put("suggestion_id", suggestion.suggestionId)
                put("run_id", suggestion.runId)
                put("content", suggestion.content)
                put("triggers_json", stringsToJson(suggestion.triggers))
                put("source_chat_id", suggestion.sourceChatId)
                put("source_chat_name", suggestion.sourceChatName)
                put("assigned_lorebook_id", suggestion.assignedLorebookId)
                put("created_at", suggestion.createdAt)
            })
        }
    }

    /**
     * Atomically files every output of one finished range and, for a scan
     * range, moves the chat's bookmark to [newBookmarkAnchors] (the range's
     * last message). A failure at any point rolls back the drafts, rule
     * drafts, Lorebook suggestions and the bookmark together. The caller has
     * already verified the chat's current content against the range's
     * checkpoint; the range must still be held by its run here.
     */
    fun commitScanRange(
        range: ScanRangeRecord,
        newBookmarkAnchors: List<String>,
        memories: List<MemoryRecord>,
        rules: List<ModelRuleRecord>,
        lorebookSuggestions: List<LorebookSuggestionRecord>,
        relationshipHintsByMemoryId: Map<String, List<String>> = emptyMap(),
        runProgress: ArchivistRunRecord? = null,
        sourcesByMemoryId: Map<String, List<MemorySource>> = emptyMap(),
        /** Saved memories the filing decisions depend on (Stage 6B.3): if
         *  any changed since it was checked, nothing is written and
         *  [org.teslasoft.assistant.preferences.memory.archivist.ScannerDependencyChangedException]
         *  is thrown so the decisions are made again. */
        dependencies: List<org.teslasoft.assistant.preferences.memory.archivist.MemoryDependency> = emptyList()
    ): CommittedChatOutputs {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val changed = dependencies.filterNot { dependency ->
                val current = db.query(
                    "memories", null, "memory_id = ?", arrayOf(dependency.memoryId), null, null, null
                ).use { if (it.moveToFirst()) readFullMemory(db, it) else null }
                org.teslasoft.assistant.preferences.memory.archivist.MemoryDependencies.holds(
                    dependency, current, current == null && rejectionHashRecordedTx(db, dependency.wordingHash)
                )
            }
            if (changed.isNotEmpty()) {
                throw org.teslasoft.assistant.preferences.memory.archivist.ScannerDependencyChangedException(
                    changed.map { it.memoryId }
                )
            }
            val stored = scanProgressAndRangeCheckTx(db, range)
            insertPreparedOutputsTx(
                db, memories, rules, lorebookSuggestions, relationshipHintsByMemoryId,
                sourcesByMemoryId
            )
            if (range.kind == ScanRangeRecord.KIND_SCAN) {
                check(stored?.claimRunId == range.runId) { "Scan range claim changed" }
                db.update("scan_chat_progress", ContentValues().apply {
                    put("bookmark_anchor_ids_json", stringsToJson(newBookmarkAnchors))
                    put("needs_full_rescan", 0)
                    putNull("claim_run_id")
                    put("updated_at", nowIso())
                }, "chat_id = ?", arrayOf(range.chatId))
            }
            deleteScanRangeTx(db, range)
            runProgress?.let {
                db.insertWithOnConflict(
                    "archivist_runs", null, archivistRunValues(it), SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            chatListMemoryChanged(range.chatId)
        }
        return CommittedChatOutputs(
            memoryIds = memories.map { it.memoryId },
            ruleIds = rules.map { it.ruleId },
            lorebookSuggestionIds = lorebookSuggestions.map { it.suggestionId }
        )
    }

    private fun scanProgressAndRangeCheckTx(db: SQLiteDatabase, range: ScanRangeRecord): ScanChatProgress? {
        val current = db.query(
            "scan_ranges", null, "range_id = ? AND run_id = ? AND chat_id = ?",
            arrayOf(range.rangeId, range.runId, range.chatId), null, null, null
        ).use { if (it.moveToFirst()) readScanRange(it) else null }
        checkNotNull(current) { "Scan range is no longer active" }
        check(current.endAnchors == range.endAnchors) { "Scan range boundary changed" }
        return scanProgressTx(db, range.chatId)
    }

    /**
     * Startup recovery (counterplan §4(a)). A killed process runs no cleanup
     * code, so a run still marked live here is dead. Unlike before Stage 6A,
     * an interrupted scan keeps its frozen ranges, claims, working drafts and
     * reading positions: it is marked interrupted and resumes after the
     * user's next chat reply finishes, or when the user taps Resume. Claims
     * whose run no longer exists, or has ended, are released. Returns how
     * many runs were found interrupted.
     */
    fun reconcileInterruptedAnalysisRuns(): Int {
        val db = writableDatabase
        val deadRunIds = ArrayList<String>()
        db.beginTransaction()
        try {
            db.query(
                "archivist_runs", arrayOf("run_id"),
                "status = 'running' AND transport = 'api' AND suspended IS NULL", null, null, null, null
            ).use { while (it.moveToNext()) deadRunIds.add(it.getString(0)) }
            val now = nowIso()
            for (runId in deadRunIds) {
                val holdsRanges = db.rawQuery(
                    "SELECT 1 FROM scan_ranges WHERE run_id = ? LIMIT 1", arrayOf(runId)
                ).use { it.moveToFirst() }
                db.update("archivist_runs", ContentValues().apply {
                    if (holdsRanges) {
                        put("suspended", SUSPENDED_INTERRUPTED)
                    } else {
                        // Nothing left to resume: the run ends as interrupted,
                        // as it did before Stage 6A.
                        put("status", "failed")
                        put("finished_at", now)
                    }
                    put("outcome", "interrupted")
                    put("failure_reason", "interrupted")
                    put("error", "process ended before the run finished")
                }, "run_id = ?", arrayOf(runId))
            }
            val liveRuns = "SELECT run_id FROM archivist_runs WHERE status = 'running'"
            db.execSQL(
                "UPDATE scan_chat_progress SET claim_run_id = NULL " +
                    "WHERE claim_run_id IS NOT NULL AND claim_run_id NOT IN ($liveRuns)"
            )
            db.execSQL(
                "DELETE FROM analysis_candidates WHERE run_id IN (" +
                    "SELECT range_id FROM scan_ranges WHERE run_id NOT IN ($liveRuns))"
            )
            db.execSQL(
                "DELETE FROM analysis_run_state WHERE run_id IN (" +
                    "SELECT range_id FROM scan_ranges WHERE run_id NOT IN ($liveRuns))"
            )
            db.execSQL("DELETE FROM scan_ranges WHERE run_id NOT IN ($liveRuns)")
            // Temporary collections without a range belong to nothing.
            db.execSQL(
                "DELETE FROM analysis_candidates WHERE run_id NOT IN (SELECT range_id FROM scan_ranges)"
            )
            db.execSQL(
                "DELETE FROM analysis_run_state WHERE run_id NOT IN (SELECT range_id FROM scan_ranges)"
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            chatListMemoryChangedForAll()
        }
        return deadRunIds.size
    }

    /** Marks a live run as paused or interrupted, keeping everything it
     *  holds. [run] carries its counts so far. */
    fun suspendScanRun(run: ArchivistRunRecord, suspended: String, progressPercent: Int?) {
        writableDatabase.insertWithOnConflict(
            "archivist_runs", null,
            archivistRunValues(run.copy(suspended = suspended, progressPercent = progressPercent)),
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    /** Runs waiting to be resumed, newest first. */
    fun suspendedScanRuns(): List<ArchivistRunRecord> =
        readArchivistRuns("status = 'running' AND suspended IS NOT NULL", Int.MAX_VALUE)

    /* -------- results shown on the Memory Scanner Tool screen -------- */

    fun addScanReport(chatId: String, kind: String) {
        writableDatabase.insertWithOnConflict("scan_reports", null, ContentValues().apply {
            put("chat_id", chatId)
            put("kind", kind)
            put("created_at", nowIso())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun removeScanReports(chatId: String, kinds: Collection<String>) {
        for (kind in kinds) {
            writableDatabase.delete("scan_reports", "chat_id = ? AND kind = ?", arrayOf(chatId, kind))
        }
    }

    fun scanReports(): List<ScanReport> {
        val out = ArrayList<ScanReport>()
        readableDatabase.query(
            "scan_reports", arrayOf("chat_id", "kind", "created_at"), null, null, null, null,
            "created_at ASC, chat_id ASC"
        ).use { while (it.moveToNext()) out.add(ScanReport(it.getString(0), it.getString(1), it.getString(2))) }
        return out
    }

    fun clearScanReports(kinds: Collection<String>) {
        for (kind in kinds) writableDatabase.delete("scan_reports", "kind = ?", arrayOf(kind))
    }

    /* -------- the transcript-store migration (Stage 6A) -------- */

    fun scanSourceMigrationComplete(): Boolean =
        getMeta(META_SCAN_SOURCE_MIGRATION) == "complete"

    fun hasLegacyTranscriptTables(): Boolean = tableExists(readableDatabase, "transcripts")

    private fun tableExists(db: SQLiteDatabase, table: String): Boolean =
        db.rawQuery(
            "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(table)
        ).use { it.moveToFirst() }

    /** Legacy transcript rows of one chat, oldest first. Migration only. */
    fun legacyTranscriptsForChat(chatId: String): List<LegacyTranscript> {
        val db = readableDatabase
        if (!tableExists(db, "transcripts")) return emptyList()
        val out = ArrayList<LegacyTranscript>()
        db.query(
            "transcripts", null, "chat_id = ?", arrayOf(chatId), null, null,
            "COALESCE(started_at, '') ASC, transcript_id ASC"
        ).use {
            while (it.moveToNext()) {
                out.add(
                    LegacyTranscript(
                        transcriptId = it.getString(it.getColumnIndexOrThrow("transcript_id")),
                        chatId = chatId,
                        companionId = it.getStringOrNull("companion_id"),
                        worldId = it.getStringOrNull("world_id"),
                        roleplayCharacterId = it.getStringOrNull("roleplay_character_id"),
                        userPersonaId = it.getStringOrNull("user_persona_id"),
                        campaignId = it.getStringOrNull("campaign_id"),
                        projectId = it.getStringOrNull("project_id"),
                        source = it.getStringOrNull("source") ?: "live",
                        startedAt = it.getStringOrNull("started_at"),
                        content = it.getString(it.getColumnIndexOrThrow("content")),
                        claimRunId = it.getStringOrNull("claim_run_id"),
                        reviewStatus = it.getStringOrNull("review_status") ?: "pending"
                    )
                )
            }
        }
        return out
    }

    /** Every chat id the legacy tables mention. Migration only. */
    fun legacyTranscriptChatIds(): Set<String> {
        val db = readableDatabase
        val out = LinkedHashSet<String>()
        if (tableExists(db, "transcripts")) {
            db.rawQuery(
                "SELECT DISTINCT chat_id FROM transcripts WHERE chat_id IS NOT NULL ORDER BY chat_id",
                emptyArray<String>()
            ).use { while (it.moveToNext()) out.add(it.getString(0)) }
        }
        if (tableExists(db, "analysis_chat_bookmarks")) {
            db.rawQuery("SELECT chat_id FROM analysis_chat_bookmarks", emptyArray<String>())
                .use { while (it.moveToNext()) out.add(it.getString(0)) }
        }
        return out
    }

    /** The legacy bookmark of one chat. Migration only. */
    fun legacyBookmark(chatId: String): AnalysisChatBookmark? {
        val db = readableDatabase
        if (!tableExists(db, "analysis_chat_bookmarks")) return null
        return db.query(
            "analysis_chat_bookmarks", null, "chat_id = ?", arrayOf(chatId), null, null, null
        ).use {
            if (!it.moveToFirst()) null else AnalysisChatBookmark(
                chatId = it.getString(it.getColumnIndexOrThrow("chat_id")),
                lastStartedAt = it.getStringOrNull("last_started_at"),
                lastTranscriptId = it.getStringOrNull("last_transcript_id"),
                skippedTranscriptIds = jsonToStrings(it.getStringOrNull("skipped_transcript_ids_json")),
                archivePaused = it.getInt(it.getColumnIndexOrThrow("archive_paused")) != 0,
                updatedAt = it.getString(it.getColumnIndexOrThrow("updated_at"))
            )
        }
    }

    /** Legacy run history and live ranges that still name transcript rows. */
    fun legacyRunTranscriptIds(): Map<String, List<String>> {
        val out = LinkedHashMap<String, List<String>>()
        readableDatabase.rawQuery(
            "SELECT run_id, transcript_ids_json FROM archivist_runs WHERE transcript_ids_json != '[]'",
            emptyArray<String>()
        ).use { while (it.moveToNext()) out[it.getString(0)] = jsonToStrings(it.getString(1)) }
        return out
    }

    /** Legacy ranges of runs still marked live: (run id, chat id). */
    fun legacyLiveRanges(): List<Pair<String, String>> {
        val db = readableDatabase
        if (!tableExists(db, "analysis_chat_ranges")) return emptyList()
        val out = ArrayList<Pair<String, String>>()
        db.rawQuery(
            "SELECT r.run_id, r.chat_id FROM analysis_chat_ranges r JOIN archivist_runs a " +
                "ON a.run_id = r.run_id WHERE a.status = 'running' ORDER BY r.created_at, r.range_id",
            emptyArray<String>()
        ).use { while (it.moveToNext()) out.add(it.getString(0) to it.getString(1)) }
        return out
    }

    /**
     * Records one chat's migration result and only then deletes that chat's
     * transcript text (memory development plan M.2, "Removing the duplicate
     * transcript store", step 2), all in one transaction: the converted
     * bookmark ([progress], null when the chat no longer exists), run history
     * converted to message ranges, and resumable ranges for runs that were
     * live at upgrade time.
     */
    fun recordChatMigration(
        chatId: String,
        progress: ScanChatProgress?,
        remainingRunTranscriptIds: Map<String, List<String>>,
        runSourceRanges: Map<String, List<org.teslasoft.assistant.preferences.memory.scan.ScanSourceRanges.Range>>,
        adoptedRanges: List<ScanRangeRecord>
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (progress != null) {
                db.insertWithOnConflict("scan_chat_progress", null, ContentValues().apply {
                    put("chat_id", chatId)
                    put("bookmark_anchor_ids_json", stringsToJson(progress.bookmarkAnchors))
                    put("needs_full_rescan", if (progress.needsFullRescan) 1 else 0)
                    putNull("claim_run_id")
                    put("updated_at", nowIso())
                }, SQLiteDatabase.CONFLICT_REPLACE)
            }
            for ((runId, remaining) in remainingRunTranscriptIds) {
                val existing = db.rawQuery(
                    "SELECT source_ranges_json FROM archivist_runs WHERE run_id = ?", arrayOf(runId)
                ).use { if (it.moveToFirst()) it.getString(0) else null }
                db.update("archivist_runs", ContentValues().apply {
                    put("transcript_ids_json", stringsToJson(remaining))
                    put(
                        "source_ranges_json",
                        org.teslasoft.assistant.preferences.memory.scan.ScanSourceRanges.append(
                            existing, runSourceRanges[runId].orEmpty()
                        )
                    )
                }, "run_id = ?", arrayOf(runId))
            }
            for (range in adoptedRanges) {
                db.update("scan_chat_progress", ContentValues().apply {
                    put("claim_run_id", range.runId)
                }, "chat_id = ? AND claim_run_id IS NULL", arrayOf(chatId))
                insertScanRangeTx(db, range)
            }
            if (tableExists(db, "transcripts")) {
                db.delete("transcripts", "chat_id = ?", arrayOf(chatId))
            }
            if (tableExists(db, "analysis_chat_bookmarks")) {
                db.delete("analysis_chat_bookmarks", "chat_id = ?", arrayOf(chatId))
            }
            if (tableExists(db, "analysis_chat_ranges")) {
                db.delete("analysis_chat_ranges", "chat_id = ?", arrayOf(chatId))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            chatListMemoryChanged(chatId)
        }
    }

    /**
     * The last migration step: every chat's result is recorded, so the
     * legacy tables are dropped and no compatibility copy of conversation
     * text remains. Runs that were live at upgrade time are resumable
     * interrupted runs by now (see [reconcileInterruptedAnalysisRuns]).
     */
    fun finishScanSourceMigration() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("DROP TABLE IF EXISTS analysis_chat_ranges")
            db.execSQL("DROP TABLE IF EXISTS analysis_chat_bookmarks")
            db.execSQL("DROP TABLE IF EXISTS transcripts")
            db.update("archivist_runs", ContentValues().apply { put("transcript_ids_json", "[]") }, null, null)
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_SCAN_SOURCE_MIGRATION, "complete")
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        chatListMemoryChangedForAll()
    }

    /**
     * An older backup's transcripts are held only until the migration has
     * mapped them against the restored chats (plan M.2 step 3). They return
     * to the legacy table the migration reads, and the migration is marked
     * pending again; nothing else reads them.
     */
    private fun stageLegacyTranscriptsTx(db: SQLiteDatabase, transcripts: List<TranscriptRecord>) {
        if (transcripts.isEmpty()) return
        createLegacyTranscriptTableTx(db)
        for (t in transcripts) {
            db.insertWithOnConflict("transcripts", null, ContentValues().apply {
                put("transcript_id", t.transcriptId)
                put("chat_id", t.chatId)
                put("companion_id", t.companionId)
                put("world_id", t.worldId)
                put("roleplay_character_id", t.roleplayCharacterId)
                put("user_persona_id", t.userPersonaId)
                put("campaign_id", t.campaignId)
                put("project_id", t.projectId)
                put("source", t.source)
                put("started_at", t.startedAt)
                put("ended_at", t.endedAt)
                put("content", t.content)
                put("model_tag", t.modelTag)
                put("review_status", t.reviewStatus)
                put("processed_at", t.processedAt)
            }, SQLiteDatabase.CONFLICT_IGNORE)
        }
        markScanSourceMigrationPending(db)
    }

    private fun stageLegacyBookmarksTx(db: SQLiteDatabase, bookmarks: List<AnalysisChatBookmark>) {
        if (bookmarks.isEmpty()) return
        createLegacyTranscriptTableTx(db)
        for (b in bookmarks) {
            if (rowExists(db, "scan_chat_progress", "chat_id", b.chatId)) continue
            db.insertWithOnConflict("analysis_chat_bookmarks", null, ContentValues().apply {
                put("chat_id", b.chatId)
                put("last_started_at", b.lastStartedAt)
                put("last_transcript_id", b.lastTranscriptId)
                put("skipped_transcript_ids_json", stringsToJson(b.skippedTranscriptIds))
                put("archive_paused", if (b.archivePaused) 1 else 0)
                put("updated_at", b.updatedAt.ifBlank { nowIso() })
            }, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    private fun createLegacyTranscriptTableTx(db: SQLiteDatabase) = createLegacyScanTables(db)

    /**
     * "Add to Card" (owner ruling, July 8 2026 evening): linking MOVES the
     * memory onto the lore card — a content-derived name becomes the entry
     * name, its content the description, and the memory row is deleted
     * (tombstoned).
     * From then on the content lives and dies with the card ("think of it
     * like a d&d sheet… if you put it in the trash and take it out it's
     * never coming back") — it never returns to the browser. Returns false
     * when the memory no longer exists.
     */
    fun convertMemoryToCardEntry(
        memoryId: String, cardType: String, cardId: String, section: String
    ): Boolean {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val m = getMemory(memoryId) ?: return false
            db.insertOrThrow("card_entries", null, cardEntryValues(
                CardEntryRecord(
                    entryId = newId("ce-"),
                    cardType = cardType,
                    cardId = cardId,
                    section = section,
                    // Titles are retired (§3.1): a card entry still needs a name
                    // (its trigger word), so derive one from the memory content.
                    name = m.content.trim().take(80),
                    description = m.content,
                    createdAt = nowIso()
                )
            ))
            db.delete("memories", "memory_id = ?", arrayOf(memoryId))
            recordDeletionTx(db, "memory", memoryId, m.createdAt)
            clearEntryCooldownTx(db, COOLDOWN_SOURCE_MEMORY, memoryId)
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    /* ---------------------------------------------------------------------- */
    /* lorebook suggestions (Step 1.7 — the Lorebook Memories analysis type)  */
    /* ---------------------------------------------------------------------- */

    /** File one pending lore book suggestion (Step 1.7). Called by the
     *  Archivist run in Lorebook Memories mode, under the same run durability
     *  as a memory draft. */
    fun insertLorebookSuggestion(s: LorebookSuggestionRecord) {
        writableDatabase.insertOrThrow("lorebook_suggestions", null, ContentValues().apply {
            put("suggestion_id", s.suggestionId)
            put("run_id", s.runId)
            put("content", s.content)
            put("triggers_json", stringsToJson(s.triggers))
            put("source_chat_id", s.sourceChatId)
            put("source_chat_name", s.sourceChatName)
            put("assigned_lorebook_id", s.assignedLorebookId)
            put("created_at", s.createdAt)
        })
    }

    /** All pending lore book suggestions, newest first (the Pending list). */
    fun getLorebookSuggestions(): List<LorebookSuggestionRecord> {
        val out = ArrayList<LorebookSuggestionRecord>()
        readableDatabase.query(
            "lorebook_suggestions", null, null, null, null, null,
            "created_at DESC, suggestion_id ASC"
        ).use { while (it.moveToNext()) out.add(readLorebookSuggestion(it)) }
        return out
    }

    /** How many lore book suggestions are pending — drives the Lorebooks split
     *  control and the Memory Assistant "Potential Lorebook Memories found: N"
     *  result. */
    fun lorebookSuggestionCount(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM lorebook_suggestions", emptyArray()).use {
            return if (it.moveToFirst()) it.getInt(0) else 0
        }
    }

    fun getLorebookSuggestion(id: String): LorebookSuggestionRecord? {
        readableDatabase.query(
            "lorebook_suggestions", null, "suggestion_id = ?", arrayOf(id), null, null, null
        ).use { return if (it.moveToFirst()) readLorebookSuggestion(it) else null }
    }

    /** Edit a suggestion's proposed text and triggers in place (review-time
     *  edit; nothing is written to a real book until approval). */
    fun updateLorebookSuggestion(id: String, content: String, triggers: List<String>) {
        writableDatabase.update("lorebook_suggestions", ContentValues().apply {
            put("content", content)
            put("triggers_json", stringsToJson(triggers))
        }, "suggestion_id = ?", arrayOf(id))
    }

    /** Record the destination book the user assigned to a suggestion. */
    fun assignLorebookSuggestion(id: String, lorebookId: String?) {
        writableDatabase.update("lorebook_suggestions", ContentValues().apply {
            if (lorebookId.isNullOrBlank()) putNull("assigned_lorebook_id")
            else put("assigned_lorebook_id", lorebookId)
        }, "suggestion_id = ?", arrayOf(id))
    }

    /** Approval consumes the suggestion without recording a rejection — the
     *  caller has already written the LoreBookEntry into the chosen book. */
    fun consumeLorebookSuggestion(id: String) {
        writableDatabase.delete("lorebook_suggestions", "suggestion_id = ?", arrayOf(id))
    }

    /** Deleting a pending suggestion rejects it: the row is removed AND a
     *  rejection is recorded so a rerun of the same conversation does not
     *  refile the exact same suggestion (mirrors the memory-draft rule). */
    fun rejectLorebookSuggestion(id: String) {
        val s = getLorebookSuggestion(id) ?: return
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (!s.sourceChatId.isNullOrBlank()) {
                db.execSQL(
                    "INSERT OR REPLACE INTO rejected_lore_suggestions (content_hash, chat_key, deleted_at) VALUES (?, ?, ?)",
                    arrayOf(loreSuggestionHash(s.content), s.sourceChatId, nowIso())
                )
            }
            db.delete("lorebook_suggestions", "suggestion_id = ?", arrayOf(id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** True when this exact suggestion text from this chat was already
     *  rejected — the run must not refile it. */
    fun isLorebookSuggestionRejected(content: String, chatKey: String): Boolean {
        readableDatabase.query(
            "rejected_lore_suggestions", arrayOf("content_hash"),
            "content_hash = ? AND chat_key = ?",
            arrayOf(loreSuggestionHash(content), chatKey), null, null, null
        ).use { return it.moveToNext() }
    }

    /** Content-level dedup so an interrupted-then-rerun conversation doesn't
     *  file the same suggestion twice: true when a pending suggestion with
     *  this exact text from the same chat already exists. */
    fun lorebookSuggestionExists(content: String, chatKey: String): Boolean {
        readableDatabase.query(
            "lorebook_suggestions", arrayOf("suggestion_id"),
            "content = ? AND source_chat_id = ?",
            arrayOf(content, chatKey), null, null, null
        ).use { return it.moveToNext() }
    }

    private fun readLorebookSuggestion(c: android.database.Cursor): LorebookSuggestionRecord =
        LorebookSuggestionRecord(
            suggestionId = c.getString(c.getColumnIndexOrThrow("suggestion_id")),
            runId = c.getString(c.getColumnIndexOrThrow("run_id")),
            content = c.getString(c.getColumnIndexOrThrow("content")),
            triggers = jsonToStrings(c.getString(c.getColumnIndexOrThrow("triggers_json"))),
            sourceChatId = c.getString(c.getColumnIndexOrThrow("source_chat_id")),
            sourceChatName = c.getString(c.getColumnIndexOrThrow("source_chat_name")),
            assignedLorebookId = c.getString(c.getColumnIndexOrThrow("assigned_lorebook_id")),
            createdAt = c.getString(c.getColumnIndexOrThrow("created_at"))
        )

    private fun loreSuggestionHash(content: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(content.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun stringsToJson(items: List<String>): String {
        val arr = org.json.JSONArray()
        for (i in items) arr.put(i)
        return arr.toString()
    }

    private fun jsonToStrings(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val arr = org.json.JSONArray(json)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotEmpty() } }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun archivistRunValues(run: ArchivistRunRecord) = ContentValues().apply {
        put("run_id", run.runId)
        put("started_at", run.startedAt)
        put("finished_at", run.finishedAt)
        put("status", run.status)
        put("chat_ids_json", run.chatIdsJson)
        put("transcript_ids_json", run.transcriptIdsJson)
        put("memory_ids_json", run.memoryIdsJson)
        put("rule_ids_json", run.ruleIdsJson)
        put("found_count", run.foundCount)
        put("failed_chat_ids_json", run.failedChatIdsJson)
        put("error", run.error)
        put("outcome", run.outcome)
        put("failure_reason", run.failureReason)
        put("transport", run.transport)
        put("analysis_type", run.analysisType)
        put("suspended", run.suspended)
        put("run_kind", run.runKind)
        put("progress_percent", run.progressPercent)
        put("source_ranges_json", run.sourceRangesJson)
    }

    /** Insert-or-replace one run row. Since v17 this is also the incremental
     *  progress write for a live 'running' row, so a process death loses at
     *  most the conversation in flight — never the whole run's bookkeeping. */
    fun insertArchivistRun(run: ArchivistRunRecord) {
        writableDatabase.insertWithOnConflict(
            "archivist_runs", null, archivistRunValues(run), SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    /** Persist a refined terminal outcome onto a run the engine already
     *  finalized (Step 1.7, Fix #6). The engine reports every in-process stop
     *  as the generic 'cancelled'; only the service knows whether it was the
     *  user's Cancel ('cancelled_user') or the Android 15+ runtime limit
     *  ('stopped_time_limit'), and it learns that after the engine returns. This
     *  writes that distinction back so the Recent Memory Analysis history shows
     *  what really happened instead of a generic stop. [failureReason] is
     *  cleared for a neutral user cancel — a user stop is not a failure. */
    fun updateArchivistRunOutcome(runId: String, outcome: String, failureReason: String?) {
        writableDatabase.update(
            "archivist_runs",
            ContentValues().apply {
                put("outcome", outcome)
                put("failure_reason", failureReason)
            },
            "run_id = ?", arrayOf(runId)
        )
    }

    /** Newest first, for the "Recent Memory Analysis" list. A live run is
     *  the durable active-run record, not history, and a paused run is
     *  neither finished nor cancelled (owner decision, Stage 6A question 8):
     *  both are left out. An interrupted run keeps its entry, which the same
     *  run continues when it resumes. */
    fun getArchivistRuns(limit: Int): List<ArchivistRunRecord> =
        readArchivistRuns("status != 'running' OR suspended = '$SUSPENDED_INTERRUPTED'", limit)

    private fun readArchivistRuns(
        where: String?,
        limit: Int,
        args: Array<String>? = null
    ): List<ArchivistRunRecord> {
        val out = ArrayList<ArchivistRunRecord>()
        readableDatabase.query(
            "archivist_runs", null, where, args, null, null,
            "started_at DESC, run_id DESC", if (limit == Int.MAX_VALUE) null else limit.toString()
        ).use {
            while (it.moveToNext()) {
                out.add(
                    ArchivistRunRecord(
                        runId = it.getString(it.getColumnIndexOrThrow("run_id")),
                        startedAt = it.getString(it.getColumnIndexOrThrow("started_at")),
                        finishedAt = it.getStringOrNull("finished_at"),
                        status = it.getString(it.getColumnIndexOrThrow("status")),
                        chatIdsJson = it.getStringOrNull("chat_ids_json") ?: "[]",
                        transcriptIdsJson = it.getStringOrNull("transcript_ids_json") ?: "[]",
                        memoryIdsJson = it.getStringOrNull("memory_ids_json") ?: "[]",
                        ruleIdsJson = it.getStringOrNull("rule_ids_json") ?: "[]",
                        foundCount = it.getInt(it.getColumnIndexOrThrow("found_count")),
                        failedChatIdsJson = it.getStringOrNull("failed_chat_ids_json") ?: "[]",
                        error = it.getStringOrNull("error"),
                        outcome = it.getStringOrNull("outcome"),
                        failureReason = it.getStringOrNull("failure_reason"),
                        transport = it.getStringOrNull("transport") ?: "api",
                        analysisType = it.getStringOrNull("analysis_type") ?: "associative",
                        suspended = it.getStringOrNull("suspended"),
                        runKind = it.getStringOrNull("run_kind") ?: "analyze",
                        progressPercent = it.getColumnIndex("progress_percent").takeIf { i -> i >= 0 && !it.isNull(i) }
                            ?.let { i -> it.getInt(i) },
                        sourceRangesJson = it.getStringOrNull("source_ranges_json") ?: "[]"
                    )
                )
            }
        }
        return out
    }

    /** Any run row, live, suspended or finished. */
    fun getArchivistRun(runId: String): ArchivistRunRecord? =
        readArchivistRuns("run_id = ?", 1, arrayOf(runId)).firstOrNull()

    /** Which of these memory ids still exist — the complement is "deleted
     *  since that run" for the Recent Memory Analysis rows. */
    fun existingMemoryIds(ids: List<String>): Set<String> {
        if (ids.isEmpty()) return emptySet()
        val out = HashSet<String>()
        val db = readableDatabase
        for (id in ids) {
            db.query("memories", arrayOf("memory_id"), "memory_id = ?", arrayOf(id), null, null, null)
                .use { if (it.moveToNext()) out.add(id) }
        }
        return out
    }

    /* ---------------------------------------------------------------------- */
    /* enforcer (Phase 4): targeted single-purpose readers                     */
    /*                                                                         */
    /* The enforcer assembles a prompt on EVERY turn; it must never pay for    */
    /* exportData()'s full-store walk (transcripts alone can be megabytes).    */
    /* These readers fetch exactly what one assembly needs.                    */
    /* ---------------------------------------------------------------------- */

    fun getOwnerProfile(): OwnerProfile? {
        readableDatabase.query("owner_profile", null, "id = 1", null, null, null, null).use {
            if (!it.moveToFirst()) return null
            return OwnerProfile(
                portrait = it.getString(it.getColumnIndexOrThrow("portrait")),
                standingContext = it.getStringOrNull("standing_context"),
                updatedAt = it.getStringOrNull("updated_at")
            )
        }
    }

    /** Directives, most binding first (priority 5 outranks 1 in the packet). */
    fun getDirectives(): List<DirectiveRecord> {
        val out = ArrayList<DirectiveRecord>()
        readableDatabase.query("directives", null, null, null, null, null, "priority DESC, directive_id ASC").use {
            while (it.moveToNext()) {
                out.add(
                    DirectiveRecord(
                        directiveId = it.getString(it.getColumnIndexOrThrow("directive_id")),
                        text = it.getString(it.getColumnIndexOrThrow("text")),
                        rationale = it.getStringOrNull("rationale"),
                        appliesToJson = it.getStringOrNull("applies_to_json") ?: "[]",
                        priority = it.getInt(it.getColumnIndexOrThrow("priority")),
                        origin = it.getStringOrNull("origin") ?: "user"
                    )
                )
            }
        }
        return out
    }

    fun getModes(): List<ModeRecord> {
        val out = ArrayList<ModeRecord>()
        readableDatabase.query("modes", null, null, null, null, null, "mode_id ASC").use {
            while (it.moveToNext()) {
                out.add(
                    ModeRecord(
                        modeId = it.getString(it.getColumnIndexOrThrow("mode_id")),
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        purpose = it.getStringOrNull("purpose"),
                        signalsJson = it.getStringOrNull("signals_json") ?: "[]",
                        respondJson = it.getStringOrNull("respond_json") ?: "[]",
                        avoidJson = it.getStringOrNull("avoid_json") ?: "[]",
                        transitionNote = it.getStringOrNull("transition_note"),
                        overridesJson = it.getStringOrNull("overrides_json") ?: "[]",
                        scope = it.getStringOrNull("scope") ?: "global",
                        companionIdsJson = it.getStringOrNull("companion_ids_json") ?: "[]",
                        origin = it.getStringOrNull("origin") ?: "user"
                    )
                )
            }
        }
        return out
    }

    /** One-shot provisioning of the enforcer's operating defaults: only ever
     *  inserts when the policy row is empty, so a user-authored (or imported)
     *  policy is never overwritten. No default MODES are provisioned any more —
     *  the app pre-authors no memory content (owner_approved_rules.md §15); the
     *  modes table stays empty until the user fills it. */
    fun provisionOperatingDefaults(policyJson: String): Boolean {
        val db = writableDatabase
        var provisioned = false
        db.beginTransaction()
        try {
            val hasPolicy = db.rawQuery("SELECT 1 FROM retrieval_policy WHERE id = 1", emptyArray<String>())
                .use { it.moveToFirst() }
            if (!hasPolicy) {
                db.execSQL("INSERT INTO retrieval_policy (id, policy_json) VALUES (1, ?)", arrayOf(policyJson))
                provisioned = true
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return provisioned
    }

    fun getRetrievalPolicyJson(): String? {
        readableDatabase.query("retrieval_policy", arrayOf("policy_json"), "id = 1", null, null, null, null).use {
            return if (it.moveToFirst()) it.getString(0) else null
        }
    }

    /** Replaces the stored retrieval policy (the Memory Search Test screen's
     *  Use in Chats). The record travels with memory exports and restores. */
    fun setRetrievalPolicyJson(policyJson: String) {
        val values = ContentValues().apply {
            put("id", 1)
            put("policy_json", policyJson)
        }
        writableDatabase.insertWithOnConflict("retrieval_policy", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /* ------------------- Memory Handling Preferences ------------------- */

    /** The user's Memory Handling Preferences, or the defaults when none are
     *  saved (memory plan Phase 2). */
    fun getMemoryHandlingPreferences(): MemoryHandlingPreferences =
        storedMemoryHandlingPreferences(readableDatabase) ?: MemoryHandlingPreferences.DEFAULT

    fun setMemoryHandlingPreferences(preferences: MemoryHandlingPreferences) {
        writeMemoryHandlingPreferences(writableDatabase, preferences)
    }

    private fun storedMemoryHandlingPreferences(db: SQLiteDatabase): MemoryHandlingPreferences? =
        db.query(
            "memory_handling_preferences", arrayOf("delete_moves_to_archived", "date_reminders"),
            "id = 1", null, null, null, null
        ).use {
            if (!it.moveToFirst()) null
            else MemoryHandlingPreferences(deleteMovesToArchived = it.getInt(0) != 0, dateReminders = it.getInt(1) != 0)
        }

    private fun writeMemoryHandlingPreferences(db: SQLiteDatabase, preferences: MemoryHandlingPreferences) {
        val values = ContentValues().apply {
            put("id", 1)
            put("date_reminders", if (preferences.dateReminders) 1 else 0)
            put("delete_moves_to_archived", if (preferences.deleteMovesToArchived) 1 else 0)
        }
        db.insertWithOnConflict(
            "memory_handling_preferences", null, values, SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun getWorld(worldId: String): WorldRecord? =
        readWorlds("world_id = ?", arrayOf(worldId)).firstOrNull()

    fun getActiveWorlds(): List<WorldRecord> =
        readWorlds("status = 'active'", null)

    private fun readWorlds(selection: String?, args: Array<String>?): List<WorldRecord> {
        val out = ArrayList<WorldRecord>()
        readableDatabase.query("worlds", null, selection, args, null, null, "name ASC").use {
            while (it.moveToNext()) {
                out.add(
                    WorldRecord(
                        worldId = it.getString(it.getColumnIndexOrThrow("world_id")),
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        premise = it.getString(it.getColumnIndexOrThrow("premise")),
                        rules = it.getStringOrNull("rules"),
                        cosmology = it.getStringOrNull("cosmology"),
                        premiseVibe = it.getStringOrNull("premise_vibe"),
                        magicRules = it.getStringOrNull("magic_rules"),
                        companionIdsJson = it.getStringOrNull("companion_ids_json") ?: "[]",
                        status = it.getString(it.getColumnIndexOrThrow("status")),
                        createdAt = it.getStringOrNull("created_at")
                    )
                )
            }
        }
        return out
    }

    fun getUserPersona(personaId: String): UserPersonaRecord? =
        readUserPersonas("persona_id = ?", arrayOf(personaId)).firstOrNull()

    fun getActiveUserPersonas(): List<UserPersonaRecord> =
        readUserPersonas("status = 'active'", null)

    private fun readUserPersonas(selection: String?, args: Array<String>?): List<UserPersonaRecord> {
        val out = ArrayList<UserPersonaRecord>()
        readableDatabase.query("user_personas", null, selection, args, null, null, "name ASC").use {
            while (it.moveToNext()) {
                out.add(
                    UserPersonaRecord(
                        personaId = it.getString(it.getColumnIndexOrThrow("persona_id")),
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        presentation = it.getString(it.getColumnIndexOrThrow("presentation")),
                        status = it.getString(it.getColumnIndexOrThrow("status")),
                        createdAt = it.getStringOrNull("created_at"),
                        imageRef = it.getStringOrNull("image_ref"),
                        shortDescription = it.getStringOrNull("short_description"),
                        displayName = it.getStringOrNull("display_name"),
                        nameFontId = it.getStringOrNull("name_font_id"),
                        nameSizeSp = it.getIntOrNull("name_size_sp"),
                        nameFontStyle = it.getStringOrNull("name_font_style")
                    )
                )
            }
        }
        return out
    }

    fun getRoleplayCharacter(id: String): RoleplayCharacterRecord? =
        readRoleplayCharacters("roleplay_character_id = ?", arrayOf(id)).firstOrNull()

    fun getActiveRoleplayCharacters(): List<RoleplayCharacterRecord> =
        readRoleplayCharacters("status = 'active'", null)

    private fun readRoleplayCharacters(selection: String?, args: Array<String>?): List<RoleplayCharacterRecord> {
        val out = ArrayList<RoleplayCharacterRecord>()
        readableDatabase.query("roleplay_characters", null, selection, args, null, null, "name ASC").use {
            while (it.moveToNext()) {
                out.add(
                    RoleplayCharacterRecord(
                        roleplayCharacterId = it.getString(it.getColumnIndexOrThrow("roleplay_character_id")),
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        playedBy = it.getString(it.getColumnIndexOrThrow("played_by")),
                        description = it.getString(it.getColumnIndexOrThrow("description")),
                        arc = it.getStringOrNull("arc"),
                        worldsPlayedJson = it.getStringOrNull("worlds_played_json") ?: "[]",
                        status = it.getString(it.getColumnIndexOrThrow("status")),
                        createdAt = it.getStringOrNull("created_at"),
                        species = it.getStringOrNull("species"),
                        charClass = it.getStringOrNull("char_class"),
                        corePersonality = it.getStringOrNull("core_personality"),
                        physicalDescription = it.getStringOrNull("physical_description"),
                        goalsDrives = it.getStringOrNull("goals_drives"),
                        imageRef = it.getStringOrNull("image_ref"),
                        nameFontId = it.getStringOrNull("name_font_id"),
                        nameSizeSp = it.getIntOrNull("name_size_sp"),
                        nameFontStyle = it.getStringOrNull("name_font_style")
                    )
                )
            }
        }
        return out
    }

    /** D8: prefs are the source of truth for what's active; app_state is the
     *  derived mirror the enforcer/Archivist read. Refreshed at generation time. */
    fun updateAppState(
        companionId: String?,
        worldId: String?,
        roleplayCharacterId: String?,
        userPersonaId: String?
    ) {
        writableDatabase.execSQL(
            "UPDATE app_state SET active_companion_id = ?, active_world_id = ?, " +
                "active_roleplay_character_id = ?, active_user_persona_id = ? WHERE id = 1",
            arrayOf(companionId, worldId, roleplayCharacterId, userPersonaId)
        )
    }

    /** Entity-linked expansion (enforcer spec): summaries of entities referenced
     *  by the retrieved memories, each entity once, keyed by entity name. */
    fun entitySummariesForMemories(memoryIds: Collection<String>): LinkedHashMap<String, String> {
        val out = LinkedHashMap<String, String>()
        if (memoryIds.isEmpty()) return out
        val placeholders = memoryIds.joinToString(",") { "?" }
        readableDatabase.rawQuery(
            "SELECT DISTINCT e.name, e.summary FROM entities e " +
                "JOIN memory_entities me ON me.entity_id = e.entity_id " +
                "WHERE me.memory_id IN ($placeholders) ORDER BY e.name ASC",
            memoryIds.toTypedArray()
        ).use {
            while (it.moveToNext()) out[it.getString(0)] = it.getString(1)
        }
        return out
    }

    /* ---------------------------------------------------------------------- */
    /* librarian: retrievable memories + embeddings sidecar (Phase 3)         */
    /* ---------------------------------------------------------------------- */

    /**
     * The single eligibility gate every retrieval (and Phase 4 injection) goes
     * through, rewritten in Stage 3.1 to the owner-approved seven-category
     * scope model (rules §1, §3, §4 rev 3). Scope isolation is enforced IN THE
     * QUERY (not by convention, per the spec's non-negotiable), and named
     * targets are read from the §2 multi-select join tables — a memory linked
     * to several worlds/campaigns/RP characters is eligible under each of them.
     *
     * Ordinary (non-roleplay) chat — no world/campaign/RP character selected:
     *  - global and real_life memories;
     *  - companion memories of the chat's active companion (and only when that
     *    companion is past 'draft' — an unapproved companion's memories never
     *    reach a live prompt);
     *  - ALL project memories: eligible on semantic relevance even with no
     *    project selected (§4 rev 3 — selection is a ranking boost upstream,
     *    never a gate here).
     *
     * Roleplay context — any of world/campaign/RP character selected:
     *  - global memories (that is what Global means, §3);
     *  - world/campaign/rp_character memories linked to the SELECTED targets;
     *  - real_life memories are BLOCKED — the fiction wall (§3, no exceptions;
     *    the Off/OOC-only/Always per-chat setting is future work);
     *  - project memories are BLOCKED by default (§4 rev 3);
     *  - companion memories only when [RetrievalScope.allowCompanionInRoleplay]
     *    — the narrator/GM match from Stage 3.0 or the global §3 toggle.
     *
     * Draft/archived/superseded rows are never eligible (§9): status='active'.
     */
    fun activeMemoriesForScope(scope: RetrievalScope, includeShared: Boolean = true): List<RetrievableMemory> =
        activeMemoriesForScope(scope, includeShared, datedOnly = false)

    internal fun activeMemoriesForScope(
        scope: RetrievalScope, includeShared: Boolean, datedOnly: Boolean
    ): List<RetrievableMemory> {
        val out = ArrayList<RetrievableMemory>()
        val (branches, args) = scopeEligibilityBranches(scope, includeShared)
        val sql = "SELECT m.memory_id, m.scope, m.content, m.embedding_text, " +
            "m.importance, m.created_at, m.updated_at, m.world_id, " +
            "m.protection_json, m.type_id, m.tags_json, m.vibe, m.important_date, m.companion_category, " +
            "CASE WHEN m.scope='companion' THEN (SELECT group_concat(c.current_name, ', ') " +
            "FROM memory_companions mc JOIN companions c ON c.companion_id=mc.companion_id " +
            "WHERE mc.memory_id=m.memory_id AND c.status!='draft') END AS owners, " +
            "EXISTS(SELECT 1 FROM memory_companions mc WHERE mc.memory_id=m.memory_id AND mc.companion_id=?) AS mine " +
            "FROM memories m WHERE m.status = 'active' AND (" +
            branches.joinToString(" OR ") + ")" +
            (if (datedOnly) " AND m.important_date IS NOT NULL" else "")
        readableDatabase.rawQuery(sql, (listOf(scope.companionId.orEmpty()) + args).toTypedArray()).use {
            while (it.moveToNext()) out.add(readRetrievable(it))
        }
        return out
    }

    /**
     * The memories the memory scanner may compare against in [scope] (Stage
     * 6B.2): Active, Pending and Archived, under exactly the scope and target
     * eligibility of [activeMemoriesForScope]. Every Type and No Type is
     * included; Superseded is not. Comparison only: nothing here reaches a
     * chat.
     */
    fun scannerComparableMemories(scope: RetrievalScope): List<Pair<RetrievableMemory, String>> {
        val out = ArrayList<Pair<RetrievableMemory, String>>()
        val (branches, args) = scopeEligibilityBranches(scope)
        val sql = "SELECT m.memory_id, m.scope, m.content, m.embedding_text, " +
            "m.importance, m.created_at, m.updated_at, m.world_id, " +
            "m.protection_json, m.type_id, m.tags_json, m.vibe, m.status " +
            "FROM memories m WHERE m.status IN ('active','draft','archived') AND (" +
            branches.joinToString(" OR ") + ")"
        readableDatabase.rawQuery(sql, args.toTypedArray()).use {
            while (it.moveToNext()) out.add(readRetrievable(it) to it.getString(it.getColumnIndexOrThrow("status")))
        }
        return out
    }

    /** The scope and target conditions shared by chat retrieval and scanner
     *  comparison, as SQL branches over `memories m` and their arguments. */
    private fun scopeEligibilityBranches(scope: RetrievalScope, includeShared: Boolean = false): Pair<List<String>, List<String>> {
        val args = ArrayList<String>()
        val branches = ArrayList<String>()

        branches.add("m.scope = 'global'")

        val companionBranchAllowed =
            scope.companionId != null && (!scope.isRoleplay || scope.allowCompanionInRoleplay)
        if (companionBranchAllowed) {
            // Scanner reconciliation stays owner-only. Never let a reader edit the original.
            branches.add(CompanionAccess.branch(includeShared))
            args.add(scope.companionId!!)
        }

        if (scope.isRoleplay) {
            if (scope.worldId != null) {
                branches.add(
                    "(m.scope = 'world' AND EXISTS (SELECT 1 FROM memory_worlds mw " +
                        "WHERE mw.memory_id = m.memory_id AND mw.world_id = ?))"
                )
                args.add(scope.worldId)
            }
            if (scope.campaignId != null) {
                branches.add(
                    "(m.scope = 'campaign' AND EXISTS (SELECT 1 FROM memory_campaigns mcam " +
                        "WHERE mcam.memory_id = m.memory_id AND mcam.campaign_id = ?))"
                )
                args.add(scope.campaignId)
            }
            if (scope.roleplayCharacterId != null) {
                branches.add(
                    "(m.scope = 'rp_character' AND EXISTS (SELECT 1 FROM memory_roleplay_characters mrc " +
                        "WHERE mrc.memory_id = m.memory_id AND mrc.roleplay_character_id = ?))"
                )
                args.add(scope.roleplayCharacterId)
            }
        } else {
            branches.add("m.scope = 'real_life'")
            branches.add("m.scope = 'project'")
        }
        return branches to args
    }

    /** Memory ids linked to a project via the §2 multi-select join table — the
     *  Stage 3.2 ranking boost for the chat's selected project reads this. */
    fun memoryIdsForProject(projectId: String): HashSet<String> {
        val out = HashSet<String>()
        readableDatabase.rawQuery(
            "SELECT memory_id FROM memory_projects WHERE project_id = ?", arrayOf(projectId)
        ).use {
            while (it.moveToNext()) out.add(it.getString(0))
        }
        return out
    }

    /* ---------------------------------------------------------------------- */
    /* freshness cooldown (rules §10 / Stage 3.3)                              */
    /* ---------------------------------------------------------------------- */

    /** Advance and return this chat's turn clock — one tick per assembled
     *  turn. Monotonic and persisted, so the cooldown survives process death. */
    fun nextTurnNumber(chatId: String): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL(
                "INSERT INTO chat_turn_counters (chat_id, turn) VALUES (?, 1) " +
                    "ON CONFLICT(chat_id) DO UPDATE SET turn = turn + 1",
                arrayOf(chatId)
            )
            val turn = db.rawQuery(
                "SELECT turn FROM chat_turn_counters WHERE chat_id = ?", arrayOf(chatId)
            ).use { if (it.moveToFirst()) it.getLong(0) else 1L }
            db.setTransactionSuccessful()
            return turn
        } finally {
            db.endTransaction()
        }
    }

    /** The turn each entry was last injected on in this chat (absent = never —
     *  new entries always inject on first relevance, §10). */
    fun lastInjectedTurns(
        chatId: String, sourceType: String, entryIds: Collection<String>
    ): HashMap<String, Long> {
        val out = HashMap<String, Long>()
        if (entryIds.isEmpty()) return out
        val placeholders = entryIds.joinToString(",") { "?" }
        readableDatabase.rawQuery(
            "SELECT entry_id, last_injected_turn FROM injection_cooldowns " +
                "WHERE chat_id = ? AND source_type = ? AND entry_id IN ($placeholders)",
            (listOf(chatId, sourceType) + entryIds).toTypedArray()
        ).use {
            while (it.moveToNext()) out[it.getString(0)] = it.getLong(1)
        }
        return out
    }

    /** Stamp the entries that made it into this turn's prompt. */
    fun recordInjections(
        chatId: String, sourceType: String, entryIds: Collection<String>, turn: Long
    ) {
        if (entryIds.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val now = nowIso()
            for (id in entryIds) {
                db.execSQL(
                    "INSERT OR REPLACE INTO injection_cooldowns " +
                        "(chat_id, source_type, entry_id, last_injected_turn, last_injected_at) " +
                        "VALUES (?, ?, ?, ?, ?)",
                    arrayOf(chatId, sourceType, id, turn, now)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** §10: an edited entry resets its clock and re-injects fresh — clears the
     *  entry's cooldown rows across every chat. Hooked into the memory edit
     *  paths below; must run inside their transaction when called from one. */
    private fun clearEntryCooldownTx(db: SQLiteDatabase, sourceType: String, entryId: String) {
        db.delete("injection_cooldowns", "source_type = ? AND entry_id = ?", arrayOf(sourceType, entryId))
    }

    /**
     * Debug inspector search (the Memory settings box): a plain LIKE scan
     * across EVERY record type — memories, companions, entities, roleplay
     * characters, worlds — not just memories, so the user can confirm anything
     * they put in the store actually landed. Returns (label, snippet) pairs.
     * This is intentionally separate from [Librarian.search], which stays
     * memories-only because only memories are injected into conversations.
     */
    fun debugSearchAll(query: String, limit: Int): List<Pair<String, String>> {
        val q = query.trim()
        if (q.isBlank()) return emptyList()
        val like = "%${q.replace("%", "").replace("_", "")}%"
        val out = ArrayList<Pair<String, String>>()
        val db = readableDatabase

        fun scan(sql: String, label: (android.database.Cursor) -> String, snippet: (android.database.Cursor) -> String) {
            db.rawQuery(sql, arrayOf(like, like)).use {
                while (it.moveToNext() && out.size < limit) out.add(label(it) to snippet(it))
            }
        }

        scan(
            "SELECT content, scope, status, origin FROM memories " +
                "WHERE content LIKE ? OR embedding_text LIKE ? LIMIT $limit",
            {
                val status = it.getString(2)
                val origin = it.getString(3)
                val marks = StringBuilder()
                if (status != "active") marks.append(" [").append(status).append("]")
                if (origin != "user") marks.append(" [").append(origin).append("]")
                "Memory · ${it.getString(1)}$marks: ${it.getString(0).substringBefore('\n').take(48)}"
            },
            { it.getString(0) }
        )
        scan(
            "SELECT current_name, essence, status, origin FROM companions " +
                "WHERE current_name LIKE ? OR essence LIKE ? LIMIT $limit",
            {
                val marks = StringBuilder()
                if (it.getString(2) != "active") marks.append(" [").append(it.getString(2)).append("]")
                if (it.getString(3) != "user") marks.append(" [").append(it.getString(3)).append("]")
                "Companion$marks: ${it.getString(0)}"
            },
            { it.getString(1) ?: "" }
        )
        scan(
            "SELECT name, summary, origin FROM entities WHERE name LIKE ? OR summary LIKE ? LIMIT $limit",
            {
                val marks = if (it.getString(2) != "user") " [${it.getString(2)}]" else ""
                "Entity$marks: ${it.getString(0)}"
            },
            { it.getString(1) ?: "" }
        )
        scan(
            "SELECT name, description FROM roleplay_characters WHERE name LIKE ? OR description LIKE ? LIMIT $limit",
            { "Roleplay character: ${it.getString(0)}" }, { it.getString(1) ?: "" }
        )
        scan(
            "SELECT name, premise FROM worlds WHERE name LIKE ? OR premise LIKE ? LIMIT $limit",
            { "World: ${it.getString(0)}" }, { it.getString(1) ?: "" }
        )
        return out.take(limit)
    }

    /** Every active memory, ignoring scope — used to (re)build the whole index. */
    fun allActiveMemories(): List<RetrievableMemory> {
        val out = ArrayList<RetrievableMemory>()
        readableDatabase.query(
            "memories",
            arrayOf("memory_id", "scope", "content", "embedding_text",
                "importance", "created_at", "updated_at", "world_id",
                "protection_json", "type_id", "tags_json", "vibe"),
            "status = 'active'", null, null, null, "created_at ASC"
        ).use {
            while (it.moveToNext()) out.add(readRetrievable(it))
        }
        return out
    }

    private fun readRetrievable(c: Cursor): RetrievableMemory = RetrievableMemory(
        memoryId = c.getString(c.getColumnIndexOrThrow("memory_id")),
        scope = c.getString(c.getColumnIndexOrThrow("scope")),
        content = c.getString(c.getColumnIndexOrThrow("content")),
        embeddingText = c.getStringOrNull("embedding_text"),
        importance = c.getInt(c.getColumnIndexOrThrow("importance")),
        createdAt = c.getString(c.getColumnIndexOrThrow("created_at")) ?: "",
        worldId = c.getStringOrNull("world_id"),
        protectionJson = c.getStringOrNull("protection_json"),
        typeId = c.getStringOrNull("type_id"),
        tagsJson = c.getStringOrNull("tags_json") ?: "[]",
        updatedAt = c.getStringOrNull("updated_at"),
        vibe = c.getStringOrNull("vibe") ?: "",
        importantDate = c.getColumnIndex("important_date").takeIf { it >= 0 }?.let { MemoryDate.decode(c.getString(it)) },
        attribution = if (c.getColumnIndex("owners") < 0) "" else c.getStringOrNull("owners")?.let { owners ->
            CompanionAccess.label(owners, c.getStringOrNull("companion_category"), c.getStringOrNull("mine") == "1")
        }.orEmpty()
    )

    /** Stable target display names for every active memory — its linked
     *  worlds, campaigns, roleplay characters, companions, and projects —
     *  keyed by memory id. The memory-doc-v2 lexical document includes them
     *  so a memory is findable by the name of the thing it is about
     *  (counterplan §10 A.2). Five fixed queries, no per-memory N+1. */
    fun activeMemoryTargetNames(
        /** Memory statuses to include; Active only unless the scanner asks
         *  for Pending and Archived too (Stage 6B.3). */
        statuses: Collection<String> = listOf("active"),
        scope: RetrievalScope? = null,
        includeShared: Boolean = false
    ): Map<String, List<String>> {
        val statusArgs = statuses.distinct().toTypedArray()
        if (statusArgs.isEmpty()) return emptyMap()
        val statusList = statusArgs.joinToString(",") { "?" }
        val out = HashMap<String, ArrayList<String>>()
        fun scan(sql: String, params: Array<String> = statusArgs) {
            readableDatabase.rawQuery(sql, params).use {
                while (it.moveToNext()) {
                    val name = it.getString(1) ?: continue
                    if (name.isNotBlank()) out.getOrPut(it.getString(0)) { ArrayList() }.add(name)
                }
            }
        }
        scan(
            "SELECT mw.memory_id, w.name FROM memory_worlds mw " +
                "JOIN worlds w ON w.world_id = mw.world_id " +
                "JOIN memories m ON m.memory_id = mw.memory_id WHERE m.status IN ($statusList)"
        )
        scan(
            "SELECT mc.memory_id, c.name FROM memory_campaigns mc " +
                "JOIN campaigns c ON c.campaign_id = mc.campaign_id " +
                "JOIN memories m ON m.memory_id = mc.memory_id WHERE m.status IN ($statusList)"
        )
        scan(
            "SELECT mrc.memory_id, rc.name FROM memory_roleplay_characters mrc " +
                "JOIN roleplay_characters rc ON rc.roleplay_character_id = mrc.roleplay_character_id " +
                "JOIN memories m ON m.memory_id = mrc.memory_id WHERE m.status IN ($statusList)"
        )
        if (scope == null || (scope.companionId != null && (!scope.isRoleplay || scope.allowCompanionInRoleplay))) {
            val gate = if (scope == null) "" else " AND " + CompanionAccess.branch(includeShared)
            scan(
                "SELECT mco.memory_id, co.current_name FROM memory_companions mco " +
                    "JOIN companions co ON co.companion_id = mco.companion_id " +
                    "JOIN memories m ON m.memory_id = mco.memory_id WHERE m.status IN ($statusList)$gate",
                if (scope == null) statusArgs else statusArgs + requireNotNull(scope.companionId)
            )
        }
        scan(
            "SELECT mp.memory_id, p.name FROM memory_projects mp " +
                "JOIN projects p ON p.project_id = mp.project_id " +
                "JOIN memories m ON m.memory_id = mp.memory_id WHERE m.status IN ($statusList)"
        )
        return out
    }

    /** Stored vectors for [embeddingModel] over the active memories, keyed by
     *  memory id — the working set brute-force cosine search reads each turn. */
    fun activeEmbeddings(embeddingModel: String): HashMap<String, ByteArray> {
        val out = HashMap<String, ByteArray>()
        readableDatabase.rawQuery(
            "SELECT e.memory_id, e.vector FROM embeddings e " +
                "JOIN memories m ON m.memory_id = e.memory_id " +
                "WHERE e.embedding_model = ? AND m.status = 'active'",
            arrayOf(embeddingModel)
        ).use {
            while (it.moveToNext()) out[it.getString(0)] = it.getBlob(1)
        }
        return out
    }

    /** Stored vectors for [embeddingModel] over just the given active memory
     *  ids, keyed by memory id — the scoped working-set load a retrieval turn
     *  uses instead of [activeEmbeddings], so it reads only the current scene's
     *  eligible candidates rather than every active vector in the library
     *  (counterplan Step 1.4). A candidate with no current vector is simply
     *  absent from the map. Ids are chunked to respect the bound-variable
     *  limit; an empty request reads nothing. */
    fun embeddingsForMemories(memoryIds: Collection<String>, embeddingModel: String): HashMap<String, ByteArray> {
        val out = HashMap<String, ByteArray>()
        if (memoryIds.isEmpty()) return out
        val ids = memoryIds.toList()
        val db = readableDatabase
        var i = 0
        while (i < ids.size) {
            val chunk = ids.subList(i, minOf(i + EMBEDDING_ID_CHUNK, ids.size))
            val placeholders = chunk.joinToString(",") { "?" }
            val args = ArrayList<String>(chunk.size + 1)
            args.add(embeddingModel)
            args.addAll(chunk)
            db.rawQuery(
                "SELECT e.memory_id, e.vector FROM embeddings e " +
                    "JOIN memories m ON m.memory_id = e.memory_id " +
                    "WHERE e.embedding_model = ? AND m.status = 'active' " +
                    "AND e.memory_id IN ($placeholders)",
                args.toTypedArray()
            ).use {
                while (it.moveToNext()) out[it.getString(0)] = it.getBlob(1)
            }
            i += EMBEDDING_ID_CHUNK
        }
        return out
    }

    fun upsertEmbedding(memoryId: String, embeddingModel: String, vector: ByteArray) {
        writableDatabase.execSQL(
            "INSERT INTO embeddings (memory_id, embedding_model, vector, embedded_at) VALUES (?, ?, ?, ?) " +
                "ON CONFLICT(memory_id, embedding_model) DO UPDATE SET vector = excluded.vector, embedded_at = excluded.embedded_at",
            arrayOf(memoryId, embeddingModel, vector, nowIso())
        )
    }

    /** Replaces an existing vector only while the memory is still active, still
     *  has a vector under [embeddingModel], and [stillCurrent] accepts its
     *  current record. The check and the write share one write transaction,
     *  so an edit cannot land between them. Returns true when replaced, false
     *  when [stillCurrent] rejected the record, and null when the memory is not
     *  active or has no vector to replace (nothing is written). */
    fun replaceEmbeddingIfCurrent(
        memoryId: String,
        embeddingModel: String,
        vector: ByteArray,
        stillCurrent: (MemoryRecord) -> Boolean
    ): Boolean? {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val record = getMemory(memoryId)?.takeIf { it.status == "active" } ?: return null
            val hasVector = db.rawQuery(
                "SELECT 1 FROM embeddings WHERE memory_id = ? AND embedding_model = ? LIMIT 1",
                arrayOf(memoryId, embeddingModel)
            ).use { it.moveToFirst() }
            if (!hasVector) return null
            if (!stillCurrent(record)) return false
            upsertEmbedding(memoryId, embeddingModel, vector)
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    /** Writes a vector for a memory that may have none yet, only while the
     *  memory is still active and [stillCurrent] accepts its current record.
     *  The check and the write share one write transaction, so an edit made
     *  while the vector was read is never overwritten by the old text's
     *  vector. Returns true when written, false when [stillCurrent] rejected
     *  the record, and null when the memory is not active (nothing written). */
    fun upsertEmbeddingIfCurrent(
        memoryId: String,
        embeddingModel: String,
        vector: ByteArray,
        stillCurrent: (MemoryRecord) -> Boolean
    ): Boolean? {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val record = getMemory(memoryId)?.takeIf { it.status == "active" } ?: return null
            if (!stillCurrent(record)) return false
            upsertEmbedding(memoryId, embeddingModel, vector)
            db.setTransactionSuccessful()
            return true
        } finally {
            db.endTransaction()
        }
    }

    /** The archive rule: when a memory leaves 'active' its vectors go (the
     *  librarian can no longer see it); re-embed on reactivation. */
    fun deleteEmbeddings(memoryId: String) {
        writableDatabase.delete("embeddings", "memory_id = ?", arrayOf(memoryId))
    }

    /** Drop vectors from other models — called when the active model's tag
     *  differs from what's stored, so a model switch re-indexes cleanly. */
    fun deleteEmbeddingsNotModel(embeddingModel: String) {
        writableDatabase.delete("embeddings", "embedding_model != ?", arrayOf(embeddingModel))
    }

    /** How many active memories still lack a vector for this model (0 = index
     *  fully built) — drives the "rebuild needed" hint. */
    fun countMissingEmbeddings(embeddingModel: String): Int {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM memories m WHERE m.status = 'active' AND NOT EXISTS " +
                "(SELECT 1 FROM embeddings e WHERE e.memory_id = m.memory_id AND e.embedding_model = ?)",
            arrayOf(embeddingModel)
        ).use { return if (it.moveToFirst()) it.getInt(0) else 0 }
    }

    /** The derived missing-vector inventory: active memories that still lack a
     *  vector for [embeddingModel], oldest first, with the columns the semantic
     *  document needs. The background repair re-embeds exactly these
     *  (counterplan Step 1.4); it is computed fresh each pass, never a stored
     *  queue that could drift from the truth. */
    fun activeMemoriesMissingEmbedding(embeddingModel: String): List<RetrievableMemory> {
        val out = ArrayList<RetrievableMemory>()
        readableDatabase.rawQuery(
            "SELECT m.memory_id, m.scope, m.content, m.embedding_text, " +
                "m.importance, m.created_at, m.updated_at, m.world_id, " +
                "m.protection_json, m.type_id, m.tags_json, m.vibe " +
                "FROM memories m WHERE m.status = 'active' AND NOT EXISTS " +
                "(SELECT 1 FROM embeddings e WHERE e.memory_id = m.memory_id AND e.embedding_model = ?) " +
                "ORDER BY m.created_at ASC",
            arrayOf(embeddingModel)
        ).use {
            while (it.moveToNext()) out.add(readRetrievable(it))
        }
        return out
    }

    /** Chat ids follow chat names, so everything the memory database keys
     *  by chat id is re-pointed whenever a chat id changes (auto-naming,
     *  manual rename). */
    fun repointChat(oldChatId: String, newChatId: String) {
        if (oldChatId == newChatId || oldChatId.isBlank() || newChatId.isBlank()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            // Legacy transcript rows still waiting for the Stage 6A
            // migration follow the chat too.
            if (tableExists(db, "transcripts")) db.execSQL(
                "UPDATE transcripts SET chat_id = ? WHERE chat_id = ?", arrayOf(newChatId, oldChatId)
            )
            if (tableExists(db, "analysis_chat_bookmarks")) db.execSQL(
                "UPDATE OR REPLACE analysis_chat_bookmarks SET chat_id = ? WHERE chat_id = ?",
                arrayOf(newChatId, oldChatId)
            )
            if (tableExists(db, "analysis_chat_ranges")) db.execSQL(
                "UPDATE OR REPLACE analysis_chat_ranges SET chat_id = ? WHERE chat_id = ?",
                arrayOf(newChatId, oldChatId)
            )
            db.execSQL(
                "UPDATE OR REPLACE scan_chat_progress SET chat_id = ? WHERE chat_id = ?",
                arrayOf(newChatId, oldChatId)
            )
            db.execSQL(
                "UPDATE OR REPLACE scan_ranges SET chat_id = ? WHERE chat_id = ?",
                arrayOf(newChatId, oldChatId)
            )
            db.execSQL(
                "UPDATE analysis_run_state SET chat_id = ? WHERE chat_id = ?",
                arrayOf(newChatId, oldChatId)
            )
            db.execSQL(
                "UPDATE OR REPLACE scan_reports SET chat_id = ? WHERE chat_id = ?",
                arrayOf(newChatId, oldChatId)
            )
            // Run history keeps the ranges each run read, for Rerun.
            val runRanges = ArrayList<Pair<String, String>>()
            db.rawQuery(
                "SELECT run_id, source_ranges_json FROM archivist_runs WHERE source_ranges_json IS NOT NULL",
                emptyArray()
            ).use { c ->
                while (c.moveToNext()) {
                    org.teslasoft.assistant.preferences.memory.scan.ScanSourceRanges
                        .repoint(c.getString(1), oldChatId, newChatId)
                        ?.let { runRanges.add(c.getString(0) to it) }
                }
            }
            for ((runId, ranges) in runRanges) {
                db.update("archivist_runs", ContentValues().apply { put("source_ranges_json", ranges) },
                    "run_id = ?", arrayOf(runId))
            }
            // The cooldown state and turn clock are keyed by chat id too — a
            // rename must carry them or every memory re-injects and the clock
            // restarts (OR REPLACE: a pre-existing row under the new id loses).
            db.execSQL(
                "UPDATE OR REPLACE injection_cooldowns SET chat_id = ? WHERE chat_id = ?",
                arrayOf(newChatId, oldChatId)
            )
            db.execSQL(
                "UPDATE OR REPLACE chat_turn_counters SET chat_id = ? WHERE chat_id = ?",
                arrayOf(newChatId, oldChatId)
            )
            // Rejected-draft dedup is keyed on memory content alone (§3.2 /
            // item 1) — no chat identity to carry across a rename.
            // Step 1.7: pending lore book suggestions and their rejection
            // anchors are keyed by the same name-derived chat id and must ride
            // a rename too, or a rerun after rename would refile a rejected
            // suggestion (same reasoning as the memory-draft rows above).
            db.execSQL(
                "UPDATE lorebook_suggestions SET source_chat_id = ? WHERE source_chat_id = ?",
                arrayOf(newChatId, oldChatId)
            )
            db.execSQL(
                "UPDATE OR REPLACE rejected_lore_suggestions SET chat_key = ? WHERE chat_key = ?",
                arrayOf(newChatId, oldChatId)
            )
            // Memory sources name their chat by the same id (M.3).
            db.execSQL(
                "UPDATE memory_sources SET chat_id = ? WHERE chat_id = ?",
                arrayOf(newChatId, oldChatId)
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            chatListMemoryChanged(oldChatId, newChatId)
        }
    }

    /**
     * The chat-list memory status of one chat, from its scan progress and
     * its current messages (read by the caller from the original chat
     * storage). Null when the chat has nothing the scanner would read.
     */
    fun chatMemoryState(chatId: String, messages: List<org.teslasoft.assistant.preferences.memory.scan.ScanMessage>): String? =
        org.teslasoft.assistant.preferences.memory.scan.ScanChatStatus.reviewState(scanProgress(chatId), messages)

    /** Only the app's own store reports to the chat list; test stores never do. */
    @Volatile private var reportsToChatList = false

    /** Tells the chat list that what memory holds from these chats changed. */
    private fun chatListMemoryChanged(vararg chatIds: String) {
        if (!reportsToChatList) return
        chatIds.forEach { ChatListIndex.memoryChanged(appContext, it) }
    }

    private fun chatListMemoryChangedForAll() {
        if (reportsToChatList) ChatListIndex.memoryChangedForAll(appContext)
    }

    /* ---------------------------------------------------------------------- */
    /* Phase 5 editor CRUD                                                     */
    /*                                                                         */
    /* Hand-editing surface for every record type. Deletions of synced record */
    /* types leave a deleted_ids tombstone (D10). Memory edits snapshot prior  */
    /* state into change_log and drop stale embeddings so the librarian never  */
    /* matches on out-of-date vectors (the index-rebuild hint then surfaces).  */
    /* ---------------------------------------------------------------------- */

    /* -------- owner profile -------- */

    fun upsertOwnerProfile(portrait: String, standingContext: String?) {
        writableDatabase.execSQL(
            "INSERT INTO owner_profile (id, portrait, standing_context, updated_at) VALUES (1, ?, ?, ?) " +
                "ON CONFLICT(id) DO UPDATE SET portrait = excluded.portrait, " +
                "standing_context = excluded.standing_context, updated_at = excluded.updated_at",
            arrayOf(portrait, standingContext, nowIso())
        )
    }

    /* -------- companions (user-editable fields; identity stays app-owned) -------- */

    fun getCompanion(companionId: String): CompanionRecord? {
        readableDatabase.query("companions", null, "companion_id = ?", arrayOf(companionId), null, null, null).use {
            return if (it.moveToFirst()) readCompanion(it, includeHistory = true) else null
        }
    }

    /** User edits are direct (the Archivist's essence/limit changes are
     *  proposal-bound instead). Never touches identity/mirror columns. */
    fun updateCompanionFields(
        companionId: String,
        essence: String,
        relationshipNotes: String?,
        memoryParticipation: String,
        hardLimitsJson: String,
        modelAdaptationsJson: String
    ) {
        writableDatabase.update("companions", ContentValues().apply {
            put("essence", essence)
            put("relationship_notes", relationshipNotes)
            put("memory_participation", memoryParticipation)
            put("hard_limits_json", hardLimitsJson)
            put("model_adaptations_json", modelAdaptationsJson)
        }, "companion_id = ?", arrayOf(companionId))
    }

    /** The companion detail page now writes only memory_participation — the
     *  essence/relationship/limits/adaptation columns stay but nothing edits
     *  them (owner decision July 2026: companion cards are author-only). */
    fun updateCompanionParticipation(companionId: String, memoryParticipation: String) {
        writableDatabase.update(
            "companions", ContentValues().apply { put("memory_participation", memoryParticipation) },
            "companion_id = ?", arrayOf(companionId)
        )
    }

    /** Draft -> active is the approve action; also used to rest/retire. */
    fun setCompanionStatus(companionId: String, status: String) {
        writableDatabase.update(
            "companions", ContentValues().apply { put("status", status) },
            "companion_id = ?", arrayOf(companionId)
        )
    }

    /**
     * Removes a companion from the memory system (its persona/character card is
     * app-owned and untouched — only the memory-side record goes). Tombstone
     * for future cross-device merge. Memories follow the owner's sole-owner
     * rule (answer 5, `phase6_owner_answers_2026-07-08.md`): [deleteMemories]
     * removes only memories owned SOLELY by this companion — "if the other
     * companion that it's linked to is still active or existing then the
     * memory should not be deleted." Shared memories keep, with this
     * companion's link removed. memory_companions has ON DELETE CASCADE on the
     * memory side but nothing on the companion side, so surviving links are
     * scrubbed explicitly (a dangling FK would block the companion delete).
     * Companions have no mirror column on memories, so the planner's mirror
     * reassignments are always empty here.
     */
    fun deleteCompanion(companionId: String, deleteMemories: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val owned = ArrayList<TargetTeardownPlanner.OwnedMemory>()
            db.query(
                "memory_companions", arrayOf("memory_id"), "companion_id = ?",
                arrayOf(companionId), null, null, "memory_id ASC"
            ).use { c ->
                while (c.moveToNext()) {
                    val memoryId = c.getString(0)
                    val others = ArrayList<String>()
                    db.query(
                        "memory_companions", arrayOf("companion_id"),
                        "memory_id = ? AND companion_id != ?", arrayOf(memoryId, companionId),
                        null, null, "companion_id ASC"
                    ).use { oc -> while (oc.moveToNext()) others.add(oc.getString(0)) }
                    owned.add(TargetTeardownPlanner.OwnedMemory(memoryId, others, mirrorId = null))
                }
            }
            val plan = TargetTeardownPlanner.plan(companionId, owned, deleteMemories)
            for (memoryId in plan.deleteMemoryIds) {
                deleteMemoriesWhere(db, "memory_id = ?", arrayOf(memoryId))
            }
            // Scrub every remaining link to this companion (the kept/shared
            // memories' rows plus any stragglers) so no memory references a
            // companion that no longer exists.
            db.delete("memory_companions", "companion_id = ?", arrayOf(companionId))
            // Discard any in-flight temporary analysis candidates aimed at this
            // companion (§8.10 / Phase 1 item 15): they must never survive the
            // companion or later file as an orphaned draft. General candidates
            // (no companion target) are untouched.
            db.delete("analysis_candidates", "target_type = ? AND target_id = ?", arrayOf("companion", companionId))
            db.delete("companions", "companion_id = ?", arrayOf(companionId))
            recordDeletionTx(db, "companion", companionId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * How many memories are targeted to this companion, across every lifecycle
     * state (Pending/draft, Active, Archived, Superseded). Reads the
     * memory_companions join — the source of truth for companion ownership.
     */
    fun companionMemoryCount(companionId: String): Int {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM memory_companions WHERE companion_id = ?", arrayOf(companionId)
        ).use { return if (it.moveToFirst()) it.getInt(0) else 0 }
    }

    /**
     * How many memories a companion deletion will ACTUALLY delete: the memories
     * this companion SOLELY owns (canonical recovery plan §4.6 / item 6). A
     * memory also targeted to another companion survives (its link is removed,
     * the memory is not) and must NOT be counted as permanently deleted. This is
     * the number to disclose in the destructive confirmation — the same
     * sole-owner rule the deletion cascade applies.
     */
    fun companionSoleOwnedMemoryCount(companionId: String): Int {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM memory_companions mc WHERE mc.companion_id = ? " +
                "AND NOT EXISTS (SELECT 1 FROM memory_companions o " +
                "WHERE o.memory_id = mc.memory_id AND o.companion_id != ?)",
            arrayOf(companionId, companionId)
        ).use { return if (it.moveToFirst()) it.getInt(0) else 0 }
    }

    /* -------- durable companion-deletion markers (review finding 3) -------- */

    /** Record that a confirmed companion deletion is in progress (DB v22). The
     *  shared deletion service writes this BEFORE the cascade (its own committed
     *  statement) so a cascade that then fails or is interrupted leaves a durable
     *  marker to retry — a confirmed deletion is never silently left incomplete. */
    fun markCompanionPendingDeletion(companionId: String) {
        writableDatabase.execSQL(
            "INSERT INTO pending_companion_deletions (companion_id, requested_at) VALUES (?, ?) " +
                "ON CONFLICT(companion_id) DO UPDATE SET requested_at = excluded.requested_at",
            arrayOf(companionId, nowIso())
        )
    }

    /** Clear a companion-deletion marker once its cascade has completed. */
    fun clearCompanionPendingDeletion(companionId: String) {
        writableDatabase.delete("pending_companion_deletions", "companion_id = ?", arrayOf(companionId))
    }

    /** Companion ids whose confirmed deletion has not yet been proven complete —
     *  the retry queue the reconcile drains. */
    fun pendingCompanionDeletionIds(): List<String> {
        val out = ArrayList<String>()
        readableDatabase.query(
            "pending_companion_deletions", arrayOf("companion_id"), null, null, null, null, "requested_at ASC"
        ).use { while (it.moveToNext()) out.add(it.getString(0)) }
        return out
    }

    /* -------- memory types (§5) -------- */

    /** Every user-owned Memory Type, seed order preserved by created_at then
     *  name so the starter Types lead and user additions follow. */
    fun getMemoryTypes(): List<MemoryTypeRecord> {
        val out = ArrayList<MemoryTypeRecord>()
        readableDatabase.query(
            "memory_types", null, null, null, null, null, "created_at ASC, name ASC"
        ).use {
            while (it.moveToNext()) {
                out.add(
                    MemoryTypeRecord(
                        typeId = it.getString(it.getColumnIndexOrThrow("type_id")),
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        createdAt = it.getString(it.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return out
    }

    /** Insert or update a Memory Type by its stable id. Used by backup/restore
     *  import; a rename keeps the id so associated memories are unaffected. */
    fun upsertMemoryType(type: MemoryTypeRecord) {
        writableDatabase.execSQL(
            "INSERT INTO memory_types (type_id, name, created_at) VALUES (?, ?, ?) " +
                "ON CONFLICT(type_id) DO UPDATE SET name = excluded.name",
            arrayOf(type.typeId, type.name, type.createdAt.ifBlank { nowIso() })
        )
    }

    /**
     * Add a new user-owned Memory Type with a fresh stable id (canonical
     * recovery plan Phase 2, item 1). The id is generated here and never
     * changes; a later rename edits only the name. Returns the created record so
     * the caller can reference it by id.
     */
    fun addMemoryType(name: String): MemoryTypeRecord {
        val record = MemoryTypeRecord(newId("mtype-"), name.trim(), nowIso())
        writableDatabase.execSQL(
            "INSERT INTO memory_types (type_id, name, created_at) VALUES (?, ?, ?)",
            arrayOf(record.typeId, record.name, record.createdAt)
        )
        return record
    }

    /**
     * Rename a Memory Type by its stable id (Phase 2, item 1). Only the display
     * name changes; the id is untouched, so every memory's `type_id` keeps
     * resolving and no memory row is rewritten. Returns the ids of the memories
     * assigned to this Type whose embeddings were queued for refresh (Phase 2,
     * item 2): the stale vectors are dropped inside the same transaction so the
     * librarian's background self-repair re-embeds them off the UI thread — old
     * Type wording can never remain indefinitely in an active embedding
     * document. Provenance/source metadata is deliberately NOT written.
     */
    fun renameMemoryType(typeId: String, newName: String): List<String> {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("UPDATE memory_types SET name = ? WHERE type_id = ?", arrayOf(newName.trim(), typeId))
            val affected = queueEmbeddingRefreshForTypeTx(db, typeId)
            db.setTransactionSuccessful()
            return affected
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Delete a Memory Type without deleting any of its memories (Phase 2, item
     * 1). Atomic: affected memories are set to No Type (`type_id = NULL`) and the
     * Type row is removed in one transaction, so the two can never diverge. A
     * deleted Type's memories keep their content, scope, targets, tags,
     * importance, lifecycle, and timestamps — nothing is archived, superseded,
     * or altered. Returns the affected memory ids, whose embeddings are queued
     * for refresh (item 2) exactly as in [renameMemoryType]. Deleting a starter
     * Type does not re-seed it (item 1 / §5 item 7): the row simply goes.
     */
    fun deleteMemoryType(typeId: String): List<String> {
        val db = writableDatabase
        db.beginTransaction()
        try {
            // Capture the affected ids and drop their stale vectors BEFORE the
            // reassignment, then detach (no ON DELETE rule on type_id) and delete.
            val affected = queueEmbeddingRefreshForTypeTx(db, typeId)
            db.execSQL("UPDATE memories SET type_id = NULL WHERE type_id = ?", arrayOf(typeId))
            db.delete("memory_types", "type_id = ?", arrayOf(typeId))
            db.setTransactionSuccessful()
            return affected
        } finally {
            db.endTransaction()
        }
    }

    /** How many memories are currently assigned to a Memory Type (Phase 2, item
     *  1) — every lifecycle state, the source of truth being memories.type_id. */
    fun countMemoriesForType(typeId: String): Int {
        readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM memories WHERE type_id = ?", arrayOf(typeId)
        ).use { return if (it.moveToFirst()) it.getInt(0) else 0 }
    }

    /** Drop the embeddings of every memory assigned to [typeId] and return their
     *  ids (Phase 2, item 2). Dropping a vector queues that memory for the
     *  librarian's existing background missing-vector repair — controlled,
     *  off-UI-thread re-embedding — rather than a synchronous re-embed here. */
    private fun queueEmbeddingRefreshForTypeTx(db: SQLiteDatabase, typeId: String): List<String> {
        val affected = ArrayList<String>()
        db.query("memories", arrayOf("memory_id"), "type_id = ?", arrayOf(typeId), null, null, "memory_id ASC")
            .use { while (it.moveToNext()) affected.add(it.getString(0)) }
        for (id in affected) db.delete("embeddings", "memory_id = ?", arrayOf(id))
        return affected
    }

    /**
     * File one validated candidate as a canonical Pending (draft) Associative
     * Memory (canonical recovery plan Phase 2, item 8). This is the ONE storage
     * path every filing origin converges on after validation — the API Memory
     * Assistant, a validated computer-file import, and manual pending creation
     * all reach Pending storage here, so none maintains its own filing behavior.
     * The record must arrive with status='draft' (a bug upstream must not file an
     * active memory without review). Never writes protection (the filing path
     * does not emit handling fields).
     */
    fun insertPendingMemory(m: MemoryRecord, generated: Boolean = false) {
        require(m.status == "draft") { "Pending memories must be drafts" }
        val safe = m.copy(protectionJson = null)
        val db = writableDatabase
        db.beginTransaction()
        try {
            insertPendingMemoryTx(db, safe, generated)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Same canonical filing operation, reusable by the Stage-B chat-range
     *  transaction so drafts and bookmark advance commit together. */
    private fun insertPendingMemoryTx(db: SQLiteDatabase, m: MemoryRecord, generated: Boolean) {
        require(m.status == "draft") { "Pending memories must be drafts" }
        // Same contract as insertMemory: canonical format is guaranteed at the
        // creation source, so this primitive accepts a grandfathered id but never
        // lets a new draft reclaim a tombstoned (deleted) one.
        if (isMemoryTombstonedTx(db, m.memoryId)) {
            throw IllegalStateException(
                "Refusing to reuse a deleted memory id (ids are never reused): ${m.memoryId}"
            )
        }
        val safe = m.copy(protectionJson = null)
        db.insertOrThrow("memories", null, memoryValues(safe))
        writeMemoryLinks(db, safe)
        // The canonical candidate carries no source authorship, so the
        // change-log actor is a fixed "user" — origin is not read here (R2).
        logChange(db, safe.memoryId, "user", "proposed", null, null)
        if (generated) {
            db.execSQL(
                "INSERT OR IGNORE INTO generated_pending_drafts (memory_id, created_at) VALUES (?, ?)",
                arrayOf(safe.memoryId, nowIso())
            )
        }
    }

    /** True when a Pending draft was filed by the Memory Assistant / computer
     *  analysis (marked in the separate generated_pending_drafts bookkeeping),
     *  not by manual creation. Read inside the deletion transaction. */
    private fun isGeneratedPendingDraftTx(db: SQLiteDatabase, memoryId: String): Boolean {
        db.rawQuery(
            "SELECT 1 FROM generated_pending_drafts WHERE memory_id = ?", arrayOf(memoryId)
        ).use { return it.moveToFirst() }
    }

    /* -------- entities -------- */

    fun getEntities(): List<EntityRecord> = readEntities(null, null)

    fun getEntity(entityId: String): EntityRecord? = readEntities("entity_id = ?", arrayOf(entityId)).firstOrNull()

    private fun readEntities(selection: String?, args: Array<String>?): List<EntityRecord> {
        val out = ArrayList<EntityRecord>()
        readableDatabase.query("entities", null, selection, args, null, null, "name ASC").use {
            while (it.moveToNext()) {
                out.add(
                    EntityRecord(
                        entityId = it.getString(it.getColumnIndexOrThrow("entity_id")),
                        kind = it.getString(it.getColumnIndexOrThrow("kind")),
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        aliasesJson = it.getStringOrNull("aliases_json") ?: "[]",
                        summary = it.getString(it.getColumnIndexOrThrow("summary")),
                        status = it.getStringOrNull("status"),
                        importance = it.getInt(it.getColumnIndexOrThrow("importance")),
                        lastTouched = it.getStringOrNull("last_touched"),
                        origin = it.getStringOrNull("origin") ?: "user"
                    )
                )
            }
        }
        return out
    }

    fun upsertEntity(e: EntityRecord) {
        writableDatabase.insertWithOnConflict("entities", null, ContentValues().apply {
            put("entity_id", e.entityId)
            put("kind", e.kind)
            put("name", e.name)
            put("aliases_json", e.aliasesJson)
            put("summary", e.summary)
            put("status", e.status)
            put("importance", e.importance)
            put("last_touched", e.lastTouched ?: nowIso())
            put("origin", e.origin)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteEntity(entityId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            // memory_entities has no ON DELETE for the entity side — scrub links first.
            db.delete("memory_entities", "entity_id = ?", arrayOf(entityId))
            db.delete("entities", "entity_id = ?", arrayOf(entityId))
            recordDeletionTx(db, "entity", entityId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /* -------- modes -------- */

    fun getMode(modeId: String): ModeRecord? = getModes().firstOrNull { it.modeId == modeId }

    fun upsertMode(m: ModeRecord) {
        writableDatabase.insertWithOnConflict("modes", null, ContentValues().apply {
            put("mode_id", m.modeId)
            put("name", m.name)
            put("purpose", m.purpose)
            put("signals_json", m.signalsJson)
            put("respond_json", m.respondJson)
            put("avoid_json", m.avoidJson)
            put("transition_note", m.transitionNote)
            put("overrides_json", m.overridesJson)
            put("scope", m.scope)
            put("companion_ids_json", m.companionIdsJson)
            put("origin", m.origin)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteMode(modeId: String) {
        writableDatabase.delete("modes", "mode_id = ?", arrayOf(modeId))
        recordDeletion("mode", modeId)
    }

    /* -------- directives -------- */

    fun getDirective(directiveId: String): DirectiveRecord? =
        getDirectives().firstOrNull { it.directiveId == directiveId }

    fun upsertDirective(d: DirectiveRecord) {
        writableDatabase.insertWithOnConflict("directives", null, ContentValues().apply {
            put("directive_id", d.directiveId)
            put("text", d.text)
            put("rationale", d.rationale)
            put("applies_to_json", d.appliesToJson)
            put("priority", d.priority)
            put("origin", d.origin)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteDirective(directiveId: String) {
        writableDatabase.delete("directives", "directive_id = ?", arrayOf(directiveId))
        recordDeletion("directive", directiveId)
    }

    /* -------- user personas -------- */

    fun getAllUserPersonas(): List<UserPersonaRecord> = readUserPersonas(null, null)

    fun upsertUserPersona(p: UserPersonaRecord) {
        writableDatabase.insertWithOnConflict("user_personas", null, ContentValues().apply {
            put("persona_id", p.personaId)
            put("name", p.name)
            put("presentation", p.presentation)
            put("status", p.status)
            put("created_at", p.createdAt ?: nowIso())
            put("image_ref", p.imageRef)
            put("short_description", p.shortDescription)
            put("display_name", p.displayName)
            put("name_font_id", p.nameFontId)
            put("name_size_sp", p.nameSizeSp)
            put("name_font_style", p.nameFontStyle)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun setUserPersonaStatus(personaId: String, status: String) {
        writableDatabase.update(
            "user_personas", ContentValues().apply { put("status", status) },
            "persona_id = ?", arrayOf(personaId)
        )
    }

    /** Commit ONLY the image for an existing My Persona, by its stable id
     *  (Profile Images immediate-save, July 21 2026): a narrow UPDATE of the
     *  image_ref column so picking a picture in the editor persists at once
     *  without writing back the name/presentation/short-description draft the
     *  user may still be editing. A blank hash clears it. */
    fun setUserPersonaImageRef(personaId: String, imageRef: String?) {
        writableDatabase.update(
            "user_personas", ContentValues().apply { put("image_ref", imageRef?.ifEmpty { null }) },
            "persona_id = ?", arrayOf(personaId)
        )
    }

    /** Commit ONLY this Glamour's chat-name style overrides (Name Style
     *  screen); a null value inherits the default user name style. */
    fun setUserPersonaNameStyle(personaId: String, fontId: String?, sizeSp: Int?, fontStyle: String?) {
        writableDatabase.update(
            "user_personas", nameStyleValues(fontId, sizeSp, fontStyle),
            "persona_id = ?", arrayOf(personaId)
        )
    }

    /** Commit ONLY this Roleplay Character's chat-name style overrides. */
    fun setRoleplayCharacterNameStyle(id: String, fontId: String?, sizeSp: Int?, fontStyle: String?) {
        writableDatabase.update(
            "roleplay_characters", nameStyleValues(fontId, sizeSp, fontStyle),
            "roleplay_character_id = ?", arrayOf(id)
        )
    }

    private fun nameStyleValues(fontId: String?, sizeSp: Int?, fontStyle: String?) = ContentValues().apply {
        if (fontId.isNullOrEmpty()) putNull("name_font_id") else put("name_font_id", fontId)
        if (sizeSp == null) putNull("name_size_sp") else put("name_size_sp", sizeSp)
        if (fontStyle.isNullOrEmpty()) putNull("name_font_style") else put("name_font_style", fontStyle)
    }

    fun deleteUserPersona(personaId: String) {
        writableDatabase.delete("user_personas", "persona_id = ?", arrayOf(personaId))
        recordDeletion("user_persona", personaId)
    }

    /* -------- roleplay characters (definition user-editable; arc read-only in UI) -------- */

    fun getAllRoleplayCharacters(): List<RoleplayCharacterRecord> = readRoleplayCharacters(null, null)

    fun upsertRoleplayCharacter(r: RoleplayCharacterRecord) {
        writableDatabase.insertWithOnConflict("roleplay_characters", null, ContentValues().apply {
            put("roleplay_character_id", r.roleplayCharacterId)
            put("name", r.name)
            put("played_by", r.playedBy)
            put("description", r.description)
            put("arc", r.arc)
            put("worlds_played_json", r.worldsPlayedJson)
            put("status", r.status)
            put("created_at", r.createdAt ?: nowIso())
            put("species", r.species)
            put("char_class", r.charClass)
            put("core_personality", r.corePersonality)
            put("physical_description", r.physicalDescription)
            put("goals_drives", r.goalsDrives)
            put("image_ref", r.imageRef)
            put("name_font_id", r.nameFontId)
            put("name_size_sp", r.nameSizeSp)
            put("name_font_style", r.nameFontStyle)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Commit ONLY the image for an existing user-side Roleplay Character,
     *  by its stable id. This mirrors My Persona's immediate-save image path:
     *  choosing a picture cannot accidentally commit other unsaved card
     *  fields, and a blank hash clears only image_ref. */
    fun setRoleplayCharacterImageRef(id: String, imageRef: String?) {
        writableDatabase.update(
            "roleplay_characters", ContentValues().apply {
                put("image_ref", imageRef?.ifEmpty { null })
            },
            "roleplay_character_id = ?", arrayOf(id)
        )
    }

    fun setRoleplayCharacterStatus(id: String, status: String) {
        writableDatabase.update(
            "roleplay_characters", ContentValues().apply { put("status", status) },
            "roleplay_character_id = ?", arrayOf(id)
        )
    }

    /** Teardown: delete the character. Its memories are handled join-first
     *  (owner ruling July 8 2026, `roleplay_memory_deletion_fix.md`): shared
     *  memories always survive with their link removed and mirror reassigned;
     *  [deleteMemories] removes only the card's sole-owned ones. */
    fun deleteRoleplayCharacter(id: String, deleteMemories: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            teardownTargetMemoriesTx(
                db, "memory_roleplay_characters", "roleplay_character_id", id, deleteMemories
            )
            // The card's Zone 2 entries and tag links go with it (3.6a).
            deleteCardEntriesForCardTx(db, CardType.RP_CHARACTER, id)
            db.delete("rp_tag_links", "target_type = ? AND target_id = ?", arrayOf(RpTagTargetType.RP_CHARACTER, id))
            db.delete("roleplay_characters", "roleplay_character_id = ?", arrayOf(id))
            recordDeletionTx(db, "roleplay_character", id)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /* -------- worlds -------- */

    fun getAllWorlds(): List<WorldRecord> = readWorlds(null, null)

    fun upsertWorld(w: WorldRecord) {
        writableDatabase.insertWithOnConflict("worlds", null, ContentValues().apply {
            put("world_id", w.worldId)
            put("name", w.name)
            put("premise", w.premise)
            put("rules", w.rules)
            put("cosmology", w.cosmology)
            put("premise_vibe", w.premiseVibe)
            put("magic_rules", w.magicRules)
            put("companion_ids_json", w.companionIdsJson)
            put("status", w.status)
            put("created_at", w.createdAt ?: nowIso())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Archive (3.6f, spec §5 — REPLACES the old archive-all teardown):
     *  archiving only hides the card from active selectors. Every link stays
     *  intact and NO memory is touched — "archiving or deleting a card does
     *  not erase what the campaign remembers". Restorable in one tap. */
    fun archiveWorld(worldId: String) {
        writableDatabase.update(
            "worlds", ContentValues().apply { put("status", "archived") },
            "world_id = ?", arrayOf(worldId)
        )
    }

    fun restoreWorld(worldId: String) {
        writableDatabase.update(
            "worlds", ContentValues().apply { put("status", "active") },
            "world_id = ?", arrayOf(worldId)
        )
    }

    /**
     * Delete-all teardown for a world, join-first (owner ruling July 8 2026,
     * `roleplay_memory_deletion_fix.md`): memories shared with another world
     * always survive. [keepCharacterMemories] honours the table plan's
     * option — a memory that ALSO belongs to a roleplay character (any row in
     * memory_roleplay_characters, not the old mirror-column read) is kept so
     * the character walks away clean; pure sole-owned world memories are
     * removed when [deleteMemories] is set.
     */
    fun deleteWorld(worldId: String, deleteMemories: Boolean, keepCharacterMemories: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            teardownTargetMemoriesTx(
                db, "memory_worlds", "world_id", worldId, deleteMemories, keepCharacterMemories
            )
            // Campaigns anchored to this world lose their anchor but survive.
            db.update("campaigns", ContentValues().apply { putNull("world_id") },
                "world_id = ?", arrayOf(worldId))
            // The card's Zone 2 entries and tag links go with it (3.6a).
            // Campaign overlays pointing at those entries keep their dangling
            // world_entry_id on purpose — §5's "(deleted card)" rendering.
            deleteCardEntriesForCardTx(db, CardType.WORLD, worldId)
            db.delete("rp_tag_links", "target_type = ? AND target_id = ?", arrayOf(RpTagTargetType.WORLD, worldId))
            db.delete("worlds", "world_id = ?", arrayOf(worldId))
            recordDeletionTx(db, "world", worldId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /* -------- campaigns (📌 amendment) -------- */

    fun getCampaigns(): List<CampaignRecord> = readCampaigns(null, null)

    fun getActiveCampaigns(): List<CampaignRecord> = readCampaigns("status = 'active'", null)

    fun getCampaign(campaignId: String): CampaignRecord? =
        readCampaigns("campaign_id = ?", arrayOf(campaignId)).firstOrNull()

    private fun readCampaigns(selection: String?, args: Array<String>?): List<CampaignRecord> {
        val out = ArrayList<CampaignRecord>()
        val db = readableDatabase
        db.query("campaigns", null, selection, args, null, null, "created_at ASC, name ASC").use {
            while (it.moveToNext()) {
                val id = it.getString(it.getColumnIndexOrThrow("campaign_id"))
                out.add(
                    CampaignRecord(
                        campaignId = id,
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        worldId = it.getStringOrNull("world_id"),
                        roleplayCharacterId = it.getStringOrNull("roleplay_character_id"),
                        companionId = it.getStringOrNull("companion_id"),
                        status = it.getString(it.getColumnIndexOrThrow("status")),
                        storySoFar = it.getStringOrNull("story_so_far"),
                        createdAt = it.getStringOrNull("created_at"),
                        questAnchor = it.getStringOrNull("quest_anchor"),
                        activeScene = it.getStringOrNull("active_scene"),
                        partyMemberIds = readCampaignPartyIds(db, id)
                    )
                )
            }
        }
        return out
    }

    private fun readCampaignPartyIds(db: SQLiteDatabase, campaignId: String): List<String> {
        val out = ArrayList<String>()
        db.query(
            "campaign_party_members", arrayOf("party_member_id"),
            "campaign_id = ?", arrayOf(campaignId), null, null, "party_member_id ASC"
        ).use { while (it.moveToNext()) out.add(it.getString(0)) }
        return out
    }

    // Deliberately does NOT write partyMemberIds: pre-3.6 save paths rebuild
    // the record from form fields, and a REPLACE that also rewrote the join
    // table would silently wipe a campaign's party. Links go through
    // linkPartyMemberToCampaign/unlinkPartyMemberFromCampaign only.
    private fun campaignValues(c: CampaignRecord) = ContentValues().apply {
        put("campaign_id", c.campaignId)
        put("name", c.name)
        put("world_id", c.worldId)
        put("roleplay_character_id", c.roleplayCharacterId)
        put("companion_id", c.companionId)
        put("status", c.status)
        put("story_so_far", c.storySoFar)
        put("created_at", c.createdAt ?: nowIso())
        put("quest_anchor", c.questAnchor)
        put("active_scene", c.activeScene)
    }

    fun upsertCampaign(c: CampaignRecord) {
        writableDatabase.insertWithOnConflict("campaigns", null, campaignValues(c), SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun setCampaignStatus(campaignId: String, status: String) {
        writableDatabase.update(
            "campaigns", ContentValues().apply { put("status", status) },
            "campaign_id = ?", arrayOf(campaignId)
        )
    }

    /** One selection implies the rest (📌 amendment #5): the active campaign's
     *  world, user character and DM companion, so Quick Settings needs one
     *  control, not three. Null id -> all null. */
    fun campaignScope(campaignId: String?): Triple<String?, String?, String?> {
        if (campaignId.isNullOrBlank()) return Triple(null, null, null)
        val c = getCampaign(campaignId) ?: return Triple(null, null, null)
        return Triple(c.worldId, c.roleplayCharacterId, c.companionId)
    }

    /** Archive (3.6f, spec §5 — REPLACES the old archive-all teardown):
     *  status only; links and memories untouched. */
    fun archiveCampaign(campaignId: String) {
        writableDatabase.update(
            "campaigns", ContentValues().apply { put("status", "archived") },
            "campaign_id = ?", arrayOf(campaignId)
        )
    }

    /** Delete-all teardown: the world and character walk away clean — only the
     *  campaign and (optionally) its sole-owned campaign memories go, join-first
     *  (owner ruling July 8 2026, `roleplay_memory_deletion_fix.md`). */
    fun deleteCampaign(campaignId: String, deleteMemories: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            teardownTargetMemoriesTx(
                db, "memory_campaigns", "campaign_id", campaignId, deleteMemories
            )
            // Party-member links, the card's Zone 2 entries and tag links go
            // with it (3.6a). The party-member CARDS survive — the join is
            // link, not ownership (§4).
            db.delete("campaign_party_members", "campaign_id = ?", arrayOf(campaignId))
            deleteCardEntriesForCardTx(db, CardType.CAMPAIGN, campaignId)
            db.delete("rp_tag_links", "target_type = ? AND target_id = ?", arrayOf(RpTagTargetType.CAMPAIGN, campaignId))
            db.delete("campaigns", "campaign_id = ?", arrayOf(campaignId))
            recordDeletionTx(db, "campaign", campaignId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /* -------- projects (§4) -------- */

    fun getProjects(): List<ProjectRecord> = readProjects(null, null)

    fun getActiveProjects(): List<ProjectRecord> = readProjects("status = 'active'", null)

    fun getProject(projectId: String): ProjectRecord? =
        readProjects("project_id = ?", arrayOf(projectId)).firstOrNull()

    private fun readProjects(selection: String?, args: Array<String>?): List<ProjectRecord> {
        val out = ArrayList<ProjectRecord>()
        readableDatabase.query("projects", null, selection, args, null, null, "name ASC").use {
            while (it.moveToNext()) {
                out.add(
                    ProjectRecord(
                        projectId = it.getString(it.getColumnIndexOrThrow("project_id")),
                        name = it.getString(it.getColumnIndexOrThrow("name")),
                        status = it.getString(it.getColumnIndexOrThrow("status")),
                        createdAt = it.getStringOrNull("created_at"),
                        updatedAt = it.getStringOrNull("updated_at")
                    )
                )
            }
        }
        return out
    }

    private fun projectValues(p: ProjectRecord) = ContentValues().apply {
        put("project_id", p.projectId)
        put("name", p.name)
        put("status", p.status)
        put("created_at", p.createdAt ?: nowIso())
        put("updated_at", p.updatedAt)
    }

    fun upsertProject(p: ProjectRecord) {
        writableDatabase.insertWithOnConflict("projects", null, projectValues(p), SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun setProjectStatus(projectId: String, status: String) {
        writableDatabase.update(
            "projects", ContentValues().apply { put("status", status); put("updated_at", nowIso()) },
            "project_id = ?", arrayOf(projectId)
        )
    }

    /** Delete a project; its memories are handled join-first per the same
     *  owner ruling as the roleplay teardowns ("projects share the shape",
     *  `roleplay_memory_deletion_fix.md`): shared memories survive, only
     *  sole-owned ones go when [deleteMemories] is set. */
    fun deleteProject(projectId: String, deleteMemories: Boolean) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            teardownTargetMemoriesTx(
                db, "memory_projects", "project_id", projectId, deleteMemories
            )
            db.delete("projects", "project_id = ?", arrayOf(projectId))
            recordDeletionTx(db, "project", projectId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun memoriesForProject(projectId: String, includeArchived: Boolean): List<MemoryRecord> =
        memoriesForTarget("memory_projects", "project_id", projectId, includeArchived)

    /* -------- model rules (owner_approved_rules §11 Revision 6) --------
     * User-written patches for a specific endpoint/model identity. Each rule
     * carries exact model_targets_json, preserved legacy model_strings_json,
     * and any number of tags
     * (organizing labels only — a separate pool that never decides injection).
     * Injection matches by endpoint + exact model (with a legacy-only
     * compatibility path); the on/off decision is the
     * global default + per-chat toggle in Preferences, never in this store. */

    /** Raw assignments in stable order. RulePolicy derives the visible status from
     *  assignments and book membership, independent of the legacy storage flag. */
    fun getModelRules(status: String? = null): List<ModelRuleRecord> {
        val out = ArrayList<ModelRuleRecord>()
        val selection = if (status == null) null else "status = ?"
        val args = if (status == null) null else arrayOf(status)
        readableDatabase.query(
            "model_rules", null, selection, args, null, null, "created_at ASC, rule_id ASC"
        ).use { while (it.moveToNext()) out.add(readModelRule(it)) }
        return out
    }

    fun getModelRule(ruleId: String): ModelRuleRecord? {
        readableDatabase.query(
            "model_rules", null, "rule_id = ?", arrayOf(ruleId), null, null, null
        ).use { return if (it.moveToFirst()) readModelRule(it) else null }
    }

    /**
     * Every ACTIVE rule matching the current endpoint and exact model id.
     * Conservatively preserved legacy strings keep their former fuzzy behavior
     * until the user replaces them; newly created rules cannot produce them.
     * The comparison is entirely local and deterministic.
     */
    fun getActiveModelRulesForModel(endpointId: String, chatModelId: String): List<ModelRuleRecord> {
        if (endpointId.isBlank() || chatModelId.isBlank()) return emptyList()
        migrateUnambiguousLegacyModelTargets()
        // Test each UUID once even when several books and a direct assignment match.
        val inherited = ruleBooks.all().filter { book ->
            book.models.any { it.endpointId == endpointId && it.modelId == chatModelId }
        }.flatMapTo(hashSetOf()) { it.members }
        return getModelRules("active").filter {
            it.ruleId in inherited ||
            org.teslasoft.assistant.preferences.memory.enforcer.ModelRuleMatcher
                .ruleMatches(
                    modelTargetsJson = it.modelTargetsJson,
                    legacyModelStringsJson = it.modelStringsJson,
                    endpointId = endpointId,
                    modelId = chatModelId
                )
        }
    }

    private fun readModelRule(c: Cursor) = ModelRuleRecord(
        ruleId = c.getString(c.getColumnIndexOrThrow("rule_id")),
        text = c.getString(c.getColumnIndexOrThrow("text")),
        modelStringsJson = c.getStringOrNull("model_strings_json") ?: "[]",
        status = c.getString(c.getColumnIndexOrThrow("status")),
        sourceModelString = c.getStringOrNull("source_model_string"),
        createdAt = c.getString(c.getColumnIndexOrThrow("created_at")) ?: "",
        updatedAt = c.getStringOrNull("updated_at"),
        modelTargetsJson = c.getStringOrNull("model_targets_json") ?: "[]"
    )

    private fun modelRuleValues(r: ModelRuleRecord) = ContentValues().apply {
        put("rule_id", r.ruleId)
        put("text", r.text)
        put("model_strings_json", if (r.status == "draft") "[]" else r.modelStringsJson)
        put("model_targets_json", if (r.status == "draft") "[]" else r.modelTargetsJson)
        put("status", "active")
        put("source_model_string", r.sourceModelString)
        put("created_at", r.createdAt.ifEmpty { nowIso() })
        put("updated_at", r.updatedAt)
    }

    fun upsertModelRule(r: ModelRuleRecord) {
        // REPLACE deletes the original row, cascading into book memberships.
        val db = writableDatabase
        val values = modelRuleValues(r)
        if (db.update("model_rules", values, "rule_id=?", arrayOf(r.ruleId)) == 0)
            db.insertOrThrow("model_rules", null, values)
    }

    fun deleteModelRule(ruleId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("model_rule_tag_links", "rule_id = ?", arrayOf(ruleId))
            db.delete("model_rules", "rule_id = ?", arrayOf(ruleId))
            recordDeletionTx(db, "model_rule", ruleId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Convert only legacy strings that exactly name one locally known model on
     * exactly one endpoint. No case folding, prefix stripping, substring, or
     * network request is allowed here; ambiguous strings remain legacy.
     */
    fun migrateUnambiguousLegacyModelTargets() {
        val known = LinkedHashSet<ModelIdentity>()
        try {
            ApiEndpointPreferences.getApiEndpointPreferences(appContext)
                .getApiEndpointsList(appContext)
                .forEach { endpoint ->
                    if (endpoint.id.isNotBlank() && endpoint.model.isNotBlank()) {
                        known.add(ModelIdentity(endpoint.id, endpoint.model))
                    }
                }
            FavoriteModelsPreferences.getPreferences(appContext).getFavoriteModels().forEach { favorite ->
                val endpointId = favorite["endpointId"].orEmpty()
                val modelId = favorite["modelId"].orEmpty()
                if (endpointId.isNotBlank() && modelId.isNotBlank()) {
                    known.add(ModelIdentity(endpointId, modelId))
                }
            }
        } catch (_: Exception) {
            return
        }
        if (known.isEmpty()) return

        val db = writableDatabase
        db.beginTransaction()
        try {
            val rules = ArrayList<ModelRuleRecord>()
            db.query("model_rules", null, null, null, null, null, null).use { cursor ->
                while (cursor.moveToNext()) rules.add(readModelRule(cursor))
            }
            for (rule in rules) {
                val legacy = parseStringArray(rule.modelStringsJson)
                if (legacy.isEmpty()) continue
                val resolution = LegacyModelTargetResolver.resolve(legacy, known)
                val targets = ModelIdentityCodec.decode(rule.modelTargetsJson) + resolution.resolved
                if (resolution.unresolved.size != legacy.size) {
                    db.update(
                        "model_rules",
                        ContentValues().apply {
                            put("model_strings_json", stringArrayJson(resolution.unresolved))
                            put("model_targets_json", ModelIdentityCodec.encode(targets))
                            put("updated_at", nowIso())
                        },
                        "rule_id = ?",
                        arrayOf(rule.ruleId)
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Remove exact unavailable targets from every affected rule. */
    fun removeModelTargets(targetsToRemove: Set<ModelIdentity>): ModelRuleTargetRemoval {
        if (targetsToRemove.isEmpty()) return ModelRuleTargetRemoval(0, 0, 0)
        var removedTargets = 0
        var updatedRules = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            val rules = ArrayList<ModelRuleRecord>()
            db.query("model_rules", null, null, null, null, null, null).use { cursor ->
                while (cursor.moveToNext()) rules.add(readModelRule(cursor))
            }
            for (rule in rules) {
                val before = ModelIdentityCodec.decode(rule.modelTargetsJson)
                val after = before.filterNot { it in targetsToRemove }
                val removedHere = before.size - after.size
                if (removedHere == 0) continue
                removedTargets += removedHere
                db.update("model_rules", ContentValues().apply {
                    put("model_targets_json", ModelIdentityCodec.encode(after))
                    put("model_strings_json", "[]")
                    put("updated_at", nowIso())
                }, "rule_id = ?", arrayOf(rule.ruleId))
                updatedRules++
            }
            for (book in ruleBooks.all()) {
                val kept = book.models.filterNot { it in targetsToRemove }
                if (kept.size != book.models.size) {
                    removedTargets += book.models.size - kept.size
                    ruleBooks.assign(book.id, kept)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return ModelRuleTargetRemoval(removedTargets, updatedRules, 0)
    }

    private fun parseStringArray(json: String): List<String> = try {
        val array = org.json.JSONArray(json)
        (0 until array.length()).mapNotNull { index ->
            array.optString(index).trim().takeIf { it.isNotEmpty() }
        }.distinct()
    } catch (_: Exception) {
        emptyList()
    }

    private fun stringArrayJson(values: Collection<String>): String =
        org.json.JSONArray(values.toList()).toString()

    /* ---- model-rule tags (own pool; plain labels, no colors) ---- */

    fun getModelRuleTags(): List<ModelRuleTagRecord> {
        val out = ArrayList<ModelRuleTagRecord>()
        readableDatabase.query("model_rule_tags", null, null, null, null, null, "name ASC").use {
            while (it.moveToNext()) out.add(readModelRuleTag(it))
        }
        return out
    }

    private fun readModelRuleTag(c: Cursor) = ModelRuleTagRecord(
        tagId = c.getString(c.getColumnIndexOrThrow("tag_id")),
        name = c.getString(c.getColumnIndexOrThrow("name")),
        createdAt = c.getString(c.getColumnIndexOrThrow("created_at")) ?: ""
    )

    fun upsertModelRuleTag(t: ModelRuleTagRecord) {
        writableDatabase.insertWithOnConflict(
            "model_rule_tags",
            null,
            ContentValues().apply {
                put("tag_id", t.tagId)
                put("name", t.name)
                put("created_at", t.createdAt.ifEmpty { nowIso() })
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    /** Inline tag creation: return the existing tag with this name (case-
     *  insensitive) or create one. Names are the identity users see, so we
     *  never make a second tag for the same word. */
    fun findOrCreateModelRuleTag(name: String): ModelRuleTagRecord? {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return null
        readableDatabase.query(
            "model_rule_tags", null, "name = ? COLLATE NOCASE", arrayOf(trimmed), null, null, null
        ).use { if (it.moveToFirst()) return readModelRuleTag(it) }
        val rec = ModelRuleTagRecord(tagId = newId("mrt_"), name = trimmed, createdAt = nowIso())
        upsertModelRuleTag(rec)
        return rec
    }

    /** Delete a tag and scrub its links; the rules themselves are untouched. */
    fun deleteModelRuleTag(tagId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("model_rule_tag_links", "tag_id = ?", arrayOf(tagId))
            db.delete("model_rule_tags", "tag_id = ?", arrayOf(tagId))
            recordDeletionTx(db, "model_rule_tag", tagId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun ruleTagsById(): Map<String, List<ModelRuleTagRecord>> {
        val out = mutableMapOf<String, MutableList<ModelRuleTagRecord>>()
        readableDatabase.rawQuery(
            "SELECT t.tag_id,t.name,t.created_at,l.rule_id FROM model_rule_tags t " +
                "JOIN model_rule_tag_links l ON l.tag_id=t.tag_id ORDER BY t.name", null
        ).use { c ->
            while (c.moveToNext()) out.getOrPut(c.getString(3)) { arrayListOf() }.add(readModelRuleTag(c))
        }
        return out
    }

    fun getTagsForRule(ruleId: String): List<ModelRuleTagRecord> {
        val out = ArrayList<ModelRuleTagRecord>()
        readableDatabase.rawQuery(
            "SELECT t.tag_id, t.name, t.created_at FROM model_rule_tags t " +
                "JOIN model_rule_tag_links l ON l.tag_id = t.tag_id " +
                "WHERE l.rule_id = ? ORDER BY t.name ASC",
            arrayOf(ruleId)
        ).use { while (it.moveToNext()) out.add(readModelRuleTag(it)) }
        return out
    }

    /** Replace a rule's tag set with [tagIds] (deduped by the join PK). */
    fun setTagsForRule(ruleId: String, tagIds: List<String>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("model_rule_tag_links", "rule_id = ?", arrayOf(ruleId))
            for (tagId in tagIds.distinct()) {
                db.execSQL(
                    "INSERT OR IGNORE INTO model_rule_tag_links (rule_id, tag_id) VALUES (?, ?)",
                    arrayOf(ruleId, tagId)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Rules carrying [tagId] (the "tap a tag → everything" view). */
    fun getModelRulesForTag(tagId: String): List<ModelRuleRecord> {
        val out = ArrayList<ModelRuleRecord>()
        readableDatabase.rawQuery(
            "SELECT r.* FROM model_rules r " +
                "JOIN model_rule_tag_links l ON l.rule_id = r.rule_id " +
                "WHERE l.tag_id = ? ORDER BY r.created_at ASC, r.rule_id ASC",
            arrayOf(tagId)
        ).use { while (it.moveToNext()) out.add(readModelRule(it)) }
        return out
    }

    /* -------- roleplay cards + tags (Stage 3.6a, roleplay_cards_and_tags_spec.md) --------
     * Everything here is user-edit CRUD: per the no-mid-conversation-writes
     * law (spec §6d/§9), NO automatic process may call the write methods in
     * this section during a conversation — cards, entries and tags change
     * only from the card editors (or an import the user runs). */

    /* ---- NPC party members (spec §4/§6b) ---- */

    fun getPartyMembers(includeArchived: Boolean): List<PartyMemberRecord> {
        val out = ArrayList<PartyMemberRecord>()
        val selection = if (includeArchived) null else "archived = 0"
        readableDatabase.query("party_members", null, selection, null, null, null, "name ASC").use {
            while (it.moveToNext()) out.add(readPartyMember(it))
        }
        return out
    }

    fun getPartyMember(partyMemberId: String): PartyMemberRecord? {
        readableDatabase.query(
            "party_members", null, "party_member_id = ?", arrayOf(partyMemberId), null, null, null
        ).use { return if (it.moveToFirst()) readPartyMember(it) else null }
    }

    private fun readPartyMember(c: Cursor): PartyMemberRecord = PartyMemberRecord(
        partyMemberId = c.getString(c.getColumnIndexOrThrow("party_member_id")),
        name = c.getString(c.getColumnIndexOrThrow("name")),
        species = c.getStringOrNull("species"),
        charClass = c.getStringOrNull("char_class"),
        corePersonality = c.getStringOrNull("core_personality"),
        physicalDescription = c.getStringOrNull("physical_description"),
        goalsDrives = c.getStringOrNull("goals_drives"),
        speechStyle = c.getStringOrNull("speech_style"),
        status = c.getString(c.getColumnIndexOrThrow("status")),
        archived = c.getInt(c.getColumnIndexOrThrow("archived")) == 1,
        createdAt = c.getString(c.getColumnIndexOrThrow("created_at")) ?: "",
        updatedAt = c.getStringOrNull("updated_at")
    )

    fun upsertPartyMember(p: PartyMemberRecord) {
        writableDatabase.insertWithOnConflict("party_members", null, ContentValues().apply {
            put("party_member_id", p.partyMemberId)
            put("name", p.name)
            put("species", p.species)
            put("char_class", p.charClass)
            put("core_personality", p.corePersonality)
            put("physical_description", p.physicalDescription)
            put("goals_drives", p.goalsDrives)
            put("speech_style", p.speechStyle)
            put("status", p.status)
            put("archived", if (p.archived) 1 else 0)
            put("created_at", p.createdAt.ifEmpty { nowIso() })
            put("updated_at", p.updatedAt)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** The four-state fiction status (alive|incapacitated|dead|enemy) —
     *  user-editable at any time (§4). Death is a status change, NEVER a
     *  delete; the who-they-were summary memory is user-written (3.6f). */
    fun setPartyMemberStatus(partyMemberId: String, status: String) {
        writableDatabase.update(
            "party_members",
            ContentValues().apply { put("status", status); put("updated_at", nowIso()) },
            "party_member_id = ?", arrayOf(partyMemberId)
        )
    }

    /** Card-lifecycle archive (§5): hidden from active selection, links kept,
     *  restorable in one tap from the visible Archive section. */
    fun setPartyMemberArchived(partyMemberId: String, archived: Boolean) {
        writableDatabase.update(
            "party_members",
            ContentValues().apply { put("archived", if (archived) 1 else 0); put("updated_at", nowIso()) },
            "party_member_id = ?", arrayOf(partyMemberId)
        )
    }

    /** True delete (§5): campaign links and the card's own entries/tags are
     *  scrubbed; world-card NPC entries that point here via party_member_id
     *  keep the dangling pointer ON PURPOSE — the tombstone lets the UI
     *  render "(deleted card)" instead of a silent hole. */
    fun deletePartyMember(partyMemberId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("campaign_party_members", "party_member_id = ?", arrayOf(partyMemberId))
            deleteCardEntriesForCardTx(db, CardType.PARTY_MEMBER, partyMemberId)
            db.delete(
                "rp_tag_links", "target_type = ? AND target_id = ?",
                arrayOf(RpTagTargetType.PARTY_MEMBER, partyMemberId)
            )
            db.delete("party_members", "party_member_id = ?", arrayOf(partyMemberId))
            recordDeletionTx(db, "party_member", partyMemberId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /* ---- campaign <-> party-member links (join, not ownership — §4) ---- */

    fun linkPartyMemberToCampaign(campaignId: String, partyMemberId: String) {
        writableDatabase.execSQL(
            "INSERT OR IGNORE INTO campaign_party_members (campaign_id, party_member_id) VALUES (?, ?)",
            arrayOf(campaignId, partyMemberId)
        )
    }

    fun unlinkPartyMemberFromCampaign(campaignId: String, partyMemberId: String) {
        writableDatabase.delete(
            "campaign_party_members", "campaign_id = ? AND party_member_id = ?",
            arrayOf(campaignId, partyMemberId)
        )
    }

    fun campaignIdsForPartyMember(partyMemberId: String): List<String> {
        val out = ArrayList<String>()
        readableDatabase.query(
            "campaign_party_members", arrayOf("campaign_id"),
            "party_member_id = ?", arrayOf(partyMemberId), null, null, "campaign_id ASC"
        ).use { while (it.moveToNext()) out.add(it.getString(0)) }
        return out
    }

    fun partyMembersForCampaign(campaignId: String): List<PartyMemberRecord> {
        val out = ArrayList<PartyMemberRecord>()
        readableDatabase.rawQuery(
            "SELECT p.* FROM party_members p " +
                "JOIN campaign_party_members j ON j.party_member_id = p.party_member_id " +
                "WHERE j.campaign_id = ? ORDER BY p.name ASC",
            arrayOf(campaignId)
        ).use { while (it.moveToNext()) out.add(readPartyMember(it)) }
        return out
    }

    /* ---- Zone 2 card entries (spec §6) ---- */

    fun getCardEntry(entryId: String): CardEntryRecord? {
        readableDatabase.query(
            "card_entries", null, "entry_id = ?", arrayOf(entryId), null, null, null
        ).use { return if (it.moveToFirst()) readCardEntry(it) else null }
    }

    fun entriesForCard(cardType: String, cardId: String): List<CardEntryRecord> {
        val out = ArrayList<CardEntryRecord>()
        readableDatabase.query(
            "card_entries", null, "card_type = ? AND card_id = ?", arrayOf(cardType, cardId),
            null, null, "section ASC, name ASC"
        ).use { while (it.moveToNext()) out.add(readCardEntry(it)) }
        return out
    }

    fun entriesForSection(cardType: String, cardId: String, section: String): List<CardEntryRecord> {
        val out = ArrayList<CardEntryRecord>()
        readableDatabase.query(
            "card_entries", null, "card_type = ? AND card_id = ? AND section = ?",
            arrayOf(cardType, cardId, section), null, null, "name ASC"
        ).use { while (it.moveToNext()) out.add(readCardEntry(it)) }
        return out
    }

    private fun readCardEntry(c: Cursor): CardEntryRecord = CardEntryRecord(
        entryId = c.getString(c.getColumnIndexOrThrow("entry_id")),
        cardType = c.getString(c.getColumnIndexOrThrow("card_type")),
        cardId = c.getString(c.getColumnIndexOrThrow("card_id")),
        section = c.getString(c.getColumnIndexOrThrow("section")),
        name = c.getString(c.getColumnIndexOrThrow("name")),
        description = c.getStringOrNull("description"),
        entryKind = c.getStringOrNull("entry_kind"),
        quantity = c.getColumnIndexOrThrow("quantity").let { i -> if (c.isNull(i)) null else c.getInt(i) },
        parentEntryId = c.getStringOrNull("parent_entry_id"),
        worldEntryId = c.getStringOrNull("world_entry_id"),
        partyMemberId = c.getStringOrNull("party_member_id"),
        holder = c.getStringOrNull("holder"),
        significance = c.getStringOrNull("significance"),
        castIdentity = c.getStringOrNull("cast_identity"),
        castDisposition = c.getStringOrNull("cast_disposition"),
        castStatus = c.getStringOrNull("cast_status"),
        locationCondition = c.getStringOrNull("location_condition"),
        locationChanges = c.getStringOrNull("location_changes"),
        createdAt = c.getString(c.getColumnIndexOrThrow("created_at")) ?: "",
        updatedAt = c.getStringOrNull("updated_at")
    )

    fun upsertCardEntry(e: CardEntryRecord) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict("card_entries", null, cardEntryValues(e), SQLiteDatabase.CONFLICT_REPLACE)
            // An edited entry resets its freshness clock and re-injects fresh
            // (§10) — same contract as memory edits.
            clearEntryCooldownTx(db, COOLDOWN_SOURCE_CARD_ENTRY, e.entryId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun cardEntryValues(e: CardEntryRecord) = ContentValues().apply {
        put("entry_id", e.entryId)
        put("card_type", e.cardType)
        put("card_id", e.cardId)
        put("section", e.section)
        put("name", e.name)
        put("description", e.description)
        put("entry_kind", e.entryKind)
        if (e.quantity != null) put("quantity", e.quantity) else putNull("quantity")
        put("parent_entry_id", e.parentEntryId)
        put("world_entry_id", e.worldEntryId)
        put("party_member_id", e.partyMemberId)
        put("holder", e.holder)
        put("significance", e.significance)
        put("cast_identity", e.castIdentity)
        put("cast_disposition", e.castDisposition)
        put("cast_status", e.castStatus)
        put("location_condition", e.locationCondition)
        put("location_changes", e.locationChanges)
        put("created_at", e.createdAt.ifEmpty { nowIso() })
        put("updated_at", e.updatedAt)
    }

    fun deleteCardEntry(entryId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(
                "rp_tag_links", "target_type = ? AND target_id = ?",
                arrayOf(RpTagTargetType.CARD_ENTRY, entryId)
            )
            db.delete("card_entries", "entry_id = ?", arrayOf(entryId))
            clearEntryCooldownTx(db, COOLDOWN_SOURCE_CARD_ENTRY, entryId)
            recordDeletionTx(db, "card_entry", entryId)
            // Entries referencing this one (geography children via
            // parent_entry_id, campaign overlays via world_entry_id) keep
            // their dangling pointer on purpose — §5's "(deleted card)"
            // rendering reads the tombstone; references never silently vanish.
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Card teardown helper: removes a card's own Zone 2 entries, their tag
     *  links, and leaves per-entry tombstones. Must run inside an open
     *  transaction (like the other teardown helpers). */
    private fun deleteCardEntriesForCardTx(db: SQLiteDatabase, cardType: String, cardId: String) {
        val ids = ArrayList<String>()
        db.query(
            "card_entries", arrayOf("entry_id"), "card_type = ? AND card_id = ?",
            arrayOf(cardType, cardId), null, null, null
        ).use { while (it.moveToNext()) ids.add(it.getString(0)) }
        for (id in ids) {
            db.delete("rp_tag_links", "target_type = ? AND target_id = ?", arrayOf(RpTagTargetType.CARD_ENTRY, id))
            recordDeletionTx(db, "card_entry", id)
        }
        db.delete("card_entries", "card_type = ? AND card_id = ?", arrayOf(cardType, cardId))
    }

    /* ---- the roleplay-realm tag pool (spec §3) ----
     * REALM WALL: these tables are the roleplay realm and nothing else.
     * Real-life memory tags live in memories.tags_json, keep the Memories
     * browser as their only door, and never link here — even for identical
     * words. No starter tags ship, ever; the pool fills only from the user's
     * own tag input (and, later, approved Phase 6 suggestions). */

    fun getAllRpTags(): List<RpTagRecord> {
        val out = ArrayList<RpTagRecord>()
        readableDatabase.query("rp_tags", null, null, null, null, null, "name ASC").use {
            while (it.moveToNext()) out.add(readRpTag(it))
        }
        return out
    }

    fun getRpTag(tagId: String): RpTagRecord? {
        readableDatabase.query("rp_tags", null, "tag_id = ?", arrayOf(tagId), null, null, null).use {
            return if (it.moveToFirst()) readRpTag(it) else null
        }
    }

    /** Case-insensitive name lookup — the pool's dedup rule lives here (and
     *  in import), not in a UNIQUE constraint, so imports can name-match. */
    fun findRpTagByName(name: String): RpTagRecord? {
        readableDatabase.query(
            "rp_tags", null, "name = ? COLLATE NOCASE", arrayOf(name.trim()), null, null, null
        ).use { return if (it.moveToFirst()) readRpTag(it) else null }
    }

    /** Tag input's confirm path (spec §3): reuse the existing tag when the
     *  name matches (case-insensitive), otherwise create it — auto_trigger
     *  defaults ON, the app never flips it itself. */
    fun getOrCreateRpTag(name: String): RpTagRecord {
        val trimmed = name.trim()
        findRpTagByName(trimmed)?.let { return it }
        val tag = RpTagRecord(tagId = newId("tag-"), name = trimmed, autoTrigger = true, createdAt = nowIso())
        writableDatabase.insert("rp_tags", null, ContentValues().apply {
            put("tag_id", tag.tagId)
            put("name", tag.name)
            put("auto_trigger", 1)
            put("created_at", tag.createdAt)
        })
        return tag
    }

    private fun readRpTag(c: Cursor): RpTagRecord = RpTagRecord(
        tagId = c.getString(c.getColumnIndexOrThrow("tag_id")),
        name = c.getString(c.getColumnIndexOrThrow("name")),
        autoTrigger = c.getInt(c.getColumnIndexOrThrow("auto_trigger")) == 1,
        createdAt = c.getStringOrNull("created_at")
    )

    /** The per-tag browse-only switch (spec §3): OFF silences ONLY the
     *  message-text trigger path; browsing, the "connected to:" line and
     *  one-hop pull-along keep working. User-flipped only. */
    fun setRpTagAutoTrigger(tagId: String, autoTrigger: Boolean) {
        writableDatabase.update(
            "rp_tags", ContentValues().apply { put("auto_trigger", if (autoTrigger) 1 else 0) },
            "tag_id = ?", arrayOf(tagId)
        )
    }

    fun deleteRpTag(tagId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            // rp_tag_links rows cascade with the tag (ON DELETE CASCADE).
            db.delete("rp_tags", "tag_id = ?", arrayOf(tagId))
            recordDeletionTx(db, "rp_tag", tagId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun addTagLink(tagId: String, targetType: String, targetId: String) {
        writableDatabase.execSQL(
            "INSERT OR IGNORE INTO rp_tag_links (tag_id, target_type, target_id) VALUES (?, ?, ?)",
            arrayOf(tagId, targetType, targetId)
        )
    }

    fun removeTagLink(tagId: String, targetType: String, targetId: String) {
        writableDatabase.delete(
            "rp_tag_links", "tag_id = ? AND target_type = ? AND target_id = ?",
            arrayOf(tagId, targetType, targetId)
        )
    }

    fun tagsForTarget(targetType: String, targetId: String): List<RpTagRecord> {
        val out = ArrayList<RpTagRecord>()
        readableDatabase.rawQuery(
            "SELECT t.* FROM rp_tags t JOIN rp_tag_links l ON l.tag_id = t.tag_id " +
                "WHERE l.target_type = ? AND l.target_id = ? ORDER BY t.name ASC",
            arrayOf(targetType, targetId)
        ).use { while (it.moveToNext()) out.add(readRpTag(it)) }
        return out
    }

    /** Every card-entry tag link in one query (entryId -> tagIds) — the 3.6d
     *  retrieval pass filters to the active cards' entries in memory rather
     *  than issuing one query per entry every turn. */
    fun cardEntryTagLinks(): HashMap<String, ArrayList<String>> {
        val out = HashMap<String, ArrayList<String>>()
        readableDatabase.query(
            "rp_tag_links", arrayOf("target_id", "tag_id"), "target_type = ?",
            arrayOf(RpTagTargetType.CARD_ENTRY), null, null, null
        ).use {
            while (it.moveToNext()) out.getOrPut(it.getString(0)) { ArrayList() }.add(it.getString(1))
        }
        return out
    }

    /** The read side of the §3 tag bridge for the cross-card view (3.6e):
     *  roleplay-scoped memories whose tag list carries [tagName]. THE REALM
     *  WALL HOLDS — only world/campaign/rp_character-scoped memories are
     *  searched, never real-life ones (their tags keep the Memories browser
     *  as their only door). LIKE narrows the scan; the JSON parse is the
     *  actual case-insensitive match. */
    fun roleplayMemoriesWithTag(tagName: String): List<MemoryRecord> {
        val db = readableDatabase
        val out = ArrayList<MemoryRecord>()
        db.query(
            "memories", null,
            "scope IN ('world','campaign','rp_character') AND tags_json LIKE ?",
            arrayOf("%$tagName%"), null, null, "created_at DESC"
        ).use {
            while (it.moveToNext()) {
                val record = readFullMemory(db, it)
                val match = try {
                    val arr = org.json.JSONArray(record.tagsJson)
                    (0 until arr.length()).any { i -> arr.getString(i).equals(tagName, ignoreCase = true) }
                } catch (_: Exception) { false }
                if (match) out.add(record)
            }
        }
        return out
    }

    /** All (targetType, targetId) pairs a tag points at — the cross-card tag
     *  view (3.6e) groups these by the predefined card/section categories. */
    fun targetsForTag(tagId: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        readableDatabase.query(
            "rp_tag_links", arrayOf("target_type", "target_id"), "tag_id = ?", arrayOf(tagId),
            null, null, "target_type ASC, target_id ASC"
        ).use { while (it.moveToNext()) out.add(it.getString(0) to it.getString(1)) }
        return out
    }

    /* -------- memories (full editor CRUD) -------- */

    /** A deliberate manual attachment may cross audiences. Give it the same
     * owner attribution as automatic recall without changing the saved text. */
    fun memoryForAttachment(memoryId: String, personaId: String): MemoryRecord? {
        val card = getMemory(memoryId) ?: return null
        if (card.scope != "companion") return card
        val owners = card.companionIds.mapNotNull { getCompanion(it) }
        val label = CompanionAccess.label(owners.joinToString(", ") { it.currentName }.ifBlank { "Unknown companion" },
            card.sharing.category, personaId.isNotBlank() && owners.any { it.appCharacterId == personaId })
        return card.copy(content = label + card.content)
    }

    fun getMemory(memoryId: String): MemoryRecord? {
        val db = readableDatabase
        db.query("memories", null, "memory_id = ?", arrayOf(memoryId), null, null, null).use {
            return if (it.moveToFirst()) readFullMemory(db, it) else null
        }
    }

    /** Draft memories (§9), for the Pending screen. Newest first. */
    fun draftMemories(): List<MemoryRecord> {
        val db = readableDatabase
        val out = ArrayList<MemoryRecord>()
        db.query("memories", null, "status = 'draft'", null, null, null, "created_at DESC").use {
            while (it.moveToNext()) out.add(readFullMemory(db, it))
        }
        return out
    }

    /** Count of draft memories, for the Pending banner. */
    fun countDrafts(): Int {
        readableDatabase.rawQuery("SELECT COUNT(*) FROM memories WHERE status = 'draft'", null).use {
            return if (it.moveToFirst()) it.getInt(0) else 0
        }
    }

    /**
     * "Reset memories" (owner_approved_rules approved UI decisions): empties
     * every memory-content table and leaves ONLY the empty structure the store
     * needs — never refilled with anyone's defaults. The schema singletons
     * (meta, archivist_settings, retrieval_policy) stay; app_state is blanked.
     * Deleting `memories` cascades its join/child rows; the remaining tables are
     * deleted in FK-safe order (children/referencing tables before the tables
     * they point at) so no foreign key blocks the wipe.
     */
    fun resetAllMemoryData() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("memories", null, null) // cascades memory_* joins, change_log, embeddings
            if (tableExists(db, "transfer_errors")) db.delete("transfer_errors", null, null)
            db.delete("meta", "key = ?", arrayOf("transfer_report"))
            // Scanner progress names memory runs that no longer exist after
            // a reset; the chats are read again from the start.
            db.delete("analysis_candidates", null, null)
            db.delete("analysis_run_state", null, null)
            db.delete("scan_ranges", null, null)
            db.delete("scan_chat_progress", null, null)
            db.delete("scan_reports", null, null)
            for (legacy in listOf("analysis_chat_ranges", "analysis_chat_bookmarks", "transcripts")) {
                if (tableExists(db, legacy)) db.delete(legacy, null, null)
            }
            db.delete("proposals", null, null)
            // Roleplay cards + tags (3.6a): links and entries before the
            // tables they reference; rp_tags cascades rp_tag_links.
            db.delete("card_entries", null, null)
            db.delete("campaign_party_members", null, null)
            db.delete("party_members", null, null)
            db.delete("rp_tags", null, null)
            db.delete("campaigns", null, null)
            db.delete("roleplay_characters", null, null)
            db.delete("worlds", null, null)
            db.delete("companions", null, null) // cascades companion_name_history
            db.delete("entities", null, null)
            db.delete("user_personas", null, null)
            db.delete("projects", null, null)
            db.delete("modes", null, null)
            db.delete("directives", null, null)
            db.delete("owner_profile", null, null)
            db.delete("deleted_ids", null, null)
            db.delete("import_conflicts", null, null)
            db.delete("injection_cooldowns", null, null)
            db.delete("chat_turn_counters", null, null)
            // Run history describes conversations/memories that no longer
            // exist after a reset — it empties with everything else, as does
            // the rejected-draft record.
            db.delete("archivist_runs", null, null)
            db.delete("rejected_drafts", null, null)
            // Step 1.7: pending lore book suggestions and their rejection
            // record describe conversations that no longer exist after a
            // reset — they empty with everything else.
            db.delete("lorebook_suggestions", null, null)
            db.delete("rejected_lore_suggestions", null, null)
            db.update("app_state", ContentValues().apply {
                putNull("active_companion_id"); putNull("active_world_id")
                putNull("active_roleplay_character_id"); putNull("active_user_persona_id")
            }, "id = 1", null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            chatListMemoryChangedForAll()
        }
    }

    /** Text browser (content LIKE, else most-recent). Archived rows are
     *  hidden unless [includeArchived]. */
    fun browseMemories(query: String?, includeArchived: Boolean, limit: Int): List<MemoryRecord> {
        val db = readableDatabase
        val where = StringBuilder()
        val args = ArrayList<String>()
        val q = query?.trim().orEmpty()
        if (q.isNotEmpty()) {
            val like = "%${q.replace("%", "").replace("_", "")}%"
            where.append("content LIKE ?")
            args.add(like)
        }
        if (!includeArchived) {
            if (where.isNotEmpty()) where.append(" AND ")
            where.append("status = 'active'")
        }
        val out = ArrayList<MemoryRecord>()
        db.query(
            "memories", null, where.toString().ifEmpty { null }, if (args.isEmpty()) null else args.toTypedArray(),
            null, null, "updated_at DESC, created_at DESC", limit.toString()
        ).use {
            while (it.moveToNext()) out.add(readFullMemory(db, it))
        }
        return out
    }

    // Scoped-browser doors (§2 multi-select): a memory shows under EVERY target
    // it is linked to, so these read the join tables, not the single columns.
    fun memoriesForWorld(worldId: String, includeArchived: Boolean): List<MemoryRecord> =
        memoriesForTarget("memory_worlds", "world_id", worldId, includeArchived)

    fun memoriesForCampaign(campaignId: String, includeArchived: Boolean): List<MemoryRecord> =
        memoriesForTarget("memory_campaigns", "campaign_id", campaignId, includeArchived)

    fun memoriesForRoleplayCharacter(id: String, includeArchived: Boolean): List<MemoryRecord> =
        memoriesForTarget("memory_roleplay_characters", "roleplay_character_id", id, includeArchived)

    fun memoriesForCompanion(companionId: String, includeArchived: Boolean): List<MemoryRecord> =
        memoriesForTarget("memory_companions", "companion_id", companionId, includeArchived)

    private fun memoriesForTarget(
        joinTable: String, column: String, targetId: String, includeArchived: Boolean
    ): List<MemoryRecord> {
        val db = readableDatabase
        val statusClause = if (includeArchived) "" else " AND m.status = 'active'"
        val out = ArrayList<MemoryRecord>()
        db.rawQuery(
            "SELECT m.* FROM memories m JOIN $joinTable j ON j.memory_id = m.memory_id " +
                "WHERE j.$column = ?$statusClause ORDER BY m.updated_at DESC, m.created_at DESC",
            arrayOf(targetId)
        ).use {
            while (it.moveToNext()) out.add(readFullMemory(db, it))
        }
        return out
    }

    private fun readFullMemory(db: SQLiteDatabase, it: Cursor): MemoryRecord {
        val id = it.getString(it.getColumnIndexOrThrow("memory_id"))
        return MemoryRecord(
            memoryId = id,
            scope = it.getString(it.getColumnIndexOrThrow("scope")),
            content = it.getString(it.getColumnIndexOrThrow("content")),
            title = it.getStringOrNull("title") ?: "",
            vibe = it.getStringOrNull("vibe") ?: "",
            importantDate = MemoryDate.decode(it.getStringOrNull("important_date")),
            sharing = sharingFor(db, it, id),
            embeddingText = it.getStringOrNull("embedding_text"),
            tagsJson = it.getStringOrNull("tags_json") ?: "[]",
            importance = it.getInt(it.getColumnIndexOrThrow("importance")),
            worldIds = readJoin(db, "memory_worlds", "world_id", id),
            roleplayCharacterIds = readJoin(db, "memory_roleplay_characters", "roleplay_character_id", id),
            campaignIds = readJoin(db, "memory_campaigns", "campaign_id", id),
            projectIds = readJoin(db, "memory_projects", "project_id", id),
            protectionJson = it.getStringOrNull("protection_json"),
            modeHintsJson = it.getStringOrNull("mode_hints_json") ?: "[]",
            createdAt = it.getString(it.getColumnIndexOrThrow("created_at")) ?: "",
            updatedAt = it.getStringOrNull("updated_at"),
            status = it.getString(it.getColumnIndexOrThrow("status")),
            supersedes = it.getStringOrNull("supersedes"),
            companionIds = readJoin(db, "memory_companions", "companion_id", id),
            entityRefs = readJoin(db, "memory_entities", "entity_id", id),
            changeLog = readChangeLog(db, id),
            origin = it.getStringOrNull("origin") ?: "user",
            suggestedCardType = it.getStringOrNull("suggested_card_type"),
            suggestedCardId = it.getStringOrNull("suggested_card_id"),
            suggestedSection = it.getStringOrNull("suggested_section"),
            typeId = it.getStringOrNull("type_id")
        )
    }

    private fun memoryValues(m: MemoryRecord) = ContentValues().apply {
        put("memory_id", m.memoryId)
        put("scope", m.scope)
        // User-owned Type (§5); null = No Type.
        put("type_id", m.typeId)
        put("title", m.title)
        put("important_date", m.importantDate?.encode())
        put("vibe", m.vibe)
        put("companion_category", m.effectiveSharing().category)
        put("companion_audience", m.effectiveSharing().audience)
        put("content", m.content)
        put("embedding_text", m.embeddingText)
        put("tags_json", m.tagsJson)
        put("importance", m.importance)
        // Primary-target mirror (§2 multi-select): the first of each target set
        // is kept in the legacy single column for the teardown paths; the full
        // set lives in the join tables (writeMemoryLinks), which is what the
        // Stage-3.1 retrieval eligibility query reads.
        put("world_id", m.worldIds.firstOrNull())
        put("roleplay_character_id", m.roleplayCharacterIds.firstOrNull())
        put("campaign_id", m.campaignIds.firstOrNull())
        put("project_id", m.projectIds.firstOrNull())
        put("protection_json", m.protectionJson)
        put("mode_hints_json", m.modeHintsJson)
        put("created_at", m.createdAt)
        put("updated_at", m.updatedAt)
        put("status", m.status)
        put("supersedes", m.supersedes)
        put("origin", m.origin)
        put("suggested_card_type", m.suggestedCardType)
        put("suggested_card_id", m.suggestedCardId)
        put("suggested_section", m.suggestedSection)
    }

    private fun writeMemoryLinks(db: SQLiteDatabase, m: MemoryRecord) {
        writeLinkSet(db, "memory_companions", "companion_id", m.memoryId, m.companionIds)
        writeLinkSet(db, "memory_readers", "companion_id", m.memoryId, m.effectiveSharing().readers.filter { rowExists(db, "companions", "companion_id", it) })
        writeLinkSet(db, "memory_entities", "entity_id", m.memoryId, m.entityRefs)
        // §2 multi-select target sets (mirror kept in the single columns by
        // memoryValues; these join rows are the full truth).
        writeLinkSet(db, "memory_worlds", "world_id", m.memoryId, m.worldIds)
        writeLinkSet(db, "memory_campaigns", "campaign_id", m.memoryId, m.campaignIds)
        writeLinkSet(db, "memory_roleplay_characters", "roleplay_character_id", m.memoryId, m.roleplayCharacterIds)
        writeLinkSet(db, "memory_projects", "project_id", m.memoryId, m.projectIds)
    }

    /** Replace a memory's rows in a (memory_id, target) join table. */
    private fun writeLinkSet(
        db: SQLiteDatabase, table: String, column: String, memoryId: String, targets: List<String>
    ) {
        db.delete(table, "memory_id = ?", arrayOf(memoryId))
        for (t in targets) {
            db.insertWithOnConflict(table, null, ContentValues().apply {
                put("memory_id", memoryId); put(column, t)
            }, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    /** Insert a hand-written memory. Records a 'created' change-log entry.
     *  The new vector is filled in by a later index rebuild (or a targeted
     *  re-embed), so the caller should refresh the index. */
    fun insertMemory(m: MemoryRecord) {
        // Canonical format is guaranteed at the CREATION SOURCE (every production
        // path mints its id via MemoryId.generate); this low-level primitive must
        // still accept a grandfathered legacy id, so it does not re-require
        // canonical here. It DOES enforce that a new memory never reclaims a
        // tombstoned (deleted) id — ids are never reused — while a live-duplicate
        // id fails visibly via the PRIMARY KEY (insertOrThrow).
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (isMemoryTombstonedTx(db, m.memoryId)) {
                throw IllegalStateException(
                    "Refusing to reuse a deleted memory id (ids are never reused): ${m.memoryId}"
                )
            }
            db.insertOrThrow("memories", null, memoryValues(m))
            writeMemoryLinks(db, m)
            logChange(db, m.memoryId, "user", "created", null, null)
            // A memory the user writes is recorded as the user's own entry,
            // dated when it was created (M.3): no message and no speaker.
            insertMemorySourceTx(
                db, MemorySourceRules.userEntry(newMemorySourceId(), m.memoryId, m.createdAt)
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * Edit an existing memory. Snapshots the prior state into change_log (undo
     * source for Phase 6) and drops the memory's embeddings when the embeddable
     * text changed, so the librarian re-embeds instead of matching a stale
     * vector. Sets updated_at (D10 sync requirement).
     */
    fun updateMemory(m: MemoryRecord, note: String?) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val prior = getMemory(m.memoryId)
            // §5.5: the condensed embedding_text is derived, model/import-
            // provided data — no editor exposes it as a user field. When any
            // source text field changes it is stale by definition and is
            // cleared, so a corrected memory can never stay discoverable by
            // its old condensed wording. Only content and tags affect the
            // semantic document.
            val sourceTextChanged = MemorySourceText.changed(prior, m.content, m.tagsJson)
            val updated = m.copy(
                updatedAt = nowIso(),
                embeddingText = if (sourceTextChanged) null else m.embeddingText,
                // created_at is the immutable birth timestamp and the collision
                // discriminator: an edit NEVER changes it. Keep the value already
                // stored, ignoring whatever the caller supplied.
                createdAt = prior?.createdAt ?: m.createdAt
            )
            db.update("memories", memoryValues(updated), "memory_id = ?", arrayOf(m.memoryId))
            writeMemoryLinks(db, updated)
            logChange(db, m.memoryId, "user", "edited", note, prior?.let { snapshotMemoryJson(it) })
            val textChanged = sourceTextChanged ||
                (prior?.embeddingText ?: "") != (updated.embeddingText ?: "")
            if (textChanged) db.delete("embeddings", "memory_id = ?", arrayOf(m.memoryId))
            // §10: an edit resets the freshness clock — the corrected version
            // re-injects on its next relevance instead of waiting out the old
            // mention's cooldown.
            clearEntryCooldownTx(db, COOLDOWN_SOURCE_MEMORY, m.memoryId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Archive / activate / supersede a memory. Leaving 'active' drops its
     *  vectors (archive rule); re-activating clears them too so a rebuild
     *  re-embeds fresh. */
    fun setMemoryStatus(memoryId: String, status: String, note: String?) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val prior = getMemory(memoryId)
            if (status == "active" && prior != null && MemoryTargetRules.isMissingRequiredOwner(prior)) {
                throw IllegalArgumentException("Companion memory requires an owner")
            }
            db.update("memories", ContentValues().apply {
                put("status", status)
                put("updated_at", nowIso())
                // A status change is the user's decision on the draft — any
                // unactioned card-placement suggestion is discarded with it
                // (suggestions are draft-only metadata; §7's outline drops).
                putNull("suggested_card_type")
                putNull("suggested_card_id")
                putNull("suggested_section")
            }, "memory_id = ?", arrayOf(memoryId))
            db.delete("embeddings", "memory_id = ?", arrayOf(memoryId))
            // Accepting a generated draft (draft → active) clears the route
            // bookkeeping so the memory's later deletion as an Active memory
            // is never misclassified as a Pending-proposal rejection.
            if (status == "active") {
                db.delete("generated_pending_drafts", "memory_id = ?", arrayOf(memoryId))
                db.delete(
                    "memory_possible_match_hints", "draft_memory_id = ?", arrayOf(memoryId)
                )
            }
            logChange(db, memoryId, "user",
                if (status == "active") "activated" else status, note,
                prior?.let { snapshotMemoryJson(it) })
            // A status flip is an edit for §10 purposes: a re-activated memory
            // injects fresh instead of inheriting a pre-archive cooldown.
            clearEntryCooldownTx(db, COOLDOWN_SOURCE_MEMORY, memoryId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Set (or clear, when [protectionJson] is null) a memory's protection
     *  object. Structurally the same edit path; recorded in the change log. */
    fun setMemoryProtection(memoryId: String, protectionJson: String?, note: String?) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val prior = getMemory(memoryId)
            db.update("memories", ContentValues().apply {
                put("protection_json", protectionJson)
                put("updated_at", nowIso())
            }, "memory_id = ?", arrayOf(memoryId))
            logChange(db, memoryId, "user",
                if (protectionJson == null) "unprotected" else "protected", note,
                prior?.let { snapshotMemoryJson(it) })
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Hard delete (user-only action). Change-log rows cascade with the memory;
     *  a tombstone records the deletion for future cross-device merge. */
    fun deleteMemory(memoryId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            deleteMemoryTx(db, memoryId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** The delete body, callable from a resolution transaction (Save & Replace)
     *  as well as the standalone [deleteMemory]. */
    private fun deleteMemoryTx(db: SQLiteDatabase, memoryId: String) {
        // Deleting a Memory Assistant / computer-generated DRAFT is a rejection
        // (owner preference, July 9 2026): remember it so a rerun does not refile
        // the exact same draft. Keyed on the memory CONTENT only (canonical
        // recovery plan §3.2 / item 1): a memory never remembers which chat
        // produced it, so the rejection carries no source-chat identity and no
        // title (§3.1). Whether the draft was generated is read from the separate
        // generated_pending_drafts bookkeeping — NOT from any source field on the
        // memory (the canonical record has none). Manual creation is never marked,
        // so deleting a manual draft registers nothing.
        val prior = getMemory(memoryId)
        if (prior != null && prior.status == "draft" && isGeneratedPendingDraftTx(db, memoryId)) {
            db.execSQL(
                "INSERT OR REPLACE INTO rejected_drafts (content_hash, deleted_at) VALUES (?, ?)",
                arrayOf(draftContentHash(prior.content), nowIso())
            )
        }
        // Clear the generated marker for this id (also handled by the FK cascade
        // on the memories delete below; explicit here for clarity/robustness).
        db.delete("generated_pending_drafts", "memory_id = ?", arrayOf(memoryId))
        // Supersession safety (Step 1.5): the legacy memories.supersedes column
        // is a plain reference with no ON DELETE rule, so a newer memory still
        // pointing here would block this delete — breaking the rule that a
        // superseded memory stays permanently deletable. Clear those pointers
        // first. The memory_supersessions rows cascade on their own foreign
        // keys and need no manual cleanup.
        db.execSQL("UPDATE memories SET supersedes = NULL WHERE supersedes = ?", arrayOf(memoryId))
        db.delete("memories", "memory_id = ?", arrayOf(memoryId))
        // Tombstone the freed id with the deleted memory's birth timestamp so a
        // later restore of THIS record is distinguishable from a different
        // memory reusing the id (id-hardening; created_at is immutable).
        recordDeletionTx(db, "memory", memoryId, prior?.createdAt)
        clearEntryCooldownTx(db, COOLDOWN_SOURCE_MEMORY, memoryId)
    }

    /* ---------------------------------------------------------------------- */
    /* Memory sources (development plan M.3)                                   */
    /* ---------------------------------------------------------------------- */

    private fun newMemorySourceId(): String = newId(MemorySource.ID_PREFIX)

    private fun memorySourceValues(s: MemorySource) = ContentValues().apply {
        put("source_id", s.sourceId)
        put("memory_id", s.memoryId)
        put("kind", s.kind)
        put("chat_id", s.chatId)
        put("message_id", s.messageId)
        put("speaker", s.speaker)
        put("speaker_name", s.speakerName)
        put("speaker_profile_kind", s.speakerProfileKind)
        put("speaker_profile_id", s.speakerProfileId)
        put("glamour_id", s.glamourId)
        put("glamour_name", s.glamourName)
        put("stated_at", s.statedAt)
        put("attached_at", s.attachedAt)
        put("attached_by", s.attachedBy)
        put("scanner_model", s.scannerModel)
        put("scanned_at", s.scannedAt)
        put("conversation_name", s.conversationName)
        put("conversation_started_at", s.conversationStartedAt)
        put("conversation_ended_at", s.conversationEndedAt)
    }

    private fun insertMemorySourceTx(db: SQLiteDatabase, s: MemorySource) {
        db.insertOrThrow("memory_sources", null, memorySourceValues(s))
    }

    private fun readMemorySourcesTx(db: SQLiteDatabase, memoryId: String): List<MemorySource> {
        val out = ArrayList<MemorySource>()
        db.query(
            "memory_sources", null, "memory_id = ?", arrayOf(memoryId),
            null, null, "attached_at ASC, source_id ASC"
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    MemorySource(
                        sourceId = c.getString(c.getColumnIndexOrThrow("source_id")),
                        memoryId = c.getString(c.getColumnIndexOrThrow("memory_id")),
                        kind = c.getString(c.getColumnIndexOrThrow("kind")),
                        chatId = c.getStringOrNull("chat_id"),
                        messageId = c.getStringOrNull("message_id"),
                        speaker = c.getStringOrNull("speaker"),
                        speakerName = c.getStringOrNull("speaker_name"),
                        speakerProfileKind = c.getStringOrNull("speaker_profile_kind"),
                        speakerProfileId = c.getStringOrNull("speaker_profile_id"),
                        glamourId = c.getStringOrNull("glamour_id"),
                        glamourName = c.getStringOrNull("glamour_name"),
                        statedAt = c.getStringOrNull("stated_at"),
                        attachedAt = c.getString(c.getColumnIndexOrThrow("attached_at")),
                        attachedBy = c.getString(c.getColumnIndexOrThrow("attached_by")),
                        scannerModel = c.getStringOrNull("scanner_model"),
                        scannedAt = c.getStringOrNull("scanned_at"),
                        conversationName = c.getStringOrNull("conversation_name"),
                        conversationStartedAt = c.getStringOrNull("conversation_started_at"),
                        conversationEndedAt = c.getStringOrNull("conversation_ended_at")
                    )
                )
            }
        }
        return out
    }

    /** Every recorded source of [memoryId], oldest attachment first. */
    fun memorySources(memoryId: String): List<MemorySource> =
        readMemorySourcesTx(readableDatabase, memoryId)

    /* ---------------------------------------------------------------------- */
    /* Possible Match detection + resolution (Step 1.5)                        */
    /* ---------------------------------------------------------------------- */

    /** All target IDs a memory row carries, across every scope's join table —
     *  the placement half of its Possible Match identity. */
    private fun allTargetIds(db: SQLiteDatabase, memoryId: String): List<String> =
        readJoin(db, "memory_companions", "companion_id", memoryId) +
            readJoin(db, "memory_worlds", "world_id", memoryId) +
            readJoin(db, "memory_campaigns", "campaign_id", memoryId) +
            readJoin(db, "memory_roleplay_characters", "roleplay_character_id", memoryId) +
            readJoin(db, "memory_projects", "project_id", memoryId)

    private fun unionTargets(m: MemoryRecord): List<String> =
        m.companionIds + m.worldIds + m.campaignIds + m.roleplayCharacterIds + m.projectIds

    /** Every memory in the same scope as the candidate — the only rows that can
     *  be an exact or (fiction-wall-respecting) near match. [excludeId] drops a
     *  draft comparing against itself. */
    private fun loadComparableLibrary(scope: String, excludeId: String?): List<MemoryMatch.Existing> {
        val db = readableDatabase
        val out = ArrayList<MemoryMatch.Existing>()
        db.rawQuery(
            "SELECT memory_id, content, scope, type_id, status, important_date FROM memories WHERE scope = ?",
            arrayOf(scope)
        ).use {
            while (it.moveToNext()) {
                val id = it.getString(0)
                if (id == excludeId) continue
                out.add(
                    MemoryMatch.Existing(
                        memoryId = id,
                        content = it.getString(1),
                        scope = it.getString(2),
                        typeId = if (it.isNull(3)) null else it.getString(3),
                        status = it.getString(4),
                        targetIds = allTargetIds(db, id),
                        importantDate = MemoryDate.decode(it.getString(5))
                    )
                )
            }
        }
        return out
    }

    /**
     * The staging gate (counterplan §5.2(b)): classify a proposed memory against
     * the library so the runner suppresses a true duplicate and files everything
     * else. Runs when a suggestion is staged. Lexical similarity only — the
     * honest signal with or without an embedding model.
     */
    fun classifyCandidate(candidate: MemoryMatch.Candidate): MemoryMatch.Outcome =
        MemoryMatch.classify(candidate, loadComparableLibrary(candidate.scope, excludeId = null))

    /** The existing memory [candidate] repeats exactly, or null. */
    fun alreadyPresentMemoryId(candidate: MemoryMatch.Candidate): String? =
        MemoryMatch.alreadyPresentIn(candidate, loadComparableLibrary(candidate.scope, excludeId = null))

    /**
     * The DETERMINISTIC exact Possible Matches for a still-pending draft:
     * different-type or archived/superseded exact matches. Recomputed on demand
     * so it is always current, which satisfies the counterplan's "revalidate
     * when the user resolves it". The differently-worded semantic layer is added
     * on top by [org.teslasoft.assistant.preferences.memory.PossibleMatchFinder]
     * using the embedding model; this method never uses similarity. Empty for a
     * non-existent or non-draft id.
     */
    fun deterministicMatchesForDraft(draftId: String): List<MemoryMatch.Match> {
        val m = getMemory(draftId) ?: return emptyList()
        return deterministicMatchesForReview(m)
    }

    fun deterministicMatchesForReview(m: MemoryRecord): List<MemoryMatch.Match> {
        if (m.status != "draft") return emptyList()
        val draftId = m.memoryId
        val candidate = MemoryMatch.Candidate(m.content, m.scope, m.typeId, unionTargets(m), m.importantDate)
        return loadComparableLibrary(m.scope, excludeId = draftId).mapNotNull { existing ->
            MemoryMatch.relate(candidate, existing).takeIf { it != MemoryMatch.Relation.NONE }
                ?.let { MemoryMatch.Match(existing.memoryId, it) }
        }
    }

    /** Validated Archivist relationship hints for a still-Pending draft.
     * Stored separately from memory data and re-read live so deleted targets
     * disappear automatically. */
    fun relationshipHintsForDraft(draftId: String): List<MemoryMatch.Match> {
        val draft = getMemory(draftId) ?: return emptyList()
        if (draft.status != "draft") return emptyList()
        val out = ArrayList<MemoryMatch.Match>()
        readableDatabase.rawQuery(
            "SELECT h.existing_memory_id FROM memory_possible_match_hints h " +
                "JOIN memories m ON m.memory_id = h.existing_memory_id " +
                "WHERE h.draft_memory_id = ? ORDER BY h.created_at ASC, h.existing_memory_id ASC",
            arrayOf(draftId)
        ).use {
            while (it.moveToNext()) {
                out.add(MemoryMatch.Match(it.getString(0), MemoryMatch.Relation.AI_RELATED))
            }
        }
        return out
    }

    /** Active memory ids whose placement is comparable to the draft's (same
     *  scope, sharing a target or both untargeted) — the bounded working set the
     *  embedding layer scores for semantic Possible Matches using the STORED
     *  index. Excludes the draft itself; empty for a non-existent draft. */
    fun comparableActiveMemoryIds(draftId: String): List<String> {
        val m = getMemory(draftId) ?: return emptyList()
        return comparableActiveMemoryIds(m)
    }

    fun comparableActiveMemoryIds(m: MemoryRecord): List<String> {
        val draftId = m.memoryId
        val cTargets = unionTargets(m)
        val db = readableDatabase
        val out = ArrayList<String>()
        db.rawQuery(
            "SELECT memory_id FROM memories WHERE scope = ? AND status = 'active'",
            arrayOf(m.scope)
        ).use {
            while (it.moveToNext()) {
                val id = it.getString(0)
                if (id == draftId) continue
                if (MemoryMatch.comparablePlacement(m.scope, cTargets, m.scope, allTargetIds(db, id))) {
                    out.add(id)
                }
            }
        }
        return out
    }

    /** Archived and superseded memories whose placement is comparable to the
     *  draft's — the Possible Match comparison is allowed to reach them (owner
     *  ruling, Step 1.5), even though they are barred from chat retrieval. They
     *  hold NO stored vector (the archive rule), so their embedding text rides
     *  along for the finder to regenerate a vector on demand, purely for
     *  comparison; nothing is persisted and their retrieval-eligibility is
     *  untouched. Excludes the draft; empty for a non-existent draft. */
    fun comparableInactiveDocsForDraft(draftId: String): List<MemoryComparisonDoc> {
        val m = getMemory(draftId) ?: return emptyList()
        return comparableInactiveDocsForReview(m)
    }

    fun comparableInactiveDocsForReview(m: MemoryRecord): List<MemoryComparisonDoc> {
        val draftId = m.memoryId
        val cTargets = unionTargets(m)
        val db = readableDatabase
        val out = ArrayList<MemoryComparisonDoc>()
        db.rawQuery(
            "SELECT memory_id, content, embedding_text, tags_json FROM memories " +
                "WHERE scope = ? AND status IN ('archived','superseded')",
            arrayOf(m.scope)
        ).use {
            while (it.moveToNext()) {
                val id = it.getString(0)
                if (id == draftId) continue
                if (MemoryMatch.comparablePlacement(m.scope, cTargets, m.scope, allTargetIds(db, id))) {
                    out.add(
                        MemoryComparisonDoc(
                            memoryId = id,
                            content = it.getString(1),
                            embeddingText = it.getStringOrNull("embedding_text"),
                            tagsJson = it.getStringOrNull("tags_json") ?: "[]"
                        )
                    )
                }
            }
        }
        return out
    }

    /** The old memories a given new memory superseded (resolution history). */
    fun supersededMemoryIds(newMemoryId: String): List<String> {
        val out = ArrayList<String>()
        readableDatabase.rawQuery(
            "SELECT old_memory_id FROM memory_supersessions WHERE new_memory_id = ? ORDER BY at ASC",
            arrayOf(newMemoryId)
        ).use { while (it.moveToNext()) out.add(it.getString(0)) }
        return out
    }

    /** The exact recorded relationship timestamp for an old Superseded memory.
     * A defensive MAX handles a history imported with more than one newer row. */
    fun supersededAt(oldMemoryId: String): String? = readableDatabase.rawQuery(
        "SELECT MAX(at) FROM memory_supersessions WHERE old_memory_id = ? AND records_retirement = 1",
        arrayOf(oldMemoryId)
    ).use { c ->
        if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
    }

    /** Outcome of an atomic Possible Match resolution. */
    sealed class ResolutionResult {
        /** Applied. [reindexMemoryIds] are now-active memories whose embeddings
         *  were dropped and should be re-indexed by the caller (the proposal,
         *  plus an edited old memory). */
        data class Applied(val reindexMemoryIds: List<String>) : ResolutionResult()

        /** The proposal no longer exists or was already resolved since the user
         *  opened Review — nothing was changed. The caller re-reads Pending. */
        object StaleProposal : ResolutionResult()

        /** The proposal or a selected memory changed (or a selected memory
         *  was removed) after the user saw it in Review (Stage 6C) — nothing
         *  was changed. The caller shows the current state again. */
        object StaleSelection : ResolutionResult()
    }

    /** Inside an open transaction: whether every memory in [expected] still
     *  has the [PendingMatchPresentation.reviewFingerprint] the user saw. */
    private fun reviewSnapshotHolds(expected: Map<String, String>): Boolean =
        expected.all { (id, fingerprint) ->
            getMemory(id)?.let { PendingMatchPresentation.reviewFingerprint(it) } == fingerprint
        }

    /** Read the pair and relationships atomically, before displaying them. */
    fun capturePendingPair(proposalId: String, relatedId: String): PendingPairSnapshot? {
        if (proposalId == relatedId) return null
        val db = writableDatabase
        db.beginTransaction()
        try {
            val proposal = getMemory(proposalId)?.takeIf { it.status == "draft" } ?: return null
            val related = getMemory(relatedId)?.takeIf { it.status == "draft" } ?: return null
            val result = PendingPairSnapshot(proposal, related, listOf(proposalId, relatedId).associateWith {
                relationshipHintsForDraft(it).map { hint -> hint.memoryId }.toSet()
            }, listOf(proposalId, relatedId).mapNotNull { id ->
                PendingReviewStorage(this).read(id)?.let { id to it }
            }.toMap())
            db.setTransactionSuccessful()
            return result
        } finally { db.endTransaction() }
    }

    /** All Stage 6D decisions validate both displayed records and their links
     * inside the write transaction. Edit/discard/keep never activate a record. */
    fun resolvePendingPair(
        snapshot: PendingPairSnapshot,
        action: PendingPairAction,
        chosenId: String? = null,
        content: String? = null,
        importance: Int? = null
    ): ResolutionResult {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (!snapshot.holds(::getMemory) { id -> relationshipHintsForDraft(id).map { it.memoryId }.toSet() }) {
                return ResolutionResult.StaleSelection
            }
            val reviews=PendingReviewStorage(this)
            if (!snapshot.holdsDrafts(reviews::read)) return ResolutionResult.StaleSelection
            if (action != PendingPairAction.KEEP_BOTH && chosenId !in snapshot.ids) return ResolutionResult.StaleSelection
            // A staged review owns the complete approval; this legacy pair
            // operation must never activate only its unedited source record.
            if (action == PendingPairAction.SAVE && chosenId in snapshot.reviewDrafts) return ResolutionResult.StaleSelection
            when (action) {
                PendingPairAction.KEEP_BOTH -> Unit
                PendingPairAction.EDIT -> {
                    require(content?.isNotBlank() != false && (content != null || importance != null))
                    require(importance == null || importance in -2..3)
                    val review=snapshot.reviewDrafts[chosenId]
                    if (review != null) reviews.write(review.copy(edited=review.edited.copy(
                        content=content ?: review.edited.content, importance=importance ?: review.edited.importance)))
                    else {
                        val prior=getMemory(chosenId!!)!!
                        updateMemory(prior.copy(content=content ?: prior.content,importance=importance ?: prior.importance),null)
                    }
                }
                PendingPairAction.DISCARD -> deleteMemoryTx(db, chosenId!!)
                PendingPairAction.SAVE -> if (!activateProposalTx(db, chosenId!!)) return ResolutionResult.StaleSelection
            }
            db.setTransactionSuccessful()
            return ResolutionResult.Applied(if (action == PendingPairAction.SAVE) listOf(chosenId!!) else emptyList())
        } finally { db.endTransaction() }
    }

    private fun resolutionTargetsAreFiled(ids: Collection<String>, proposalId: String): Boolean =
        ids.all { id -> id != proposalId && getMemory(id)?.status in setOf("active", "archived", "superseded") }

    /** Flip a still-pending proposal to active inside an open transaction.
     *  Returns false (leaving the transaction to be rolled back) when the
     *  proposal vanished or is no longer a draft — the resolution-time
     *  revalidation. Mirrors [setMemoryStatus]'s active-path bookkeeping:
     *  clears card-placement suggestions, drops embeddings for a fresh re-index,
     *  logs the activation, and resets the freshness cooldown. */
    private fun activateProposalTx(db: SQLiteDatabase, proposalId: String): Boolean {
        val p = getMemory(proposalId) ?: return false
        if (p.status != "draft" || MemoryTargetRules.isMissingRequiredOwner(p)) return false
        db.update("memories", ContentValues().apply {
            put("status", "active")
            put("updated_at", nowIso())
            putNull("suggested_card_type")
            putNull("suggested_card_id")
            putNull("suggested_section")
        }, "memory_id = ?", arrayOf(proposalId))
        db.delete("embeddings", "memory_id = ?", arrayOf(proposalId))
        // Acceptance clears the generated-draft route marker here too, exactly
        // as in setMemoryStatus: no route/source bookkeeping may stay attached
        // to an Active memory, whichever way the proposal was accepted.
        db.delete("generated_pending_drafts", "memory_id = ?", arrayOf(proposalId))
        db.delete(
            "memory_possible_match_hints", "draft_memory_id = ?", arrayOf(proposalId)
        )
        logChange(db, proposalId, "user", "activated", null, snapshotMemoryJson(p))
        clearEntryCooldownTx(db, COOLDOWN_SOURCE_MEMORY, proposalId)
        return true
    }

    /** Mark one old memory superseded inside an open transaction and record the
     *  many-to-many history link to the new memory. */
    private fun supersedeMemoryTx(db: SQLiteDatabase, oldId: String, byNewId: String) {
        val prior = getMemory(oldId) ?: return
        db.update("memories", ContentValues().apply {
            put("status", "superseded")
            put("updated_at", nowIso())
            putNull("suggested_card_type")
            putNull("suggested_card_id")
            putNull("suggested_section")
        }, "memory_id = ?", arrayOf(oldId))
        db.delete("embeddings", "memory_id = ?", arrayOf(oldId))
        logChange(db, oldId, "user", "superseded", null, snapshotMemoryJson(prior))
        clearEntryCooldownTx(db, COOLDOWN_SOURCE_MEMORY, oldId)
        db.insertWithOnConflict("memory_supersessions", null, ContentValues().apply {
            put("new_memory_id", byNewId)
            put("old_memory_id", oldId)
            put("at", nowIso())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Discard owns only the proposal; related changes cannot block or be
     * changed by it. A concurrent activation must never be deleted. */
    fun discardPendingReview(shown: PendingReview): Boolean {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val current = getMemory(shown.id) ?: return false
            if (current.status != "draft" || PendingReview.fingerprint(current) != PendingReview.fingerprint(shown.original) ||
                PendingReviewStorage(this).read(shown.id)?.revision != shown.revision) return false
            deleteMemoryTx(db, shown.id)
            db.setTransactionSuccessful()
            return true
        } finally { db.endTransaction() }
    }

    /** One mixed review, one transaction. Comparison and token-counting waits
     * cannot authorize writes after the source library or draft has changed. */
    fun resolvePendingReview(
        shown: PendingReview,
        libraryVersion: Long,
        comparedIds: Set<String>,
        confirmedDeletes: Set<String>,
        fits: (MemoryRecord) -> Boolean,
        expectedPair: PendingPairSnapshot? = null
    ): ResolutionResult {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val reviews = PendingReviewStorage(this)
            if (expectedPair != null && (!expectedPair.holds(::getMemory) { id -> relationshipHintsForDraft(id).map { it.memoryId }.toSet() } ||
                !expectedPair.holdsDrafts(reviews::read))) return ResolutionResult.StaleSelection
            val stored = reviews.read(shown.id) ?: return ResolutionResult.StaleProposal
            if (stored != shown || reviews.libraryVersion() != libraryVersion) return ResolutionResult.StaleSelection
            val parent = getMemory(shown.id)?.takeIf { it.status == "draft" } ?: return ResolutionResult.StaleProposal
            if (PendingReview.fingerprint(parent) != PendingReview.fingerprint(shown.original) ||
                reviews.relationships(shown.id) != shown.parentRelationships) return ResolutionResult.StaleSelection
            if (shown.members.map { it.id }.distinct().size != shown.members.size) return ResolutionResult.StaleSelection
            // This exact check runs inside the transaction even when the user
            // removed a scanner suggestion from the review UI.
            if (deterministicMatchesForReview(shown.edited).any { it.memoryId !in comparedIds }) return ResolutionResult.StaleSelection
            val originals = shown.members.associate { member ->
                val current = getMemory(member.id) ?: return ResolutionResult.StaleSelection
                if (member.id == shown.id || current.status !in setOf("active", "archived", "superseded") ||
                    PendingReview.fingerprint(current) != PendingReview.fingerprint(member.original) ||
                    reviews.relationships(member.id) != member.relationships) return ResolutionResult.StaleSelection
                if (member.decision == ReviewDecision.RETIRE && current.status != "active" ||
                    member.decision == ReviewDecision.CONNECT && current.status == "active") return ResolutionResult.StaleSelection
                member.id to current
            }
            if (shown.members.filter { it.decision == ReviewDecision.DELETE }.any { it.id !in confirmedDeletes }) return ResolutionResult.StaleSelection
            val editedParent = reviewFields(parent, shown.edited)
            validateReviewFields(editedParent)
            require(fits(editedParent)) { "Memory exceeds the reading limit" }
            val edits = shown.members.filter { it.decision != ReviewDecision.DELETE }.associate { member ->
                val edited = reviewFields(originals.getValue(member.id), member.edited)
                validateReviewFields(edited)
                require(fits(edited)) { "Memory exceeds the reading limit" }
                member.id to edited
            }
            // All checks precede the first write. Nested edit transactions use
            // this outer SQLCipher transaction; any exception rolls back all rows.
            updateMemory(editedParent, null)
            if (!activateProposalTx(db, shown.id)) return ResolutionResult.StaleProposal
            val reindex = arrayListOf(shown.id)
            for (member in shown.members) {
                if (member.decision == ReviewDecision.DELETE) {
                    deleteMemoryTx(db, member.id)
                    continue
                }
                val original = originals.getValue(member.id)
                val edit = edits.getValue(member.id)
                if (edit != original) updateMemory(edit, null)
                when (member.decision) {
                    ReviewDecision.KEEP -> if (original.status == "active" && edit != original) reindex.add(member.id)
                    ReviewDecision.RETIRE -> supersedeMemoryTx(db, member.id, shown.id)
                    ReviewDecision.CONNECT -> {
                        // Inactive stays inactive. Multiple historical connections
                        // are additive; earlier replacement links are never removed.
                        db.insertWithOnConflict("memory_supersessions", null, ContentValues().apply {
                            put("new_memory_id", shown.id); put("old_memory_id", member.id); put("at", nowIso()); put("records_retirement",0)
                        }, SQLiteDatabase.CONFLICT_IGNORE)
                        logChange(db, member.id, "user", "connected", null, snapshotMemoryJson(original))
                    }
                    ReviewDecision.DELETE -> Unit
                }
            }
            val history = shown.members.filter { it.decision in setOf(ReviewDecision.RETIRE, ReviewDecision.CONNECT) }
            if (history.size == 1) db.execSQL("UPDATE memories SET supersedes = ? WHERE memory_id = ?", arrayOf(history.single().id, shown.id))
            db.delete("pending_memory_reviews", "pending_id = ?", arrayOf(shown.id))
            db.setTransactionSuccessful()
            return ResolutionResult.Applied(reindex.distinct())
        } finally { db.endTransaction() }
    }

    private fun reviewFields(prior: MemoryRecord, edited: MemoryRecord): MemoryRecord {
        require(prior.memoryId == edited.memoryId)
        return prior.copy(title = edited.title, content = edited.content, vibe = edited.vibe, importantDate = edited.importantDate,
            tagsJson = edited.tagsJson, scope = edited.scope, typeId = edited.typeId, importance = edited.importance,
            sharing = edited.effectiveSharing(), companionIds = edited.companionIds, projectIds = edited.projectIds, worldIds = edited.worldIds,
            campaignIds = edited.campaignIds, roleplayCharacterIds = edited.roleplayCharacterIds)
    }

    private fun validateReviewFields(m: MemoryRecord) {
        require(m.content.isNotBlank() && m.importance in -2..3)
        require(m.scope != "companion" || m.companionIds.isNotEmpty())
        require(m.scope in setOf("global","real_life","companion","project","world","campaign","rp_character"))
        require(m.typeId == null || rowExists(readableDatabase,"memory_types","type_id",m.typeId))
        val tags = org.json.JSONArray(m.tagsJson)
        repeat(tags.length()) { require(tags.get(it) is String) }
        val placements = listOf(
            Triple("companion", m.companionIds, "companions" to "companion_id"),
            Triple("project", m.projectIds, "projects" to "project_id"),
            Triple("world", m.worldIds, "worlds" to "world_id"),
            Triple("campaign", m.campaignIds, "campaigns" to "campaign_id"),
            Triple("rp_character", m.roleplayCharacterIds, "roleplay_characters" to "roleplay_character_id"))
        for ((scope, ids, table) in placements) {
            require(ids.isEmpty() || m.scope == scope)
            require(ids.distinct().size == ids.size)
            require(ids.all { rowExists(readableDatabase, table.first, table.second, it) })
        }
    }

    /**
     * **Save & Edit Old Memory** (single match): save the proposal as active and
     * keep the old memory active, applying the user's edits to it. Pass the
     * edited old memory in [editedOld]; pass null to keep it unchanged. Both
     * writes happen in one transaction.
     */
    fun resolveSaveAndEditOld(
        proposalId: String,
        editedOld: MemoryRecord?,
        expected: Map<String, String> = emptyMap()
    ): ResolutionResult {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (PendingReviewStorage(this).read(proposalId) != null) return ResolutionResult.StaleSelection
            if (!reviewSnapshotHolds(expected)) return ResolutionResult.StaleSelection
            if (editedOld != null && !resolutionTargetsAreFiled(listOf(editedOld.memoryId), proposalId)) return ResolutionResult.StaleSelection
            if (!activateProposalTx(db, proposalId)) return ResolutionResult.StaleProposal
            val reindex = arrayListOf(proposalId)
            if (editedOld != null) {
                val prior = getMemory(editedOld.memoryId)
                if (prior != null) {
                    // Same rules as updateMemory: a changed source field clears
                    // the derived embedding_text and drops the vector so the
                    // corrected memory can never stay discoverable by stale
                    // wording. The old memory stays active.
                    // Titles are retired (§3.1) and are not part of the embedding,
                    // so only content and tags count as a source-text change.
                    val sourceTextChanged = MemorySourceText.changed(prior, editedOld.content, editedOld.tagsJson)
                    val updated = editedOld.copy(
                        status = "active",
                        updatedAt = nowIso(),
                        embeddingText = if (sourceTextChanged) null else editedOld.embeddingText
                    )
                    db.update("memories", memoryValues(updated), "memory_id = ?", arrayOf(updated.memoryId))
                    writeMemoryLinks(db, updated)
                    logChange(db, updated.memoryId, "user", "edited", null, snapshotMemoryJson(prior))
                    val textChanged = sourceTextChanged ||
                        (prior.embeddingText ?: "") != (updated.embeddingText ?: "")
                    if (textChanged) {
                        db.delete("embeddings", "memory_id = ?", arrayOf(updated.memoryId))
                        reindex.add(updated.memoryId)
                    }
                    clearEntryCooldownTx(db, COOLDOWN_SOURCE_MEMORY, updated.memoryId)
                }
            }
            db.setTransactionSuccessful()
            return ResolutionResult.Applied(reindex)
        } finally {
            db.endTransaction()
        }
    }

    /**
     * **Save & Replace**: save the proposal as active and permanently delete the
     * checked old memories. One or several olds; all in one transaction. An old
     * memory that vanished since Review opened is skipped, never resurrected.
     */
    fun resolveReplace(
        proposalId: String,
        oldMemoryIds: List<String>,
        expected: Map<String, String> = emptyMap()
    ): ResolutionResult {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (PendingReviewStorage(this).read(proposalId) != null) return ResolutionResult.StaleSelection
            if (!reviewSnapshotHolds(expected)) return ResolutionResult.StaleSelection
            if (!resolutionTargetsAreFiled(oldMemoryIds, proposalId)) return ResolutionResult.StaleSelection
            if (!activateProposalTx(db, proposalId)) return ResolutionResult.StaleProposal
            for (oldId in oldMemoryIds.distinct()) {
                if (oldId == proposalId) continue
                if (getMemory(oldId) == null) continue
                deleteMemoryTx(db, oldId)
            }
            db.setTransactionSuccessful()
            return ResolutionResult.Applied(listOf(proposalId))
        } finally {
            db.endTransaction()
        }
    }

    /**
     * **Save & Supersede**: save the proposal as active and mark the checked old
     * memories superseded, retaining them as history. One or several olds; the
     * many-to-many [supersededMemoryIds] link records every one. The legacy
     * single supersedes column is set only when exactly one old is superseded
     * (best-effort for existing single-pointer readers); the join table is the
     * source of truth for the multiple case.
     */
    fun resolveSupersede(
        proposalId: String,
        oldMemoryIds: List<String>,
        expected: Map<String, String> = emptyMap()
    ): ResolutionResult {
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (PendingReviewStorage(this).read(proposalId) != null) return ResolutionResult.StaleSelection
            if (!reviewSnapshotHolds(expected)) return ResolutionResult.StaleSelection
            if (!resolutionTargetsAreFiled(oldMemoryIds, proposalId)) return ResolutionResult.StaleSelection
            if (!activateProposalTx(db, proposalId)) return ResolutionResult.StaleProposal
            val superseded = ArrayList<String>()
            for (oldId in oldMemoryIds.distinct()) {
                if (oldId == proposalId) continue
                if (getMemory(oldId) == null) continue
                supersedeMemoryTx(db, oldId, proposalId)
                superseded.add(oldId)
            }
            if (superseded.size == 1) {
                db.execSQL(
                    "UPDATE memories SET supersedes = ? WHERE memory_id = ?",
                    arrayOf(superseded[0], proposalId)
                )
            }
            db.setTransactionSuccessful()
            return ResolutionResult.Applied(listOf(proposalId))
        } finally {
            db.endTransaction()
        }
    }

    /** Whether the user discarded suggested wording with this exact
     *  rejection hash ([draftRejectionHash]). */
    fun isRejectionHashRecorded(hash: String): Boolean = rejectionHashRecordedTx(readableDatabase, hash)

    private fun rejectionHashRecordedTx(db: SQLiteDatabase, hash: String): Boolean =
        db.query(
            "rejected_drafts", arrayOf("content_hash"), "content_hash = ?", arrayOf(hash), null, null, null
        ).use { it.moveToNext() }

    /** Whether an identical draft (exact content) was deleted before — the
     *  runner skips refiling it. */
    fun isDraftRejected(content: String): Boolean {
        readableDatabase.query(
            "rejected_drafts", arrayOf("content_hash"),
            "content_hash = ?",
            arrayOf(draftContentHash(content)), null, null, null
        ).use { return it.moveToNext() }
    }

    private fun draftContentHash(content: String): String = draftRejectionHash(content)

    fun getMemoryChangeLog(memoryId: String): List<ChangeLogEntry> =
        readChangeLog(readableDatabase, memoryId)

    private fun logChange(
        db: SQLiteDatabase, memoryId: String, actor: String, action: String,
        note: String?, priorStateJson: String?
    ) {
        db.insert("change_log", null, ContentValues().apply {
            put("memory_id", memoryId)
            put("at", nowIso())
            put("actor", actor)
            put("action", action)
            put("note", note)
            put("prior_state_json", priorStateJson)
        })
    }

    /** Compact snapshot of the editable memory fields for the change-log
     *  prior_state (device-local; never exported). Enough for a field-level
     *  undo in Phase 6 and a "before" view in the change-log screen. */
    private fun snapshotMemoryJson(m: MemoryRecord): String = org.json.JSONObject().apply {
        put("title", m.title)
        put("important_date", m.importantDate?.encode())
        put("vibe", m.vibe)
        put("content", m.content)
        put("scope", m.scope)
        m.typeId?.let { put("type_id", it) }
        put("importance", m.importance)
        put("status", m.status)
        put("tags_json", m.tagsJson)
        m.protectionJson?.let { put("protection_json", it) }
    }.toString()

    /* -------- teardown helpers (must run inside an open transaction) -------- */

    /**
     * Handles a deleted target's memories per the owner's July 8 2026 ruling
     * (`Memory System/roleplay_memory_deletion_fix.md`): ownership is read
     * from the JOIN table, never the mirror column. Shared memories are always
     * kept (their link to the dead target removed, mirror reassigned to a
     * surviving owner); [deleteMemories] hard-deletes only sole-owned ones.
     * [keepCharacterMemories] (worlds only) keeps memories that have any
     * memory_roleplay_characters row — the join-based reading of "a
     * character's memory too". Ends with two safety sweeps so neither a join
     * row nor a mirror value can survive pointing at the deleted target
     * (a leftover mirror would break the FK when the target row goes).
     */
    private fun teardownTargetMemoriesTx(
        db: SQLiteDatabase,
        joinTable: String,
        idColumn: String,
        targetId: String,
        deleteMemories: Boolean,
        keepCharacterMemories: Boolean = false
    ) {
        val owned = ArrayList<TargetTeardownPlanner.OwnedMemory>()
        db.query(
            joinTable, arrayOf("memory_id"), "$idColumn = ?", arrayOf(targetId),
            null, null, "memory_id ASC"
        ).use { c ->
            while (c.moveToNext()) {
                val memoryId = c.getString(0)
                val others = ArrayList<String>()
                db.query(
                    joinTable, arrayOf(idColumn), "memory_id = ? AND $idColumn != ?",
                    arrayOf(memoryId, targetId), null, null, "$idColumn ASC"
                ).use { oc -> while (oc.moveToNext()) others.add(oc.getString(0)) }
                var mirror: String? = null
                db.query(
                    "memories", arrayOf(idColumn), "memory_id = ?", arrayOf(memoryId),
                    null, null, null
                ).use { mc -> if (mc.moveToNext() && !mc.isNull(0)) mirror = mc.getString(0) }
                var hasCharacterLink = false
                if (keepCharacterMemories) {
                    db.query(
                        "memory_roleplay_characters", arrayOf("memory_id"),
                        "memory_id = ?", arrayOf(memoryId), null, null, null
                    ).use { rc -> hasCharacterLink = rc.moveToNext() }
                }
                owned.add(TargetTeardownPlanner.OwnedMemory(memoryId, others, mirror, hasCharacterLink))
            }
        }
        val plan = TargetTeardownPlanner.plan(targetId, owned, deleteMemories, keepCharacterMemories)
        for (memoryId in plan.deleteMemoryIds) {
            deleteMemoriesWhere(db, "memory_id = ?", arrayOf(memoryId))
        }
        for (memoryId in plan.unlinkMemoryIds) {
            db.delete(joinTable, "memory_id = ? AND $idColumn = ?", arrayOf(memoryId, targetId))
        }
        for ((memoryId, newMirror) in plan.mirrorReassignments) {
            db.update("memories", ContentValues().apply {
                if (newMirror == null) putNull(idColumn) else put(idColumn, newMirror)
            }, "memory_id = ?", arrayOf(memoryId))
        }
        // Safety sweeps: harmless after the plan ran; they also catch rows the
        // join-driven plan can't see (a mirror-only memory with no join row —
        // join-as-truth says it isn't owned, so it survives with the mirror
        // cleared rather than dangling at a deleted card).
        db.delete(joinTable, "$idColumn = ?", arrayOf(targetId))
        db.update(
            "memories", ContentValues().apply { putNull(idColumn) },
            "$idColumn = ?", arrayOf(targetId)
        )
    }

    private fun deleteMemoriesWhere(db: SQLiteDatabase, where: String, args: Array<String>) {
        // Tombstone each id first (change_log + embeddings cascade on delete).
        // Cooldown rows have no FK, so they're cleared per id here — same
        // contract as the single-memory deleteMemory path.
        db.query("memories", arrayOf("memory_id", "created_at"), where, args, null, null, null).use {
            while (it.moveToNext()) {
                val memoryId = it.getString(0)
                recordDeletionTx(db, "memory", memoryId, it.getString(1))
                clearEntryCooldownTx(db, COOLDOWN_SOURCE_MEMORY, memoryId)
            }
        }
        db.delete("memories", where, args)
    }

    private fun archiveMemoriesWhere(db: SQLiteDatabase, where: String, args: Array<String>) {
        db.query("memories", arrayOf("memory_id"), where, args, null, null, null).use {
            while (it.moveToNext()) {
                val mid = it.getString(0)
                logChange(db, mid, "user", "archived", "teardown", null)
                // Vectors of no-longer-active memories go (archive rule). Done
                // per-id here, BEFORE the status flip below — the [where] clause
                // usually includes status = 'active', which would match nothing
                // once the rows are archived.
                db.delete("embeddings", "memory_id = ?", arrayOf(mid))
            }
        }
        db.update("memories", ContentValues().apply {
            put("status", "archived"); put("updated_at", nowIso())
        }, where, args)
    }

    private fun recordDeletionTx(
        db: SQLiteDatabase, recordType: String, recordId: String, createdAt: String? = null
    ) {
        db.execSQL(
            "INSERT OR REPLACE INTO deleted_ids (record_type, record_id, deleted_at, created_at) " +
                "VALUES (?, ?, ?, ?)",
            arrayOf(recordType, recordId, nowIso(), createdAt)
        )
    }

    /** A fresh canonical associative id proven free of both a live row and a
     *  tombstone — a transactional reservation so an already-issued id can never
     *  be minted again. */
    private fun reserveNewMemoryIdTx(db: SQLiteDatabase): String {
        while (true) {
            val id = MemoryId.generate(MemoryId.Type.ASSOCIATIVE)
            if (!rowExists(db, "memories", "memory_id", id) && !isMemoryTombstonedTx(db, id)) return id
        }
    }

    /** Persist one merge-import identity conflict (MemoryIdImport case 4/5) as
     *  structured data for a future resolution UI; returns its conflict id. The
     *  incoming record is stored verbatim so the UI can show and, if chosen,
     *  re-import it. No user-facing text is produced here. */
    private fun storeImportConflictTx(
        db: SQLiteDatabase, kind: String, existingMemoryId: String, incoming: MemoryRecord
    ): String {
        val conflictId = "ic-" + UUID.randomUUID()
        db.insert("import_conflicts", null, ContentValues().apply {
            put("conflict_id", conflictId)
            put("kind", kind)
            put("existing_memory_id", existingMemoryId)
            put("incoming_memory_id", incoming.memoryId)
            put("incoming_json", MemorySeedCodec.encodeSingleMemory(incoming))
            put("created_at", nowIso())
        })
        return conflictId
    }

    /** The unresolved merge-import identity conflicts (cases 4/5), oldest first.
     *  Structured only — a future UI enumerates these to offer the user a choice.
     *  [importConflictIncoming] reconstructs the imported record for one of them. */
    fun importConflicts(): List<ImportConflict> {
        val out = ArrayList<ImportConflict>()
        readableDatabase.query(
            "import_conflicts",
            arrayOf("conflict_id", "kind", "existing_memory_id", "incoming_memory_id"),
            null, null, null, null, "created_at ASC"
        ).use {
            while (it.moveToNext()) {
                out.add(ImportConflict(it.getString(0), it.getString(1), it.getString(2), it.getString(3)))
            }
        }
        return out
    }

    /** The imported memory captured for one stored conflict, or null if unknown. */
    fun importConflictIncoming(conflictId: String): MemoryRecord? {
        readableDatabase.query(
            "import_conflicts", arrayOf("incoming_json"), "conflict_id = ?", arrayOf(conflictId),
            null, null, null
        ).use {
            if (it.moveToFirst()) return MemorySeedCodec.decodeSingleMemory(it.getString(0))
        }
        return null
    }

    /** True when [memoryId] is tombstoned — an id that was issued to a memory
     *  and later deleted. A NEW memory must never reclaim one (ids are never
     *  reused); only a restore of the same record may, decided by created_at. */
    private fun isMemoryTombstonedTx(db: SQLiteDatabase, memoryId: String): Boolean {
        db.rawQuery(
            "SELECT 1 FROM deleted_ids WHERE record_type = 'memory' AND record_id = ?",
            arrayOf(memoryId)
        ).use { return it.moveToFirst() }
    }

    /** What the store already knows about an associative memory [memoryId] — a
     *  live row (with its birth timestamp), a tombstone (with the deleted
     *  record's birth timestamp, possibly unknown), or nothing. Drives the
     *  import/restore collision decision ([MemoryIdImport.classify]). */
    private fun existingMemoryIdentityTx(
        db: SQLiteDatabase, memoryId: String
    ): MemoryIdImport.Existing {
        db.query("memories", null, "memory_id = ?", arrayOf(memoryId), null, null, null).use {
            if (it.moveToFirst()) {
                val rec = readFullMemory(db, it)
                return MemoryIdImport.Existing.Live(rec.createdAt, MemoryIdImport.substanceOf(rec))
            }
        }
        db.rawQuery(
            "SELECT created_at FROM deleted_ids WHERE record_type = 'memory' AND record_id = ?",
            arrayOf(memoryId)
        ).use {
            if (it.moveToFirst()) return MemoryIdImport.Existing.Tombstoned(it.getString(0))
        }
        return MemoryIdImport.Existing.None
    }

    /* ---------------------------------------------------------------------- */
    /* Companion & Roleplay Backup (companion-roleplay-backup-plan.md)         */
    /* ---------------------------------------------------------------------- */

    /** True when any §2.4 roleplay-structure row exists — drives the restore's
     *  replace-confirmation (§6.2). */
    fun hasAnyRoleplayStructure(): Boolean {
        val db = readableDatabase
        for (table in ROLEPLAY_BACKUP_TABLES) {
            db.rawQuery("SELECT 1 FROM $table LIMIT 1", emptyArray<String>()).use {
                if (it.moveToFirst()) return true
            }
        }
        return false
    }

    /**
     * Every §2.4 row as a column -> value map, exactly as stored (all
     * columns). rp_tag_links rows whose target is a memory are excluded
     * (memories are not in this backup; §2.4). The restore side maps these
     * rows onto whatever the current schema is (§3), which is why the shape
     * is a plain map and never a raw database copy.
     */
    fun exportRoleplayTables(): LinkedHashMap<String, List<Map<String, Any?>>> {
        val db = readableDatabase
        val out = LinkedHashMap<String, List<Map<String, Any?>>>()
        for (table in ROLEPLAY_BACKUP_TABLES) {
            val rows = ArrayList<Map<String, Any?>>()
            val sql = if (table == "rp_tag_links") {
                "SELECT * FROM rp_tag_links WHERE target_type != 'memory'"
            } else {
                "SELECT * FROM $table"
            }
            db.rawQuery(sql, emptyArray<String>()).use { c ->
                while (c.moveToNext()) {
                    val row = LinkedHashMap<String, Any?>()
                    for (i in 0 until c.columnCount) {
                        row[c.getColumnName(i)] = when (c.getType(i)) {
                            Cursor.FIELD_TYPE_NULL -> null
                            Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                            Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
                            Cursor.FIELD_TYPE_BLOB ->
                                // No §2.4 table defines a BLOB column. Failing
                                // loudly beats silently dropping a value the
                                // user expects the backup to carry.
                                throw IllegalStateException(
                                    "unsupported blob column in $table"
                                )
                            else -> c.getString(i)
                        }
                    }
                    rows.add(row)
                }
            }
            out[table] = rows
        }
        return out
    }

    /** Exact logical rows for the independently selectable Memories and Model
     * Rules portable categories. Derived/temporary tables are intentionally
     * outside these user-data snapshots. */
    fun exportPortableRows(group: MemoryPortableGroup): MemoryPortableRows =
        MemoryPortableRowFormat.read(readableDatabase, group)

    /** One consistent snapshot for the shared portable-restore participant. */
    fun exportSharedRestoreRows(): MemorySharedRestoreRows {
        val db = readableDatabase
        db.beginTransaction()
        return try {
            val rows = MemorySharedRestoreRowFormat.read(db)
            db.setTransactionSuccessful()
            rows
        } finally {
            db.endTransaction()
        }
    }

    /** Category-scoped exact replacement below the outer restore journal.
     * This never clears Companion/Roleplay rows while restoring Memories, and
     * never clears Memories while restoring Model Rules. */
    fun replacePortableRows(group: MemoryPortableGroup, rows: MemoryPortableRows): Boolean =
        MemoryPortableRowFormat.replace(writableDatabase, group, rows)

    /**
     * The only physical write used by unified portable restore. Apply and
     * rollback both pass their exact staged row set through this same
     * SQLCipher transaction and foreign-key validation boundary.
     */
    fun replaceSharedRestoreRows(
        rows: MemorySharedRestoreRows,
        affectedTables: Set<String>,
        reject: ((String) -> Unit)? = null
    ): Boolean = MemorySharedRestoreRowFormat.replace(writableDatabase, rows, affectedTables, reject)

    /**
     * The §6.3 step-2 replace: delete the existing §2.4 record sets, insert
     * [tables]' rows, apply the §6.4 resolution rules, write the restore
     * token into meta, run [beforeCommit] (the caller's staged app-settings
     * apply), and only then commit — all one transaction with foreign-key
     * enforcement deferred to commit. Any exception (including one thrown by
     * [beforeCommit]) rolls the whole database change back automatically.
     *
     * Memories are never deleted or modified here beyond the §6.4 rules:
     * join rows and mirror/context ids that no longer resolve are removed or
     * cleared; everything that resolves is kept.
     */
    fun replaceRoleplayTables(
        tables: Map<String, List<Map<String, Any?>>>,
        restoreToken: String,
        beforeCommit: () -> Unit
    ) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            // FK checks deferred to commit (§6.3.2): the replace order stays
            // simple and the backup's internal references are verified in one
            // shot when the transaction commits.
            db.execSQL("PRAGMA defer_foreign_keys = ON")

            // Existing tag -> memory links survive the replace when their tag
            // id does (§6.4). Deleting rp_tags cascades every link, so capture
            // them first and re-add the survivors after the insert.
            val memoryTagLinks = ArrayList<Pair<String, String>>()
            db.rawQuery(
                "SELECT tag_id, target_id FROM rp_tag_links WHERE target_type = 'memory'",
                emptyArray<String>()
            ).use {
                while (it.moveToNext()) memoryTagLinks.add(it.getString(0) to it.getString(1))
            }

            for (table in ROLEPLAY_BACKUP_TABLES.asReversed()) {
                db.delete(table, null, null)
            }

            for (table in ROLEPLAY_BACKUP_TABLES) {
                val liveColumns = tableColumns(db, table)
                for (row in tables[table].orEmpty()) {
                    val values = ContentValues()
                    for ((column, value) in row) {
                        // A field the current schema no longer has is dropped;
                        // a column the backup predates takes the schema default
                        // (§3: restore maps fields to the current schema).
                        if (column !in liveColumns) continue
                        when (value) {
                            null -> values.putNull(column)
                            is Long -> values.put(column, value)
                            is Int -> values.put(column, value.toLong())
                            is Double -> values.put(column, value)
                            is Boolean -> values.put(column, if (value) 1L else 0L)
                            else -> values.put(column, value.toString())
                        }
                    }
                    if (values.size() == 0) {
                        throw IllegalStateException("row for $table has no usable columns")
                    }
                    db.insertOrThrow(table, null, values)
                }
            }

            for ((tagId, targetId) in memoryTagLinks) {
                db.execSQL(
                    "INSERT OR IGNORE INTO rp_tag_links (tag_id, target_type, target_id) " +
                        "SELECT ?, 'memory', ? WHERE EXISTS (SELECT 1 FROM rp_tags WHERE tag_id = ?)",
                    arrayOf(tagId, targetId, tagId)
                )
            }

            // §6.4: a link that resolves after restore is kept; a link that no
            // longer resolves is removed. The memory rows themselves are
            // untouched. project links/mirrors are not re-checked — projects
            // are outside this backup and were not replaced.
            db.execSQL("DELETE FROM memory_readers WHERE companion_id NOT IN (SELECT companion_id FROM companions)")
            db.execSQL("DELETE FROM memory_companions WHERE companion_id NOT IN (SELECT companion_id FROM companions)")
            db.execSQL("DELETE FROM memory_worlds WHERE world_id NOT IN (SELECT world_id FROM worlds)")
            db.execSQL("DELETE FROM memory_campaigns WHERE campaign_id NOT IN (SELECT campaign_id FROM campaigns)")
            db.execSQL("DELETE FROM memory_roleplay_characters WHERE roleplay_character_id NOT IN (SELECT roleplay_character_id FROM roleplay_characters)")

            // Primary-target mirror columns are display-only (join tables are
            // the source of truth): cleared when the target is gone.
            db.execSQL("UPDATE memories SET world_id = NULL WHERE world_id IS NOT NULL AND world_id NOT IN (SELECT world_id FROM worlds)")
            db.execSQL("UPDATE memories SET campaign_id = NULL WHERE campaign_id IS NOT NULL AND campaign_id NOT IN (SELECT campaign_id FROM campaigns)")
            db.execSQL("UPDATE memories SET roleplay_character_id = NULL WHERE roleplay_character_id IS NOT NULL AND roleplay_character_id NOT IN (SELECT roleplay_character_id FROM roleplay_characters)")

            // Legacy transcript context ids (rows still waiting for the
            // Stage 6A migration) are nullable context; content untouched.
            if (tableExists(db, "transcripts")) {
                db.execSQL("UPDATE transcripts SET companion_id = NULL WHERE companion_id IS NOT NULL AND companion_id NOT IN (SELECT companion_id FROM companions)")
                db.execSQL("UPDATE transcripts SET world_id = NULL WHERE world_id IS NOT NULL AND world_id NOT IN (SELECT world_id FROM worlds)")
                db.execSQL("UPDATE transcripts SET roleplay_character_id = NULL WHERE roleplay_character_id IS NOT NULL AND roleplay_character_id NOT IN (SELECT roleplay_character_id FROM roleplay_characters)")
                db.execSQL("UPDATE transcripts SET user_persona_id = NULL WHERE user_persona_id IS NOT NULL AND user_persona_id NOT IN (SELECT persona_id FROM user_personas)")
            }

            // Active selections: kept when they resolve, cleared otherwise.
            db.execSQL("UPDATE app_state SET active_companion_id = NULL WHERE active_companion_id IS NOT NULL AND active_companion_id NOT IN (SELECT companion_id FROM companions)")
            db.execSQL("UPDATE app_state SET active_world_id = NULL WHERE active_world_id IS NOT NULL AND active_world_id NOT IN (SELECT world_id FROM worlds)")
            db.execSQL("UPDATE app_state SET active_roleplay_character_id = NULL WHERE active_roleplay_character_id IS NOT NULL AND active_roleplay_character_id NOT IN (SELECT roleplay_character_id FROM roleplay_characters)")
            db.execSQL("UPDATE app_state SET active_user_persona_id = NULL WHERE active_user_persona_id IS NOT NULL AND active_user_persona_id NOT IN (SELECT persona_id FROM user_personas)")

            // The crash pivot: durable exactly when this transaction commits.
            db.execSQL(
                "INSERT INTO meta (key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                arrayOf(META_COMPANION_RESTORE_TOKEN, restoreToken)
            )

            beforeCommit()
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun tableColumns(db: SQLiteDatabase, table: String): HashSet<String> {
        val out = HashSet<String>()
        db.rawQuery("PRAGMA table_info($table)", emptyArray<String>()).use {
            val nameIdx = it.getColumnIndexOrThrow("name")
            while (it.moveToNext()) out.add(it.getString(nameIdx))
        }
        return out
    }
}

private fun Cursor.getStringOrNull(column: String): String? {
    val idx = getColumnIndexOrThrow(column)
    return if (isNull(idx)) null else getString(idx)
}

private fun Cursor.getIntOrNull(column: String): Int? {
    val idx = getColumnIndexOrThrow(column)
    return if (isNull(idx)) null else getInt(idx)
}
