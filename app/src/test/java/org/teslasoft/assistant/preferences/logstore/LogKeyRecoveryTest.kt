package org.teslasoft.assistant.preferences.logstore

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.preferences.logstore.LogKeyRecovery.CopyRead

class LogKeyRecoveryTest {

    private val old = ByteArray(32) { 1 }
    private val fresh = ByteArray(32) { 9 }

    /** A stored copy whose next read and write results the test sets. */
    private class Copy(override val name: String, var read: CopyRead, var writable: Boolean = true) : LogKeyRecovery.KeyCopy {
        val written = ArrayList<ByteArray>()
        override fun read(): CopyRead = read
        override fun write(raw: ByteArray) {
            check(writable) { "write failed" }
            written += raw
            read = CopyRead.Readable(raw)
        }
    }

    private var logs = true
    private var quarantined = 0
    private var quarantineWorks = true
    private val notes = ArrayList<String>()

    private fun recovery(primary: Copy, backup: Copy) = LogKeyRecovery(primary, backup,
        logsExist = { logs }, quarantine = { quarantined++; if (quarantineWorks) logs = false; quarantineWorks },
        newKey = { fresh }, report = { notes += it })

    @Test fun twoGoodCopiesAreUsedAndNothingIsWrittenOrNoted() {
        val p = Copy("primary", CopyRead.Readable(old)); val b = Copy("backup", CopyRead.Readable(old))
        assertArrayEquals(old, recovery(p, b).resolve())
        assertTrue(p.written.isEmpty() && b.written.isEmpty() && notes.isEmpty())
    }

    @Test fun aMissingPrimaryIsRestoredFromTheBackupInsteadOfMakingANewKey() {
        val p = Copy("primary", CopyRead.Missing); val b = Copy("backup", CopyRead.Readable(old))
        assertArrayEquals("every existing log stays readable", old, recovery(p, b).resolve())
        assertArrayEquals(old, p.written.single())
        assertEquals(0, quarantined)
        assertEquals(listOf(LogKeyRecovery.restoredNote("primary", "it is missing")), notes)
    }

    @Test fun aDamagedPrimaryIsRestoredFromTheBackup() {
        val p = Copy("primary", CopyRead.Unreadable("AEADBadTagException")); val b = Copy("backup", CopyRead.Readable(old))
        assertArrayEquals(old, recovery(p, b).resolve())
        assertArrayEquals(old, p.written.single())
        assertEquals("Diagnostic log key primary could not be read (AEADBadTagException); it was restored from the other copy.", notes.single())
    }

    @Test fun aDamagedBackupIsRestoredFromThePrimary() {
        val p = Copy("primary", CopyRead.Readable(old)); val b = Copy("backup", CopyRead.Unreadable("its Keystore key is gone"))
        assertArrayEquals(old, recovery(p, b).resolve())
        assertArrayEquals(old, b.written.single())
        assertEquals(LogKeyRecovery.restoredNote("backup", "its Keystore key is gone"), notes.single())
    }

    @Test fun theFirstUseAfterTheUpdateMakesTheBackupWithoutANote() {
        val p = Copy("primary", CopyRead.Readable(old)); val b = Copy("backup", CopyRead.Missing)
        assertArrayEquals(old, recovery(p, b).resolve())
        assertArrayEquals(old, b.written.single())
        assertTrue(notes.isEmpty())
    }

    @Test fun aBackupThatDiffersFromThePrimaryIsMadeAgainFromThePrimary() {
        val p = Copy("primary", CopyRead.Readable(old)); val b = Copy("backup", CopyRead.Readable(fresh))
        assertArrayEquals(old, recovery(p, b).resolve())
        assertArrayEquals(old, b.written.single())
        assertEquals(1, notes.size)
    }

    @Test fun aRepairThatCannotBeWrittenStillUsesTheGoodCopyAndNotesNothing() {
        val p = Copy("primary", CopyRead.Unreadable("the file is damaged"), writable = false); val b = Copy("backup", CopyRead.Readable(old))
        assertArrayEquals(old, recovery(p, b).resolve())
        assertTrue(notes.isEmpty())
    }

    @Test fun aCopyThatCannotBeReadNowIsNeverRepairedOrReplaced() {
        val p = Copy("primary", CopyRead.NotNow("KeyStoreException")); val b = Copy("backup", CopyRead.Unreadable("x"))
        assertNull("no key now; tried again later", recovery(p, b).resolve())
        assertTrue(p.written.isEmpty() && b.written.isEmpty())
        assertEquals(0, quarantined)
        // A readable copy beside one that cannot be read now is used, and the other is left alone.
        val p2 = Copy("primary", CopyRead.NotNow("KeyStoreException")); val b2 = Copy("backup", CopyRead.Readable(old))
        assertArrayEquals(old, recovery(p2, b2).resolve())
        assertTrue(p2.written.isEmpty() && notes.isEmpty())
    }

    @Test fun onlyWhenBothCopiesAreLostAreTheLogsQuarantinedAndANewKeyMade() {
        val p = Copy("primary", CopyRead.Unreadable("AEADBadTagException")); val b = Copy("backup", CopyRead.Missing)
        assertArrayEquals(fresh, recovery(p, b).resolve())
        assertEquals(1, quarantined)
        assertArrayEquals(fresh, p.written.single()); assertArrayEquals(fresh, b.written.single())
        assertEquals("Diagnostic log key could not be read (primary: AEADBadTagException; backup: missing); " +
            "a new key was made and unreadable logs were quarantined.", notes.single())
    }

    @Test fun bothCopiesMissingBesideExistingLogsQuarantinesThem() {
        val p = Copy("primary", CopyRead.Missing); val b = Copy("backup", CopyRead.Missing)
        assertArrayEquals(fresh, recovery(p, b).resolve())
        assertEquals(1, quarantined)
        assertEquals(1, notes.size)
    }

    @Test fun theVeryFirstUseMakesAKeyWithoutQuarantineOrNote() {
        logs = false
        val p = Copy("primary", CopyRead.Missing); val b = Copy("backup", CopyRead.Missing)
        assertArrayEquals(fresh, recovery(p, b).resolve())
        assertEquals(0, quarantined)
        assertTrue(notes.isEmpty())
        assertEquals(1, p.written.size); assertEquals(1, b.written.size)
    }

    @Test fun aQuarantineThatFailsMakesNoNewKey() {
        quarantineWorks = false
        val p = Copy("primary", CopyRead.Unreadable("x")); val b = Copy("backup", CopyRead.Unreadable("y"))
        assertNull(recovery(p, b).resolve())
        assertTrue("the unreadable logs are never written over", p.written.isEmpty() && b.written.isEmpty())
        assertTrue(notes.isEmpty())
    }

    @Test fun aNewKeyStoredInOnlyOneCopyIsStillUsedAndTheOtherIsRepairedNextTime() {
        val p = Copy("primary", CopyRead.Unreadable("x"), writable = false); val b = Copy("backup", CopyRead.Unreadable("y"))
        assertArrayEquals(fresh, recovery(p, b).resolve())
        assertEquals(1, notes.size)
        p.writable = true
        assertArrayEquals(fresh, recovery(p, b).resolve())
        assertArrayEquals(fresh, p.written.single())
    }
}
