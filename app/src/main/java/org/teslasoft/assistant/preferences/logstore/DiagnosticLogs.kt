/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.preferences.logstore

import android.content.Context
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import org.teslasoft.assistant.preferences.EncryptedPreferences
import org.teslasoft.assistant.preferences.Logger

/**
 * Where [Logger] keeps its logs: one [EncryptedLogStore] for the process, in
 * the app's no-backup files. The logs held in the old shared encrypted
 * preferences file are moved into it the first time it is used (see
 * [LogMigration]); the memory checkpoint and exit marker stay in that file.
 *
 * Every call is best-effort: a failure reads as unavailable (null) or not
 * written (false) and never reaches the caller as an exception.
 */
object DiagnosticLogs {
    /** Every log kept in the old preferences file under its own key. */
    internal val LOGS: Set<String> = setOf(
        "crash", "event", "memory", "performance", "whisper_perf", "memory_usage", "provider_fail",
        "response_lifecycle", "image_gen_errors", "image_gen", "tts_lifecycle",
        Logger.SYSTEM_LOG_TYPE, Logger.INDEXING_LOG_TYPE
    )

    private const val DIRECTORY = "encrypted_logs"
    private const val KEY_FILE = "key"
    private const val BACKUP_KEY_FILE = "log_key.bak"
    private val QUARANTINE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    private const val STATE_FILE = "moved"

    private val lock = Any()
    @Volatile private var store: EncryptedLogStore? = null

    /** The entry rules of [Logger], applied by the store. */
    internal object Entries : LogEntryFormat {
        override fun keep(text: String, retention: LogRetention, now: LocalDateTime): List<String> =
            Logger.splitEntries(Logger.trimByEntries(text, retention.maxEntries, retention.maxAgeDays, now))
        override fun newestTime(text: String): LocalDateTime? = Logger.newestEntryTime(text)
        override fun entries(text: String): List<String> = Logger.splitEntries(text)
    }

    private fun store(context: Context): EncryptedLogStore {
        store?.let { return it }
        return synchronized(lock) {
            store ?: run {
                val app = context.applicationContext
                val dir = File(app.noBackupFilesDir, DIRECTORY)
                lateinit var created: EncryptedLogStore
                val key = LogStoreKey(app, File(dir, KEY_FILE), File(dir, BACKUP_KEY_FILE),
                    logsExist = { created.hasLogFiles() },
                    quarantine = { created.quarantineAll(LocalDateTime.now().format(QUARANTINE_STAMP)) },
                    report = { note -> Logger.logAsync(app, "event", "DiagnosticLogs", "error", note) })
                created = EncryptedLogStore(dir, Entries, key::get)
                // Tried once per process; an unfinished move is resumed by the next one.
                try {
                    LogMigration(created, Entries, File(dir, STATE_FILE), LOGS,
                        oldValues = { EncryptedPreferences.snapshotStrings(app, Logger.LOG_PREFERENCES_FILE) },
                        removeOld = { names -> names.all {
                            EncryptedPreferences.removeEncryptedPreferenceCommit(app, Logger.LOG_PREFERENCES_FILE, it)
                        } }
                    ).run()
                } catch (_: Exception) { }
                created.also { store = it }
            }
        }
    }

    /** Where [log]'s entries are kept; for measuring its size. */
    internal fun fileOf(context: Context, log: String): File =
        File(File(context.applicationContext.noBackupFilesDir, DIRECTORY), "$log${EncryptedLogStore.EXTENSION}")

    fun read(context: Context, log: String, retention: LogRetention): String? =
        try { store(context).read(log, retention) } catch (_: Exception) { null }

    fun append(context: Context, log: String, text: String, retention: LogRetention, durable: Boolean = false): Boolean =
        try { store(context).append(log, text, retention, durable) } catch (_: Exception) { false }

    fun rewrite(context: Context, log: String, retention: LogRetention, change: (String) -> String): Boolean =
        try { store(context).rewrite(log, retention, change) } catch (_: Exception) { false }

    fun clear(context: Context, log: String): Boolean =
        try { store(context).clear(log) } catch (_: Exception) { false }
}
