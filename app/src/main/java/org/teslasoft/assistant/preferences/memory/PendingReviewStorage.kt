package org.teslasoft.assistant.preferences.memory

import android.content.ContentValues
import net.zetetic.database.sqlcipher.SQLiteDatabase

/** Uses the same SQLCipher database and transaction gate as the memory library. */
class PendingReviewStorage(private val store: MemoryStore) {
    companion object {
        internal fun create(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE IF NOT EXISTS pending_memory_reviews (pending_id TEXT PRIMARY KEY REFERENCES memories(memory_id) ON DELETE CASCADE, revision INTEGER NOT NULL, draft_json TEXT NOT NULL)")
            db.execSQL("INSERT OR IGNORE INTO meta(key,value) VALUES ('review_library_version','0')")
            // All decision-bearing changes invalidate an in-flight comparison/confirmation.
            // Vector-only writes intentionally do not: indexing is independent of review.
            val tables = listOf("memories", "memory_companions", "memory_entities", "memory_worlds",
                "memory_campaigns", "memory_roleplay_characters", "memory_projects", "memory_supersessions",
                "memory_possible_match_hints", "memory_types", "companions", "projects", "worlds",
                "campaigns", "roleplay_characters")
            tables.forEach { table -> listOf("INSERT", "UPDATE", "DELETE").forEach { event ->
                val update = if (table == "memories" && event == "UPDATE")
                    "UPDATE OF content,title,vibe,scope,type_id,tags_json,importance,status,created_at,updated_at,supersedes,protection_json,mode_hints_json,suggested_card_type,suggested_card_id,suggested_section" else event
                db.execSQL("CREATE TRIGGER IF NOT EXISTS review_${table}_${event.lowercase()} AFTER $update ON $table BEGIN UPDATE meta SET value = CAST(value AS INTEGER) + 1 WHERE key = 'review_library_version'; END")
            } }
            db.execSQL("CREATE TRIGGER IF NOT EXISTS review_resolved_cleanup AFTER UPDATE OF status ON memories WHEN NEW.status != 'draft' BEGIN DELETE FROM pending_memory_reviews WHERE pending_id = NEW.memory_id; END")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_review_active_page ON memories(status, memory_id)")
        }
    }

    fun libraryVersion(): Long = store.readableDatabase.rawQuery("SELECT value FROM meta WHERE key = 'review_library_version'", emptyArray<String>()).use {
        check(it.moveToFirst()); it.getString(0).toLong()
    }

    fun read(id: String): PendingReview? = store.readableDatabase.rawQuery(
        "SELECT draft_json FROM pending_memory_reviews WHERE pending_id = ?", arrayOf(id)
    ).use { if (it.moveToFirst()) PendingReviewCodec.decode(it.getString(0)) else null }

    fun open(id: String): PendingReview? = transaction { db ->
        read(id) ?: store.getMemory(id)?.takeIf { it.status == "draft" }?.let { m ->
            PendingReview(m).also { insert(db, it) }
        }
    }

    private fun insert(db: SQLiteDatabase, review: PendingReview) {
        db.insertOrThrow("pending_memory_reviews", null, ContentValues().apply {
            put("pending_id", review.id); put("revision", review.revision); put("draft_json", PendingReviewCodec.encode(review))
        })
    }

    /** Optimistic revision protects a card, picker and full editor from overwriting each other. */
    fun write(review: PendingReview): PendingReview = transaction { db ->
        check(store.getMemory(review.id)?.status == "draft") { "Review no longer pending" }
        val next = review.copy(revision = review.revision + 1)
        check(db.update("pending_memory_reviews", ContentValues().apply {
            put("revision", next.revision); put("draft_json", PendingReviewCodec.encode(next))
        }, "pending_id = ? AND revision = ?", arrayOf(review.id, review.revision.toString())) == 1) { "Review changed" }
        next
    }

    fun member(record: MemoryRecord, origin: ReviewOrigin): ReviewMember {
        require(record.status == "active")
        return ReviewMember(record, origin = origin, relationships = relationships(record.memoryId))
    }

