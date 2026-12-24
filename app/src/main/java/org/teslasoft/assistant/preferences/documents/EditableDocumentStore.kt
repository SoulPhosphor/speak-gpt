package org.teslasoft.assistant.preferences.documents

import android.content.Context
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteOpenHelper
import org.teslasoft.assistant.preferences.chatstore.ChatStore
import java.util.UUID

internal enum class DocumentAccess { AVAILABLE, LOCKED, DETACHED }
internal enum class DocumentAuthor { USER, MODEL }

internal data class DocumentSummary(
    val id: String,
    val title: String,
    val revision: Long,
    val access: DocumentAccess,
    val editedAt: Long,
    val author: DocumentAuthor,
    val accessGeneration: Long = 0,
    val empty: Boolean = false,
    val lines: Int = 0,
    val chars: Int = 0
)

internal sealed interface DocumentCreation {
    data class Saved(val document: DocumentSummary) : DocumentCreation
    data object Full : DocumentCreation
    data object Unavailable : DocumentCreation
}

internal object DocumentPolicy {
    const val LIMIT = 3

    private val defaultTitle = Regex("""Document\s+([1-3]|one|two|three)""", RegexOption.IGNORE_CASE)

    fun nextTitle(existing: List<String>, requested: String): String? {
        if (existing.size >= LIMIT) return null
        // A suggested default is still a default. Reserve numbered names
        // across all access states, leaving custom titles alone.
        if (requested.isNotBlank() && !defaultTitle.matches(requested.trim())) return requested
        val number = (1..LIMIT).first { n -> existing.none { it.trim().equals("Document $n", true) } }
        return "Document $number"
    }

    fun lineCount(source: String): Int =
        if (source.isEmpty()) 0 else 1 + source.count { it == '\n' }

    fun approximateTokens(chars: Int): Int =
        if (chars <= 0) 0 else (chars + 3) / 4
}

/**
 * The owner is a permanent key on the encrypted chat row, never a title or
 * reusable legacy chat ID. No query accepting a document ID alone is exposed.
 * Call on an IO worker. Each copy commits its metadata and body together.
 */
