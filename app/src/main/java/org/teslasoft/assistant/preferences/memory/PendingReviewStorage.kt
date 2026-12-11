package org.teslasoft.assistant.preferences.memory

import android.content.ContentValues
import net.zetetic.database.sqlcipher.SQLiteDatabase

/** Uses the same SQLCipher database and transaction gate as the memory library. */
class PendingReviewStorage(private val store: MemoryStore) {
    companion object {
        internal fun create(db: SQLiteDatabase) {
            val hasKind=db.rawQuery("PRAGMA table_info(memory_supersessions)",emptyArray<String>()).use { c ->
                var found=false
                while(c.moveToNext()) if(c.getString(c.getColumnIndexOrThrow("name")) == "records_retirement")found=true
                found
            }
            if(!hasKind)db.execSQL("ALTER TABLE memory_supersessions ADD COLUMN records_retirement INTEGER NOT NULL DEFAULT 1 CHECK(records_retirement IN (0,1))")
            db.execSQL("CREATE TABLE IF NOT EXISTS pending_memory_reviews (pending_id TEXT PRIMARY KEY REFERENCES memories(memory_id) ON DELETE CASCADE, revision INTEGER NOT NULL, draft_json TEXT NOT NULL)")
            db.execSQL("CREATE TABLE IF NOT EXISTS pending_review_members (pending_id TEXT NOT NULL REFERENCES pending_memory_reviews(pending_id) ON DELETE CASCADE, member_id TEXT NOT NULL, position INTEGER NOT NULL, member_json TEXT NOT NULL, PRIMARY KEY(pending_id,member_id))")
            db.execSQL("CREATE TABLE IF NOT EXISTS pending_review_exclusions (pending_id TEXT NOT NULL REFERENCES pending_memory_reviews(pending_id) ON DELETE CASCADE, member_id TEXT NOT NULL, fingerprint TEXT NOT NULL, PRIMARY KEY(pending_id,member_id))")
            db.execSQL("CREATE TABLE IF NOT EXISTS pending_review_pickers (session_id TEXT PRIMARY KEY, pending_id TEXT NOT NULL REFERENCES memories(memory_id) ON DELETE CASCADE, state_json TEXT NOT NULL)")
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
            db.execSQL("CREATE TRIGGER IF NOT EXISTS review_resolved_cleanup AFTER UPDATE OF status ON memories WHEN NEW.status != 'draft' BEGIN DELETE FROM pending_memory_reviews WHERE pending_id = NEW.memory_id; DELETE FROM pending_review_pickers WHERE pending_id = NEW.memory_id; END")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_review_active_page ON memories(status, memory_id)")
        }
    }

