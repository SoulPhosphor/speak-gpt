package org.teslasoft.assistant.preferences.memory

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

internal data class PendingStamp(val imported: Boolean, val timestamp: String?) {
    val instant = timestamp?.let { runCatching { Instant.parse(it) }.getOrNull() }
    val day = instant?.atZone(ZoneId.systemDefault())?.toLocalDate()
}

internal data class TransferProblem(val index: Int, val reason: String, val raw: String)
internal data class TransferReport(
    val date: String, val count: Int, val duplicates: Int, val errors: List<TransferProblem>
) {
    val groups = errors.groupBy { it.reason }
    fun summary(preview: Boolean) = listOf(
        "Total entries · ${count + duplicates + errors.size}",
        (if (preview) "Ready to import" else "Imported") + " · $count",
        "Exact duplicates skipped · $duplicates", "Invalid entries · ${errors.size}"
    ).joinToString("\n")

    fun export(out: java.io.Writer, json: Boolean) {
        if (json) {
            out.write("""{"format":"speakgpt-memory-transfer","version":1,"memories":[""")
            errors.forEachIndexed { i, error ->
                if (i > 0) out.write(",\n")
                out.write(error.raw)
            }
            out.write("]}")
        } else {
            out.write("$date\n" + summary(false))
            groups.forEach { (reason, items) ->
                out.write("\n\n$reason (${items.size})\n")
                items.forEachIndexed { i, item ->
                    if (i > 0) out.write(", ")
                    out.write(item.index.toString())
                }
            }
        }
    }
}

internal data class ImportPlan(
    val version: Long, val report: TransferReport,
    val rows: List<Pair<MemoryRecord, JSONObject>>
)

internal object MemoryTransfer {
    const val POLICY = "bulk_acceptance_policy"
    private const val LIMIT = 8 * 1024 * 1024

    fun stamps(store: MemoryStore): Map<String, PendingStamp> {
        val result = HashMap<String, PendingStamp>()
        store.readableDatabase.rawQuery("""SELECT s.memory_id,
            MAX(CASE WHEN s.kind='import' THEN 1 ELSE 0 END),
            MAX(CASE WHEN s.kind='import' THEN s.attached_at END),MAX(s.scanned_at)
            FROM memory_sources s JOIN memories m ON m.memory_id=s.memory_id
            WHERE m.status='draft' GROUP BY s.memory_id""", emptyArray<String>()).use { c ->
            while (c.moveToNext()) {
                val imported = c.getInt(1) == 1
                result[c.getString(0)] = PendingStamp(imported,c.getString(if (imported) 2 else 3))
            }
        }
        return result
    }

    private val spaces = Regex("\\s+")
    internal fun key(scope: String, companions: List<String>, content: String) =
        Triple(scope, companions.sorted(), content.trim().lowercase().replace(spaces, " "))

