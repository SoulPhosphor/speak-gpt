/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0 (the "License");
 *************************************************************************/

package org.teslasoft.assistant.preferences.backup.portable

import org.teslasoft.assistant.preferences.memory.MemoryPortableGroup
import org.teslasoft.assistant.preferences.memory.MemoryPortableRowFormat
import org.teslasoft.assistant.preferences.memory.MemoryPortableRows
import org.teslasoft.assistant.preferences.memory.MemoryTypeMigration

data class MemoryReferenceIds(
    val companions: Set<String> = emptySet(),
    val worlds: Set<String> = emptySet(),
    val campaigns: Set<String> = emptySet(),
    val roleplayCharacters: Set<String> = emptySet(),
    val userPersonas: Set<String> = emptySet(),
    val roleplayTags: Set<String> = emptySet()
)

object MemoryCategoryPlanner {
    /** Settings tables whose absent row means "use the defaults", so a merge
     *  must not fill them from the backup (memory plan Phase 2). */
    private val currentOnlyOnMerge = setOf("memory_handling_preferences")

    data class Conflict(val table: String, val identity: String)
    data class Report(val conflicts: List<Conflict>, val clearedReferences: Int)

    sealed class Result {
        data class Ready(val rows: MemoryPortableRows, val report: Report) : Result()
        data object Invalid : Result()
    }

    fun plan(
        group: MemoryPortableGroup,
        current: MemoryPortableRows,
        backup: MemoryPortableRows,
        mode: PortableRestoreMode,
        references: MemoryReferenceIds = MemoryReferenceIds()
    ): Result {
        if (!MemoryPortableRowFormat.valid(group, current) ||
            !MemoryPortableRowFormat.valid(group, backup)
        ) return Result.Invalid
        val conflicts = ArrayList<Conflict>()
        val tables = LinkedHashMap<String, List<Map<String, Any?>>>()
        for (spec in MemoryPortableRowFormat.specs(group)) {
            val currentRows = current.tables.getValue(spec.table)
            val backupRows = backup.tables.getValue(spec.table)
            val normalized: (Map<String, Any?>) -> Map<String, Any?> = { row ->
                if (spec.table == "change_log") row - "id" else row
            }
            if (mode == PortableRestoreMode.REPLACE) {
                tables[spec.table] = backupRows.map { LinkedHashMap(it) }
                continue
            }
            // A merge keeps the user's current preferences exactly, including
            // having none saved (the defaults): a backup's row is never added.
            if (spec.table in currentOnlyOnMerge) {
                tables[spec.table] = currentRows.map { LinkedHashMap(it) }
                continue
            }
            val currentById = currentRows.associateBy { MemoryPortableRowFormat.identity(spec, it)!! }
            val result = currentRows.map { LinkedHashMap(it) }.toMutableList()
            for (row in backupRows) {
                val id = MemoryPortableRowFormat.identity(spec, row)!!
                val existing = currentById[id]
                if (existing == null) result.add(LinkedHashMap(row))
                else if (normalized(existing) != normalized(row)) {
                    conflicts.add(Conflict(spec.table, id))
                }
            }
            tables[spec.table] = result
        }
        var cleared = 0
        if (group == MemoryPortableGroup.MEMORIES) {
            tables["memory_types"] = withBuiltInTypes(
                tables.getValue("memory_types"), current.tables.getValue("memory_types")
            )
            // A draft and all its child rows are one user-owned review. A
            // merge must never append backup decisions into a live review.
            val currentReviews=ids(current.tables,"pending_memory_reviews","pending_id")
            if(mode == PortableRestoreMode.MERGE) {
                for(table in listOf("pending_review_members","pending_review_exclusions")) {
                    tables[table]=current.tables.getValue(table).filter { it["pending_id"] in currentReviews } +
                        backup.tables.getValue(table).filter { it["pending_id"] !in currentReviews }
                }
            }
            val pendingIds=tables.getValue("memories").filter { it["status"] == "draft" }.mapNotNull { it["memory_id"] as? String }.toSet()
            val parents=tables.getValue("pending_memory_reviews")
            tables["pending_memory_reviews"]=parents.filter { it["pending_id"] in pendingIds }
            cleared += parents.size-tables.getValue("pending_memory_reviews").size
            val reviewIds=ids(tables,"pending_memory_reviews","pending_id")
            for(table in listOf("pending_review_members","pending_review_exclusions")) {
                val before=tables.getValue(table)
                tables[table]=before.filter { it["pending_id"] in reviewIds }
                cleared += before.size-tables.getValue(table).size
            }
            val memoryIds = ids(tables, "memories", "memory_id")
            val entityIds = ids(tables, "entities", "entity_id")
            val projectIds = ids(tables, "projects", "project_id")
            val typeIds = ids(tables, "memory_types", "type_id")
            tables["memories"] = tables.getValue("memories").map { row -> LinkedHashMap(row).apply {
                clearMissing("type_id", typeIds) { cleared++ }
                clearMissing("world_id", references.worlds) { cleared++ }
                clearMissing("roleplay_character_id", references.roleplayCharacters) { cleared++ }
                clearMissing("campaign_id", references.campaigns) { cleared++ }
                clearMissing("project_id", projectIds) { cleared++ }
                clearMissing("supersedes", memoryIds) { cleared++ }
            } }
            cleared += filterJoin(tables, "memory_companions", "memory_id", memoryIds, "companion_id", references.companions)
            cleared += filterJoin(tables, "memory_readers", "memory_id", memoryIds, "companion_id", references.companions)
            cleared += filterJoin(tables, "memory_entities", "memory_id", memoryIds, "entity_id", entityIds)
            cleared += filterJoin(tables, "memory_worlds", "memory_id", memoryIds, "world_id", references.worlds)
            cleared += filterJoin(tables, "memory_campaigns", "memory_id", memoryIds, "campaign_id", references.campaigns)
            cleared += filterJoin(tables, "memory_roleplay_characters", "memory_id", memoryIds, "roleplay_character_id", references.roleplayCharacters)
            cleared += filterJoin(tables, "memory_projects", "memory_id", memoryIds, "project_id", projectIds)
            for (table in listOf("change_log", "memory_possible_match_hints", "memory_sources")) {
                val keys = if (table == "memory_possible_match_hints") {
                    listOf("draft_memory_id", "existing_memory_id")
                } else listOf("memory_id")
                val before = tables.getValue(table)
                tables[table] = before.filter { row -> keys.all { (row[it] as? String) in memoryIds } }
                cleared += before.size - tables.getValue(table).size
            }
            val supersessions = tables.getValue("memory_supersessions")
            tables["memory_supersessions"] = supersessions.filter { row ->
                (row["new_memory_id"] as? String) in memoryIds &&
                    (row["old_memory_id"] as? String) in memoryIds
            }
            cleared += supersessions.size - tables.getValue("memory_supersessions").size
            // Only an older backup carries transcripts and scan bookmarks;
            // they wait for the scanner migration to map them onto the
            // restored chats, then their text is deleted. A chat that already
            // has current scan progress keeps it.
            val progressChats = tables.getValue("scan_chat_progress")
                .mapNotNullTo(HashSet()) { it["chat_id"] as? String }
            for (legacy in MemoryPortableRowFormat.legacyTables) {
                val rows = backup.tables[legacy].orEmpty()
                    .filter { (it["chat_id"] as? String) !in progressChats }
                    .map { LinkedHashMap(it) }
                if (rows.isNotEmpty()) tables[legacy] = rows
            }
            tables["transcripts"]?.let { legacy -> tables["transcripts"] = legacy.map { row -> LinkedHashMap(row).apply {
                clearMissing("companion_id", references.companions) { cleared++ }
                clearMissing("world_id", references.worlds) { cleared++ }
                clearMissing("roleplay_character_id", references.roleplayCharacters) { cleared++ }
                clearMissing("user_persona_id", references.userPersonas) { cleared++ }
                clearMissing("project_id", projectIds) { cleared++ }
            } } }
            val tagLinks = tables.getValue("rp_tag_links")
            tables["rp_tag_links"] = tagLinks.filter { row ->
                (row["tag_id"] as? String) in references.roleplayTags &&
                    (row["target_id"] as? String) in memoryIds
            }
            cleared += tagLinks.size - tables.getValue("rp_tag_links").size
        } else {
            val rules = ids(tables, "model_rules", "rule_id")
            val tags = ids(tables, "model_rule_tags", "tag_id")
            val links = tables.getValue("model_rule_tag_links")
            tables["model_rule_tag_links"] = links.filter { row ->
                (row["rule_id"] as? String) in rules && (row["tag_id"] as? String) in tags
            }
            cleared += links.size - tables.getValue("model_rule_tag_links").size
        }
        val result = MemoryPortableRows(tables)
        if (!MemoryPortableRowFormat.valid(group, result)) return Result.Invalid
        return Result.Ready(result, Report(conflicts, cleared))
    }

