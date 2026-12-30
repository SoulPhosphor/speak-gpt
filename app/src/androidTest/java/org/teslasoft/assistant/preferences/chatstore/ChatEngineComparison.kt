package org.teslasoft.assistant.preferences.chatstore

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Debug
import android.os.SystemClock
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.backup.StorageRehearsal
import org.teslasoft.assistant.preferences.chatsearch.SearchableMessageProjection

/** Offline, synthetic files only. No authority, migration, real chat IDs or app keys. */
internal class ChatEngineComparison(private val app: Context) {
    private val gson = Gson()
    private val adapter = gson.getAdapter(HashMap::class.java)
    private val type = TypeToken.getParameterized(ArrayList::class.java, HashMap::class.java).type
    private val key = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
    private val prefix = "bench-${UUID.randomUUID()}"
    private val engines = listOf("prefs", "android", "plain", "cipher")
    private val select = "SELECT row_id,payload_json FROM messages WHERE chat_id='fixture' ORDER BY seq"
    private val insert = "INSERT INTO messages(chat_id,seq,message_id,is_bot,payload_json) VALUES('fixture',?,?,?,?)"

    private class Session(
        val query: (String) -> Cursor,
        val execute: (String, Array<Any>) -> Unit,
        val transaction: (() -> Unit) -> Unit,
        val close: () -> Unit
    )

    // Clone all of ChatStore's application tables, indexes, constraints and foreign keys.
    private val ddl by lazy {
        val name = "$prefix-schema.db"
        try {
            ChatStore.open(app, key.copyOf(), ChatStore.CloseOnCorruption, name).use { helper ->
                helper.readableDatabase.rawQuery(
                    "SELECT sql FROM sqlite_master WHERE type IN ('table','index') " +
                        "AND name NOT LIKE 'sqlite_%' AND name!='android_metadata' AND sql IS NOT NULL ORDER BY rowid", null
                ).use { rows -> buildList { while (rows.moveToNext()) add(rows.getString(0)) } }
            }
        } finally { app.deleteDatabase(name) }
    }

