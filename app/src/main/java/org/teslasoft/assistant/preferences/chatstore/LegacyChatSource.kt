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
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonPrimitive
import java.io.StringReader
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.ChatStorageHealth.ReadState
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.chatsearch.SearchableMessageProjection
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation

/**
 * [ChatSource] over today's storage: the chat list in `enc.chat_list` and
 * each conversation in `enc.chat_<id>`, both EncryptedSharedPreferences.
 *
 * A stored conversation is one encrypted value, so it is still decrypted
 * whole; what this avoids is every further copy (the parsed list of maps and
 * anything built from it). Messages are handed out one element at a time.
 *
 * This reader never decides on its own that stored data is damaged. Locked
 * storage is reported directly, as the app does. For anything else that
 * fails — a value that will not decrypt or a list the streaming check
 * refuses — the read is handed to the app's own reader in [ChatPreferences],
 * which runs the existing damaged-data handling exactly as it does today. If
 * that reader opens what the streaming check refused, the result is FAILED:
 * nothing is changed and nothing is presented as empty.
 */
class LegacyChatSource(context: Context, private val isolatedReads: Boolean = false) : ChatSource {

    private val app = context.applicationContext
    private val gson = Gson()

    private sealed class Raw {
        data object Locked : Raw()
        data object Unreadable : Raw()
        class Value(val json: String, val keyPresent: Boolean) : Raw()
    }

    override fun readList(): ChatSource.ListRead {
        val raw = readRaw(LIST_FILE, LIST_KEY)
        if (raw is Raw.Locked) return ChatSource.ListRead(ReadState.LOCKED, emptyList())
        if (raw !is Raw.Value) return deferList()
        return parseList(raw, ::deferList)
    }

    private fun parseList(raw: Raw.Value, invalid: () -> ChatSource.ListRead): ChatSource.ListRead {
        val count = StreamingJson.countObjectList(StringReader(raw.json))
        if (count == StreamingJson.INVALID) return invalid()
        if (count == 0) return ChatSource.ListRead(emptyState(raw.keyPresent), emptyList())

        val entries = ArrayList<ChatSource.ChatEntry>(count)
        var unusable = false
        StreamingJson.forEachElement(StringReader(raw.json)) { element ->
            val chatId = if (element.isJsonObject) chatIdOf(element) else null
            if (chatId == null) {
                // A null row, or one whose ID the app itself could not
                // compute; refuse rather than skip it.
                unusable = true
                false
            } else {
                entries.add(ChatSource.ChatEntry(chatId, element.toString()))
                true
            }
        }
        return if (unusable) ChatSource.ListRead(ReadState.FAILED, emptyList())
        else ChatSource.ListRead(ReadState.OK, entries)
    }

    override fun readHistory(
        chatId: String,
        detectedDuring: DamagedChatOperation,
        action: (ChatSource.Message) -> Boolean
    ): ReadState {
        val raw = readRaw(historyFile(chatId), HISTORY_KEY)
        if (raw is Raw.Locked) return ReadState.LOCKED
        if (raw !is Raw.Value) return deferHistory(chatId, detectedDuring)
        val count = StreamingJson.countObjectList(StringReader(raw.json))
        if (count == StreamingJson.INVALID) return deferHistory(chatId, detectedDuring)
        if (count == 0) return emptyState(raw.keyPresent)
        visit(raw.json, action)
        return ReadState.OK
    }

    internal fun visit(json: String, action: (ChatSource.Message) -> Boolean) {
        val fields = StreamingJson.fieldsOneAtATime(StringReader(json), LOOKUP_FIELDS)
        StreamingJson.forEachElementStreamed(StringReader(json)) { element ->
            action(messageOf(element, fields.next()))
        }
    }

    internal data class Inventory(val list: ChatSource.ListRead, val values: Map<String, Any>)
    internal data class Snapshot(val state: ReadState, val json: String?, val values: Map<String, Any>)

    private fun extras(all: Map<String, *>, key: String): Map<String, Any> =
        all.filterKeys { it != key }.mapValues { checkNotNull(it.value) }

    internal fun inventory(): Inventory {
        val all = checkNotNull(SecurePrefs.migrationValues(app, LIST_FILE))
        val raw = Raw.Value(if (LIST_KEY in all) all[LIST_KEY] as String else "[]", LIST_KEY in all)
        val list = parseList(raw) { error("Unreadable chat list") }
        check(ChatStorageHealth.isAuthoritative(list.state))
        check(list.chats.map { it.chatId }.toSet().size == list.chats.size)
        return Inventory(list, extras(all, LIST_KEY))
    }