    /**
     * The built-in Inside Joke Type is always in the restored set. Users cannot
     * remove Types (owner decision, November 10 2026), so a backup without it
     * was made before it existed; replacing with that backup must not delete
     * the Type the memory editor offers. The current store's own row is kept
     * when there is one.
     */
    /** Fixed so that planning the same restore twice gives the same rows. */
    private const val BUILT_IN_TYPE_CREATED_AT = "2026-11-10T00:00:00Z"

    private fun withBuiltInTypes(
        planned: List<Map<String, Any?>>,
        current: List<Map<String, Any?>>
    ): List<Map<String, Any?>> {
        val id = MemoryTypeMigration.INSIDE_JOKE_TYPE_ID
        if (planned.any { it["type_id"] == id }) return planned
        val row = current.firstOrNull { it["type_id"] == id }?.let { LinkedHashMap(it) }
            ?: linkedMapOf<String, Any?>(
                "type_id" to id,
                "name" to MemoryTypeMigration.STARTER_TYPES.first { it.typeId == id }.name,
                "created_at" to BUILT_IN_TYPE_CREATED_AT
            )
        return planned + row
    }

    private fun ids(
        tables: Map<String, List<Map<String, Any?>>>, table: String, column: String
    ): Set<String> = tables.getValue(table).mapNotNull { it[column] as? String }.toSet()

    private fun filterJoin(
        tables: MutableMap<String, List<Map<String, Any?>>>,
        table: String,
        leftColumn: String,
        left: Set<String>,
        rightColumn: String,
        right: Set<String>
    ): Int {
        val before = tables.getValue(table)
        tables[table] = before.filter { row ->
            (row[leftColumn] as? String) in left && (row[rightColumn] as? String) in right
        }
        return before.size - tables.getValue(table).size
    }

    private fun MutableMap<String, Any?>.clearMissing(
        column: String, valid: Set<String>, cleared: () -> Unit
    ) {
        val id = this[column] as? String
        if (!id.isNullOrBlank() && id !in valid) {
            this[column] = null
            cleared()
        }
    }
}
