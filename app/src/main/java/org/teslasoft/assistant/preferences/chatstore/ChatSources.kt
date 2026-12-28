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
import org.teslasoft.assistant.preferences.backup.RecoveryBackupReceipt

import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.backup.DirectDatabaseRestoreCoordinator
import org.teslasoft.assistant.preferences.memory.DatabaseKeys

/** Borrow a source only for the duration of the operation. No open handle
 * survives a replacement, and a missing database never becomes an empty one. */
object ChatSources {
    class Authoritative(val source: ChatSource, val receiptSource: RecoveryBackupReceipt.Source)

    internal fun <T> withInstalled(context: Context, operation: (ChatStore) -> T): T =
        synchronized(ChatPreferences.CHAT_LIST_LOCK) {
            check(ChatStorageAuthority.current(context) == ChatStorageAuthority.Authority.DATABASE)
            check(!DirectDatabaseRestoreCoordinator.hasPending(context))
            val file = context.getDatabasePath(ChatStore.DATABASE_NAME)
            check(file.isFile && file.length() > 0)
            val key = checkNotNull(DatabaseKeys.readExisting(context, DatabaseKeys.KEY_CHATS))
            try {
                val store = ChatStore.open(context, key, ChatStore.CloseOnCorruption)
                try { operation(store) } finally { store.close() }
            } finally { key.fill(0) }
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
