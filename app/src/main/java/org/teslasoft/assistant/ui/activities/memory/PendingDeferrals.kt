package org.teslasoft.assistant.ui.activities.memory

import org.teslasoft.assistant.preferences.memory.MemoryStore

/** Review order is local metadata. Deferring never edits content, provenance or draft status. */
internal object PendingDeferrals {
    private const val PREFIX = "pending.deferred."

    fun read(store: MemoryStore): Set<String> = store.readableDatabase.rawQuery(
        """SELECT m.memory_id FROM memories m JOIN meta d ON d.key = ? || m.memory_id
           AND d.value = m.created_at WHERE m.status = 'draft'""", arrayOf(PREFIX)
    ).use { cursor -> buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) } }

    fun set(store: MemoryStore, id: String, deferred: Boolean) {
        val db = store.writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("""DELETE FROM meta WHERE key GLOB 'pending.deferred.*' AND NOT EXISTS
                (SELECT 1 FROM memories WHERE memory_id = substr(meta.key, ?)
                 AND status = 'draft' AND created_at = meta.value)""", arrayOf(PREFIX.length + 1))
            if (deferred) {
                db.execSQL("""INSERT OR REPLACE INTO meta(key,value)
                    SELECT ?,created_at FROM memories WHERE memory_id = ? AND status = 'draft'""",
                    arrayOf(PREFIX + id, id))
            } else store.deleteMeta(PREFIX + id)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
