/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0 (the "License");
 *************************************************************************/

package org.teslasoft.assistant.preferences.backup.readable

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import org.teslasoft.assistant.preferences.backup.BackupType
import org.teslasoft.assistant.preferences.backup.DatabaseHealthState
import org.teslasoft.assistant.preferences.backup.portable.ProfileImagePortableBackup
import org.teslasoft.assistant.preferences.backup.portable.AppSettingsPortableStore
import org.teslasoft.assistant.preferences.backup.portable.GeneratedImagePortableBackup
import org.teslasoft.assistant.preferences.backup.portable.LorebookPortableCodec
import org.teslasoft.assistant.preferences.backup.portable.ModelEndpointPortableBackup
import org.teslasoft.assistant.preferences.lorebook.LoreBookStore
import org.teslasoft.assistant.preferences.memory.MemoryPortableGroup
import org.teslasoft.assistant.preferences.memory.MemoryPortableRowFormat
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.profileimages.ProfileImageFileNaming
import org.teslasoft.assistant.preferences.profileimages.ProfileImageStore

/** App-independent export that extends the original readable-chat ZIP. It
 * contains logical JSON and original image files, never encrypted databases,
 * database keys, endpoint credentials, recovery secrets, or restore metadata. */
object ReadableDataBackup {
    sealed class Result {
        data class Ok(val fingerprints: Map<String, String>, val exportedCategories: Set<ReadableBackupCategory>) : Result()
        data object NothingNew : Result()
        data object NothingToBackUp : Result()
        data object ChatsUnreadable : Result()
        data object Failed : Result()
    }

