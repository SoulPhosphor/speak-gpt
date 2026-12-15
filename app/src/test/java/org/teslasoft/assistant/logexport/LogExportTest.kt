package org.teslasoft.assistant.logexport

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.StringWriter
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class LogExportTest {
    private val zone = ZoneOffset.UTC
    private val now = Instant.parse("2026-12-01T16:00:00Z")
    private val ids = setOf("crash", "event")
    private fun options() = ExportOptions(sources = ids)

    @Test fun sharedWindowsUseSelectedSourcesBeforeFilteringAndExcludeFutureEvents() {
        val latest = now.minusSeconds(7200)
        val yesterday = ExportRecord("event", 0, now.minusSeconds(86400), "match")
        val edge = ExportRecord("crash", 0, latest.minusSeconds(1800), "match")
        val rows = listOf(yesterday, edge, ExportRecord("crash", 1, latest, "other"),
            ExportRecord("event", 1, now.plusSeconds(1), "match"),
            ExportRecord("event", 2, null, "match"), ExportRecord("ignored", 0, now, "match"))
        val original = options().copy(filter = "match")
        assertEquals(listOf(yesterday, edge), LogExport.matching(rows, original, now))
        val current = original.copy(anchor = ExportAnchor.CURRENT_TIME)
        assertTrue(LogExport.matching(rows, current, now).isEmpty())
        assertEquals(ids.associateWith { now }, LogExport.windowEnds(rows, current, now))
        val shared = original.copy(anchor = ExportAnchor.LATEST_SELECTED)
        val ends = LogExport.windowEnds(rows, shared, now)
        val selected = LogExport.matching(rows, shared, now, ends)
        assertEquals(listOf(edge), selected)
        assertEquals(ids.associateWith { latest }, ends)
        val output = StringWriter()
        LogExport.write(LogExport.Snapshot(now, shared, selected, ids.associateWith { it },
            zone, "beta", "test", ends), ExportFormat.JSON, output)
        val range = JSONObject(output.toString()).getJSONObject("metadata").getJSONObject("range")
        assertEquals("latest_selected", range.getString("anchor"))
        assertEquals(latest.toString(), range.getString("to_inclusive"))
        assertEquals(2, range.getJSONObject("by_log").length())
        assertTrue(LogExport.windowEnds(emptyList(), shared, now).isEmpty())
    }

    @Test fun entryPointsAndSelectionsPreserveIndependentSettings() {
        assertTrue(ExportOptions.initial(null, ids).sources.isEmpty())
        assertEquals(setOf("event"), ExportOptions.initial("event", ids).sources)
        assertTrue(ExportOptions.initial("unknown", ids).sources.isEmpty())
        val selected = ExportOptions.initial("event", ids).toggleSource("crash")
        assertEquals(ids, selected.sources)
        assertEquals(setOf("crash"), selected.toggleSource("event").sources)
        assertEquals(emptySet<String>(), selected.toggleAll(ids).sources)
        assertEquals(ids, selected.toggleAll(ids).toggleAll(ids).sources)
        assertEquals(ids, selected.copy(duration = "2", unit = ExportUnit.DAYS, allRecords = true,
            formats = setOf(ExportFormat.JSON)).sources)
        assertFalse(selected.allRecords)
        assertEquals(1_800_000L, selected.durationMillis())
        assertEquals(setOf(ExportFormat.TXT), selected.formats)
    }

    @Test fun unitConversionsAndInvalidDurationsAreSafe() {
        assertEquals(90_000L, options().copy(duration = "1.5").durationMillis())
        assertEquals(7_200_000L, options().copy(duration = "2", unit = ExportUnit.HOURS).durationMillis())
        assertEquals(172_800_000L, options().copy(duration = "2", unit = ExportUnit.DAYS).durationMillis())
        listOf("", " ", "0", "-1", "NaN", "Infinity", "1e99999", "1.2.3", "9999999999999999999999999", ".", "0.00000001")
            .forEach { assertNull(it, options().copy(duration = it).durationMillis()) }
        assertNull(options().copy(duration = "9223372036854775807", unit = ExportUnit.DAYS).durationMillis())
    }

    @Test fun inclusiveBoundariesExcludeFutureTimes() {
        val records = listOf(-1_800_001L, -1_800_000L, -1L, 0L, 1L).mapIndexed { index, delta ->
            ExportRecord(if (index % 2 == 0) "event" else "crash", index, now.plusMillis(delta), "r$index")
        } + ExportRecord("event", 6, null, "undated")
        // Event ends one millisecond before crash. r0 is exactly on its own lower
        // boundary. Both earlier entries and the future r4 must be excluded.
        val outside = records + ExportRecord("event", 7, now.minusMillis(1_800_002), "before-event") +
            ExportRecord("crash", 8, now.minusMillis(1_800_001), "before-crash")
        assertEquals(listOf("r0", "r1", "r2", "r3"), LogExport.matching(outside, options(), now).map { it.raw })
        assertEquals(8, LogExport.matching(outside, options().copy(allRecords = true, duration = "invalid"), now).size)
    }

    @Test fun idleSourcesUseSeparateLastActivityBeforeFiltering() {
        val records = LogExport.parse("crash", """
            [2026-12-01 2:59 PM] [ScreenFreeze] [ERROR] too early
            [2026-12-01 3:00 PM] [ScreenFreeze] [ERROR] keep
              stack line
            [2026-12-01 3:30 PM] [Other] [INFO] end
        """.trimIndent(), zone) + LogExport.parse("event", "[2026-12-01 8:30 AM] [Voice] [WARNING] keep", zone)
        val later = Instant.parse("2026-12-01T18:00:00Z")
        val options = options().copy(filter = "screenfreeze, [warning]")
        val selected = LogExport.matching(records, options, later)
        assertEquals(listOf("event", "crash"), selected.map { it.source })
        assertTrue(selected.last().raw!!.contains("stack line"))
        val snapshot = LogExport.Snapshot(later, options, selected, ids.associateWith { it }, zone,
            "beta", "test", LogExport.latest(records, later))
        val output = StringWriter()
        LogExport.write(snapshot, ExportFormat.JSON, output)
        val range = JSONObject(output.toString()).getJSONObject("metadata").getJSONObject("range").getJSONObject("by_log")
        assertEquals("2026-12-01T15:00:00Z", range.getJSONObject("crash").getString("from_inclusive"))
        assertEquals("2026-12-01T08:30:00Z", range.getJSONObject("event").getString("to_inclusive"))
    }

    @Test fun redactionReadsOnlyCredentialSlotsAndKeepsProfileLabels() {
        val slots = mapOf("api_endpoint" to "work_api_key", "api" to "api_key")
        val redact = LogExportSources.redactor(setOf("work")) { file, key ->
            assertEquals(slots.getValue(file), key)
            if (file == "api") "old-value" else "private-value"
        }
        assertEquals("Work [redacted] [redacted]", redact.text("Work private-value old-value"))
    }

    @Test fun localIsoAndLegacyHeadersPreserveAllBytesIncludingOrphansAndStackTraces() {
        val raw = "preamble\n" +
            "[2026-12-01 3:31 PM] [Voice] [ERROR] boom\n\tat Thing.call(Thing.kt:8)\nCaused by: details\n" +
            "[2026-12-01 15:40:20] [Tag] [INFO] old clock\n" +
            "[2026-12-01T15:55:00.123Z]\nProvider: Test\nstatus: 503\n"
        val records = LogExport.parse("event", raw, zone)
        assertEquals(4, records.size)
        assertEquals(raw, records.joinToString("") { it.raw.orEmpty() })
        assertNull(records[0].timestamp)
        assertEquals("ERROR", records[1].severity)
        assertEquals("Voice", records[1].tag)
        assertEquals(Instant.parse("2026-12-01T15:31:00Z"), records[1].timestamp)
        assertEquals(Instant.parse("2026-12-01T15:40:20Z"), records[2].timestamp)
        assertEquals(Instant.parse("2026-12-01T15:55:00.123Z"), records[3].timestamp)
        assertTrue(records[1].raw!!.contains("Caused by: details"))
        assertEquals(3, LogExport.matching(records, options(), now).size)
        assertEquals(1, LogExport.parse("event", "no timestamp", zone).size)
        assertTrue(LogExport.parse("event", "", zone).isEmpty())
    }

    @Test fun invalidAndDstAmbiguousTimesStayUndatedInsteadOfInventingAnInstant() {
        val chicago = ZoneId.of("America/Chicago")
        listOf("2026-11-01 1:30 AM", "2026-03-08 2:30 AM", "2026-02-30 1:30 PM").forEach {
            assertNull(LogExport.parse("event", "[$it] [Tag] [INFO] diagnostic\n", chicago).single().timestamp)
        }
        assertEquals(Instant.parse("2026-12-01T21:31:00Z"),
            LogExport.parse("event", "[2026-12-01 3:31 PM] text", chicago).single().timestamp)
    }

    @Test fun localizedLoggerMarkersAndLegacyEnglishMarkersBothRemainDated() {
        val locale = java.util.Locale.JAPANESE
        val time = java.time.LocalDateTime.of(2026, 12, 1, 15, 45)
        val marker = time.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd h:mm a", locale))
        val records = LogExport.parse("event", "[$marker] [Voice] [INFO] local\n" +
            "[2026-12-01 3:46 PM] [Voice] [INFO] legacy\n", zone, locale)
        assertEquals(2, LogExport.matching(records, options(), now).size)
        assertEquals(Instant.parse("2026-12-01T15:45:00Z"), records.first().timestamp)
        assertEquals(Instant.parse("2026-12-01T15:46:00Z"), records.last().timestamp)
    }

    @Test fun retainedHistoryIsNotCappedAtDisplayOrClipboardLimits() {
        val raw = (0 until 4500).joinToString("") { "[2026-12-01 3:31 PM] [T] [INFO] record $it\n" }
        val records = LogExport.parse("event", raw, zone)
        val selected = LogExport.matching(records, options().copy(allRecords = true), now)
        assertEquals(4500, selected.size)
        assertTrue(selected.first().raw!!.contains("record 0\n"))
        assertTrue(selected.last().raw!!.contains("record 4499\n"))
    }

    @Test fun timelineTiesAreDeterministicAndUndatedRecordsComeLast() {
        val records = listOf(ExportRecord("event", 2, now, "third"), ExportRecord("crash", 0, now, "first"),
            ExportRecord("event", 1, now, "second"), ExportRecord("crash", 1, null, "last"),
            ExportRecord("crash", 4, now.minusSeconds(10), "earliest"))
        val expected = listOf("earliest", "first", "second", "third", "last")
        assertEquals(expected, LogExport.matching(records, options().copy(allRecords = true), now).map { it.raw })
        assertEquals(expected, LogExport.matching(records.reversed(), options().copy(allRecords = true), now).map { it.raw })
    }

    @Test fun emptyAndInvalidSelectionsHaveExplicitReasons() {
        assertEquals(LogExport.Block.NO_LOGS, LogExport.blockingReason(ExportOptions(), 0))
        assertEquals(LogExport.Block.NO_FORMATS, LogExport.blockingReason(options().copy(formats = emptySet()), 8))
        assertEquals(LogExport.Block.INVALID_DURATION, LogExport.blockingReason(options().copy(duration = "-2"), 8))
        assertEquals(LogExport.Block.EMPTY, LogExport.blockingReason(options(), 0))
        assertNull(LogExport.blockingReason(options(), 1))
    }

    @Test fun bothFormatsCarryTheSameSnapshotAndNativeFieldsWithoutTruncation() {
        val stack = "[2026-12-01 3:31 PM] [Failure] [ERROR] " + "detail ".repeat(2000) + "\n\tat Call.file:12\n"
        val native = JSONObject().put("detected_at", now.toEpochMilli())
            .put("operation", "READ").put("chats", JSONArray().put(JSONObject().put("chat_id", "stable-id").put("irreparable", true)))
        val records = LogExport.parse("event", stack, zone) + ExportRecord("crash", 0, now, null, fields = native)
        val snapshot = LogExport.Snapshot(now, options().copy(formats = ExportFormat.entries.toSet()), records,
            mapOf("event" to "Voice Debug Log", "crash" to "Error Log"), zone, "4.38-beta", "fixture")
        fun write(format: ExportFormat) = StringWriter().also { LogExport.write(snapshot, format, it) }.toString()
        val text = write(ExportFormat.TXT)
        val json = JSONObject(write(ExportFormat.JSON))
        assertEquals(1, json.getJSONObject("metadata").getInt("schema_version"))
        assertEquals(now.toString(), json.getJSONObject("metadata").getString("exported_at"))
        val rows = json.getJSONArray("records")
        assertEquals(2, rows.length())
        assertEquals(stack, rows.getJSONObject(0).getString("raw"))
        assertTrue(text.contains(stack))
        assertTrue(text.contains("stable-id"))
        assertTrue(rows.getJSONObject(1).getJSONObject("fields").getJSONArray("chats").getJSONObject(0).getBoolean("irreparable"))
        val range = json.getJSONObject("metadata").getJSONObject("range")
        assertFalse(range.has("from_inclusive"))
        for (record in records) {
            val window = range.getJSONObject("by_log").getJSONObject(record.source)
            val end = Instant.parse(window.getString("to_inclusive"))
            assertEquals(record.timestamp, end)
            assertEquals(end.minusSeconds(1800), Instant.parse(window.getString("from_inclusive")))
            assertTrue(text.contains(end.minusSeconds(1800).toString()))
        }
    }

    @Test fun deletedCredentialSentinelsDoNotRedactDiagnosticNulls() {
        val record = ExportRecord("event", 0, now, "value=null; nullable state", fields = JSONObject().put("value", JSONObject.NULL))
        val cleaned = LogExportRedactor(listOf("", "null", "actual-saved-secret")).record(record)
        assertEquals(record.raw, cleaned.raw)
        assertTrue(cleaned.fields!!.isNull("value"))
        assertEquals("[redacted]", LogExportRedactor(listOf("actual-saved-secret")).text("actual-saved-secret"))
    }

    @Test fun credentialsAreRemovedFromRawNestedFieldsAndBothFilesWithoutLosingDiagnostics() {
        val redactor = LogExportRedactor(listOf("unusualSavedCredential"))
        val raw = "Authorization: Bearer abc123\nCookie: session=one; other=two\n" +
            "api_key=unusualSavedCredential https://user:pass@example.test?access_token=secretValue\n" +
            "{\"headers\":{\"Authorization\":\"Bearer authValue\"},\"password\":\"my secret words\",\"message\":\"error remains\"}\n" +
            "sk-123456789abc\n\tat Stack.keep(Stack.kt:4)\n"
        val native = JSONObject().put("secret", "native secret").put("details", JSONObject().put("password", "nested"))
            .put("count", 22).put("message", "useful diagnostic")
        val record = redactor.record(ExportRecord("event", 0, now, raw, fields = native))
        val snapshot = LogExport.Snapshot(now, options(), listOf(record), mapOf("event" to "Voice Debug Log"), zone, "beta", "fixture")
        for (format in ExportFormat.entries) {
            val output = StringWriter().also { LogExport.write(snapshot, format, it) }.toString()
            listOf("abc123", "session=one", "other=two", "unusualSavedCredential", "user:pass", "secretValue", "authValue", "my secret words", "sk-123456789abc", "native secret", "nested")
                .forEach { assertFalse("$format leaked $it", output.contains(it)) }
            assertTrue(output.contains("Stack.kt:4"))
            assertTrue(output.contains("error remains"))
            assertTrue(output.contains("useful diagnostic"))
        }
        assertEquals("native secret", native.getString("secret")) // Never mutate the source snapshot.
    }
}
