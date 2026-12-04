package org.teslasoft.assistant.preferences.logstore

import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LogMigrationTest {

    @get:Rule val folder = TemporaryFolder()

    private val secret = SecretKeySpec(ByteArray(32) { (it * 7).toByte() }, "AES")
    private val now: LocalDateTime = LocalDateTime.of(2026, 12, 3, 16, 15)
    private fun entry(message: String) =
        "[${now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd h:mm a"))}] [Test] [INFO] $message\n"

    private val wide = LogRetention(500, 30)
    private lateinit var dir: File
    private lateinit var store: EncryptedLogStore

    /** The old preferences file: its values, whether it can be read, and what was removed from it. */
    private val old = HashMap<String, String>()
    private var oldReadable = true
    private var removalWorks = true
    private var oldReads = 0
    private val removed = HashSet<String>()

    @Before fun open() {
        dir = folder.newFolder("logs")
        store = EncryptedLogStore(dir, DiagnosticLogs.Entries, { secret }, now = { now })
    }

    private fun migration() = LogMigration(store, DiagnosticLogs.Entries, File(dir, "moved"), setOf("crash", "event", "memory"),
        oldValues = { oldReads++; if (!oldReadable) throw IllegalStateException("keystore"); HashMap(old) },
        removeOld = { names -> if (removalWorks) { removed += names; names.forEach(old::remove) }; removalWorks })

    @Test fun everyLogIsMovedOnceAndTheOldValuesAreRemovedOnlyAfterAll() {
        old["crash"] = entry("e1") + entry("e2\n  trace")
        old["event"] = entry("v1")
        old["last_memory_sample"] = "123|4|sample"
        assertTrue(migration().run())
        assertEquals(entry("e1") + entry("e2\n  trace"), store.read("crash", wide))
        assertEquals(entry("v1"), store.read("event", wide))
        assertEquals(setOf("crash", "event"), removed)
        assertEquals("values that are not logs stay", "123|4|sample", old["last_memory_sample"])
        assertTrue(migration().run())
        assertEquals("a finished move never reads the old file again", 1, oldReads)
    }

    @Test fun oldEntriesGoBeforeEntriesWrittenWhileTheOldFileCouldNotBeRead() {
        old["crash"] = entry("old")
        oldReadable = false
        assertFalse(migration().run())
        store.append("crash", entry("new"), wide)
        assertTrue(removed.isEmpty())
        oldReadable = true
        assertTrue(migration().run())
        assertEquals(entry("old") + entry("new"), store.read("crash", wide))
    }

    @Test fun aMoveInterruptedAfterWritingIsNotWrittenTwice() {
        old["crash"] = entry("a") + entry("b")
        // The previous process wrote the moved entries and died before recording it.
        assertTrue(store.prepend("crash", DiagnosticLogs.Entries.entries(old.getValue("crash"))))
        assertTrue(migration().run())
        assertEquals(entry("a") + entry("b"), store.read("crash", wide))
    }

    @Test fun aRemovalThatFailsIsTriedAgainWithoutMovingAnythingTwice() {
        old["event"] = entry("v")
        removalWorks = false
        assertFalse(migration().run())
        removalWorks = true
        assertTrue(migration().run())
        assertEquals(entry("v"), store.read("event", wide))
        assertEquals(setOf("event"), removed)
    }
}