internal class EditableDocumentStore(
    context: Context, password: ByteArray, name: String
) : SQLiteOpenHelper(
    context.applicationContext, name, password, null, 3, 0, ChatStore.CloseOnCorruption, null, true
) {
    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE documents (
                id TEXT PRIMARY KEY NOT NULL, owner TEXT NOT NULL,
                title TEXT NOT NULL, revision INTEGER NOT NULL, access TEXT NOT NULL,
                edited_at INTEGER NOT NULL, author TEXT NOT NULL, parts INTEGER NOT NULL
            )"""
        )
        db.execSQL("CREATE INDEX documents_by_owner ON documents(owner)")
        db.execSQL(
            """CREATE TABLE document_parts (
                document TEXT NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
                ordinal INTEGER NOT NULL, body BLOB NOT NULL,
                PRIMARY KEY(document, ordinal)
            )"""
        )
        addHistory(db)
        addSizeMetrics(db, backfill = false)
    }

    private fun addHistory(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE documents ADD COLUMN access_generation INTEGER NOT NULL DEFAULT 0")
        db.execSQL("""CREATE TABLE versions (
            document TEXT NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
            revision INTEGER NOT NULL, edited_at INTEGER NOT NULL, author TEXT NOT NULL,
            parts INTEGER NOT NULL, PRIMARY KEY(document, revision))""")
        db.execSQL("""CREATE TABLE version_parts (
            document TEXT NOT NULL, revision INTEGER NOT NULL, ordinal INTEGER NOT NULL, body BLOB NOT NULL,
            PRIMARY KEY(document,revision,ordinal),
            FOREIGN KEY(document,revision) REFERENCES versions(document,revision) ON DELETE CASCADE)""")
    }

    private fun addSizeMetrics(db: SQLiteDatabase, backfill: Boolean) {
        db.execSQL("ALTER TABLE documents ADD COLUMN line_count INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE documents ADD COLUMN char_count INTEGER NOT NULL DEFAULT 0")
        if (!backfill) return
        val rows = db.rawQuery("SELECT id, owner, parts FROM documents", emptyArray<String>()).use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(Triple(cursor.getString(0), cursor.getString(1), cursor.getInt(2)))
                }
            }
        }
        for ((id, owner, parts) in rows) {
            if (parts <= 0) continue
            val body = readBody(db, owner, id, null) ?: continue
            db.execSQL(
                "UPDATE documents SET line_count=?,char_count=? WHERE id=?",
                arrayOf<Any>(DocumentPolicy.lineCount(body), body.length, id)
            )
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        check(oldVersion in 1 until newVersion && newVersion == 3)
        if (oldVersion < 2) addHistory(db)
        if (oldVersion < 3) addSizeMetrics(db, backfill = true)
    }

    fun list(owner: String): List<DocumentSummary> =
        readableDatabase.rawQuery(
            "SELECT id,title,revision,access,edited_at,author,access_generation,parts,line_count,char_count FROM documents WHERE owner=? ORDER BY rowid",
            arrayOf(owner)
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(
                    DocumentSummary(
                        cursor.getString(0), cursor.getString(1), cursor.getLong(2),
                        DocumentAccess.valueOf(cursor.getString(3)), cursor.getLong(4),
                        DocumentAuthor.valueOf(cursor.getString(5)), cursor.getLong(6), cursor.getInt(7) == 0,
                        cursor.getInt(8), cursor.getInt(9)
                    )
                )
            }
        }

    fun create(
        owner: String, markdown: String, author: DocumentAuthor, requestedTitle: String = "", allowed: () -> Boolean = { true }
    ): DocumentCreation {
        require(owner.isNotBlank())
        // Split UTF-8 bytes, not UTF-16 characters. Reassemble before decoding
        // so a split inside an emoji is lossless and each cursor row stays small.
        val bytes = markdown.encodeToByteArray(throwOnInvalidSequence = true)

        val count = if (bytes.isEmpty()) 0 else 1 + (bytes.size - 1) / chunkSize
        val lines = DocumentPolicy.lineCount(markdown)
        val chars = markdown.length
        return transaction { db ->
            val title = DocumentPolicy.nextTitle(list(owner).map { it.title }, requestedTitle)
                ?: return@transaction DocumentCreation.Full
            val item = DocumentSummary(
                UUID.randomUUID().toString(), title, 1L, DocumentAccess.AVAILABLE,
                System.currentTimeMillis(), author, empty = count == 0, lines = lines, chars = chars
            )
            db.execSQL(
                "INSERT INTO documents(id,owner,title,revision,access,edited_at,author,parts,line_count,char_count) VALUES(?,?,?,?,?,?,?,?,?,?)",
                arrayOf<Any>(item.id, owner, title, item.revision, item.access.name, item.editedAt, author.name, count, lines, chars)
            )
            writeParts(db, item.id, bytes, count)
            check(allowed())
            DocumentCreation.Saved(item)
        }
    }

    private fun writeParts(db: SQLiteDatabase, id: String, bytes: ByteArray, count: Int) {
        repeat(count) { index ->
            val start = index * chunkSize
            val part = bytes.copyOfRange(start, start + minOf(chunkSize, bytes.size - start))
            db.execSQL(
                "INSERT INTO document_parts(document,ordinal,body) VALUES(?,?,?)",
                arrayOf<Any>(id, index, part)
            )
        }
    }

    fun save(
        owner: String, id: String, revision: Long, markdown: String,
        modelAccessGeneration: Long? = null, allowed: () -> Boolean = { true }
    ): Boolean = transaction { db ->
        val current = list(owner).singleOrNull { it.id == id && it.revision == revision }
            ?: return@transaction false
        val author = if (modelAccessGeneration == null) DocumentAuthor.USER else {
            if (current.access != DocumentAccess.AVAILABLE || current.accessGeneration != modelAccessGeneration ||
                !allowed()) return@transaction false
            DocumentAuthor.MODEL
        }
        if (readBody(db, owner, id, null) == markdown) return@transaction true
        val bytes = markdown.encodeToByteArray(throwOnInvalidSequence = true)
        val count = if (bytes.isEmpty()) 0 else 1 + (bytes.size - 1) / chunkSize
        val lines = DocumentPolicy.lineCount(markdown)
        val chars = markdown.length
        db.execSQL("INSERT INTO versions SELECT id,revision,edited_at,author,parts FROM documents WHERE id=?",
            arrayOf<Any>(id))
        db.execSQL("INSERT INTO version_parts SELECT document,?,ordinal,body FROM document_parts WHERE document=?",
            arrayOf<Any>(current.revision, id))
        db.delete("document_parts", "document=?", arrayOf(id))
        writeParts(db, id, bytes, count)
        db.execSQL("UPDATE documents SET revision=revision+1,edited_at=?,author=?,parts=?,line_count=?,char_count=? WHERE id=?",
            arrayOf<Any>(System.currentTimeMillis(), author.name, count, lines, chars, id))
        db.execSQL("DELETE FROM versions WHERE document=? AND revision NOT IN " +
            "(SELECT revision FROM versions WHERE document=? ORDER BY revision DESC LIMIT 3)", arrayOf<Any>(id,id))
        check(allowed())
        true
    }

    fun history(owner: String, id: String): List<DocumentSummary> = transaction { db ->
        val current = list(owner).singleOrNull { it.id == id } ?: return@transaction emptyList()
        previous(db, current)
    }

    private fun previous(db: SQLiteDatabase, current: DocumentSummary): List<DocumentSummary> {
        val id = current.id
        return db.rawQuery("SELECT revision,edited_at,author,parts FROM versions WHERE document=? ORDER BY revision DESC",
            arrayOf(id)).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(current.copy(revision = cursor.getLong(0),
                    editedAt = cursor.getLong(1), author = DocumentAuthor.valueOf(cursor.getString(2)), empty = cursor.getInt(3) == 0))
            }
        }
    }

    fun snapshot(owner: String): String? = transaction { db ->
        val entries = list(owner).map { doc ->
            val versions = (listOf(doc) + previous(db, doc)).map { row ->
                val body = checkNotNull(readBody(db, owner, doc.id, row.revision.takeUnless { it == doc.revision }))
                DocumentArchive.Version(row.revision, row.editedAt, row.author, body)
            }
            DocumentArchive.Entry(doc.id, doc.title, doc.access, versions)
        }
        if (entries.isEmpty()) null else DocumentArchive.encode(entries)
    }

    // Only called with a fresh, locally assigned restore owner. An interrupted
    // handoff can retry after the SQL commit and before removing the staged data.
    fun restore(owner: String, data: String) = transaction { db ->
        if (list(owner).isNotEmpty()) return@transaction
        for (entry in DocumentArchive.decode(data)) {
            val collision = db.rawQuery("SELECT 1 FROM documents WHERE id=?", arrayOf(entry.id)).use { it.moveToFirst() }
            val id = if (collision) UUID.randomUUID().toString() else entry.id
            entry.versions.forEachIndexed { index, row ->
                val bytes = row.text.encodeToByteArray(throwOnInvalidSequence = true)
                val count = if (bytes.isEmpty()) 0 else 1 + (bytes.size - 1) / chunkSize
                if (index == 0) {
                    val lines = DocumentPolicy.lineCount(row.text)
                    val chars = row.text.length
                    db.execSQL("INSERT INTO documents(id,owner,title,revision,access,edited_at,author,parts,line_count,char_count) VALUES(?,?,?,?,?,?,?,?,?,?)",
                        arrayOf<Any>(id, owner, entry.title, row.revision, entry.access.name, row.time, row.author.name, count, lines, chars))
                    writeParts(db, id, bytes, count)
                } else {
                    db.execSQL("INSERT INTO versions VALUES(?,?,?,?,?)",
                        arrayOf<Any>(id, row.revision, row.time, row.author.name, count))
                    repeat(count) { part ->
                        val start = part * chunkSize
                        db.execSQL("INSERT INTO version_parts VALUES(?,?,?,?)", arrayOf<Any>(id, row.revision, part,
                            bytes.copyOfRange(start, start + minOf(chunkSize, bytes.size - start))))
                    }
                }
            }
        }
    }

    fun setAccess(owner: String, id: String, from: DocumentAccess, to: DocumentAccess): Boolean =
        writableDatabase.compileStatement("UPDATE documents SET access=?,access_generation=access_generation+1 " +
            "WHERE owner=? AND id=? AND access=?").use {
            it.bindString(1, to.name)
            it.bindString(2, owner)
            it.bindString(3, id)
            it.bindString(4, from.name)
            it.executeUpdateDelete() == 1
        }

    fun delete(owner: String, id: String): Boolean =
        writableDatabase.delete("documents", "owner=? AND id=?", arrayOf(owner,id)) == 1

    fun read(owner: String, id: String, version: Long? = null): String? = transaction { db ->
        readBody(db, owner, id, version)
    }

    private fun readBody(db: SQLiteDatabase, owner: String, id: String, version: Long?): String? {
        val history = version != null
        val expected = db.rawQuery(
            if (history) "SELECT parts FROM versions WHERE document IN (SELECT id FROM documents WHERE owner=? AND id=?) AND revision=?"
            else "SELECT parts FROM documents WHERE owner=? AND id=?",
            if (history) arrayOf(owner,id,version.toString()) else arrayOf(owner, id)
        ).use { if (it.moveToFirst()) it.getInt(0) else return null }
        val bytes = java.io.ByteArrayOutputStream()
        db.rawQuery(
            if (history) "SELECT ordinal,body FROM version_parts WHERE document=? AND revision=? ORDER BY ordinal"
            else "SELECT ordinal,body FROM document_parts WHERE document=? ORDER BY ordinal",
            if (history) arrayOf(id,version.toString()) else arrayOf(id)
        ).use { cursor ->
            var index = 0
            while (cursor.moveToNext()) {
                check(cursor.getInt(0) == index++)
                bytes.write(cursor.getBlob(1))
            }
            check(index == expected)
        }
        return bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
    }

    fun rename(owner: String, id: String, title: String): Boolean = transaction { db ->
        if (title.isBlank()) return@transaction false
        db.compileStatement("UPDATE documents SET title=? WHERE owner=? AND id=?").use {
            it.bindString(1, title)
            it.bindString(2, owner)
            it.bindString(3, id)
            it.executeUpdateDelete() == 1
        }
    }

    fun deleteOwner(owner: String) {
        writableDatabase.delete("documents", "owner=?", arrayOf(owner))
    }

    /** A provider batch must either commit every document change or none. */
    fun <T> atomic(block: () -> T): T = transaction { block() }

    private fun <T> transaction(block: (SQLiteDatabase) -> T): T {
        val db = writableDatabase
        if (db.inTransaction()) return block(db)
        db.beginTransaction()
        try {
            val result = block(db)
            db.setTransactionSuccessful()
            return result
        } finally {
            db.endTransaction()
        }
    }

    companion object {
        private const val chunkSize = 128 * 1024
        init { System.loadLibrary("sqlcipher") }
    }
}
