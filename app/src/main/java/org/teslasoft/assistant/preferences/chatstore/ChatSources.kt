/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.preferences.chatstore

import android.content.Context
import android.system.Os
import java.security.MessageDigest
import org.teslasoft.assistant.preferences.backup.BackupType
import org.teslasoft.assistant.preferences.ChatHistoryWriteOrder
import org.teslasoft.assistant.preferences.ChatSetSourceGeneration
import org.teslasoft.assistant.preferences.backup.RecoveryBackupReceipt

import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.backup.DirectDatabaseRestoreCoordinator
import org.teslasoft.assistant.preferences.memory.DatabaseKeys

/** Serialize installed-store operations on CHAT_LIST_LOCK. Reuse the keyed
 * helper between ordinary operations, but close it before any physical swap. */
object ChatSources {
    class Authoritative(val source: ChatSource, val receiptSource: RecoveryBackupReceipt.Source)

    private class Installed(val path: String, val device: Long, val inode: Long,
                            val key: ByteArray, val fingerprint: ByteArray, val store: ChatStore)

    // All access is protected by CHAT_LIST_LOCK. Nested reads share the
    // operation's handle; recovery visits never leave a retained handle.
    private var installed: Installed? = null
    private var borrowed: ChatStore? = null

    internal fun invalidateInstalled() = synchronized(ChatPreferences.CHAT_LIST_LOCK) {
        check(borrowed == null)
        val old = installed ?: return@synchronized
        installed = null
        try { old.store.close() } finally { old.key.fill(0); old.fingerprint.fill(0) }
    }

    /** Synthetic benchmark only. No conversation content or key material. */
    @androidx.annotation.VisibleForTesting
    @Volatile internal var visitTiming: ((waitNanos: Long, heldNanos: Long, opened: Boolean) -> Unit)? = null

    internal fun <T> withInstalled(context: Context, operation: (ChatStore) -> T): T {
        val timing = visitTiming
        val start = if (timing != null) System.nanoTime() else 0L
        return synchronized(ChatPreferences.CHAT_LIST_LOCK) {
            val acquired = if (timing != null) System.nanoTime() else 0L
            var opened = false
            check(ChatStorageAuthority.current(context) == ChatStorageAuthority.Authority.DATABASE)
            borrowed?.let { return@synchronized operation(it) }
            check(!DirectDatabaseRestoreCoordinator.hasPending(context))
            val file = context.getDatabasePath(ChatStore.DATABASE_NAME)
            val retain = !DirectDatabaseRestoreCoordinator.allowsRecoveryOpen(BackupType.CHATS)
            try {
                check(file.isFile && file.length() > 0)
                val stat = Os.stat(file.path)
                val key = checkNotNull(DatabaseKeys.readExisting(context, DatabaseKeys.KEY_CHATS))
                try {
                    val fingerprint = MessageDigest.getInstance("SHA-256").digest(key)
                    val old = installed
                    if (!retain || old == null || old.path != file.absolutePath || old.device != stat.st_dev ||
                        old.inode != stat.st_ino || !old.fingerprint.contentEquals(fingerprint)) {
                        invalidateInstalled()
                    }
                    val handle = installed ?: run {
                        val ownedKey = key.copyOf()
                        try {
                            opened = true
                            val store = ChatStore.open(context, ownedKey, ChatStore.CloseOnCorruption,
                                writeAheadLogging = false)
                            Installed(file.absolutePath, stat.st_dev, stat.st_ino, ownedKey, fingerprint, store)
                                .also { installed = it }
                        } catch (failure: Throwable) {
                            ownedKey.fill(0)
                            throw failure
                        }
                    }
                    if (handle.fingerprint !== fingerprint) fingerprint.fill(0)
                    borrowed = handle.store
                    try { operation(handle.store) } finally {
                        borrowed = null
                        if (!retain) invalidateInstalled()
                    }
                } finally { key.fill(0) }
            } catch (failure: Throwable) {
                invalidateInstalled()
                throw failure
            } finally {
                timing?.invoke(acquired - start, System.nanoTime() - acquired, opened)
            }
        }
    }

    /** A queued deletion already supersedes disk. Refuse a stale export even if it
     * arrives during the visit (its save waits on CHAT_LIST_LOCK). */
    internal fun <T> export(context: Context, read: (ChatSource) -> T): T? =
        authoritative(context) { capture ->
            val writes = ChatHistoryWriteOrder.shared
            val generation = ChatSetSourceGeneration.current(context)
            val authority = ChatStorageAuthority.current(context)
            check(!writes.hasBackgroundWork())
            val result = read(capture.source)
            check(!writes.hasBackgroundWork() && !Thread.currentThread().isInterrupted)
            check(ChatSetSourceGeneration.current(context) == generation)
            check(ChatStorageAuthority.current(context) == authority)
            result
        }

    /** Capture the receipt inside the same critical section as the payload.
     * A failed open must never fall back to a pre-migration file. */
    internal fun <T> authoritative(context: Context, read: (Authoritative) -> T): T? =
        synchronized(ChatPreferences.CHAT_LIST_LOCK) {
            val legacy = LegacyChatSource(context, isolatedReads = true)
            when (ChatStorageAuthority.current(context)) {
                ChatStorageAuthority.Authority.LEGACY -> read(Authoritative(
                    legacy, RecoveryBackupReceipt.Source(RecoveryBackupReceipt.STORAGE_LEGACY)
                ))
                ChatStorageAuthority.Authority.DATABASE -> {
                    var reading = false
                    try {
                        withInstalled(context) { store ->
                            for (row in store.unreadableRows()) {
                                val state = HistoryStorage.importRecovered(context, store, row)
                                check(org.teslasoft.assistant.preferences.ChatStorageHealth.isAuthoritative(state))
                            }
                            val receipt = RecoveryBackupReceipt.Source(
                                RecoveryBackupReceipt.STORAGE_DATABASE,
                                checkNotNull(store.storeId()).also { check(it.isNotBlank()) },
                                store.generation()
                            )
                            reading = true
                            read(Authoritative(DatabaseChatSource(store, legacy), receipt))
                        }
                    } catch (failure: Exception) {
                        if (reading) throw failure
                        null
                    }
                }
                ChatStorageAuthority.Authority.UNREADABLE -> null
            }
        }
}
