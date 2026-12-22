package org.teslasoft.assistant.preferences.memory

import android.content.ContentValues
import net.zetetic.database.sqlcipher.SQLiteDatabase
import org.json.JSONArray
import org.teslasoft.assistant.preferences.models.ModelIdentity
import org.teslasoft.assistant.preferences.models.ModelIdentityCodec

data class RuleBook(
    val id: String,
    val title: String,
    val tags: List<String>,
    val models: List<ModelIdentity>,
    val members: Set<String>
)

class RuleBooks(private val store: MemoryStore) {
    companion object {
        fun create(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE rule_books (book_id TEXT PRIMARY KEY, title TEXT NOT NULL, tags TEXT NOT NULL, targets TEXT NOT NULL DEFAULT '[]')")
            db.execSQL("CREATE TABLE rule_book_members (book_id TEXT NOT NULL REFERENCES rule_books(book_id) ON DELETE CASCADE, rule_id TEXT NOT NULL REFERENCES model_rules(rule_id) ON DELETE CASCADE, PRIMARY KEY(book_id,rule_id))")
            db.execSQL("CREATE INDEX rule_members_by_rule ON rule_book_members(rule_id)")
            clearLegacyDrafts(db)
        }

        fun clearLegacyDrafts(db: SQLiteDatabase) {
            db.execSQL("UPDATE model_rules SET status='active',model_targets_json='[]',model_strings_json='[]' WHERE status='draft'")
        }
    }

    fun all(): List<RuleBook> {
        val books = linkedMapOf<String, RuleBook>()
        val members = mutableMapOf<String, MutableSet<String>>()
        store.readableDatabase.rawQuery(
            "SELECT b.book_id,title,tags,targets,rule_id FROM rule_books b LEFT JOIN rule_book_members USING(book_id) ORDER BY title COLLATE NOCASE,b.book_id", null
        ).use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val ids = members.getOrPut(id) { linkedSetOf() }
                if (!c.isNull(4)) ids.add(c.getString(4))
                books.getOrPut(id) {
                    val tags = JSONArray(c.getString(2))
                    RuleBook(id, c.getString(1), List(tags.length()) { tags.getString(it) },
                        ModelIdentityCodec.decode(c.getString(3)).toList(), ids)
                }
            }
        }
        return books.values.toList()
    }

    fun save(id: String?, title: String, tags: List<String>): String {
        require(title.isNotBlank())
        val key = id ?: MemoryStore.newId("book_")
        val values = ContentValues().apply {
            put("title", title.trim())
            put("tags", JSONArray(tags.distinct()).toString())
        }
        val db = store.writableDatabase
        if (id == null) {
            values.put("book_id", key)
            db.insertOrThrow("rule_books", null, values)
        } else check(db.update("rule_books", values, "book_id=?", arrayOf(key)) == 1)
        return key
    }

    fun assign(id: String, models: List<ModelIdentity>) {
        val values = ContentValues().apply { put("targets", ModelIdentityCodec.encode(models.distinct())) }
        check(store.writableDatabase.update("rule_books", values, "book_id=?", arrayOf(id)) == 1)
    }

    fun delete(id: String) {
        store.writableDatabase.delete("rule_books", "book_id=?", arrayOf(id))
    }

    fun remove(id: String, rule: String) {
        store.writableDatabase.delete("rule_book_members", "book_id=? AND rule_id=?", arrayOf(id, rule))
    }

    fun add(id: String, rules: Collection<String>) = transaction { db ->
        for (rule in rules) db.execSQL(
            "INSERT OR IGNORE INTO rule_book_members(book_id,rule_id) VALUES (?,?)", arrayOf(id, rule)
        )
    }

    fun saveRule(rule: ModelRuleRecord, tags: List<String>, book: String?, newTags: List<String> = emptyList()) = transaction { db ->
        if (book != null) check(db.rawQuery("SELECT 1 FROM rule_books WHERE book_id=?", arrayOf(book)).use { it.moveToFirst() })
        store.upsertModelRule(rule)
        val created = newTags.map { requireNotNull(store.findOrCreateModelRuleTag(it)).tagId }
        store.setTagsForRule(rule.ruleId, tags + created)
        if (book != null) add(book, listOf(rule.ruleId))
    }

    private fun transaction(work: (SQLiteDatabase) -> Unit) {
        val db = store.writableDatabase
        db.beginTransaction()
        try {
            work(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