    internal fun snapshot(id: String): Snapshot {
        require(id.isNotBlank() && id != "list")
        val all = try {
            SecurePrefs.migrationValues(app, historyFile(id))
        } catch (_: SecurePrefs.DamagedEncryptedFile) {
            return Snapshot(ReadState.CORRUPT, null, emptyMap())
        } catch (_: java.security.GeneralSecurityException) {
            return Snapshot(ReadState.LOCKED, null, emptyMap())
        } catch (_: SecurityException) {
            return Snapshot(ReadState.CORRUPT, null, emptyMap())
        } ?: return Snapshot(ReadState.LOCKED, null, emptyMap())
        val values = extras(all, HISTORY_KEY)
        if (HISTORY_KEY !in all) return Snapshot(ReadState.MISSING, null, values)
        val json = all[HISTORY_KEY] as? String ?: return Snapshot(ReadState.CORRUPT, null, values)
        val state = when (StreamingJson.countObjectList(StringReader(json))) {
            StreamingJson.INVALID -> ReadState.CORRUPT
            0 -> ReadState.EMPTY
            else -> ReadState.OK
        }
        return Snapshot(state, json, values)
    }

    override fun readChatValues(chatId: String): ChatSource.ValuesRead =
        readValues(historyFile(chatId), HISTORY_KEY)

    override fun readListValues(): ChatSource.ValuesRead = readValues(LIST_FILE, LIST_KEY)

    override fun readChatValue(chatId: String, key: String): Any? {
        if (key == HISTORY_KEY) return null
        val file = historyFile(chatId)
        return try {
            if (isolatedReads) SecurePrefs.readForCapture(app, file) { readValue(file, key, it) }
            else readValue(file, key, SecurePrefs.get(app, file))
        } catch (_: Exception) { null }
    }

    private fun readValue(file: String, key: String, prefs: android.content.SharedPreferences): Any? {
        if (SecurePrefs.isLockedName(file)) return null
        if (try { !prefs.contains(key) } catch (_: Exception) { true }) return null
        // Only the typed getters decrypt a single value; the stored type is
        // not known, so try each until one matches.
        val readers: List<() -> Any?> = listOf(
            { prefs.getString(key, null) },
            { prefs.getLong(key, 0L) },
            { prefs.getInt(key, 0) },
            { prefs.getBoolean(key, false) },
            { prefs.getFloat(key, 0f) },
            { prefs.getStringSet(key, null) }
        )
        for (read in readers) {
            try {
                return read()
            } catch (_: ClassCastException) {
            } catch (_: Exception) {
                return null
            }
        }
        return null
    }

    /** Select and render from one decryption. The visitor is valid only for this callback. */
    internal fun withExportHistory(
        chatId: String,
        render: (String, ((ChatSource.Message) -> Boolean) -> Unit) -> Unit
    ): Boolean {
        val raw = readRaw(historyFile(chatId), HISTORY_KEY)
        if (raw is Raw.Locked) return false
        if (raw !is Raw.Value || StreamingJson.countObjectList(StringReader(raw.json)) == StreamingJson.INVALID) {
            deferHistory(chatId, DamagedChatOperation.READABLE_BACKUP)
            return false
        }
        render(token(raw)) { action -> visit(raw.json, action) }
        return true
    }

    override fun changeToken(chatId: String): String? {
        val raw = readRaw(historyFile(chatId), HISTORY_KEY) as? Raw.Value ?: return null
        // A stored history the reader would not deliver gets no token.
        if (StreamingJson.countObjectList(StringReader(raw.json)) == StreamingJson.INVALID) return null
        return token(raw)
    }

    private fun token(raw: Raw.Value): String {
        // Missing and explicitly saved [] are different storage states. Stream
        // UTF-8 through the encoder so hashing never allocates a second history.
        if (!raw.keyPresent) return TOKEN_PREFIX + "missing"
        return TOKEN_PREFIX + fingerprint(raw.json)
    }

