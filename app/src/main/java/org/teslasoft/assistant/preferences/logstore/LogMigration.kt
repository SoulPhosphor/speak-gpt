/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.preferences.logstore

import java.io.File
import java.io.FileOutputStream

/**
 * Moves the logs kept in the old encrypted preferences file into the log
 * store once, before the store is used.
 *
 * Each log's old entries are placed before anything the store already holds
 * for it, and the log is recorded as moved in [stateFile]. A log whose old
 * entries already open its file (a move that was interrupted after writing)
 * is not written again, so resuming never duplicates entries. The old values
 * are removed only after every log was moved, and the move is recorded as
 * complete only after they were removed. When the old file cannot be read,
 * nothing is removed and the move is tried again in the next process.
 */
internal class LogMigration(
    private val store: EncryptedLogStore,
    private val format: LogEntryFormat,
    private val stateFile: File,
    private val logs: Set<String>,
    /** Every value of the old file; throws when it cannot be read now. */
    private val oldValues: () -> Map<String, String>,
    /** Removes these logs' old values; true when removed. */
    private val removeOld: (Set<String>) -> Boolean
) {
    /** True when every log has been moved and the old values removed. */
    fun run(): Boolean {
        val moved = readState()
        if (COMPLETE in moved) return true
        val old = try { oldValues() } catch (_: Exception) { return false }
        for (log in logs) {
            if (log in moved) continue
            val text = old[log].orEmpty()
            if (text.isNotEmpty()) {
                val entries = format.entries(text)
                val present = store.entries(log) ?: return false
                val alreadyMoved = present.size >= entries.size && present.subList(0, entries.size) == entries
                if (!alreadyMoved && !store.prepend(log, entries)) return false
            }
            moved += log
            if (!writeState(moved)) return false
        }
        val stored = logs.filter { old.containsKey(it) }.toSet()
        if (stored.isNotEmpty() && !removeOld(stored)) return false
        moved += COMPLETE
        return writeState(moved)
    }

    private fun readState(): MutableSet<String> =
        try { if (stateFile.exists()) stateFile.readLines().filter { it.isNotBlank() }.toMutableSet() else HashSet() }
        catch (_: Exception) { HashSet() }

    private fun writeState(moved: Set<String>): Boolean = try {
        stateFile.parentFile?.mkdirs()
        val temp = File(stateFile.parentFile, stateFile.name + ".tmp")
        FileOutputStream(temp).use { out ->
            out.write(moved.sorted().joinToString("\n").toByteArray(Charsets.UTF_8))
            out.flush(); out.fd.sync()
        }
        temp.renameTo(stateFile)
    } catch (_: Exception) {
        false
    }

    private companion object {
        const val COMPLETE = "#complete"
    }
}
