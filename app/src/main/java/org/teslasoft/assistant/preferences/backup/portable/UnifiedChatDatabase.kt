package org.teslasoft.assistant.preferences.backup.portable

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.backup.ChatDatabasePublication
import org.teslasoft.assistant.preferences.backup.ChatRestoreManager
import org.teslasoft.assistant.preferences.backup.ChatSetReplacementCoordinator
import org.teslasoft.assistant.preferences.backup.DirectDatabaseRestoreCoordinator
import org.teslasoft.assistant.preferences.backup.DurableRecoveryFileOps
import org.teslasoft.assistant.preferences.backup.RecoveryOperationGate
import org.teslasoft.assistant.preferences.chatstore.ChatSources
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.preferences.chatstore.ChatStore
import org.teslasoft.assistant.preferences.chatstore.StagedChatDatabase
import org.teslasoft.assistant.preferences.chatstore.TypedValueCodec
import org.teslasoft.assistant.preferences.memory.DatabaseKeys

/** The direct journal owns one physical swap. The outer journal owns the
 * original pair until every selected category commits. Only rollback needs
 * to survive restart. Never put a key or decoded settings in the journal. */
internal class UnifiedChatDatabase(private val app: Context, private val root: File) {
    private val original = File(root, "original.db")
    private val preferences = File(root, "original.settings")
    private val seal = File(root, "database.sha256")
    private val untouched = File(root, ChatRestoreManager.UNTOUCHED)
    private val live = app.getDatabasePath(ChatStore.DATABASE_NAME)
    private var desired: ChatDatabaseRestoreStage.Prepared? = null
    private var desiredHash: String? = null
    private var baseline: String? = null
    private var extraSettings = emptyMap<String, String>()

    private fun hash(chats: File, settings: File): String =
        PdfAttachmentPortableBackup.sha256(chats) + PdfAttachmentPortableBackup.sha256(settings)

    private fun <T> locked(operation: (ByteArray) -> T): T = RecoveryOperationGate.runExclusive {
        synchronized(ChatPreferences.CHAT_LIST_LOCK) {
            check(ChatStorageAuthority.current(app) == ChatStorageAuthority.Authority.DATABASE)
            check(!ChatRestoreManager.hasPendingRecovery(app))
            val key = checkNotNull(DatabaseKeys.readExisting(app, DatabaseKeys.KEY_CHATS))
            try { operation(key) } finally { key.fill(0) }
        }
    }

    private fun checkSource() {
        check(ChatSetReplacementCoordinator.pendingBlockNow(app) == null)
        check(LegacyRestorePlans.captureAuthoritative(app, root, null).second == baseline)
        check(PortableBackupPreferenceTokens.chatSettings(app, extraSettings.keys.toList()) == extraSettings)
    }

    fun stage(
        current: PortableChatRestorePlan.Plan, target: PortableChatRestoreCoordinator.Prepared, token: String
    ) = locked { key ->
        baseline = token
        val ids = current.chats.mapTo(linkedSetOf()) { it.chatId }
        val extras = target.plan.chats.map { it.chatId }.filterNot(ids::contains)
        extraSettings = checkNotNull(PortableBackupPreferenceTokens.chatSettings(app, extras))
        checkSource()
        val existing = current.chats.associateBy { it.chatId }
        val rollback = StagedChatDatabase.create(app, "settings", key.copyOf())
        try {
            rollback.store.inTransaction {
                rollback.store.setMeta("rollbackIds", JSONArray(extras).toString())
                for (id in ids + extras) {
                    val values = ChatDatabasePublication.currentSettings(app, id)
                    existing[id]?.let { chat ->
                        check(values == chat.settings.associate { it.key to it.value })
                    }
                    val encoded = checkNotNull(TypedValueCodec.encodeMap(values))
                    rollback.store.setMeta("settings.$id", encoded)
                    check(TypedValueCodec.decodeMap(checkNotNull(rollback.store.getMeta("settings.$id"))) == values)
                }
            }
            check(PortableBackupPreferenceTokens.chatSettings(app, extras) == extraSettings)
            check(rollback.validate())
            rollback.close()
            ChatSources.withInstalled(app) { store ->
                check(store.integrityOk())
                desired = ChatDatabaseMerge.materialize(app, target.plan, key,
                    store.takeIf { target.mode == PortableRestoreMode.MERGE }, captured = current)
            }
            ChatSources.invalidateInstalled()
            // Every handle is closed. Refuse an incomplete snapshot if SQLite
            // still has uncheckpointed pages outside the main file.
            check(PortableBackupMutationTokens.databaseContentFiles(live).none { it != live && it.length() > 0 })
            check(DurableRecoveryFileOps.copyAndSync(live, original))
            check(DurableRecoveryFileOps.copyAndSync(rollback.file, preferences))
            val expected = hash(live, rollback.file)
            check(hash(original, preferences) == expected)
            check(DurableRecoveryFileOps.writeAtomic(seal, expected.toByteArray()))
            val next = checkNotNull(desired)
            next.close()
            desiredHash = hash(next.chats.file, next.settings.file)
        } finally { rollback.discard() }
    }

    fun publish(verifyAssets: () -> Unit) = locked { key ->
        val next = checkNotNull(desired)
        check(hash(next.chats.file, next.settings.file) == desiredHash)
        check(hash(original, preferences) == seal.readText())
        val result = DirectDatabaseRestoreCoordinator.installChatSnapshot(
            app, next.chats.file, next.settings.file, key
        ) {
            // The direct installer has finished quarantine and verification.
            // Fence changes right before it writes its first durable journal.
            checkSource()
            verifyAssets()
            check(untouched.isFile && DurableRecoveryFileOps.deleteAndSync(untouched))
        }
        check(result.ok)
    }

    fun rollback() = RecoveryOperationGate.runExclusive {
        if (DirectDatabaseRestoreCoordinator.hasPending(app)) {
            check(DirectDatabaseRestoreCoordinator.recoverAll(app))
        }
        locked { key ->
            check(hash(original, preferences) == seal.readText())
            check(DirectDatabaseRestoreCoordinator.installChatSnapshot(app, original, preferences, key).ok)
        }
    }

    fun discard() {
        desired?.discard()
        desired = null
    }
}