    fun preview(context: Context, uri: Uri, store: MemoryStore): ImportPlan {
        val body = requireNotNull(context.contentResolver.openInputStream(uri)).bufferedReader().use { input ->
            val text = StringBuilder()
            val buf = CharArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                require(text.length + n <= LIMIT) { "Choose an archive under 8 million characters." }
                text.append(buf,0,n)
            }
            text.toString().removePrefix("\uFEFF")
        }
        val parser = JSONTokener(body)
        val root = parser.nextValue() as? JSONObject ?: error("Invalid archive")
        require(parser.nextClean() == 0.toChar() && root.optString("format") == "speakgpt-memory-transfer" &&
            root.opt("version") == 1)
        val entries = root.getJSONArray("memories")
        require(entries.length() in 1..10000)
        val version = PendingReviewStorage(store).libraryVersion()
        val types = store.getMemoryTypes().map { it.typeId }.toSet()
        val names = store.getCompanions().groupBy { it.currentName.trim().lowercase() }
        val seen = HashSet<Triple<String,List<String>,String>>()
        store.readableDatabase.rawQuery("""SELECT m.scope,m.content,group_concat(c.companion_id)
            FROM memories m LEFT JOIN memory_companions c ON m.memory_id=c.memory_id
            WHERE m.status IN ('active','draft') GROUP BY m.memory_id""",emptyArray<String>()).use { c ->
            while(c.moveToNext()) seen.add(key(c.getString(0), c.getString(2)?.split(',').orEmpty(),c.getString(1)))
        }
        val date = MemoryStore.nowIso()
        val rows = ArrayList<Pair<MemoryRecord,JSONObject>>()
        val errors = ArrayList<TransferProblem>()
        var duplicates = 0
        for (i in 0 until entries.length()) {
            val raw = entries.opt(i)
            try {
                val entry = raw as? JSONObject ?: error("Expected a memory object")
                val content = (entry.opt("content") as? String)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: error("Missing memory content")
                val scope = entry.optString("scope")
                if (scope !in listOf("global","real_life","companion")) error("Unsupported or missing scope")
                val type = if (entry.isNull("type_id")) null else entry.optString("type_id")
                if (type != null && type !in types) error("Unknown memory type")
                fun strings(field: String): List<String> {
                    if (entry.isNull(field)) return emptyList()
                    val values = entry.optJSONArray(field) ?: error("Invalid $field")
                    return List(values.length()) { values.opt(it) as? String ?: error("Invalid $field") }
                }
                val tags = strings("tags")
                val targets = strings("target_names")
                if ((scope == "companion") != targets.isNotEmpty()) error("Missing or unexpected target")
                val ids = targets.map {
                    names[it.trim().lowercase()]?.singleOrNull()?.companionId
                        ?: error("Companion missing or ambiguous")
                }.distinct()
                val rating = if (entry.isNull("importance")) 0 else entry.opt("importance") as? Int
                    ?: error("Invalid importance")
                if (rating !in -2..3) error("Invalid importance")
                fun optional(field: String) = if (entry.isNull(field)) "" else
                    entry.opt(field) as? String ?: error("Invalid $field")
                val title = optional("title")
                val vibe = optional("vibe")
                val meta = JSONObject()
                for (field in listOf("first_known_at","last_confirmed_at","certainty","status"))
                    meta.put(field,optional(field))
                if (!seen.add(key(scope,ids,content))) { duplicates++; continue }
                val record = MemoryRecord(
                    memoryId = MemoryId.generate(MemoryId.Type.ASSOCIATIVE), status = "draft",
                    scope = scope, content = content, embeddingText = null, tagsJson = JSONArray(tags).toString(),
                    importance = rating, worldIds = emptyList(), roleplayCharacterIds = emptyList(),
                    campaignIds = emptyList(), projectIds = emptyList(), protectionJson = null,
                    modeHintsJson = "[]", createdAt = date, updatedAt = null, supersedes = null,
                    companionIds = ids, entityRefs = emptyList(), changeLog = emptyList(),
                    origin = "import", typeId = type, title = title, vibe = vibe
                )
                rows.add(record to meta)
            } catch (e: IllegalStateException) {
                errors.add(TransferProblem(i+1,e.message ?: "Invalid entry",JSONArray().put(raw).toString().drop(1).dropLast(1)))
            }
        }
        return ImportPlan(version,TransferReport(date,rows.size,duplicates,errors),rows)
    }

    fun save(store: MemoryStore, plan: ImportPlan) {
        val db = store.writableDatabase
        val batch = UUID.randomUUID().toString()
        val now = MemoryStore.nowIso()
        db.beginTransaction()
        try {
            check(PendingReviewStorage(store).libraryVersion() == plan.version)
            db.execSQL("CREATE TABLE IF NOT EXISTS transfer_metadata(memory_id TEXT PRIMARY KEY REFERENCES memories(memory_id) ON DELETE CASCADE,batch TEXT,details TEXT)")
            for ((row,meta) in plan.rows) {
                store.insertPendingMemory(row.copy(createdAt=now))
                db.execSQL("INSERT INTO memory_sources(source_id,memory_id,kind,attached_at,attached_by) VALUES (?,?,'import',?,'import')",
                    arrayOf(MemoryStore.newId(MemorySource.ID_PREFIX),row.memoryId,now))
                db.execSQL("INSERT INTO transfer_metadata VALUES (?,?,?)",arrayOf(row.memoryId,batch,meta.toString()))
            }
            db.execSQL("CREATE TABLE IF NOT EXISTS transfer_errors(position INTEGER PRIMARY KEY,reason TEXT,raw TEXT)")
            db.delete("transfer_errors",null,null)
            val reasons = plan.report.groups.keys.toList()
            val codes = reasons.withIndex().associate { it.value to it.index }
            plan.report.errors.forEach {
                db.execSQL("INSERT INTO transfer_errors VALUES (?,?,?)",arrayOf(it.index,codes.getValue(it.reason),it.raw))
            }
            store.setMeta("transfer_report","$now|${plan.rows.size}|${plan.report.duplicates}|${JSONArray(reasons)}")
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun report(store: MemoryStore): TransferReport? {
        val db = store.readableDatabase
        db.beginTransaction()
        try {
            val fields = store.getMeta("transfer_report")?.split('|') ?: return null
            val errors = ArrayList<TransferProblem>()
            val names = JSONArray(fields[3])
            val reasons = List(names.length()) { names.getString(it) }
            db.rawQuery("SELECT position,reason FROM transfer_errors ORDER BY position",emptyArray<String>()).use { c ->
                while(c.moveToNext()) errors.add(TransferProblem(c.getInt(0),reasons[c.getInt(1)],""))
            }
            db.setTransactionSuccessful()
            return TransferReport(fields[0], fields[1].toInt(), fields[2].toInt(), errors)
        } finally { db.endTransaction() }
    }

    // History needs only counts and positions. Read original text on demand.
    fun original(store: MemoryStore, date: String, position: Int): String =
        store.readableDatabase.rawQuery("""SELECT raw FROM transfer_errors
            WHERE position=? AND EXISTS (SELECT 1 FROM meta WHERE key='transfer_report' AND value LIKE ?)""",
            arrayOf(position.toString(),"$date|%")).use { c ->
            check(c.moveToFirst())
            c.getString(0)
        }

    fun exportInvalid(store: MemoryStore, report: TransferReport, writer: java.io.Writer) {
        val db = store.readableDatabase
        db.rawQuery("""SELECT raw FROM transfer_errors
            WHERE EXISTS (SELECT 1 FROM meta WHERE key='transfer_report' AND value LIKE ?)
            ORDER BY position""",arrayOf(report.date+"|%")).use { c ->
            check(c.count == report.errors.size)
            writer.write("""{"format":"speakgpt-memory-transfer","version":1,"memories":[""")
            var first = true
            while (c.moveToNext()) {
                if (!first) writer.write(",\n")
                writer.write(c.getString(0))
                first = false
            }
            writer.write("]}")
        }
    }

    fun clear(store: MemoryStore, date: String) {
        val db = store.writableDatabase
        db.beginTransaction()
        try {
            if (store.getMeta("transfer_report")?.substringBefore('|') == date) {
                db.delete("transfer_errors",null,null)
                store.deleteMeta("transfer_report")
            }
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
}
