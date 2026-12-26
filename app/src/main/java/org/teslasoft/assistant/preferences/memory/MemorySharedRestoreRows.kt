/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0 (the "License");
 *************************************************************************/

package org.teslasoft.assistant.preferences.memory

import android.content.ContentValues
import android.database.Cursor
import java.util.Base64
import net.zetetic.database.sqlcipher.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject

/**
 * Exact row snapshot for every portable table in companion_memory.db plus the
 * device-local rows that a portable identity or memory replacement can alter.
 * BLOB values are encoded explicitly so rollback staging remains lossless.
 */
data class MemorySharedRestoreRows(
    val tables: Map<String, List<Map<String, Any?>>>
)

data class MemorySharedRestoreBlob(val base64: String)

object MemorySharedRestoreRowFormat {
    data class Spec(val table: String, val keys: List<String>)

    /** Parents precede children. Deletion uses the reverse order. */
    val specs = listOf(
        Spec("app_state", listOf("id")),
        Spec("owner_profile", listOf("id")),
        Spec("companions", listOf("companion_id")),
        Spec("companion_name_history", listOf("companion_id", "name", "effective_from")),
        Spec("user_personas", listOf("persona_id")),
        Spec("roleplay_characters", listOf("roleplay_character_id")),
        Spec("worlds", listOf("world_id")),
        Spec("campaigns", listOf("campaign_id")),
        Spec("party_members", listOf("party_member_id")),
        Spec("campaign_party_members", listOf("campaign_id", "party_member_id")),
        Spec("card_entries", listOf("entry_id")),
        Spec("rp_tags", listOf("tag_id")),
        Spec("entities", listOf("entity_id")),
        Spec("projects", listOf("project_id")),
        Spec("memory_types", listOf("type_id")),
        Spec("memories", listOf("memory_id")),
        Spec("memory_companions", listOf("memory_id", "companion_id")),
        Spec("memory_readers", listOf("memory_id", "companion_id")),
        Spec("memory_entities", listOf("memory_id", "entity_id")),
        Spec("memory_worlds", listOf("memory_id", "world_id")),
        Spec("memory_campaigns", listOf("memory_id", "campaign_id")),
        Spec("memory_roleplay_characters", listOf("memory_id", "roleplay_character_id")),
        Spec("memory_projects", listOf("memory_id", "project_id")),
        Spec("memory_supersessions", listOf("new_memory_id", "old_memory_id")),
        Spec("memory_possible_match_hints", listOf("draft_memory_id", "existing_memory_id")),
        Spec("memory_sources", listOf("source_id")),
        Spec("pending_memory_reviews", listOf("pending_id")),
        Spec("pending_review_members", listOf("pending_id", "member_id")),
        Spec("pending_review_exclusions", listOf("pending_id", "member_id")),
        Spec("pending_review_pickers", listOf("session_id")),
        Spec("change_log", listOf("memory_id", "at", "actor", "action")),
        Spec("modes", listOf("mode_id")),
        Spec("directives", listOf("directive_id")),
        Spec("archivist_settings", listOf("id")),
        Spec("memory_handling_preferences", listOf("id")),
        Spec("proposals", listOf("proposal_id")),
        Spec("scan_chat_progress", listOf("chat_id")),
        Spec("rp_tag_links", listOf("tag_id", "target_type", "target_id")),
        Spec("model_rules", listOf("rule_id")),
        Spec("model_rule_tags", listOf("tag_id")),
        Spec("model_rule_tag_links", listOf("rule_id", "tag_id")),
        Spec("rule_books", listOf("book_id")),
        Spec("rule_book_members", listOf("book_id", "rule_id")),
        Spec("generated_pending_drafts", listOf("memory_id")),
        Spec("embeddings", listOf("memory_id", "embedding_model")),
        Spec("deleted_ids", listOf("record_type", "record_id")),
        Spec("import_conflicts", listOf("conflict_id")),
        Spec("injection_cooldowns", listOf("chat_id", "source_type", "entry_id"))
    )

    val tableNames: Set<String> = specs.mapTo(LinkedHashSet(), Spec::table)

