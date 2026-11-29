/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/

package org.teslasoft.assistant.preferences.backup.portable

import android.content.Context
import java.io.File
import org.teslasoft.assistant.preferences.Logger
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.chatnavigation.ChatListIndex
import org.teslasoft.assistant.preferences.chatsearch.ChatSearchIndexJournal
import java.security.MessageDigest
import org.teslasoft.assistant.preferences.generatedimages.GeneratedImageCatalogStore
import org.teslasoft.assistant.preferences.lorebook.LoreBookStore
import org.teslasoft.assistant.preferences.chatstore.ChatStore
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.profileimages.ProfileImageDb
import org.teslasoft.assistant.preferences.tts.ManualTtsVoicesPreferences

/**
 * Content generations for every authoritative source consumed by a portable
 * backup. These tokens deliberately describe bytes rather than timestamps:
 * normal app mutations do not have to cooperate with the backup engine, and a
 * same-size write inside one filesystem timestamp tick is still detected.
 *
 * The first set is read before category capture and the second after all
 * artifacts are staged. No token is retained as user data.
 */
internal object PortableBackupMutationTokens {
    fun read(context: Context): Map<String, String>? = try {
        val app = context.applicationContext
        linkedMapOf(
            "shared_preferences" to digestTree(
                File(app.dataDir, "shared_prefs"), includeContents = true,
                skip = notBackupContent(app)::contains
            ),
            "memory_database" to digestDatabase(app, MemoryStore.DATABASE_NAME),
            "lorebook_database" to digestDatabase(app, LoreBookStore.DATABASE_NAME),
            "profile_image_database" to digestDatabase(app, ProfileImageDb.DATABASE_NAME),
            "generated_image_database" to digestDatabase(app, GeneratedImageCatalogStore.DATABASE_NAME),
            // Chats once they live in chats.db (legacy chat files are covered
            // by shared_preferences above). Absent until migration.
            "chat_database" to digestDatabase(app, ChatStore.DATABASE_NAME),
            "profile_image_assets" to digestTree(app.getExternalFilesDir("profile_images"), includeContents = true),
            "generated_image_assets" to digestTree(app.getExternalFilesDir("images"), includeContents = true),
            "saved_tts_sources" to digestTree(
                File(app.filesDir, "tts/saved_sources.json"), includeContents = true
            ),
            "manual_tts_voices" to digestTree(
                File(app.filesDir, ManualTtsVoicesPreferences.RELATIVE_PATH), includeContents = true
            )
        )
    } catch (_: Exception) {
        null
    }

    /**
     * Preferences files that are not backup content, each with the copy
     * Android keeps while writing it. No backup captures them and the app
     * writes them at any moment, so a write to one during a capture is not a
     * change to anything backed up. Every other preferences file is compared.
     *  - the diagnostic logs (log lines, the minute memory sample);
     *  - the chat list's queue of detail changes not yet applied and the chat
     *    search index's journal: bookkeeping for indexes rebuilt from the
     *    chats, updated in the background after a chat is saved.
     */
    internal fun notBackupContent(context: Context): Set<String> =
        listOf(
            "${Logger.LOG_PREFERENCES_FILE}.xml",
            "${ChatListIndex.PENDING_FILE_NAME}.xml",
            SecurePrefs.encryptedFile(context, ChatSearchIndexJournal.FILE_NAME).name
        ).flatMap { listOf(it, "$it.bak") }.toSet()

    /**
     * A database's content lives in its main file, its write-ahead log and,
     * during a rollback-journal transaction, its journal. The `-shm` file is
     * SQLite's shared-memory index of the log: readers rewrite it just by
     * reading, and SQLite can rebuild it from the log, so it holds no data and
     * a change to it alone is not a change to the database.
     */
    private fun digestDatabase(context: Context, name: String): String =
        digestFiles(databaseContentFiles(context.getDatabasePath(name)), includeContents = true)

    internal fun databaseContentFiles(main: File): List<File> = listOf(
        main,
        File(main.path + "-wal"),
        File(main.path + "-journal")
    )

    private fun digestTree(
        root: File?,
        includeContents: Boolean,
        skip: (relativePath: String) -> Boolean = { false }
    ): String {
        if (root == null) return "unavailable"
        if (!root.exists()) return "absent"
        val files = root.walkTopDown().filter(File::isFile)
            .filterNot { skip(it.relativeTo(root).invariantSeparatorsPath) }
            .toList()
        return digestFiles(files, includeContents, root)
    }

    private fun digestFiles(
        files: List<File>,
        includeContents: Boolean,
        relativeTo: File? = null
    ): String {
        val digest = MessageDigest.getInstance("SHA-256")
        files.sortedBy { file -> relativeTo?.let { file.relativeTo(it).invariantSeparatorsPath } ?: file.name }
            .forEach { file ->
                val name = relativeTo?.let { file.relativeTo(it).invariantSeparatorsPath } ?: file.name
                update(digest, name)
                if (!file.isFile) {
                    update(digest, "absent")
                    return@forEach
                }
                update(digest, file.length().toString())
                if (includeContents) {
                    file.inputStream().buffered().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            digest.update(buffer, 0, count)
                        }
                    }
                }
            }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun update(digest: MessageDigest, value: String) {
        digest.update(value.toByteArray(Charsets.UTF_8))
        digest.update(0)
    }
}