    fun includeSuggestions(id: String, records: List<MemoryRecord>): PendingReview = transaction {
        val review = requireNotNull(open(id))
        val existing = review.members.map { it.id }.toSet()
        val additions = records.filter { it.status == "active" && it.memoryId !in existing && it.memoryId !in review.excluded }
            .distinctBy { it.memoryId }.map { member(it, ReviewOrigin.SCANNER) }
        if (additions.isEmpty()) review else write(review.copy(members = review.members + additions, expanded = true))
    }

    fun select(id: String, expectedRevision: Long, ids: Set<String>): PendingReview = transaction {
        val review = requireNotNull(read(id))
        check(review.revision == expectedRevision) { "Review changed" }
        val existing = review.members.map { it.id }.toSet()
        val additions = (ids - existing).associateWith { key ->
            member(requireNotNull(store.getMemory(key)), ReviewOrigin.MANUAL)
        }
        write(review.withSelection(ids, additions))
    }

    /** Explicit user re-review: only changed sources lose their old action/edit. */
    fun refreshChanged(id: String): PendingReview? = transaction {
        val review = read(id) ?: return@transaction null
        val parent = store.getMemory(id)?.takeIf { it.status == "draft" } ?: return@transaction null
        write(review.copy(
            original = parent,
            edited = if (PendingReview.fingerprint(parent) != PendingReview.fingerprint(review.original)) parent else review.edited,
            members = review.members.mapNotNull { old -> store.getMemory(old.id)?.takeIf { it.status == "active" }?.let { current ->
                if (PendingReview.fingerprint(current) == PendingReview.fingerprint(old.original) && relationships(old.id) == old.relationships) old
                else member(current, old.origin)
            } }
        ))
    }

    internal fun relationships(id: String): String {
        val db = store.readableDatabase
        val parts = ArrayList<String>()
        db.rawQuery("SELECT new_memory_id,old_memory_id,at FROM memory_supersessions WHERE new_memory_id = ? OR old_memory_id = ? ORDER BY new_memory_id,old_memory_id", arrayOf(id,id)).use {
            while(it.moveToNext()) parts.add(listOf(it.getString(0),it.getString(1),it.getString(2)).joinToString("\u0000"))
        }
        db.rawQuery("SELECT draft_memory_id,existing_memory_id,created_at FROM memory_possible_match_hints WHERE draft_memory_id = ? OR existing_memory_id = ? ORDER BY draft_memory_id,existing_memory_id", arrayOf(id,id)).use {
            while(it.moveToNext()) parts.add(listOf(it.getString(0),it.getString(1),it.getString(2)).joinToString("\u0000"))
        }
        return parts.joinToString("\u0001")
    }

    /** SQL filters/search apply before paging; no 1,000-record browser or five-item attach cap. */
    fun page(query: String, scope: String?, type: String?, afterId: String?, size: Int = 40): List<MemoryRecord> {
        val where = StringBuilder("status = 'active'")
        val args = ArrayList<String>()
        if (query.isNotBlank()) {
            where.append(" AND (title LIKE ? ESCAPE '\\' OR content LIKE ? ESCAPE '\\')")
            val escaped = "%${query.trim().replace("\\","\\\\").replace("%","\\%").replace("_","\\_")}%"
            args.add(escaped); args.add(escaped)
        }
        if (scope != null) { where.append(" AND scope = ?"); args.add(scope) }
        if (type != null) {
            if (type.isEmpty()) where.append(" AND type_id IS NULL")
            else { where.append(" AND type_id = ?"); args.add(type) }
        }
        if (afterId != null) { where.append(" AND memory_id > ?"); args.add(afterId) }
        val ids = store.readableDatabase.query("memories", arrayOf("memory_id"), where.toString(), args.toTypedArray(), null,null,"memory_id ASC",size.toString()).use {
            val out=ArrayList<String>(); while(it.moveToNext()) out.add(it.getString(0)); out
        }
        return ids.mapNotNull(store::getMemory)
    }

    private fun <T> transaction(block: (SQLiteDatabase) -> T): T {
        val db = store.writableDatabase
        db.beginTransaction()
        try { val result=block(db); db.setTransactionSuccessful(); return result } finally { db.endTransaction() }
    }
}
