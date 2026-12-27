/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/

package org.teslasoft.assistant.preferences.backup.portable

import org.teslasoft.assistant.preferences.documents.LocalDocuments
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import org.teslasoft.assistant.conversation.responsegroups.ResponseGroupCodec
import org.teslasoft.assistant.conversation.responsegroups.ResponseGroupHistory
import java.io.File
import java.security.MessageDigest
import java.security.DigestInputStream
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.backup.ChatRestorePlanner
import org.teslasoft.assistant.preferences.backup.DurableRecoveryFileOps
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import org.teslasoft.assistant.preferences.backup.ChatRestoreManager
import org.teslasoft.assistant.preferences.backup.ChatSnapshotManifest
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationRepository

/**
 * Builds the normal same-install chat-recovery ZIP directly from a logical
 * conversion plan. The encrypted preference files are created under isolated
 * temporary SharedPreferences names and only their bytes are placed into the
 * archive under the live restore names. No live chat preference is opened,
 * cleared or written.
 */
object ConvertedChatRecoveryArchive {

    fun write(context: Context, plan: ChatLogicalImportPlan.Plan, output: File): Boolean =
        write(context, plan.chats, folders = null, output = output)

    /** Permanent v1/v2 restore staging. A non-null folder list records the
     * authoritative v2 folder catalog; v1 passes an empty list and therefore
     * rebuilds every chat unfiled. */
    fun write(context: Context, plan: PortableChatRestorePlan.Plan, output: File): Boolean =
        write(context, plan.chats, plan.folders, output)

    private fun write(
        context: Context,
        chats: List<ChatLogicalImportPlan.ChatPlan>,
        folders: List<PortableChatRestorePlan.FolderPlan>?,
        output: File
    ): Boolean {
        val app = context.applicationContext
        val prefix = "legacy_conversion_${UUID.randomUUID()}_"
        val temporaryNames = ArrayList<String>()
        val hashes = JSONObject()
        var stream: ZipOutputStream? = null

        // EncryptedSharedPreferences binds encrypted keys to the supplied file
        // name. Supply the final name to the crypto layer while redirecting the
        // actual backing SharedPreferences file to an isolated temporary name.
        val isolated = object : ContextWrapper(app) {
            // EncryptedSharedPreferences immediately replaces the supplied
            // context with context.applicationContext. Keep that lookup inside
            // this wrapper or its getSharedPreferences override is bypassed and
            // the converter writes the final names into live app storage.
            override fun getApplicationContext(): Context = this

            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val temporaryName = prefix + name
                if (temporaryName !in temporaryNames) temporaryNames.add(temporaryName)
                return app.getSharedPreferences(temporaryName, mode)
            }
        }

