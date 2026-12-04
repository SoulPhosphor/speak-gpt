package org.teslasoft.assistant.preferences.logstore

import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.teslasoft.assistant.preferences.Logger

class EncryptedLogStoreTest {

    @get:Rule val folder = TemporaryFolder()

    private val secret: SecretKey = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
    private var keyAvailable = true
    private lateinit var dir: File
    private lateinit var store: EncryptedLogStore

    private val format = DateTimeFormatter.ofPattern("yyyy-MM-dd h:mm a")
    private val now: LocalDateTime = LocalDateTime.of(2026, 12, 3, 16, 15)
    private fun entry(message: String, at: LocalDateTime = now) = "[${at.format(format)}] [Test] [INFO] $message\n"

    private val wide = LogRetention(500, 30)

    @Before fun open() {
        dir = folder.newFolder("logs")
        store = newStore()
    }

    private fun newStore() = EncryptedLogStore(dir, DiagnosticLogs.Entries, { if (keyAvailable) secret else null }, now = { now })

    private fun file(log: String) = File(dir, "$log.log")

    @Test fun readingGivesBackExactlyTheTextThatWasLogged() {
        val lines = listOf(entry("first"), entry("second\n  at a multi-line trace"), "[${now.format(format)}]\nFunction: chat\n\n\n")
        lines.forEach { assertTrue(store.append("crash", it, wide)) }
        assertEquals(lines.joinToString(""), store.read("crash", wide))
        assertEquals("a new process reads the same", lines.joinToString(""), newStore().read("crash", wide))
    }

    @Test fun addingALineWritesOnlyThatLineToItsOwnLogsFile() {
        store.append("event", entry("voice"), wide)
        repeat(50) { store.append("crash", entry("error $it"), wide) }
        val voiceBefore = file("event").readBytes()
        val crashBefore = file("crash").length()
        val line = entry("one more")
        store.append("crash", line, wide)
        assertEquals("the file grows by one framed record", crashBefore + 4 + 12 + line.toByteArray().size + 16, file("crash").length())
        assertArrayEquals("another log's file is untouched", voiceBefore, file("event").readBytes())
    }

    @Test fun readingAppliesTheEntryLimitAsTrimmingTheWholeLogOnEveryWriteDid() {
        val three = LogRetention(3, 30)
        val lines = (1..4).map { entry("line $it") }
        lines.forEach { store.append("memory", it, three) }
        assertEquals(Logger.trimByEntries(lines.joinToString(""), 3, 30, now), store.read("memory", three))
        assertEquals(lines.drop(1).joinToString(""), store.read("memory", three))
    }

    @Test fun theFileIsRewrittenOnlyOnceItPassesItsLimitPlusAQuarter() {
        val eight = LogRetention(8, 30)
        assertEquals(10, eight.compactAbove)
        repeat(10) { store.append("system", entry("line $it"), eight) }
        assertEquals("no rewrite at the limit plus a quarter", 10, store.entries("system")!!.size)
        store.append("system", entry("line 10"), eight)
        assertEquals("rewritten to the limit once past it", 8, store.entries("system")!!.size)
        assertEquals((3..10).joinToString("") { entry("line $it") }, store.read("system", eight))
    }

    @Test fun anUnlimitedLogIsNeverRewritten() {
        val unlimited = LogRetention(Int.MAX_VALUE, 36500)
        assertEquals(Int.MAX_VALUE, unlimited.compactAbove)
        repeat(300) { store.append("image_gen", entry("image $it"), unlimited) }
        assertEquals(300, store.entries("image_gen")!!.size)
    }

    @Test fun aLogWithoutAnEntryLimitIsRewrittenOnceItsOldestEntryPassesItsDayLimitPlusAQuarter() {
        val tenDays = LogRetention(Int.MAX_VALUE, 10)
        assertEquals(13, tenDays.compactAfterDays)
        store.append("image_gen", entry("twelve days", now.minusDays(12)), tenDays)
        store.append("image_gen", entry("today"), tenDays)
        assertEquals("not yet past the day limit plus a quarter", 2, store.entries("image_gen")!!.size)
        assertEquals(entry("today"), store.read("image_gen", tenDays))

        store.clear("image_gen")
        store.append("image_gen", entry("fourteen days", now.minusDays(14)), tenDays)
        store.append("image_gen", entry("five days", now.minusDays(5)), tenDays)
        val reopened = newStore()
        reopened.append("image_gen", entry("today"), tenDays)
        assertEquals("rewritten with what the day limit keeps", listOf(entry("five days", now.minusDays(5)), entry("today")),
            reopened.entries("image_gen"))
    }