    fun build(
        context: Context,
        destination: File,
        allFiles: Boolean,
        chatFormat: ReadableChatBackup.Format,
        categories: Set<ReadableBackupCategory>,
        includeFolders: Boolean,
        includeThinking: Boolean
    ): Result {
        if (categories.isEmpty()) return Result.NothingToBackUp
        val staging = File(destination.parentFile, destination.name + ".parts")
        if (staging.exists()) staging.deleteRecursively()
        if (!staging.mkdirs()) return Result.Failed
        val sources = ArrayList<Pair<String, File>>()
        var complete = false
        try {
            ReadableIdentityBackup.collect(context, staging, categories, sources)

            if (ReadableBackupCategory.GENERATED_IMAGES in categories) {
                when (val generated = GeneratedImagePortableBackup.buildArtifacts(context, staging)) {
                    is GeneratedImagePortableBackup.Result.Ok -> generated.artifacts.forEach {
                        sources.add(it.entryName to it.file)
                    }
                    GeneratedImagePortableBackup.Result.NothingToBackUp -> Unit
                    is GeneratedImagePortableBackup.Result.Failed -> return Result.Failed
                }
            }

            if (ReadableBackupCategory.PROFILE_IMAGES in categories) {
                if (DatabaseHealthState.isDegraded(context, BackupType.USER_IMAGE)) return Result.Failed
                val store = ProfileImageStore.getInstance(context.applicationContext)
                val records = store.listNewestFirst()
                if (records.isNotEmpty()) {
                    val catalog = File(staging, "profile-images.json")
                    catalog.writeText(JSONObject().put("images", JSONArray().apply {
                        records.forEach { put(JSONObject().put("hash", it.hash).put("created_at", it.createdAt)) }
                    }).toString(2), Charsets.UTF_8)
                    sources.add("profile_images/catalog.json" to catalog)
                    records.forEach { record ->
                        val image = store.imageFile(record.hash) ?: return Result.Failed
                        if (!ProfileImagePortableBackup.isValidAsset(image, record.hash)) return Result.Failed
                        sources.add("profile_images/assets/${ProfileImageFileNaming.permanentFileName(record.hash)}" to image)
                    }
                }
            }

            if (ReadableBackupCategory.MODEL_SETTINGS in categories) {
                val model = File(staging, "model-settings.json")
                if (ModelEndpointPortableBackup.write(context, model) is ModelEndpointPortableBackup.Result.Failed) {
                    return Result.Failed
                }
                sources.add("model_settings.json" to model)
            }

            if (ReadableBackupCategory.SETTINGS in categories) {
                val settings = File(staging, "app-settings.json")
                if (AppSettingsPortableStore.write(context, settings).isFailure) return Result.Failed
                sources.add("app_settings.json" to settings)
            }

            if (categories.any { it == ReadableBackupCategory.MEMORIES || it == ReadableBackupCategory.MODEL_RULES } && MemoryStore.isProvisioned(context)) {
                val memory = MemoryStore.getInstance(context.applicationContext)
                if (ReadableBackupCategory.MEMORIES in categories) {
                    val file = File(staging, "memories.json")
                    file.writeText(MemoryPortableRowFormat.toJson(
                        MemoryPortableGroup.MEMORIES,
                        memory.exportPortableRows(MemoryPortableGroup.MEMORIES)
                    ), Charsets.UTF_8)
                    sources.add("memories.json" to file)
                }
                if (ReadableBackupCategory.MODEL_RULES in categories) {
                    val file = File(staging, "model-rules.json")
                    file.writeText(MemoryPortableRowFormat.toJson(
                        MemoryPortableGroup.MODEL_RULES,
                        memory.exportPortableRows(MemoryPortableGroup.MODEL_RULES)
                    ), Charsets.UTF_8)
                    sources.add("model_rules.json" to file)
                }
            }

            if (ReadableBackupCategory.LOREBOOKS in categories && LoreBookStore.isProvisioned(context)) {
                val file = File(staging, "lorebooks.json")
                file.writeText(
                    LorebookPortableCodec.toJson(LoreBookStore.getInstance(context).exportPortableData()),
                    Charsets.UTF_8
                )
                sources.add("lorebooks.json" to file)
            }

            val expected = LinkedHashSet<String>()
            val baseline = ReadableBackupState.getFileBaseline(context)
            val next = baseline.toMutableMap()
            ZipOutputStream(destination.outputStream().buffered()).use { zip ->
                val hasChats = ReadableBackupCategory.CHATS in categories && ReadableChatBackup.write(
                    context, zip, staging, expected, baseline, next, sources, allFiles, chatFormat,
                    includeFolders, includeThinking
                )
                if (!hasChats && sources.isEmpty()) return Result.NothingToBackUp
                val plan = ReadableFileBackupPlan.prepare(sources, staging, next, allFiles)
                next.putAll(plan.fingerprints)
                if (plan.files.isEmpty() && expected.isEmpty()) return Result.NothingNew
                for ((name, source) in plan.files) {
                    if (!expected.add(name) || !source.isFile) return Result.Failed
                    zip.putNextEntry(ZipEntry(name))
                    source.inputStream().use { it.copyTo(zip, 64 * 1024) }
                    zip.closeEntry()
                }
            }
            if (!verify(destination, expected)) return Result.Failed
            val exported = expected.mapTo(LinkedHashSet()) { name ->
                checkNotNull(ReadableBackupCategory.forEntry(name))
            }
            complete = true
            return Result.Ok(next, exported)
        } catch (_: ReadableChatBackup.Unreadable) {
            ReadableChatBackup.logUnreadable(context, "chat storage or metadata could not be read")
            return Result.ChatsUnreadable
        } catch (_: OutOfMemoryError) {
            return Result.Failed
        } catch (_: Exception) {
            return Result.Failed
        } finally {
            staging.deleteRecursively()
            if (!complete) destination.delete()
        }
    }

    private fun verify(file: File, expected: Set<String>): Boolean = try {
        // A sequential reader alone accepts a ZIP missing its central directory.
        java.util.zip.ZipFile(file).use { archive ->
            check(archive.size() == expected.size && expected.all { archive.getEntry(it) != null })
        }
        val seen = HashSet<String>()
        ZipInputStream(FileInputStream(file).buffered()).use { zip ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || !seen.add(entry.name)) return false
                while (zip.read(buffer) >= 0) check(!Thread.currentThread().isInterrupted)
                zip.closeEntry()
            }
        }
        seen == expected
    } catch (_: Exception) {
        false
    }
}
