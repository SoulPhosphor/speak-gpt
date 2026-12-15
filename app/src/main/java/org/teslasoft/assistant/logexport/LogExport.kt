package org.teslasoft.assistant.logexport

import org.json.JSONArray
import org.json.JSONObject
import java.io.Writer
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A retained record, never a rendered or clipboard-derived entry. raw preserves multiline detail. */
data class ExportRecord(
    val source: String,
    val ordinal: Int,
    val timestamp: Instant?,
    val raw: String?,
    val tag: String? = null,
    val severity: String? = null,
    val fields: JSONObject? = null,
    val originalTimestamp: String? = null
)

enum class ExportUnit(val millis: Long) { MINUTES(60_000), HOURS(3_600_000), DAYS(86_400_000) }
enum class ExportFormat(val extension: String, val mime: String) {
    TXT("txt", "text/plain"), JSON("json", "application/json")
}

enum class ExportAnchor { PER_LOG, CURRENT_TIME, LATEST_SELECTED }

data class ExportOptions(
    val sources: Set<String> = emptySet(),
    val allRecords: Boolean = false,
    val duration: String = "30",
    val unit: ExportUnit = ExportUnit.MINUTES,
    val formats: Set<ExportFormat> = setOf(ExportFormat.TXT),
    val filter: String = "",
    val anchor: ExportAnchor = ExportAnchor.PER_LOG
) {
    /** Decimal durations are allowed; reject overflow and sub-millisecond windows. */
    fun durationMillis(): Long? = try {
        val number = duration.trim().takeIf { it.matches(Regex("[0-9]+(?:\\.[0-9]+)?")) }
            ?.let(::BigDecimal)
        val ms = number?.multiply(BigDecimal.valueOf(unit.millis))
        ms?.takeIf { it >= BigDecimal.ONE && it <= BigDecimal.valueOf(Long.MAX_VALUE) }
            ?.longValueExact()
    } catch (_: ArithmeticException) { null } catch (_: NumberFormatException) { null }

    fun toggleSource(id: String) = copy(sources = if (id in sources) sources - id else sources + id)
    fun toggleAll(ids: Set<String>) = copy(sources = if (sources.containsAll(ids)) emptySet() else ids)
    companion object {
        fun initial(source: String?, validIds: Set<String>) =
            ExportOptions(sources = setOfNotNull(source?.takeIf { it in validIds }))
    }
}

object LogExport {
    // Includes the ISO timestamps used by the oldest Logger version, plus all local header versions.
    private val header = Regex("""(?m)^\[(\d{4}-\d{2}-\d{2}[T ][^\]\r\n]+)](?=[ \r\n]|$)""")
    private val detail = Regex("""^ \[([^]\r\n]*)] \[(INFO|ERROR|WARNING|DEBUG|VERBOSE)](?: |$)""")
    private fun localFormats(locale: Locale) = listOf("uuuu-MM-dd h:mm a", "uuuu-MM-dd h:mm:ss a",
        "uuuu-MM-dd H:mm", "uuuu-MM-dd H:mm:ss").flatMap { pattern ->
        listOf(locale, Locale.US).distinct().map {
            DateTimeFormatter.ofPattern(pattern, it).withResolverStyle(java.time.format.ResolverStyle.STRICT)
        }
    }

    fun parse(source: String, text: String, zone: ZoneId, locale: Locale = Locale.getDefault()): List<ExportRecord> {
        if (text.isEmpty()) return emptyList()
        val headers = header.findAll(text).toList()
        if (headers.isEmpty()) return listOf(ExportRecord(source, 0, null, text))
        val formats = localFormats(locale)
        val out = mutableListOf<ExportRecord>()
        // Unlike the display splitter, retain any bytes before the first usable header.
        if (headers.first().range.first > 0)
            out += ExportRecord(source, out.size, null, text.substring(0, headers.first().range.first))
        headers.forEachIndexed { i, match ->
            val end = headers.getOrNull(i + 1)?.range?.first ?: text.length
            val raw = text.substring(match.range.first, end)
            val original = match.groupValues[1]
            val tail = detail.find(raw.substring(match.value.length))
            out += ExportRecord(source, out.size, timestamp(original, zone, formats), raw,
                tail?.groupValues?.get(1), tail?.groupValues?.get(2), originalTimestamp = original)
        }
        return out
    }

    private fun timestamp(value: String, zone: ZoneId, formats: List<DateTimeFormatter>): Instant? {
        if (value.getOrNull(10) == 'T') {
            runCatching { Instant.parse(value) }.getOrNull()?.let { return it }
            return runCatching { java.time.OffsetDateTime.parse(value).toInstant() }.getOrNull()
        }
        for (format in formats) {
            val local = runCatching { LocalDateTime.parse(value, format) }.getOrNull() ?: continue
            // An ambiguous DST overlap or nonexistent local time cannot identify an instant.
            val offsets = zone.rules.getValidOffsets(local)
            return offsets.singleOrNull()?.let { local.toInstant(it) }
        }
        return null
    }

    fun latest(records: List<ExportRecord>, reference: Instant): Map<String, Instant> {
        val ends = mutableMapOf<String, Instant>()
        for (record in records) {
            val time = record.timestamp ?: continue
            val last = ends[record.source]
            if (time <= reference && (last == null || time > last)) ends[record.source] = time
        }
        return ends
    }

