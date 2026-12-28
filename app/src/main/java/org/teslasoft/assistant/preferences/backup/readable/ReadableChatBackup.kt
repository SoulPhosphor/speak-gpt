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

package org.teslasoft.assistant.preferences.backup.readable

import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import android.content.Context
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.Logger
import org.teslasoft.assistant.preferences.PersonaPreferences
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.memory.MemoryLog
import java.io.File
import org.teslasoft.assistant.imagegen.GeneratedImageMetadata
import org.teslasoft.assistant.preferences.generatedimages.GeneratedImageAssetResolver
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import com.google.gson.GsonBuilder
import com.google.gson.ToNumberPolicy
import com.google.gson.stream.JsonWriter
import com.google.gson.JsonParser
import org.teslasoft.assistant.preferences.chatstore.ChatSource
import org.teslasoft.assistant.preferences.chatstore.ChatSources
import org.teslasoft.assistant.preferences.chatstore.LegacyChatSource
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationRepository
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationResult
import org.teslasoft.assistant.ui.chat.ChatExportFolders
import java.io.OutputStreamWriter
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

/** Writes directly to the private, unverified outer archive. Only the caller publishes it. */
object ReadableChatBackup {
    enum class Format { TEXT, JSON, BOTH }

    private val gson = GsonBuilder().setObjectToNumberStrategy(ToNumberPolicy.LAZILY_PARSED_NUMBER)
        .disableHtmlEscaping().create()

    internal class Unreadable : Exception()

    internal fun write(
        context: Context, zip: ZipOutputStream, staging: File, expected: MutableSet<String>,
        baseline: Map<String, String>, next: MutableMap<String, String>,
        images: MutableList<Pair<String, File>>, all: Boolean, format: Format,
        includeFolders: Boolean, includeThinking: Boolean
    ): Boolean {
        val locale = Locale.getDefault()
        val zone = TimeZone.getDefault()
        val exportedAt = System.currentTimeMillis()
        val assets = linkedMapOf<String, File>()
        val labels = mutableMapOf<String, ReadableChatFormats.SpeakerNames>()
        val hasChats = ChatSources.export(context) { source ->
            val navigation = ChatNavigationRepository.get(context).snapshot()
            val folders = ChatExportFolders.names((navigation as? ChatNavigationResult.Success)?.value)
                ?: throw Unreadable()
            val list = source.readList()
            if (!ChatStorageHealth.isAuthoritative(list.state)) throw Unreadable()
            val titles = list.chats.map {
                JsonParser.parseString(it.listRowJson).asJsonObject.get("name")
                    ?.takeUnless { value -> value.isJsonNull }?.asString.orEmpty()
            }
            val paths = ReadableChatFormats.assignEntryPaths(
                titles.map(ReadableChatFormats::sanitizeTitle), list.chats.map { folders[it.chatId] }, includeFolders
            )
            next.keys.removeAll { it.startsWith("chat:") }
            list.chats.forEachIndexed { i, entry ->
                check(!Thread.currentThread().isInterrupted)
                val id = entry.chatId
                val names = speakers(context, id).also { labels[id] = it }
                val folder = folders[id]
                val render = ReadableChatFormats.renderFingerprint(
                    names, includeThinking, includeFolders, format.name, locale, zone
                )
                val key = "chat:" + ReadableChatFormats.fingerprint(id, paths[i])
                fun select(token: String, visit: ((ChatSource.Message) -> Boolean) -> Unit) {
                    val hash = ReadableChatFormats.fingerprint(titles[i], token, folder, render)
                    // Pictures can change independently. Recheck their files even on a token hit.
                    val changed = all || baseline[key]?.substringBefore(':') != hash
                    if (!changed && baseline[key] == hash) {
                        next[key] = hash
                        return
                    }
                    val pictures = writeChat(
                        context, zip, staging, expected, assets, if (changed) format else null,
                        "chats/" + paths[i], id, titles[i], folder.takeIf { includeFolders },
                        names, includeThinking, locale, zone, exportedAt, visit
                    )
                    next[key] = if (pictures) "$hash:images" else hash
                }
                if (source is LegacyChatSource) {
                    if (!source.withExportHistory(id, ::select)) throw Unreadable()
                } else {
                    val token = source.changeToken(id) ?: throw Unreadable()
                    select(token) { action ->
                        val state = source.readHistory(id, DamagedChatOperation.READABLE_BACKUP, action)
                        if (!ChatStorageHealth.isAuthoritative(state) || source.changeToken(id) != token) {
                            throw Unreadable()
                        }
                    }
                }
            }
            if (labels.any { (id, names) -> speakers(context, id) != names }) throw Unreadable()
            list.chats.isNotEmpty()
        } ?: throw Unreadable()
        assets.forEach { (name, file) -> images.add("chats/images/$name" to file) }
        return hasChats
    }

    private fun speakers(context: Context, id: String): ReadableChatFormats.SpeakerNames {
        SecurePrefs.get(context, "settings.$id")
        if (SecurePrefs.isLockedName("settings.$id")) throw Unreadable()
        return ReadableChatFormats.SpeakerNames(
            currentCompanionName(context, id) ?: throw Unreadable(),
            context.getString(R.string.chat_role_user), context.getString(R.string.chat_role_assistant),
            chatUsername(context, id) ?: throw Unreadable()
        )
    }

