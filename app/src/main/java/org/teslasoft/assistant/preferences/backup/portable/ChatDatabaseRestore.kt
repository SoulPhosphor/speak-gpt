package org.teslasoft.assistant.preferences.backup.portable

import android.content.Context
import java.io.File
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.backup.ChatDatabasePublication
import org.teslasoft.assistant.preferences.backup.ChatSetReplacementCoordinator
import org.teslasoft.assistant.preferences.backup.DatabaseRepairManager
import org.teslasoft.assistant.preferences.backup.DirectDatabaseRestoreCoordinator
import org.teslasoft.assistant.preferences.backup.RecoveryOperationGate
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.preferences.chatstore.ChatStore
import org.teslasoft.assistant.preferences.memory.DatabaseKeys

/** Chat database target only. Activation and the legacy target are separate.
 * Authentication and semantic checks precede any access to the destination. */
internal object ChatDatabaseRestore {
    data class Choices(
        val mode: PortableRestoreMode,
        val folders: Map<String, ChatMergePlanner.FolderResolution> = emptyMap(),
        val chats: Map<String, ChatMergePlanner.ChatResolution> = emptyMap(),
        val options: ChatMergePlanner.Options = ChatMergePlanner.Options()
    )

    fun restore(
        context: Context, source: File, choices: Choices, password: CharArray? = null, secret: ByteArray? = null
    ): DatabaseRepairManager.Outcome = RecoveryOperationGate.runExclusive {
        val app = context.applicationContext
        var root: File? = null
        try {
            requireDatabase(app)
            val dir = PortableStaging.newRunDir(app)
            root = dir
            val decoded = if (password != null) PortablePackage.decodeWithPassword(source, password, dir)
                else PortablePackage.decodeWithSecret(source, secret ?: ByteArray(0), dir)
            check(decoded is PortablePackage.DecodeResult.Ok)
            val backup = PortablePackage.validateAndExtract(decoded.innerZip, dir)
            check(backup is PortablePackage.ValidateResult.Ok)
            val checked = PortableRecoverySemanticValidator.validate(app, backup.artifacts,
                backup.declaredCategories, backup.explicitlyEmptyCategories, backup.categoryRecordCounts)
            check(checked is PortableRecoverySemanticValidator.Result.Valid)
            val artifact = backup.artifacts.single { it.type == PortablePackage.TYPE_CHATS_JSON }
            install(app, artifact.stagedFile, choices, artifacts = backup.artifacts)
        } catch (e: Exception) {
            DatabaseRepairManager.Outcome(false, null, e.javaClass.simpleName)
        } finally { PortableStaging.delete(root) }
    }

    private fun requireDatabase(context: Context) {
        check(ChatStorageAuthority.current(context) == ChatStorageAuthority.Authority.DATABASE)
        check(!DirectDatabaseRestoreCoordinator.hasPending(context))
    }

    /** For the unified planner after validation. The entire target stays offline
     * during publication. No operation here can enable the database authority. */
    internal fun install(
        context: Context, artifact: File, choices: Choices,
        artifacts: List<PortablePackage.ValidatedArtifact> = emptyList(),
        available: () -> Long = { context.filesDir.usableSpace },
        faults: DirectDatabaseRestoreCoordinator.FaultInjector = DirectDatabaseRestoreCoordinator.FaultInjector {}
    ): DatabaseRepairManager.Outcome = RecoveryOperationGate.runExclusive {
        var incoming: ChatDatabaseRestoreStage.Prepared? = null
        var merged: ChatDatabaseRestoreStage.Prepared? = null
        var key: ByteArray? = null
        try {
            requireDatabase(context)
            val live = context.getDatabasePath(ChatStore.DATABASE_NAME)
            val state = DatabaseKeys.readState(context, DatabaseKeys.KEY_CHATS)
            val password = when (state) {
                is DatabaseKeys.StoredKeyState.Present -> state.value
                DatabaseKeys.StoredKeyState.Absent -> {
                    check(!live.exists())
                    PackageCrypto.newDek()
                }
                DatabaseKeys.StoredKeyState.Unavailable -> error("key unavailable")
            }
            key = password
            check(artifact.isFile && artifact.length() in 1L..PortableRecoveryLimits.CHATS_JSON_BYTES)
            check(available() > artifact.length() + live.length())
            val stage = ChatDatabaseRestoreStage.build(context, artifact, password)
            incoming = stage
            check(ChatSetReplacementCoordinator.settleOrRefuse(context) == null)
            synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                requireDatabase(context)
                org.teslasoft.assistant.preferences.chatstore.ChatSources.invalidateInstalled()
                val desired = if (choices.mode == PortableRestoreMode.MERGE) {
                    check(live.isFile && live.length() > 0)
                    val store = ChatStore.open(context, password.copyOf(), ChatStore.CloseOnCorruption)
                    try {
                        val rows = stage.store.listChats()
                        val protectedIds = if (rows.any { it.listRowJson.contains(ChatLogicalImportPlan.CONVERSION_ID) }) {
                            UnifiedPortableRestore.databaseLinkedChatIds(context, artifacts)
                                ?: rows.mapTo(hashSetOf()) { it.chatId }
                        } else emptySet()
                        ChatDatabaseMerge.prepare(context, store, stage, password, choices.folders,
                            choices.chats, choices.options, protectedIds).also { merged = it }
                    } finally { store.close() }
                } else stage
                for (row in desired.store.listChats()) {
                    ChatDatabasePublication.currentSettings(context, row.chatId)
                    desired.settingsFor(row.chatId)
                }
                check(available() > live.length() + desired.chats.file.length() + desired.settings.file.length())
                ChatRestoreAssets(artifacts).install(context, desired)
                check(ChatSetReplacementCoordinator.pendingBlockNow(context) == null)
                requireDatabase(context)
                DirectDatabaseRestoreCoordinator.installChats(context, desired, password, faults)
            }
        } catch (e: Exception) {
            DatabaseRepairManager.Outcome(false, null, e.javaClass.simpleName)
        } finally {
            key?.fill(0)
            merged?.discard()
            incoming?.discard()
        }
    }
}