    fun readPicker(session: String): String? = store.readableDatabase.rawQuery(
        "SELECT state_json FROM pending_review_pickers WHERE session_id = ?", arrayOf(session)
    ).use { if(it.moveToFirst()) it.getString(0) else null }
    fun writePicker(session: String, id: String, state: String) {
        val db=store.writableDatabase
        if(store.getMemory(id)?.status != "draft")return
        db.insertWithOnConflict("pending_review_pickers",null,ContentValues().apply {
            put("session_id",session);put("pending_id",id);put("state_json",state)
        },SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun deletePicker(session: String) { store.writableDatabase.delete("pending_review_pickers","session_id = ?",arrayOf(session)) }

    fun libraryVersion(): Long = store.readableDatabase.rawQuery("SELECT value FROM meta WHERE key = 'review_library_version'", emptyArray<String>()).use {
        check(it.moveToFirst()); it.getString(0).toLong()
    }

    fun read(id: String): PendingReview? = transaction { db ->
        val parent = db.rawQuery("SELECT draft_json FROM pending_memory_reviews WHERE pending_id = ?", arrayOf(id))
            .use { if(it.moveToFirst()) PendingReviewCodec.decode(it.getString(0)) else null } ?: return@transaction null
        val members = db.rawQuery("SELECT member_json FROM pending_review_members WHERE pending_id = ? ORDER BY position", arrayOf(id))
            .use { c -> buildList { while(c.moveToNext()) add(PendingReviewCodec.decodeMember(c.getString(0))) } }
        val excluded = db.rawQuery("SELECT member_id,fingerprint FROM pending_review_exclusions WHERE pending_id = ?",arrayOf(id))
            .use { c -> buildMap { while(c.moveToNext()) put(c.getString(0),c.getString(1)) } }
        parent.copy(members=members,excluded=excluded)
    }

    fun open(id: String): PendingReview? = transaction { db ->
        read(id) ?: store.getMemory(id)?.takeIf { it.status == "draft" }?.let { m ->
            PendingReview(m, parentRelationships = relationships(id)).also { insert(db, it) }
        }
    }

    private fun insert(db: SQLiteDatabase, review: PendingReview) {
        db.insertOrThrow("pending_memory_reviews", null, ContentValues().apply {
            put("pending_id", review.id); put("revision", review.revision); put("draft_json", PendingReviewCodec.encode(review.copy(members=emptyList(),excluded=emptyMap())))
        })
        syncMembers(db,review)
    }

    private fun syncMembers(db: SQLiteDatabase,review:PendingReview) {
        val existing=db.rawQuery("SELECT member_id,member_json,position FROM pending_review_members WHERE pending_id = ?",arrayOf(review.id)).use { c ->
            buildMap { while(c.moveToNext()) put(c.getString(0),c.getString(1) to c.getInt(2)) }
        }
        val ids=review.members.map { it.id }.toSet()
        (existing.keys-ids).forEach { db.delete("pending_review_members","pending_id = ? AND member_id = ?",arrayOf(review.id,it)) }
        review.members.forEachIndexed { position,member ->
            val text=PendingReviewCodec.encodeMember(member)
            if(existing[member.id] != (text to position)) db.insertWithOnConflict("pending_review_members",null,ContentValues().apply {
                put("pending_id",review.id);put("member_id",member.id);put("position",position);put("member_json",text)
            },SQLiteDatabase.CONFLICT_REPLACE)
        }
        db.delete("pending_review_exclusions","pending_id = ?",arrayOf(review.id))
        review.excluded.forEach { (id,stamp) -> db.insertOrThrow("pending_review_exclusions",null,ContentValues().apply {
            put("pending_id",review.id);put("member_id",id);put("fingerprint",stamp)
        }) }
    }

    /** Optimistic revision protects a card, picker and full editor from overwriting each other. */
    fun write(review: PendingReview): PendingReview = transaction { db ->
        check(store.getMemory(review.id)?.status == "draft") { "Review no longer pending" }
        val next = review.copy(revision = review.revision + 1)
        check(db.update("pending_memory_reviews", ContentValues().apply {
            put("revision", next.revision); put("draft_json", PendingReviewCodec.encode(next.copy(members=emptyList(),excluded=emptyMap())))
        }, "pending_id = ? AND revision = ?", arrayOf(review.id, review.revision.toString())) == 1) { "Review changed" }
        syncMembers(db,next)
        next
    }

    fun mutate(id: String, change: (PendingReview) -> PendingReview): PendingReview = transaction {
        write(change(requireNotNull(read(id))))
    }

    fun all(): List<PendingReview> = transaction { db ->
        val ids=db.rawQuery("SELECT pending_id FROM pending_memory_reviews ORDER BY pending_id",emptyArray<String>()).use { c ->
            buildList { while(c.moveToNext()) add(c.getString(0)) }
        }
        ids.mapNotNull(::read)
    }

    internal fun importReview(review: PendingReview) {
        if (store.getMemory(review.id)?.status == "draft" && read(review.id) == null) {
            insert(store.writableDatabase, review)
        }
    }

    fun member(record: MemoryRecord, origin: ReviewOrigin): ReviewMember {
        require(record.status in setOf("active", "archived", "superseded"))
        return ReviewMember(record, origin = origin, relationships = relationships(record.memoryId))
    }

    fun includeSuggestions(id: String, records: List<MemoryRecord>): PendingReview = transaction {
        val review = requireNotNull(open(id))
        val existing = review.members.map { it.id }.toSet()
        val additions = records.filter { it.status in setOf("active", "archived", "superseded") && it.memoryId !in existing && it.memoryId !in review.excluded }
            .distinctBy { it.memoryId }.map { member(it, ReviewOrigin.SCANNER) }
        if (additions.isEmpty()) review else write(review.copy(members = review.members + additions, expanded = true))
    }

    fun select(id: String, expectedRevision: Long, ids: Set<String>): PendingReview = transaction {
        val review = requireNotNull(read(id))
        check(review.revision == expectedRevision) { "Review changed" }
        val existing = review.members.map { it.id }.toSet()
        val additions = (ids - existing).associateWith { key ->
            member(requireNotNull(store.getMemory(key)).also { require(it.status == "active") }, ReviewOrigin.MANUAL)
        }
        write(review.withSelection(ids, additions))
    }

    /** Explicit user re-review: only changed sources lose their old action/edit. */
    fun sourcesHold(review: PendingReview): Boolean {
        val ids = listOf(review.original) + review.members.map { it.original }
        return ids.all { expected -> store.getMemory(expected.memoryId)?.let { PendingReview.fingerprint(it) } == PendingReview.fingerprint(expected) } &&
            relationships(review.id) == review.parentRelationships && review.members.all { relationships(it.id) == it.relationships }
    }

    fun refreshChanged(id: String): PendingReview? = transaction {
        val review = read(id) ?: return@transaction null
        val parent = store.getMemory(id)?.takeIf { it.status == "draft" } ?: return@transaction null
        write(review.copy(
            original = parent,
            parentRelationships = relationships(id),
            excluded = review.excluded.filter { (key, stamp) -> store.getMemory(key)?.let { PendingReview.fingerprint(it) } == stamp },
            edited = if (PendingReview.fingerprint(parent) != PendingReview.fingerprint(review.original)) parent else review.edited,
            members = review.members.mapNotNull { old -> store.getMemory(old.id)?.takeIf { it.status in setOf("active", "archived", "superseded") }?.let { current ->
                if (PendingReview.fingerprint(current) == PendingReview.fingerprint(old.original) && relationships(old.id) == old.relationships) old
                else member(current, old.origin)
            } }
        ))
    }

    internal fun relationships(id: String): String {
        val db = store.readableDatabase
        val parts = ArrayList<String>()
        db.rawQuery("SELECT new_memory_id,old_memory_id,at,records_retirement FROM memory_supersessions WHERE new_memory_id = ? OR old_memory_id = ? ORDER BY new_memory_id,old_memory_id", arrayOf(id,id)).use {
            while(it.moveToNext()) parts.add(listOf(it.getString(0),it.getString(1),it.getString(2),it.getInt(3).toString()).joinToString("\u0000"))
        }
        db.rawQuery("SELECT draft_memory_id,existing_memory_id,created_at FROM memory_possible_match_hints WHERE draft_memory_id = ? OR existing_memory_id = ? ORDER BY draft_memory_id,existing_memory_id", arrayOf(id,id)).use {
            while(it.moveToNext()) parts.add(listOf(it.getString(0),it.getString(1),it.getString(2)).joinToString("\u0000"))
        }
        return parts.joinToString("\u0001")
    }

    /** SQL filters/search apply before paging; no 1,000-record browser or five-item attach cap. */
    fun page(query: String, scope: String?, type: String?, afterId: String?, size: Int = 40): List<MemoryRecord> {
        val where = StringBuilder("(status = 'active'")
        val args = ArrayList<String>()
        // Avoid SQLite's bind-variable ceiling for an unlimited review selection.
        // Existing inactive members are merged as their own small page source by the picker.
        where.append(")")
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