    private fun open(engine: String, file: String): Session {
        if (engine == "android") {
            val helper = object : SQLiteOpenHelper(app, file, null, 1) {
                override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)
                override fun onCreate(db: SQLiteDatabase) = ddl.forEach { db.execSQL(it) }
                override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = error("fixture")
            }
            helper.setWriteAheadLoggingEnabled(true)
            val db = helper.writableDatabase
            return Session({ db.rawQuery(it, null) }, { sql, args -> db.execSQL(sql, args) }, { work ->
                db.beginTransaction()
                try { work(); db.setTransactionSuccessful() } finally { db.endTransaction() }
            }, helper::close)
        }
        val password = if (engine == "cipher") key.copyOf() else byteArrayOf()
        val helper = ChatStore.open(app, password, ChatStore.CloseOnCorruption, file)
        val db = helper.writableDatabase
        return Session({ db.rawQuery(it, null) }, { sql, args -> db.execSQL(sql, args) }, { work ->
            helper.inTransaction { work() }
        }, helper::close)
    }

    // Collect deltas outside timed work. ART allocation is process-wide, CPU is the calling thread.
    private fun <T> measure(label: String, work: () -> T): T {
        fun bytes() = Debug.getRuntimeStat("art.gc.bytes-allocated")?.toLongOrNull() ?: -1L
        val allocated = bytes()
        val native = Debug.getNativeHeapAllocatedSize()
        val cpu = Debug.threadCpuTimeNanos()
        val start = SystemClock.elapsedRealtimeNanos()
        val result = work()
        val us = (SystemClock.elapsedRealtimeNanos() - start) / 1000
        val cpuUs = (Debug.threadCpuTimeNanos() - cpu) / 1000
        val nativeDelta = Debug.getNativeHeapAllocatedSize() - native
        val art = if (allocated < 0) -1 else bytes() - allocated
        StorageRehearsal.report("engine $label $us $cpuUs $art $nativeDelta")
        return result
    }

    fun run() {
        check(ddl.any { it.contains("idx_messages_message_id") })
        for ((count, length) in listOf(400 to 200, 400 to 2000, 4000 to 200, 10000 to 200)) {
            val rows = List(count + 1) { i ->
                hashMapOf<String, Any>("message_id" to UUID(1, i.toLong()).toString(), "isBot" to (i % 2 == 1),
                    "messageNumber" to (i + 1).toDouble(), "message" to "🌙$i " + "x".repeat(length))
            }
            val base = rows.dropLast(1)
            val payloads = rows.map { gson.toJson(it) }
            val initial = gson.toJson(base)
            val appended = gson.toJson(rows)
            val edit = HashMap(base[count / 2]).apply { put("message", "Edited 🌙") }
            val edited = gson.toJson(rows.toMutableList().apply { set(count / 2, edit) })
            val replacement = gson.toJson(edit)
            val label = "${count}x$length"
            fun name(engine: String) = "$prefix-$label-$engine.db"
            val prefs = name("prefs")
            fun forget() = SecurePrefs.invalidateCache(listOf(prefs))
            fun save(text: String) = check(SecurePrefs.get(app, prefs).edit().putString("chat", text).commit())
            fun values(i: Int): Array<Any> = arrayOf(i, rows[i].getValue("message_id"), i % 2, payloads[i])
            try {
                save(initial)
                check(SecurePrefs.encryptedFile(app, prefs).isFile && !SecurePrefs.isLockedName(prefs))
                for (engine in engines.drop(1)) {
                    val file = name(engine)
                    val db = open(engine, file)
                    try {
                        db.transaction {
                            db.execute("INSERT INTO chats(chat_id,list_order,list_row_json) VALUES(?,?,?)",
                                arrayOf("fixture", 0, "{}"))
                            for (i in base.indices) db.execute(insert, values(i))
                        }
                        fun scalar(sql: String) = db.query(sql).use { check(it.moveToFirst()); it.getString(0) }
                        val config = listOf("journal_mode", "synchronous", "page_size", "foreign_keys", "cache_size")
                            .joinToString(" ") { "$it=" + scalar("PRAGMA $it") }
                        val plan = db.query("EXPLAIN QUERY PLAN $select").use { check(it.moveToFirst()); it.getString(3) }
                        StorageRehearsal.report("config $label $engine ${scalar("SELECT sqlite_version()")} $config $plan")
                        check(config.contains("journal_mode=wal") && config.contains("foreign_keys=1"))
                    } finally { db.close() }
                    val header = app.getDatabasePath(file).inputStream().use { input -> ByteArray(16).also { check(input.read(it) == 16) } }
                    check(header.contentEquals("SQLite format 3\u0000".toByteArray()) == (engine != "cipher"))
                }

                // One untabulated warmup then two complete rotations of the four engines.
                for (round in -1..7) {
                    val tag = "$label $round"
                    measure("$tag common encode") { gson.toJson(base) }.also { check(it == initial) }
                    // The fixture has unique valid IDs, no hidden rows and alternating roles.
                    // Reproduce the previous projection on those inputs, including both UUID passes.
                    fun previous(): String {
                        val ids = base.mapNotNull { row -> row.getValue("message_id").toString().takeIf {
                            UUID.fromString(it).toString().equals(it, ignoreCase = true)
                        } }.groupingBy { it }.eachCount()
                        val projected = base.mapIndexed { i, row ->
                            val role = if (row["isBot"] == true) "assistant" else "user"
                            val id = row.getValue("message_id").toString().takeIf {
                                UUID.fromString(it).toString().equals(it, ignoreCase = true) && ids[it] == 1
                            }
                            val text = row.getValue("message").toString()
                            SearchableMessageProjection.Projected(i, role, text, id, null,
                                SearchableMessageProjection.fingerprint("$role\u001f$text"))
                        }
                        return SearchableMessageProjection.fingerprint(projected.joinToString("\u001e") {
                            "${it.ordinal}\u001f${it.role}\u001f${it.messageId.orEmpty()}\u001f${it.fingerprint}"
                        })
                    }
                    fun old() = measure("$tag common previous") { previous() }
                    fun current() = measure("$tag common fingerprint") { SearchableMessageProjection.projectionFingerprint(base) }
                    check(if (round % 2 == 0) old() == current() else current() == old())
                    for (slot in engines.indices) {
                        val engine = engines[(slot + round + 4) % 4]
                        val trial = "$tag $engine"
                        if (engine == "prefs") {
                            forget()
                            val store = measure("$trial open") { SecurePrefs.get(app, prefs).also { check(it.contains("chat")) } }
                            fun raw() = checkNotNull(store.getString("chat", null))
                            fun read() = gson.fromJson<ArrayList<HashMap<String, Any>>>(raw(), type)
                            check(measure("$trial first") { read() } == base)
                            check(measure("$trial raw") { raw() } == initial)
                            check(measure("$trial warm") { read() } == base)
                            measure("$trial append") { save(appended) }
                            check(raw() == appended)
                            measure("$trial edit") { save(edited) }
                            check(raw() == edited)
                            save(initial)
                            continue
                        }
                        val db = measure("$trial open") {
                            open(engine, name(engine)).also { it.query("SELECT chat_id FROM chats").use { c -> check(c.moveToFirst()) } }
                        }
                        try {
                            fun read() = db.query(select).use { c ->
                                buildList { while (c.moveToNext()) add(gson.fromJson(c.getString(1), HashMap::class.java)) }
                            }
                            check(measure("$trial first") { read() } == base)
                            val raw = measure("$trial raw") {
                                db.query(select).use { c -> buildList { while (c.moveToNext()) add(c.getString(1)) } }
                            }
                            check(raw == payloads.subList(0, count))
                            fun adapted() = db.query(select).use { c ->
                                buildList {
                                    while (c.moveToNext()) {
                                        val reader = gson.newJsonReader(c.getString(1).reader())
                                        reader.strictness = com.google.gson.Strictness.LENIENT
                                        add(checkNotNull(adapter.read(reader)))
                                        reader.strictness = com.google.gson.Strictness.LEGACY_STRICT
                                        check(reader.peek() == com.google.gson.stream.JsonToken.END_DOCUMENT)
                                    }
                                }
                            }
                            fun baseline() = check(measure("$trial warm") { read() } == base)
                            fun candidate() = check(measure("$trial adapter") { adapted() } == base)
                            if (round % 2 == 0) { baseline(); candidate() } else { candidate(); baseline() }
                            measure("$trial append") { db.transaction { db.execute(insert, values(count)) } }
                            check(read() == rows)
                            val update = "UPDATE messages SET payload_json=? WHERE chat_id='fixture' AND seq=?"
                            measure("$trial edit") { db.transaction { db.execute(update, arrayOf(replacement, count / 2)) } }
                            check(read() == gson.fromJson<ArrayList<HashMap<String, Any>>>(edited, type))
                            db.transaction {
                                db.execute(update, arrayOf(payloads[count / 2], count / 2))
                                db.execute("DELETE FROM messages WHERE chat_id='fixture' AND seq=?", arrayOf(count))
                            }
                        } finally { db.close() }
                    }
                }
            } finally {
                forget()
                app.deleteSharedPreferences("enc.$prefs")
                app.deleteSharedPreferences(prefs)
                engines.drop(1).forEach { app.deleteDatabase(name(it)) }
            }
        }
    }
}