        try {
            if (output.exists() && !output.delete()) return false
            val zip = ZipOutputStream(output.outputStream().buffered())
            stream = zip
            val masterKey = MasterKey.Builder(app)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()

            fun encrypted(finalName: String): SharedPreferences =
                EncryptedSharedPreferences.create(
                    isolated,
                    finalName,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )

            fun retain(finalName: String) {
                val temporaryName = prefix + finalName
                val physical = File(
                    File(app.applicationInfo.dataDir, "shared_prefs"),
                    "$temporaryName.xml"
                )
                check(physical.exists() && physical.length() > 0L) {
                    "temporary encrypted preference was not written"
                }
                append(zip, hashes, "$finalName.xml", physical)
                // Android caches the full encrypted XML until deleteSharedPreferences.
                check(app.deleteSharedPreferences(temporaryName))
                temporaryNames.remove(temporaryName)
            }

            val listName = "enc.chat_list"
            val listPreferences = encrypted(listName)
            val listEditor = listPreferences.edit()
            // Stage the payload in the same encrypted file as the remapped
            // list, outside the rows read by navigation and chat projections.
            val rows = chats.map { chat ->
                LinkedHashMap(chat.listRow).apply {
                    remove(LocalDocuments.OWNER)
                    chat.documents?.let { data ->
                        val owner = java.util.UUID.randomUUID().toString()
                        put(LocalDocuments.OWNER, owner)
                        listEditor.putString(LocalDocuments.stagedKey(owner), data)
                    }
                }
            }
            val listJson = Gson().toJson(rows)
            listEditor.putString("data", listJson)
            if (folders != null) {
                listEditor
                    .putString(
                        ChatNavigationRepository.FOLDERS_KEY,
                        ChatFolderPortableCodec.encodeStored(folders)
                    )
                    .putInt(
                        ChatNavigationRepository.SCHEMA_VERSION_KEY,
                        ChatNavigationRepository.SCHEMA_VERSION
                    )
            }
            check(listEditor.commit()) { "chat list write failed" }
            check(listPreferences.getString("data", null) == listJson) {
                "chat list verification failed"
            }
            if (folders != null) {
                check(
                    listPreferences.getString(ChatNavigationRepository.FOLDERS_KEY, null) ==
                        ChatFolderPortableCodec.encodeStored(folders)
                ) { "chat folder verification failed" }
            }
            retain(listName)

            for (chat in chats) {
                // A chat whose history was never saved gets no history file,
                // so it stays never-saved rather than becoming empty.
                if (chat.historySaved) {
                    val historyName = "enc.chat_${chat.chatId}"
                    val historyJson = chat.historyJson()
                    val historyPreferences = encrypted(historyName)
                    val historyEditor = historyPreferences.edit().putString("chat", historyJson)
                    // The staged writer emits normalized JSONObject keys.
                    // Ordinary histories need no second, parsed copy.
                    if (chat.storedHistory == null || ResponseGroupCodec.KEY in historyJson) {
                        val historyType = object : com.google.gson.reflect.TypeToken<List<HashMap<String, Any>>>() {}.type
                        val rowsWithGroups: List<HashMap<String, Any>> = Gson().fromJson(historyJson, historyType)
                        ResponseGroupHistory.fingerprint(rowsWithGroups)?.let {
                            historyEditor.putString("response_group_fingerprint", it)
                        }
                    }
                    check(historyEditor.commit()) { "chat history write failed" }
                    check(historyPreferences.getString("chat", null) == historyJson) {
                        "chat history verification failed"
                    }
                    retain(historyName)
                }

                val settingsName = "enc.settings.${chat.chatId}"
                val settingsPreferences = encrypted(settingsName)
                val editor = settingsPreferences.edit()
                for (entry in chat.settings) putSetting(editor, entry)
                check(editor.commit()) { "chat settings write failed" }
                check(settingsPreferences.all == expectedSettings(chat.settings)) {
                    "chat settings verification failed"
                }
                retain(settingsName)
            }

            finish(zip, hashes, chats.map { it.chatId })
            zip.close()
            stream = null
            check(DurableRecoveryFileOps.syncFile(output))
            if (!ChatRestoreManager.archivePassesValidation(output)) {
                output.delete()
                return false
            }
            return true
        } catch (_: Exception) {
            runCatching { output.delete() }
            return false
        } finally {
            runCatching { stream?.close() }
            for (name in temporaryNames) {
                runCatching { app.deleteSharedPreferences(name) }
            }
        }
    }

    private fun putSetting(
        editor: SharedPreferences.Editor,
        entry: ChatLogicalImportPlan.SettingEntry
    ) {
        when (val value = entry.value) {
            is String -> editor.putString(entry.key, value)
            is Boolean -> editor.putBoolean(entry.key, value)
            is Int -> editor.putInt(entry.key, value)
            is Long -> editor.putLong(entry.key, value)
            is Float -> editor.putFloat(entry.key, value)
            is Set<*> -> editor.putStringSet(
                entry.key,
                value.mapTo(LinkedHashSet()) { it.toString() }
            )
            else -> throw IllegalArgumentException("unsupported setting value")
        }
    }

    private fun expectedSettings(
        settings: List<ChatLogicalImportPlan.SettingEntry>
    ): Map<String, Any> = settings.associate { entry ->
        val value = if (entry.value is Set<*>) {
            entry.value.mapTo(LinkedHashSet()) { it.toString() }
        } else {
            entry.value
        }
        entry.key to value
    }

    /** Preserve ciphertext, including private values outside the portable schema. */
    internal fun snapshot(context: Context, plan: PortableChatRestorePlan.Plan, output: File): Boolean =
        synchronized(ChatPreferences.CHAT_LIST_LOCK) {
            val dir = File(context.dataDir, "shared_prefs")
            val files = checkNotNull(dir.listFiles())
            check(files.none { it.name.endsWith(".bak") &&
                ChatRestorePlanner.isChatStorageFileName(it.name.removeSuffix(".bak")) })
            val hashes = JSONObject()
            val ids = plan.chats.mapTo(linkedSetOf()) { it.chatId }
            ZipOutputStream(output.outputStream().buffered()).use { zip ->
                for (file in files.filter { ChatRestorePlanner.isChatStorageFileName(it.name) }) {
                    append(zip, hashes, file.name, file)
                }
                ids.addAll(ChatRestorePlanner.restoredChatIds(hashes.keys().asSequence().toList()))
                finish(zip, hashes, ids)
            }
            DurableRecoveryFileOps.syncFile(output) && ChatRestoreManager.archivePassesValidation(output)
        }

    private fun append(zip: ZipOutputStream, hashes: JSONObject, name: String, source: File) {
        check(!hashes.has(name))
        val digest = MessageDigest.getInstance("SHA-256")
        zip.putNextEntry(ZipEntry(name))
        DigestInputStream(source.inputStream(), digest).use { it.copyTo(zip) }
        zip.closeEntry()
        hashes.put(name, digest.digest().joinToString("") { "%02x".format(it) })
    }

    private fun finish(zip: ZipOutputStream, hashes: JSONObject, ids: Collection<String>) {
        val chats = JSONArray()
        for (id in ids) chats.put(JSONObject().put("chat_id", id).put("available", true))
        val manifest = JSONObject()
            .put("manifest_version", ChatSnapshotManifest.MANIFEST_VERSION)
            .put("complete", true)
            .put("chats", chats)
            .put("file_hashes", hashes)
        zip.putNextEntry(ZipEntry("manifest.json"))
        zip.write(manifest.toString().toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }
}