    internal fun fingerprint(vararg fields: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val sink = object : OutputStream() {
            override fun write(b: Int) = Unit
            override fun write(bytes: ByteArray, off: Int, len: Int) = Unit
        }
        DigestOutputStream(sink, digest).writer(Charsets.UTF_8).use { writer ->
            for (field in fields) {
                if (fields.size > 1) writer.write("${field.length}:")
                var start = 0
                while (start < field.length) {
                    val size = minOf(8192, field.length - start)
                    writer.write(field, start, size)
                    start += size
                }
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * The stored value as the app reads it: classify the file on open, report
     * a lock before touching the value, and clear an earlier read-failure
     * record once the value decrypts (as [ChatPreferences] does).
     */
    private fun readRaw(file: String, key: String): Raw {
        if (isolatedReads && key == HISTORY_KEY) {
            return SecurePrefs.readForCapture(app, file) { rawValue(file, key, it) }
        }
        return rawValue(file, key, SecurePrefs.get(app, file))
    }

    private fun rawValue(file: String, key: String, prefs: android.content.SharedPreferences): Raw {
        if (SecurePrefs.isLockedName(file)) return Raw.Locked
        val keyPresent = try { prefs.contains(key) } catch (_: Exception) { true }
        val json = try {
            prefs.getString(key, "[]") ?: "[]"
        } catch (_: Exception) {
            return Raw.Unreadable
        }
        ChatStorageHealth.clearReadFailure(app, file)
        return Raw.Value(json, keyPresent)
    }

    /** Every value in [file] except [skipKey], with its stored type. */
    private fun readValues(file: String, skipKey: String): ChatSource.ValuesRead {
        val all = try {
            // all decrypts the history too. Keep cold files out of both caches
            // just as readHistory does, including when only metadata is needed.
            fun values(prefs: android.content.SharedPreferences): Map<String, *>? =
                if (SecurePrefs.isLockedName(file)) null else prefs.all
            if (isolatedReads && skipKey == HISTORY_KEY) SecurePrefs.readForCapture(app, file, ::values)
            else values(SecurePrefs.get(app, file))
        } catch (_: Exception) {
            return ChatSource.ValuesRead(ReadState.FAILED, emptyMap())
        }
        if (all == null) return ChatSource.ValuesRead(ReadState.LOCKED, emptyMap())
        val values = LinkedHashMap<String, Any>()
        for ((key, value) in all) {
            if (key != skipKey && value != null) values[key] = value
        }
        return ChatSource.ValuesRead(ReadState.OK, values)
    }

    private fun deferList(): ChatSource.ListRead {
        val result = ChatPreferences.getChatPreferences()
            .getChatListResult(app, includeFirstMessage = false)
        return ChatSource.ListRead(deferredState(result.state), emptyList())
    }

    private fun deferHistory(chatId: String, detectedDuring: DamagedChatOperation): ReadState {
        val result = ChatPreferences.getChatPreferences()
            .getChatByIdResult(app, chatId, detectedDuring)
        return deferredState(result.state)
    }

    /** The app's reader opened what this reader could not: report, change nothing. */
    private fun deferredState(state: ReadState): ReadState =
        if (ChatStorageHealth.isAuthoritative(state)) ReadState.FAILED else state

    private fun emptyState(keyPresent: Boolean): ReadState =
        ChatStorageHealth.readStateFor(
            locked = false, decryptFailed = false, parseFailed = false,
            keyPresent = keyPresent, hasEntries = false
        )

    /** The ID the app derives for this row ([ChatPreferences.storedChatId]). */
    private fun chatIdOf(row: JsonElement): String? = try {
        @Suppress("UNCHECKED_CAST")
        val map = gson.fromJson(row, HashMap::class.java) as Map<String, String>
        ChatPreferences.storedChatId(map)
    } catch (_: Exception) {
        null
    }

    private fun messageOf(
        element: StreamingJson.Element,
        fields: Map<String, JsonPrimitive>
    ): ChatSource.Message {
        val id = fields[SearchableMessageProjection.MESSAGE_ID_KEY]?.takeIf { it.isString }?.asString
        val bot = fields[IS_BOT_KEY]?.let {
            if (it.isBoolean) it.asBoolean else it.isString && it.asString == "true"
        } ?: false
        return StreamedMessage(element, id, bot, fields["state"]?.asString)
    }

    /**
     * A message copied straight from the decrypted history text when asked,
     * never built as a tree, so the only extra copy is the payload itself.
     */
    private class StreamedMessage(
        private val element: StreamingJson.Element,
        messageId: String?,
        isBot: Boolean, completion: String?
    ) : ChatSource.Message(messageId, isBot, completion) {
        override val payloadJson: String get() = element.asString()
        override fun copyPayloadTo(out: Appendable) = element.copyTo(out)
    }

    companion object {
        const val LIST_FILE = "chat_list"
        const val LIST_KEY = "data"
        const val HISTORY_KEY = "chat"
        private const val IS_BOT_KEY = "isBot"
        private val LOOKUP_FIELDS = setOf(SearchableMessageProjection.MESSAGE_ID_KEY, IS_BOT_KEY, "state")
        private const val TOKEN_PREFIX = "legacy:"

        fun historyFile(chatId: String): String = "chat_$chatId"
    }
}