    /** Anchor on selected, dated events before the text filter. Never let a
     * future timestamp or an unrelated source shift a shared window. */
    fun windowEnds(records: List<ExportRecord>, options: ExportOptions, reference: Instant): Map<String, Instant> {
        if (options.allRecords) return emptyMap()
        if (options.anchor == ExportAnchor.CURRENT_TIME) return options.sources.associateWith { reference }
        val selected = latest(records, reference).filterKeys { it in options.sources }
        if (options.anchor == ExportAnchor.PER_LOG) return selected
        val end = selected.values.maxOrNull() ?: return emptyMap()
        return options.sources.associateWith { end }
    }

    fun matching(records: List<ExportRecord>, options: ExportOptions, reference: Instant,
        ends: Map<String, Instant> = windowEnds(records, options, reference), sort: Boolean = true): List<ExportRecord> {
        val duration = if (options.allRecords) null else options.durationMillis() ?: return emptyList()
        val starts = duration?.let { ms -> ends.mapValues { it.value.minusMillis(ms) } }
        val terms = options.filter.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val selected = records.filter { r ->
            if (r.source !in options.sources) return@filter false
            if (starts != null) {
                val time = r.timestamp ?: return@filter false
                val start = starts[r.source] ?: return@filter false
                if (time < start || time > ends.getValue(r.source)) return@filter false
            }
            if (terms.isEmpty()) return@filter true
            val body = r.raw ?: r.fields?.toString().orEmpty()
            terms.any { body.contains(it, ignoreCase = true) }
        }
        return if (!sort) selected else selected
            .sortedWith(compareBy<ExportRecord> { it.timestamp == null }.thenBy { it.timestamp }
                .thenBy { it.source }.thenBy { it.ordinal })
    }

    fun blockingReason(options: ExportOptions, count: Int): Block? = when {
        options.sources.isEmpty() -> Block.NO_LOGS
        options.formats.isEmpty() -> Block.NO_FORMATS
        !options.allRecords && options.durationMillis() == null -> Block.INVALID_DURATION
        count == 0 -> Block.EMPTY
        else -> null
    }
    enum class Block { NO_LOGS, NO_FORMATS, INVALID_DURATION, EMPTY }

    data class Snapshot(val reference: Instant, val options: ExportOptions,
        val records: List<ExportRecord>, val sourceNames: Map<String, String>,
        val zone: ZoneId, val appVersion: String, val build: String,
        val ends: Map<String, Instant> = windowEnds(records, options, reference))

    private fun metadata(s: Snapshot) = JSONObject().apply {
        put("schema_version", 1)
        put("exported_at", s.reference.toString())
        put("app_version", s.appVersion)
        put("build", s.build)
        put("selected_logs", JSONObject(s.sourceNames))
        put("text_filter_applied", s.options.filter.isNotBlank())
        put("record_count", s.records.size)
        put("range", JSONObject().apply {
            put("type", if (s.options.allRecords) "all_retained" else "recent_time_period")
            if (!s.options.allRecords) {
                put("anchor", s.options.anchor.name.lowercase(Locale.ROOT))
                val duration = s.options.durationMillis()!!
                put("by_log", JSONObject().apply {
                    s.ends.forEach { (id, end) ->
                        put(id, JSONObject().put("from_inclusive", end.minusMillis(duration).toString())
                            .put("to_inclusive", end.toString()))
                    }
                })
                if (s.ends.values.distinct().size == 1) {
                    val end = s.ends.values.first()
                    put("from_inclusive", end.minusMillis(duration).toString())
                    put("to_inclusive", end.toString())
                }
            }
        })
        put("legacy_timestamp_zone_assumption", s.zone.id)
        put("timestamp_note", "Local log timestamps lack a stored zone; the export device zone is assumed. " +
            "Ambiguous, invalid and missing timestamps remain undated. Recent periods exclude undated records. " +
            "Legacy minute precision is retained; ties use source id and source order.")
    }

    /** Both writers consume the same immutable operation snapshot. Write one record at a time. */
    fun write(snapshot: Snapshot, format: ExportFormat, output: Writer) {
        val meta = metadata(snapshot)
        if (format == ExportFormat.JSON) {
            output.write("{\"metadata\":")
            output.write(meta.toString(2))
            output.write(",\"records\":[")
            snapshot.records.forEachIndexed { i, r ->
                if (i > 0) output.write(",")
                output.write(JSONObject().apply {
                    put("source", r.source)
                    put("source_name", snapshot.sourceNames.getValue(r.source))
                    put("source_order", r.ordinal)
                    put("timestamp", r.timestamp?.toString() ?: JSONObject.NULL)
                    r.originalTimestamp?.let { put("original_timestamp", it) }
                    r.tag?.let { put("tag", it) }
                    r.severity?.let { put("severity", it) }
                    r.raw?.let { put("raw", it) }
                    r.fields?.let { put("fields", it) }
                }.toString())
            }
            output.write("]}\n")
        } else {
            output.write("SpeakGPT Diagnostic Export\n")
            output.write(meta.toString(2))
            output.write("\n\n")
            snapshot.records.forEach { r ->
                output.write("[${r.timestamp ?: "Undated"}] ${snapshot.sourceNames.getValue(r.source)} (${r.source})\n")
                r.raw?.let { output.write(it); if (!it.endsWith("\n")) output.write("\n") }
                r.fields?.let { output.write(it.toString(2)); output.write("\n") }
                output.write("\n")
            }
        }
    }
}
