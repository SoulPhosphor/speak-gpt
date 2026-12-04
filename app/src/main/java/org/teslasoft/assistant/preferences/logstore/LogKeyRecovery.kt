/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.preferences.logstore

/**
 * Chooses the diagnostic logs' key from its two stored copies, so a damaged
 * or lost copy never makes the logs unreadable (Owner, Part A).
 *
 * The primary copy is locked by the app's master Keystore key; the backup
 * copy by a separate Keystore key used only for it. Either copy that reads
 * is used, and a copy that is missing or permanently unreadable is written
 * again from it, so there are two good copies afterwards. A copy that cannot
 * be read right now (Keystore busy, a read error) is left alone and tried
 * again later.
 *
 * Only when neither copy can ever be read again are the log files moved to a
 * quarantine folder, never deleted, and a new key made. A missing key with
 * no logs is the first use, and a key is made without any note.
 *
 * Pure Kotlin; [LogStoreKey] supplies the Keystore copies.
 */
internal class LogKeyRecovery(
    private val primary: KeyCopy,
    private val backup: KeyCopy,
    private val logsExist: () -> Boolean,
    /** Moves every log file aside; true when none is left in place. */
    private val quarantine: () -> Boolean,
    private val newKey: () -> ByteArray,
    /** Receives the approved note for the event log; called at most once per [resolve]. */
    private val report: (String) -> Unit
) {
    sealed interface CopyRead {
        class Readable(val raw: ByteArray) : CopyRead
        object Missing : CopyRead
        /** Can never be read again: damaged file, or its Keystore key gone or invalidated. */
        class Unreadable(val cause: String) : CopyRead
        /** Could not be read now, for a reason that can pass. */
        class NotNow(val cause: String) : CopyRead
    }

    interface KeyCopy {
        /** "primary" or "backup", as the note names it. */
        val name: String
        fun read(): CopyRead
        /** Stores [raw] in one step, replacing the copy. Throws when it could not. */
        fun write(raw: ByteArray)
    }

    /** The key's bytes, or null when no key can be used now (nothing is changed then). */
    fun resolve(): ByteArray? {
        val p = primary.read()
        val b = backup.read()
        // Two different readable keys cannot both be right; the primary is the
        // one every log was written with, and the backup is made again from it.
        if (p is CopyRead.Readable && b is CopyRead.Readable && !p.raw.contentEquals(b.raw)) {
            return repaired(p.raw, backup, CopyRead.Unreadable("it does not match the primary copy"))
        }
        if (p is CopyRead.Readable) return repaired(p.raw, backup, b)
        if (b is CopyRead.Readable) return repaired(b.raw, primary, p)
        if (p is CopyRead.NotNow || b is CopyRead.NotNow) return null

        val noLogs = p is CopyRead.Missing && b is CopyRead.Missing && !logsExist()
        if (!noLogs && !quarantine()) return null
        val raw = newKey()
        val stored = listOf(primary, backup).count { copy -> try { copy.write(raw); true } catch (_: Exception) { false } }
        if (stored == 0) return null
        if (!noLogs) report(resetNote(cause(p, b)))
        return raw
    }

    /** Writes [raw] to [other] again when it is missing or can never be read; returns [raw]. */
    private fun repaired(raw: ByteArray, other: KeyCopy, read: CopyRead): ByteArray {
        val cause = when (read) {
            is CopyRead.Missing -> "it is missing"
            is CopyRead.Unreadable -> read.cause
            else -> return raw
        }
        val written = try { other.write(raw); true } catch (_: Exception) { false }
        // A backup missing beside a readable primary is the first use after an
        // update, which made no backup yet; that is not a failure to report.
        val firstBackup = other === backup && read is CopyRead.Missing
        if (written && !firstBackup) report(restoredNote(other.name, cause))
        return raw
    }

    private fun cause(p: CopyRead, b: CopyRead): String {
        fun of(read: CopyRead) = when (read) {
            is CopyRead.Missing -> "missing"
            is CopyRead.Unreadable -> read.cause
            else -> "unknown"
        }
        return "primary: ${of(p)}; backup: ${of(b)}"
    }

    companion object {
        /** Owner wording, Part A. */
        fun resetNote(cause: String): String =
            "Diagnostic log key could not be read ($cause); a new key was made and unreadable logs were quarantined."

        /** Owner wording, Part A. */
        fun restoredNote(copy: String, cause: String): String =
            "Diagnostic log key $copy could not be read ($cause); it was restored from the other copy."
    }
}