    /** ZIP entries cannot interleave. For BOTH spool just this chat's text while writing JSON. */
    private fun writeChat(
        context: Context, zip: ZipOutputStream, staging: File, expected: MutableSet<String>,
        assets: MutableMap<String, File>, format: Format?, path: String, id: String, title: String,
        folder: String?, names: ReadableChatFormats.SpeakerNames, thinking: Boolean,
        locale: Locale, zone: TimeZone, exportedAt: Long, visit: ((ChatSource.Message) -> Boolean) -> Unit
    ): Boolean {
        fun open(name: String) {
            check(expected.add(name))
            zip.putNextEntry(ZipEntry(name))
        }
        val spool = File(staging, "current.txt")
        val json = if (format == Format.JSON || format == Format.BOTH) {
            open("$path.json")
            JsonWriter(OutputStreamWriter(zip, Charsets.UTF_8.newEncoder()).buffered()).apply {
                setIndent("  ")
                beginObject()
                name("format").value("phosphor-readable-chat")
                name("format_version").value(1L)
                name("app").value("Phosphor Shines")
                name("chat_id").value(id)
                name("name").value(title)
                if (folder != null) name("folder_name").value(folder)
                name("exported_at").value(exportedAt)
                name("messages").beginArray()
            }
        } else null
        val text = when (format) {
            Format.TEXT -> {
                open("$path.txt")
                OutputStreamWriter(zip, Charsets.UTF_8.newEncoder()).buffered()
            }
            Format.BOTH -> OutputStreamWriter(spool.outputStream(), Charsets.UTF_8.newEncoder()).buffered()
            else -> null
        }
        var index = 0
        var pictures = false
        try {
            text?.append(title)?.append('\n')
            visit { item ->
                check(!Thread.currentThread().isInterrupted)
                @Suppress("UNCHECKED_CAST")
                val row = gson.fromJson(item.payloadJson, Map::class.java) as? Map<String, Any?>
                if (row != null) {
                    if (collectImage(context, row, assets)) pictures = true
                    if (text != null) ReadableChatFormats.writeTextMessage(text, row, names, thinking, locale, zone)
                    if (json != null) {
                        val record = ReadableChatFormats.jsonRecord(row, names, thinking, locale, zone)
                        val body = row["message"]?.toString().orEmpty()
                        record["message_id"] = item.messageId?.takeIf { it.isNotBlank() }
                            ?: UUID.nameUUIDFromBytes("$id\u0000$index\u0000${item.isBot}\u0000$body".toByteArray()).toString()
                        record["index"] = index
                        record["role"] = if (item.isBot) "assistant" else "user"
                        record["text"] = body
                        ReadableChatFormats.timestamp(row)?.let { record["timestamp"] = it }
                        gson.toJson(record, record.javaClass, json)
                    }
                } else json?.nullValue()
                index++
                true
            }
            json?.endArray()?.endObject()?.flush()
            text?.flush()
        } finally {
            if (format == Format.BOTH) text?.close()
        }
        if (format != null) zip.closeEntry()
        if (format == Format.BOTH) {
            open("$path.txt")
            spool.inputStream().use { it.copyTo(zip, 65536) }
            zip.closeEntry()
            check(spool.delete())
        }
        return pictures
    }

    private fun collectImage(context: Context, row: Map<String, Any?>, assets: MutableMap<String, File>): Boolean {
        val metadata = GeneratedImageMetadata.fromJson(row[GeneratedImageMetadata.KEY]?.toString())
        val hash = row["message"]?.toString()?.takeIf { it.startsWith("~file:") }?.removePrefix("~file:")
        if (metadata == null && hash == null) return false
        if (metadata != null && metadata.status != GeneratedImageMetadata.STATUS_COMPLETE) return false
        when (val asset = GeneratedImageAssetResolver.resolve(context, metadata, hash)) {
            is GeneratedImageAssetResolver.Result.Available -> assets[asset.file.name] = asset.file
            is GeneratedImageAssetResolver.Result.Missing -> check(asset.explicitlyDeleted)
            is GeneratedImageAssetResolver.Result.CatalogUnavailable -> error("Image catalog unavailable")
        }
        return true
    }

    /** The chat's selected companion name, for companion messages stored
     *  before names were stamped. Empty when none is selected; null when it
     *  could not be read, which makes the chat unreadable for this backup. */
    private fun currentCompanionName(context: Context, chatId: String): String? = try {
        val personaId = Preferences.getPreferences(context, chatId).getPersonaId()
        if (personaId.isEmpty()) "" else PersonaPreferences.getPersonaPreferences(context).getPersona(personaId).label
    } catch (_: Exception) {
        null
    }

    /** The chat's own username (Change Username), "" when unset, or null
     *  when it could not be read. */
    private fun chatUsername(context: Context, chatId: String): String? = try {
        Preferences.getPreferences(context, chatId).getChatUsername()
    } catch (_: Exception) {
        null
    }

    /** Ids and states only — never a chat title or message (owner rule). */
    internal fun logUnreadable(context: Context, detail: String) {
        val msg = "Readable chat backup failed: $detail. No backup was created; nothing was modified."
        MemoryLog.log(context, "ReadableChatBackup", "error", msg)
        Logger.log(context, ChatPreferences.CORRUPT_DATA_LOG_TYPE, "ReadableChatBackup", "error", msg)
    }
}
