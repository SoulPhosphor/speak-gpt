package org.teslasoft.assistant.logexport

import org.junit.Assert.*
import org.junit.Test
import java.io.StringWriter
import java.time.Instant
import java.time.ZoneOffset

class LogExportSourcesTest {
    @Test fun allRetainedRecordsComeFromOneSourceReadAndBothFormatsKeepTheCapturedState() {
        var reads = 0
        val stored = mutableMapOf("event" to (0 until 2500).joinToString("") {
            "[2026-12-01 3:45 PM] [Voice] [INFO] saved $it\nstack $it\n"
        }, "crash" to "[2026-12-01 3:44 PM] [Failure] [ERROR] earlier\n")
        val selected = setOf("event", "crash", "damaged_chat")
        val capture = LogExportSources.capture(ZoneOffset.UTC, selected, { reads++; stored.toMap() }, {
            """[{"operation":"READ","detected_at":1796140800000,"future_field":{"known":true},"chats":[{"chat_id":"stable-id"}]}]"""
        })
        assertTrue(capture.unavailable.isEmpty())
        assertEquals(2502, capture.records.size)
        assertEquals(1, reads)
        stored["event"] = "cleared while the save picker was open"
        val snapshot = LogExport.Snapshot(Instant.parse("2026-12-01T16:00:00Z"),
            ExportOptions(selected, allRecords = true, formats = ExportFormat.entries.toSet()), capture.records,
            selected.associateWith { it }, ZoneOffset.UTC, "beta", "fixture")
        for (format in ExportFormat.entries) {
            val output = StringWriter().also { LogExport.write(snapshot, format, it) }.toString()
            assertTrue(output.contains("saved 2499"))
            assertTrue(output.contains("future_field"))
            assertFalse(output.contains("cleared while"))
        }
        assertEquals(1, reads)
    }

    @Test fun unavailableSourcesAreExplicitAndUnselectedSourcesAreNeverRead() {
        val readable = LogExportSources.capture(ZoneOffset.UTC, setOf("event"), {
            mapOf("event" to "undated diagnostic")
        }, { error("Unselected damaged log must not be touched") })
        assertTrue(readable.unavailable.isEmpty())
        assertEquals("undated diagnostic", readable.records.single().raw)
        val locked = LogExportSources.capture(ZoneOffset.UTC, setOf("event", "damaged_chat"), {
            throw IllegalStateException("Keystore unavailable")
        }, { "[]" })
        assertEquals(setOf("event"), locked.unavailable)
        assertTrue(locked.records.isEmpty())
        val damaged = LogExportSources.capture(ZoneOffset.UTC, setOf("damaged_chat"), {
            error("Unselected text logs must not be touched")
        }, { "preserved unparsable record" })
        assertEquals("preserved unparsable record", damaged.records.single().raw)
        assertNull(damaged.records.single().timestamp)
    }

    @Test fun anUnreadableLogIsUnavailableAloneAndOnlySelectedLogsAreRead() {
        var asked: Set<String>? = null
        val capture = LogExportSources.capture(ZoneOffset.UTC, setOf("crash", "memory", "damaged_chat"), { logs ->
            asked = logs
            mapOf("crash" to "[2026-12-01 3:44 PM] [Failure] [ERROR] readable\n", "memory" to null)
        }, { "[]" })
        assertEquals(setOf("crash", "memory"), asked)
        assertEquals(setOf("memory"), capture.unavailable)
        assertEquals("crash", capture.records.single().source)
    }
}
