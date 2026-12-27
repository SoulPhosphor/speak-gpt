/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0 (the "License");
 *************************************************************************/

package org.teslasoft.assistant.preferences.backup.portable

import android.content.Context
import java.io.File
import org.teslasoft.assistant.preferences.backup.ChatRestoreManager
import org.teslasoft.assistant.preferences.includes.ChatInclude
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
    private var captured: PortableChatRestorePlan.Plan? = null

    internal fun releaseStages() {
        stages?.close()
        stages = null
    }

    private val app = context.applicationContext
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
        val plans = LegacyRestorePlans(app)
        stages = plans
        return try {
            val backup = plans.read(source)
            val current = plans.current(app.cacheDir)
            captured = current
            prepared = if (mode == PortableRestoreMode.REPLACE) {
                PortableChatRestoreCoordinator.Prepared(backup, mode)
            } else when (val result = ChatMergePlanner.plan(current, backup, folderResolutions)) {
                is ChatMergePlanner.Result.Ready -> PortableChatRestoreCoordinator.Prepared(result.plan, mode, result.report)
                is ChatMergePlanner.Result.NeedsFolderDecisions -> {
                    folderCollisions = result.collisions
                    return note.fail("folder_decisions_required")
                }
                is ChatMergePlanner.Result.NeedsChatDecisions -> {
                    chatCollisions = result.collisions
                    return note.fail("chat_decisions_required")
                }
                is ChatMergePlanner.Result.Rejected -> return note.fail("backup_chats_rejected: no_reason_given")
            }
            mergeReport = prepared?.mergeReport
            true
        } catch (e: ChatDatabaseRestoreStage.Rejected) {
            validationFailure = e.reason
            note.fail("backup_chats_rejected: ${e.reason.name}")
        } catch (e: Exception) {
            note.unexpected(e)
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
            if (!ConvertedChatRecoveryArchive.snapshot(app, current, currentArchive) || !currentArchive.isFile) {
                return note.fail("staged_write_failed: $CURRENT_ARCHIVE")
            }
            if (!stagePdfTree(current, File(stagingRoot, CURRENT_PDFS), emptyMap())) {
                return note.fail("staged_write_failed: $CURRENT_PDFS")
            }
            if (!ResponseGroupAttachmentBackup.stageImages(app, desired.plan, current, incomingSnapshotImages,
                    File(stagingRoot, "snapshot_images"))) return note.fail("snapshot_image_staging_failed")
            val available = incomingPdfAssets + localPdfAssets(current)
            if (!stagePdfTree(desired.plan, File(stagingRoot, DESIRED_PDFS), available)) {
                return note.fail("staged_write_failed: $DESIRED_PDFS")
            }
            ConvertedChatRecoveryArchive.write(app, desired.plan, desiredArchive) && desiredArchive.isFile ||
                note.fail("staged_write_failed: $DESIRED_ARCHIVE")
        } catch (e: Exception) {
            note.unexpected(e)
        } finally {
            releaseStages()
        }
    }

    override fun apply(): Boolean {
        note.reset()
        if (!ResponseGroupAttachmentBackup.installImages(app, File(stagingRoot, "snapshot_images"))) {
            return note.fail("snapshot_image_install_failed")
        }
        return restore(File(stagingRoot, DESIRED_ARCHIVE), File(stagingRoot, DESIRED_PDFS))
    }

    override fun rollback(): Boolean {
        note.reset()
        return restore(File(stagingRoot, CURRENT_ARCHIVE), File(stagingRoot, CURRENT_PDFS))
    }

    override fun cleanup() {
        releaseStages()
        stagingRoot.deleteRecursively()
    }

    private fun restore(archive: File, pdfRoot: File): Boolean {
        if (!archive.isFile) return note.fail("staged_copy_unreadable: ${archive.name}")
        return try {
            val result = ChatRestoreManager.restoreFromArchive(app, archive)
            if (result.ok && PdfAttachmentStore.replaceAllFromStaging(app, pdfRoot)) true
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
            includes(chat).filter(ChatInclude::hasLivePdfBytes).forEach { include ->
                val hash = include.pdfFileHash ?: return@forEach
                PdfAttachmentStore.pdfFile(app, chat.chatId, include)?.takeIf(File::isFile)?.let {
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
            includes(chat).filter(ChatInclude::hasLivePdfBytes).map { include ->
                chat.chatId to (include.pdfFileHash ?: error("missing PDF hash"))
            }
        }
        stagePdfFiles(root, entries) { hash -> supplied[hash] ?: local[hash] }
    } catch (_: Exception) { false }

    private fun includes(chat: ChatLogicalImportPlan.ChatPlan): List<ChatInclude> =
        PdfAttachmentPortableBackup.includes(chat)

    internal companion object {
        private const val CURRENT_ARCHIVE = "current.zip"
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
