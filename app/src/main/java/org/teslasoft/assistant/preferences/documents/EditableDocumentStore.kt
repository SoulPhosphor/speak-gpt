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
    val author: DocumentAuthor
)

internal sealed interface DocumentCreation {
    data class Saved(val document: DocumentSummary) : DocumentCreation
    data object Full : DocumentCreation
    data object Unavailable : DocumentCreation
}

internal object DocumentPolicy {
    const val LIMIT = 3

    fun nextTitle(existing: List<String>, requested: String): String? {
        if (existing.size >= LIMIT) return null
        if (requested.isNotBlank()) return requested
        val number = (1..LIMIT).first { "Document $it" !in existing }
        return "Document $number"
    }
}

/**
 * The owner is a permanent key on the encrypted chat row, never a title or
 * reusable legacy chat ID. No query accepting a document ID alone is exposed.
 * Call on an IO worker. Each copy commits its metadata and body together.
 */
internal class EditableDocumentStore(
    context: Context, password: ByteArray, name: String
) : SQLiteOpenHelper(
    context.applicationContext, name, password, null, 1, 0, ChatStore.CloseOnCorruption, null, true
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
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        error("Unsupported document database upgrade")
    }

    fun list(owner: String): List<DocumentSummary> =
        readableDatabase.rawQuery(
            "SELECT id,title,revision,access,edited_at,author FROM documents WHERE owner=? ORDER BY rowid",
            arrayOf(owner)
        ).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(
                    DocumentSummary(
                        cursor.getString(0), cursor.getString(1), cursor.getLong(2),
                        DocumentAccess.valueOf(cursor.getString(3)), cursor.getLong(4),
                        DocumentAuthor.valueOf(cursor.getString(5))
                    )
                )
            }
        }

    fun create(
        owner: String, markdown: String, author: DocumentAuthor, requestedTitle: String = ""
    ): DocumentCreation {
        require(owner.isNotBlank())
        // Split UTF-8 bytes, not UTF-16 characters. Reassemble before decoding
        // so a split inside an emoji is lossless and each cursor row stays small.
        val bytes = markdown.encodeToByteArray(throwOnInvalidSequence = true)
        val chunkSize = 128 * 1024
        val count = if (bytes.isEmpty()) 0 else 1 + (bytes.size - 1) / chunkSize
        return transaction { db ->
            val title = DocumentPolicy.nextTitle(list(owner).map { it.title }, requestedTitle)
                ?: return@transaction DocumentCreation.Full
            val item = DocumentSummary(
                UUID.randomUUID().toString(), title, 1L, DocumentAccess.AVAILABLE,
                System.currentTimeMillis(), author
            )
            db.execSQL(
                "INSERT INTO documents(id,owner,title,revision,access,edited_at,author,parts) VALUES(?,?,?,?,?,?,?,?)",
                arrayOf<Any>(item.id, owner, title, item.revision, item.access.name, item.editedAt, author.name, count)
            )
            repeat(count) { index ->
                val start = index * chunkSize
                val part = bytes.copyOfRange(start, start + minOf(chunkSize, bytes.size - start))
                db.execSQL(
                    "INSERT INTO document_parts(document,ordinal,body) VALUES(?,?,?)",
                    arrayOf<Any>(item.id, index, part)
                )
            }
            DocumentCreation.Saved(item)
        }
    }

    fun read(owner: String, id: String): String? = transaction { db ->
        val expected = db.rawQuery(
            "SELECT parts FROM documents WHERE owner=? AND id=?", arrayOf(owner, id)
        ).use { if (it.moveToFirst()) it.getInt(0) else return@transaction null }
        val bytes = java.io.ByteArrayOutputStream()
        db.rawQuery(
            "SELECT ordinal,body FROM document_parts WHERE document=? ORDER BY ordinal", arrayOf(id)
        ).use { cursor ->
            var index = 0
            while (cursor.moveToNext()) {
                check(cursor.getInt(0) == index++)
                bytes.write(cursor.getBlob(1))
            }
            check(index == expected)
        }
        bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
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

    private fun <T> transaction(block: (SQLiteDatabase) -> T): T {
        val db = writableDatabase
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
        init { System.loadLibrary("sqlcipher") }
    }
}