    @Test fun theAgeLimitCountsFromTheNewestEntryAsTheLastTrimDid() {
        val old = now.minusDays(40)
        store.append("crash", entry("old", old), wide)
        store.append("crash", entry("older but still in range", old.plusDays(20)), wide)
        assertEquals("nothing newer was written, so nothing has aged out",
            entry("old", old) + entry("older but still in range", old.plusDays(20)), store.read("crash", wide))
        store.append("crash", entry("today"), wide)
        assertEquals(entry("older but still in range", old.plusDays(20)) + entry("today"), store.read("crash", wide))
    }

    @Test fun aRecordCutShortWhenTheAppDiedIsSkippedAndRemovedBeforeTheNextLine() {
        store.append("event", entry("a"), wide)
        store.append("event", entry("b"), wide)
        val whole = file("event").length()
        FileOutputStream(file("event"), true).use { it.write(byteArrayOf(0, 0, 0, 60, 1, 2, 3)) }
        val reopened = newStore()
        assertEquals(entry("a") + entry("b"), reopened.read("event", wide))
        assertTrue(reopened.append("event", entry("c"), wide))
        assertEquals(entry("a") + entry("b") + entry("c"), newStore().read("event", wide))
        assertEquals(whole + 4 + 12 + entry("c").toByteArray().size + 16, file("event").length())
    }

    @Test fun aDamagedRecordIsSkippedAndTheRestOfTheLogStaysReadable() {
        listOf("a", "b", "c").forEach { store.append("crash", entry(it), wide) }
        RandomAccessFile(file("crash"), "rw").use { raf ->
            val at = 4L + 4 + 12 + 2
            raf.seek(at); val b = raf.read(); raf.seek(at); raf.write(b xor 0xFF)
        }
        assertEquals(entry("b") + entry("c"), newStore().read("crash", wide))
    }

    @Test fun withoutItsKeyALogReadsAsUnavailableAndNothingIsWritten() {
        store.append("crash", entry("kept"), wide)
        val before = file("crash").readBytes()
        keyAvailable = false
        val locked = newStore()
        assertNull(locked.read("crash", wide))
        assertFalse(locked.append("crash", entry("lost"), wide))
        assertArrayEquals(before, file("crash").readBytes())
    }

    @Test fun aRecordCopiedFromAnotherLogIsNotReadAsThatLog() {
        store.append("crash", entry("secret"), wide)
        file("crash").copyTo(file("event"))
        assertEquals("", newStore().read("event", wide))
    }

    @Test fun aDurableLineIsWrittenLikeAnyOther() {
        assertTrue(store.append("crash", entry("before restart"), wide, durable = true))
        assertEquals(entry("before restart"), newStore().read("crash", wide))
    }

    @Test fun aRewriteChangesOnlyItsOwnLogFromItsKeptText() {
        store.append("event", entry("voice"), wide)
        listOf("x1", "y", "x2", "x3").forEach { store.append("crash", entry(it), wide) }
        assertTrue(store.rewrite("crash", wide) { kept -> kept.replace(entry("x1"), "") })
        assertEquals(entry("y") + entry("x2") + entry("x3"), store.read("crash", wide))
        assertEquals(entry("voice"), store.read("event", wide))
    }

    @Test fun clearingRemovesEveryEntryOfThatLogOnly() {
        store.append("crash", entry("a"), wide)
        store.append("event", entry("b"), wide)
        assertTrue(store.clear("crash"))
        assertEquals("", store.read("crash", wide))
        assertEquals(entry("b"), store.read("event", wide))
        store.append("crash", entry("after"), wide)
        assertEquals(entry("after"), store.read("crash", wide))
    }

    @Test fun splittingEntriesGivesTheExactTextBack() {
        val text = "preamble\n" + entry("a") + "[${now.format(format)}]\nFunction: x\n\n\n" + entry("b\n  trace")
        val parts = Logger.splitEntries(text)
        assertEquals(4, parts.size)
        assertEquals(text, parts.joinToString(""))
    }
    @Test fun quarantineMovesEveryLogFileUnchangedAndANewKeyStartsCleanLogs() {
        store.append("crash", entry("old crash"), wide)
        store.append("event", entry("old event"), wide)
        val crashBytes = file("crash").readBytes()
        assertTrue(store.hasLogFiles())
        assertTrue(store.quarantineAll("20261204-101500"))
        assertFalse("no log file left in place", store.hasLogFiles())
        val kept = File(File(File(dir, "quarantine"), "20261204-101500"), "crash.log")
        assertArrayEquals("moved, never deleted or changed", crashBytes, kept.readBytes())
        assertTrue(File(kept.parentFile, "event.log").exists())
        // The store forgot what it knew of the old files: a new line starts a new file.
        assertTrue(store.append("crash", entry("after"), wide))
        assertEquals(entry("after"), store.read("crash", wide))
    }
}
