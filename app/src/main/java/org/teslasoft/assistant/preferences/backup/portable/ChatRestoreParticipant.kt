/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0 (the "License");
 *************************************************************************/

package org.teslasoft.assistant.preferences.backup.portable

import android.content.Context
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import java.io.File
import org.teslasoft.assistant.preferences.backup.ChatRestoreManager
import org.teslasoft.assistant.preferences.backup.DurableRecoveryFileOps
import org.teslasoft.assistant.preferences.includes.PdfAttachmentStore

/** Chats adapter for the selected-category outer transaction. */
class ChatRestoreParticipant internal constructor(
    context: Context,
    private val incoming: File?,
    private val mode: PortableRestoreMode,
    private val folderResolutions: Map<String, ChatMergePlanner.FolderResolution>,
    private val stagingRoot: File,
    private val precomputed: PortableChatRestoreCoordinator.Prepared? = null,
    private val precomputedCurrent: PortableChatRestorePlan.Plan? = null,
    private val incomingPdfAssets: Map<String, File> = emptyMap(),
    private val incomingSnapshotImages: Map<String, File> = emptyMap()
) : SelectedCategoryRestoreTransaction.Participant {
    internal var stages: LegacyRestorePlans? = null
    private var expectedImages = emptySet<String>()
    private var captured: PortableChatRestorePlan.Plan? = null

    internal fun releaseStages() {
        stages?.close()
        stages = null
    }

    private val app = context.applicationContext
    private val database = UnifiedChatDatabase(app, stagingRoot)
    private var databaseTarget = false
    private var prepared: PortableChatRestoreCoordinator.Prepared? = null

    var mergeReport: ChatMergePlanner.Report? = null
        private set
    var folderCollisions: List<ChatMergePlanner.FolderCollision> = emptyList()
        private set
    var chatCollisions: List<ChatMergePlanner.ChatCollision> = emptyList()
        private set
    var validationFailure: PortableChatRestorePlan.Reason? = null
        private set

    override val categoryKey: String = PortableRestoreCategory.CHATS.key

    private val note = PortableRestoreFailureNote()

    override fun failureDetail(): String? = note.detail

    constructor(
        context: Context,
        incoming: File,
        mode: PortableRestoreMode,
        folderResolutions: Map<String, ChatMergePlanner.FolderResolution>,
        stagingRoot: File
    ) : this(context, incoming, mode, folderResolutions, stagingRoot, null, null, emptyMap())

    internal constructor(
        context: Context,
        prepared: PortableChatRestoreCoordinator.Prepared,
        current: PortableChatRestorePlan.Plan,
        stagingRoot: File,
        incomingPdfAssets: Map<String, File> = emptyMap(),
        incomingSnapshotImages: Map<String, File> = emptyMap()
    ) : this(
        context,
        null,
        prepared.mode,
        emptyMap(),
        stagingRoot,
        prepared,
        current,
        incomingPdfAssets,
        incomingSnapshotImages
    ) {
        this.prepared = prepared
        mergeReport = prepared.mergeReport
    }

    override fun validate(): Boolean {
        note.reset()
        validationFailure = null
        precomputed?.let {
            prepared = it
            mergeReport = it.mergeReport
            return true
        }
        val source = incoming ?: return note.fail("no_backup_data")
        releaseStages()
        prepared = null
        val plans = LegacyRestorePlans(app)
        stages = plans
        return try {
            val backup = plans.read(source)
            val current = plans.current(app.cacheDir)
            captured = current
            prepared = when (val result = PortableChatRestoreCoordinator.prepare(current, backup, mode, folderResolutions)) {
                is PortableChatRestoreCoordinator.PrepareResult.Ready -> result.prepared
                is PortableChatRestoreCoordinator.PrepareResult.NeedsFolderDecisions -> {
                    folderCollisions = result.collisions
                    return note.fail("folder_decisions_required")
                }
                is PortableChatRestoreCoordinator.PrepareResult.NeedsChatDecisions -> {
                    chatCollisions = result.collisions
                    return note.fail("chat_decisions_required")
                }
                is PortableChatRestoreCoordinator.PrepareResult.Rejected ->
                    return note.fail("backup_chats_rejected: no_reason_given")
            }
            mergeReport = prepared?.mergeReport
            true
        } catch (e: ChatDatabaseRestoreStage.Rejected) {
            validationFailure = e.reason
            note.fail("backup_chats_rejected: ${e.reason.name}")
        } catch (e: Exception) {
            note.unexpected(e)
        } finally {
            if (prepared == null) releaseStages()
        }
    }

    override fun stage(): Boolean {
        note.reset()
        val desired = prepared ?: return note.fail("backup_chats_not_validated")
        return try {
            if (stagingRoot.exists()) {
                if (!stagingRoot.isDirectory || !stagingRoot.listFiles().isNullOrEmpty()) {
                    return note.fail("staging_directory_not_empty")
                }
            } else if (!stagingRoot.mkdirs()) return note.fail("staging_directory_unavailable")
            val current = precomputedCurrent ?: checkNotNull(captured)
            val currentArchive = File(stagingRoot, CURRENT_ARCHIVE)
            val desiredArchive = File(stagingRoot, DESIRED_ARCHIVE)
            val authority = ChatStorageAuthority.current(app)
            check(authority != ChatStorageAuthority.Authority.UNREADABLE)
            check(authority == (stages?.capturedAuthority ?: ChatStorageAuthority.Authority.LEGACY))
            databaseTarget = authority == ChatStorageAuthority.Authority.DATABASE
            if (databaseTarget) {
                database.stage(current, desired, checkNotNull(stages?.capturedToken))
            } else if (!ConvertedChatRecoveryArchive.snapshot(app, current, currentArchive) || !currentArchive.isFile) {
                return note.fail("staged_write_failed: $CURRENT_ARCHIVE")
            }
            if (!stagePdfTree(current, File(stagingRoot, CURRENT_PDFS), emptyMap())) {
                return note.fail("staged_write_failed: $CURRENT_PDFS")
            }
            LegacyRestoreAssets.preserve(app, File(stagingRoot, CURRENT_PDFS))
            expectedImages = ResponseGroupAttachmentBackup.imageRefs(desired.plan)
                .mapTo(hashSetOf()) { (id, ref) -> sanitize(id) + "/" + ref.fileName }
            if (!ResponseGroupAttachmentBackup.stageImages(app, desired.plan, current, incomingSnapshotImages,
                    File(stagingRoot, "snapshot_images"))) return note.fail("snapshot_image_staging_failed")
            val available = incomingPdfAssets + localPdfAssets(current)
            if (!stagePdfTree(desired.plan, File(stagingRoot, DESIRED_PDFS), available)) {
                return note.fail("staged_write_failed: $DESIRED_PDFS")
            }
            LegacyRestoreAssets.seal(File(stagingRoot, DESIRED_PDFS))
            if (!databaseTarget && (!ConvertedChatRecoveryArchive.write(app, desired.plan, desiredArchive) || !desiredArchive.isFile)) {
                return note.fail("staged_write_failed: $DESIRED_ARCHIVE")
            }
            // If the outer journal records "started" but publication never
            // starts, rollback must leave any concurrent live changes alone.
            check(DurableRecoveryFileOps.writeAtomic(File(stagingRoot, ChatRestoreManager.UNTOUCHED), byteArrayOf(1)))
            check(DurableRecoveryFileOps.syncDirectory(checkNotNull(stagingRoot.parentFile)))
            true
        } catch (e: Exception) {
            note.unexpected(e)
        } finally {
            releaseStages()
        }
    }

    override fun apply(): Boolean {
        note.reset()
        val images = File(stagingRoot, "snapshot_images")
        if (images.walkTopDown().filter(File::isFile).map { it.relativeTo(images).path }.toSet() != expectedImages ||
            !ResponseGroupAttachmentBackup.installImages(app, images)) {
            return note.fail("snapshot_image_install_failed")
        }
        if (databaseTarget) return try {
            val pdfs = File(stagingRoot, DESIRED_PDFS)
            database.publish {
                LegacyRestoreAssets.verify(pdfs)
                LegacyRestoreAssets.verifyOriginals(app, File(stagingRoot, CURRENT_PDFS))
            }
            check(LegacyRestoreAssets.install(app, pdfs))
            true
        } catch (e: Exception) {
            note.unexpected(e)
        } finally { database.discard() }
        return restore(File(stagingRoot, DESIRED_ARCHIVE), File(stagingRoot, DESIRED_PDFS))
    }

    override fun rollback(): Boolean {
        note.reset()
        if (File(stagingRoot, ChatRestoreManager.UNTOUCHED).isFile) {
            ChatRestoreManager.resumeIfPending(app)
            return !ChatRestoreManager.hasPendingRecovery(app)
        }
        // A fresh participant has no in-memory plan. Never reinterpret a
        // database rollback as a preference archive after an authority change.
        if (File(stagingRoot, "original.db").exists()) return try {
            val pdfs = File(stagingRoot, CURRENT_PDFS)
            LegacyRestoreAssets.verify(pdfs)
            database.rollback()
            check(LegacyRestoreAssets.install(app, pdfs))
            true
        } catch (e: Exception) { note.unexpected(e) }
        // Also handles pre-B3 transactions, which have no untouched marker.
        val current = File(stagingRoot, CURRENT_ARCHIVE)
        return restore(if (current.exists()) current else File(stagingRoot, OLD_ARCHIVE),
            File(stagingRoot, CURRENT_PDFS))
    }

    override fun cleanup() {
        releaseStages()
        database.discard()
        stagingRoot.deleteRecursively()
    }

    private fun restore(archive: File, pdfRoot: File): Boolean {
        if (!archive.isFile) return note.fail("staged_copy_unreadable: ${archive.name}")
        return try {
            // Only pre-B3 journals can lack a PDF inventory. A lost receipt
            // for a current transaction must stop before replacing live files.
            val rollback = archive.name != DESIRED_ARCHIVE
            if (archive.name != OLD_ARCHIVE) LegacyRestoreAssets.verify(pdfRoot)
            if (!rollback) LegacyRestoreAssets.verifyOriginals(app, File(stagingRoot, CURRENT_PDFS))
            val result = ChatRestoreManager.restoreFromArchive(
                app, archive, if (rollback) null else File(stagingRoot, CURRENT_ARCHIVE), rollback
            )
            if (result.ok && LegacyRestoreAssets.install(app, pdfRoot)) true
            else note.fail(
                "chat_write_failed: " + (result.detail ?: "PDF attachment restore failed")
            )
        } catch (e: Exception) {
            note.unexpected(e)
        }
    }

    private fun localPdfAssets(plan: PortableChatRestorePlan.Plan): Map<String, File> {
        val out = LinkedHashMap<String, File>()
        plan.chats.forEach { chat ->
            PdfAttachmentPortableBackup.hashes(chat).forEach { hash ->
                PdfAttachmentStore.pdfFile(app, chat.chatId, hash)?.takeIf(File::isFile)?.let {
                    out.putIfAbsent(hash, it)
                }
            }
        }
        return out
    }

    private fun stagePdfTree(
        plan: PortableChatRestorePlan.Plan,
        root: File,
        supplied: Map<String, File>
    ): Boolean = try {
        val local = localPdfAssets(plan)
        val entries = plan.chats.flatMap { chat ->
            PdfAttachmentPortableBackup.hashes(chat).map { chat.chatId to it }
        }
        stagePdfFiles(root, entries) { hash -> supplied[hash] ?: local[hash] } &&
            entries.distinct().all { (chat, hash) ->
                val staged = File(File(root, sanitize(chat)), "$hash.pdf")
                PdfAttachmentPortableBackup.sha256(staged) == hash &&
                    DurableRecoveryFileOps.syncFile(staged) && DurableRecoveryFileOps.syncAttachmentPath(staged)
            }
    } catch (_: Exception) { false }

    internal companion object {
        private const val OLD_ARCHIVE = "current.zip"
        private const val CURRENT_ARCHIVE = "current_with_inventory.zip"
        private const val DESIRED_ARCHIVE = "desired.zip"
        private const val CURRENT_PDFS = "current_pdfs"
        private const val DESIRED_PDFS = "desired_pdfs"

        private fun sanitize(value: String): String = value.replace(Regex("[^A-Za-z0-9_-]"), "_")

        /**
         * Copies each chat's content-addressed PDF into [root] once. A chat may
         * hold several live includes of the same PDF content; they share one
         * staged file, matching the live store.
         */
        internal fun stagePdfFiles(
            root: File,
            entries: List<kotlin.Pair<String, String>>,
            sourceFor: (String) -> File?
        ): Boolean {
            root.mkdirs()
            entries.map { (chatId, hash) -> sanitize(chatId) to hash }.distinct().forEach { (chatDir, hash) ->
                val source = sourceFor(hash) ?: error("missing PDF asset")
                val destination = File(root, chatDir).apply { mkdirs() }
                source.copyTo(File(destination, "$hash.pdf"), overwrite = false)
            }
            return true
        }
    }
}