    val identityTables: Set<String> = linkedSetOf(
        "companions", "companion_name_history", "user_personas",
        "roleplay_characters", "worlds", "campaigns", "party_members",
        "campaign_party_members", "card_entries", "rp_tags", "rp_tag_links"
    )

    val memoryTables: Set<String> = MemoryPortableRowFormat.memorySpecs
        .mapTo(LinkedHashSet(), MemoryPortableRowFormat.Spec::table)

    val modelRuleTables: Set<String> = MemoryPortableRowFormat.modelRuleSpecs
        .mapTo(LinkedHashSet(), MemoryPortableRowFormat.Spec::table)

    val memoryAuxiliaryTables: Set<String> = linkedSetOf(
        "generated_pending_drafts", "embeddings", "import_conflicts", "injection_cooldowns", "pending_review_pickers"
    )

    fun empty(): MemorySharedRestoreRows = MemorySharedRestoreRows(
        specs.associateTo(LinkedHashMap()) { spec ->
            spec.table to if (spec.table == "app_state") {
                listOf(linkedMapOf<String, Any?>("id" to 1L))
            } else emptyList()
        }
    )

    fun read(db: SQLiteDatabase): MemorySharedRestoreRows {
        val out = LinkedHashMap<String, List<Map<String, Any?>>>()
        for (spec in specs) {
            val rows = ArrayList<Map<String, Any?>>()
            db.query(
                spec.table, null, null, null, null, null,
                spec.keys.joinToString(", ")
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val row = LinkedHashMap<String, Any?>()
                    repeat(cursor.columnCount) { index ->
                        row[cursor.getColumnName(index)] = when (cursor.getType(index)) {
                            Cursor.FIELD_TYPE_NULL -> null
                            Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(index)
                            Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(index)
                            Cursor.FIELD_TYPE_STRING -> cursor.getString(index)
                            Cursor.FIELD_TYPE_BLOB -> MemorySharedRestoreBlob(
                                Base64.getEncoder().encodeToString(cursor.getBlob(index))
                            )
                            else -> throw IllegalStateException("unsupported shared restore column")
                        }
                    }
                    rows.add(row)
                }
            }
            out[spec.table] = rows
        }
        return MemorySharedRestoreRows(out)
    }

    fun valid(data: MemorySharedRestoreRows): Boolean = invalidReason(data) == null

    /** Why [data] is not a valid row set, naming only tables, key columns and
     * value types; null when it is valid. Restore diagnostics only. */
    fun invalidReason(data: MemorySharedRestoreRows): String? {
        if (data.tables.keys - MemoryPortableRowFormat.legacyTables != tableNames) {
            return "table set differs from this app's tables"
        }
        for (spec in specs) {
            val seen = HashSet<String>()
            for (row in data.tables[spec.table].orEmpty()) {
                if (spec.table == "memories" && row["important_date"] != null &&
                    runCatching { MemoryDate.decode(row["important_date"] as String) }.isFailure)
                    return "table memories: invalid important date"
                val identity = identity(spec, row)
                    ?: return "table ${spec.table}: a row has a blank key (${spec.keys.joinToString(",")})"
                if (!seen.add(identity)) {
                    return "table ${spec.table}: two rows share one key (${spec.keys.joinToString(",")})"
                }
                row.entries.firstOrNull { (_, value) ->
                    value !is String && value !is Long && value !is Int &&
                        value !is Double && value !is Boolean &&
                        value !is MemorySharedRestoreBlob && value != null
                }?.let { (column, value) ->
                    return "table ${spec.table} column $column: unsupported value type " +
                        value!!.javaClass.simpleName
                }
            }
        }
        return null
    }

    fun toJson(data: MemorySharedRestoreRows): String {
        require(valid(data))
        return JSONObject()
            .put("version", 1)
            .put("tables", JSONObject().apply {
                val legacy = MemoryPortableRowFormat.legacyTables.filter { data.tables[it].orEmpty().isNotEmpty() }
                (specs.map { it.table } + legacy).forEach { table ->
                    put(table, JSONArray().apply {
                        data.tables.getValue(table).forEach { row ->
                            put(JSONObject().apply {
                                row.forEach { (key, value) ->
                                    put(key, when (value) {
                                        null -> JSONObject.NULL
                                        is MemorySharedRestoreBlob -> JSONObject()
                                            .put("value_type", "blob")
                                            .put("base64", value.base64)
                                        else -> value
                                    })
                                }
                            })
                        }
                    })
                }
            })
            .toString()
    }

    /** [reject], when given, receives a non-content reason for a null result. */
    fun parse(text: String, reject: ((String) -> Unit)? = null): MemorySharedRestoreRows? {
        return try {
            val root = JSONObject(text)
            if (root.optInt("version", -1) != 1) {
                reject?.invoke("staged rows have an unsupported version")
                return null
            }
            val tablesJson = root.getJSONObject("tables")
            // Rows staged by a build before a later table existed carry no
            // entry for it; they read as holding none of its rows.
            // Rows staged before Stage 6A may also name the legacy transcript
            // tables; those are read below for the scanner migration only.
            val stagedTables = tablesJson.keys().asSequence().toSet() -
                MemoryPortableRowFormat.legacyTables +
                (MemoryPortableRowFormat.tablesAddedLater + "pending_review_pickers").filter { it in tableNames }
            if (stagedTables != tableNames) {
                reject?.invoke("staged rows have a different table set")
                return null
            }
            val tables = LinkedHashMap<String, List<Map<String, Any?>>>()
            for (spec in specs) {
                if (!tablesJson.has(spec.table)) {
                    tables[spec.table] = emptyList()
                    continue
                }
                val array = tablesJson.getJSONArray(spec.table)
                val rows = ArrayList<Map<String, Any?>>(array.length())
                repeat(array.length()) { index ->
                    val item = array.getJSONObject(index)
                    val row = LinkedHashMap<String, Any?>()
                    item.keys().forEach { key ->
                        row[key] = when (val value = item.get(key)) {
                            JSONObject.NULL -> null
                            is Int -> value.toLong()
                            is String, is Long, is Double, is Boolean -> value
                            is JSONObject -> {
                                if (value.optString("value_type") != "blob" ||
                                    !value.has("base64") || value.length() != 2
                                ) {
                                    reject?.invoke("table ${spec.table} column $key: malformed blob value")
                                    return null
                                }
                                val encoded = value.getString("base64")
                                try {
                                    Base64.getDecoder().decode(encoded)
                                } catch (_: IllegalArgumentException) {
                                    reject?.invoke("table ${spec.table} column $key: malformed blob value")
                                    return null
                                }
                                MemorySharedRestoreBlob(encoded)
                            }
                            else -> {
                                reject?.invoke(
                                    "table ${spec.table} column $key: unsupported JSON value type " +
                                        value.javaClass.simpleName
                                )
                                return null
                            }
                        }
                    }
                    rows.add(row)
                }
                tables[spec.table] = rows
            }
            for (legacy in MemoryPortableRowFormat.legacyTables) {
                val array = tablesJson.optJSONArray(legacy) ?: continue
                val rows = ArrayList<Map<String, Any?>>(array.length())
                repeat(array.length()) { index ->
                    val item = array.getJSONObject(index)
                    val row = LinkedHashMap<String, Any?>()
                    item.keys().forEach { key ->
                        row[key] = when (val value = item.get(key)) {
                            JSONObject.NULL -> null
                            is Int -> value.toLong()
                            is String, is Long, is Double, is Boolean -> value
                            else -> null
                        }
                    }
                    rows.add(row)
                }
                if (rows.isNotEmpty()) tables[legacy] = rows
            }
            val parsed = MemorySharedRestoreRows(tables)
            invalidReason(parsed)?.let {
                reject?.invoke(it)
                return null
            }
            parsed
        } catch (e: Exception) {
            reject?.invoke("unexpected_error: ${e.javaClass.simpleName}")
            null
        }
    }

    /**
     * Replaces all affected rows under one SQLCipher transaction. Tombstones
     * are deliberately narrower: only memory/entity/project rows are replaced;
     * tombstones owned by every other record type remain untouched.
     */
    fun replace(
        db: SQLiteDatabase,
        data: MemorySharedRestoreRows,
        affectedTables: Set<String>,
        reject: ((String) -> Unit)? = null
    ): Boolean {
        invalidReason(data)?.let {
            reject?.invoke(it)
            return false
        }
        if (affectedTables.isEmpty() || affectedTables.any { it !in tableNames }) {
            reject?.invoke("affected table set is empty or unknown")
            return false
        }
        // The table being written when a write fails, for diagnostics only.
        var stage = "delete"
        var currentTable = ""
        db.beginTransaction()
        val committed = try {
            db.execSQL("PRAGMA defer_foreign_keys = ON")
            for (spec in specs.asReversed()) {
                if (spec.table !in affectedTables || spec.table == "deleted_ids") continue
                currentTable = spec.table
                db.delete(spec.table, null, null)
            }
            currentTable = "deleted_ids"
            if ("deleted_ids" in affectedTables) {
                db.delete(
                    "deleted_ids",
                    "record_type IN ('memory','entity','project')",
                    null
                )
            }
            for (spec in specs) {
                if (spec.table !in affectedTables) continue
                val rows = if (spec.table == "deleted_ids") {
                    data.tables.getValue(spec.table).filter {
                        (it["record_type"] as? String) in MEMORY_TOMBSTONE_TYPES
                    }
                } else data.tables.getValue(spec.table)
                stage = "insert"
                currentTable = spec.table
                val liveColumns = columns(db, spec.table)
                for (row in rows) insert(db, spec.table, liveColumns, row)
            }
            if ("model_rules" in affectedTables) RuleBooks.clearLegacyDrafts(db)
            if ("scan_chat_progress" in affectedTables) {
                stage = "insert"
                currentTable = "transcripts"
                MemoryPortableRowFormat.stageLegacyScanRows(
                    db, MemoryPortableRows(data.tables.filterKeys { it in MemoryPortableRowFormat.legacyTables })
                )
                currentTable = "scan_ranges"
                MemoryPortableRowFormat.endScansAfterRestore(db)
            }
            stage = "foreign key check"
            currentTable = ""
            db.rawQuery("PRAGMA foreign_key_check", emptyArray<String>()).use {
                if (it.moveToFirst()) {
                    // Column 0 is the child table's name; row ids are not reported.
                    currentTable = it.getString(0).orEmpty()
                    throw IllegalStateException("foreign key check failed")
                }
            }
            db.setTransactionSuccessful()
            true
        } catch (e: Exception) {
            reject?.invoke(
                if (stage == "foreign key check") "foreign key check failed in table $currentTable"
                else "$stage failed in table $currentTable (${e.javaClass.simpleName})"
            )
            false
        } finally {
            db.endTransaction()
        }
        if (!committed) return false
        if (!db.isDatabaseIntegrityOk) {
            reject?.invoke("database integrity check failed after writing")
            return false
        }
        return true
    }

    private fun identity(spec: Spec, row: Map<String, Any?>): String? {
        val parts = spec.keys.map { row[it]?.toString().orEmpty() }
        if (parts.any(String::isBlank)) return null
        return parts.joinToString("\u0000")
    }

    private fun insert(
        db: SQLiteDatabase,
        table: String,
        liveColumns: Set<String>,
        row: Map<String, Any?>
    ) {
        val values = ContentValues()
        for ((column, value) in row) {
            if (column !in liveColumns) continue
            when (value) {
                null -> values.putNull(column)
                is Long -> values.put(column, value)
                is Int -> values.put(column, value.toLong())
                is Double -> values.put(column, value)
                is Boolean -> values.put(column, if (value) 1L else 0L)
                is MemorySharedRestoreBlob -> values.put(
                    column, Base64.getDecoder().decode(value.base64)
                )
                else -> values.put(column, value.toString())
            }
        }
        if (values.size() == 0) throw IllegalStateException("row has no usable columns")
        db.insertOrThrow(table, null, values)
    }

    private fun columns(db: SQLiteDatabase, table: String): Set<String> {
        val out = HashSet<String>()
        db.rawQuery("PRAGMA table_info($table)", emptyArray<String>()).use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) out.add(cursor.getString(name))
        }
        return out
    }

    private val MEMORY_TOMBSTONE_TYPES = setOf("memory", "entity", "project")
}
