package org.teslasoft.assistant.preferences.backup

import android.content.Context
import java.io.File
import java.security.SecureRandom
import java.util.UUID
import org.json.JSONArray
import org.teslasoft.assistant.preferences.ChatHistoryWriteOrder
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatSetSourceGeneration
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.backup.DirectDatabaseRestoreJournal as Journal
import org.teslasoft.assistant.preferences.backup.companion.CompanionRestoreJournal
import org.teslasoft.assistant.preferences.backup.portable.PortableRestoreProcessGate
import org.teslasoft.assistant.preferences.chatstore.ChatMigrationStage
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority.Authority
import org.teslasoft.assistant.preferences.chatstore.ChatStore
import org.teslasoft.assistant.preferences.chatstore.StagedChatDatabase
import org.teslasoft.assistant.preferences.memory.DatabaseKeys
import org.teslasoft.assistant.preferences.memory.DatabaseKeys.StoredKeyState

/** First installation only. Never replace an unknown live file or rotate its key.
 * The authority write is the commit point. Before it, rollback is a rename back
 * to the resumable stage. Afterwards the only remaining work is journal cleanup. */
internal class ChatMigration(
    context: Context,
    private val available: () -> Long = { context.filesDir.usableSpace },
    private val boundary: (Step) -> Unit = {}
) {
    enum class Step { STAGED, PREPARED, INSTALLED, BEFORE_COMPARE, PUBLISHED }
    private val app = context.applicationContext
    private val active = app.getDatabasePath(ChatStore.DATABASE_NAME)
    private val stage = app.getDatabasePath(StagedChatDatabase.MIGRATION_NAME)
    private val writes = ChatHistoryWriteOrder.shared

    private fun space(): Long = available().also { check(it >= 4L * 1024 * 1024) }

    private fun ready(generation: Long) {
        space()
        check(ChatStorageAuthority.confirmLegacy(app))
        check(ChatSetSourceGeneration.current(app) == generation)
        check(!writes.hasBackgroundWork())
        check(!ChatRestoreManager.hasPendingRecovery(app))
        check(!CompanionRestoreJournal.hasToken(app))
        check(!File(app.filesDir, "generated_image_restore_journal").exists())
        val names = checkNotNull(File(app.dataDir, "shared_prefs").list())
        check(names.none { it.startsWith("outage.") })
        check(ChatSetReplacementCoordinator.pendingBlockNow(app) == null)
        // The ordinary rename reader tolerates malformed entries. Migration
        // needs positive evidence that even the raw journal is empty.
        val raw = SecurePrefs.get(app, "rename_journal").getString("pending", "[]")
        check(JSONArray(checkNotNull(raw)).length() == 0)
        for (name in listOf("rename_journal", "pending_conversation_journal",
                "pending_conversation_index", "pending_startup_conversation")) {
            check(!SecurePrefs.isLockedName(name))
        }
    }

    private fun acquireKey(): ByteArray = when (val state = DatabaseKeys.readState(app, DatabaseKeys.KEY_CHATS)) {
        StoredKeyState.Unavailable -> error("Key unavailable")
        is StoredKeyState.Present -> state.value
        StoredKeyState.Absent -> {
            check(Journal.evidence(stage)?.isEmpty() == true)
            val key = ByteArray(32).also { SecureRandom().nextBytes(it) }
            try {
                check(DatabaseKeys.replaceExisting(app, DatabaseKeys.KEY_CHATS, key))
                key
            } catch (failure: Throwable) {
                key.fill(0)
                throw failure
            }
        }
    }

    fun run(progress: (Int, Int) -> Unit = { _, _ -> }): ChatMigrationStage.Result =
        RecoveryOperationGate.runExclusive {
            synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                check(!PortableRestoreProcessGate.blocksCurrentProcess(app))
                check(!active.exists() && Journal.evidence(active)?.isEmpty() == true)
                val generation = ChatSetSourceGeneration.current(app)
                ready(generation)
                val key = acquireKey()
                try {
                    val migration = ChatMigrationStage(app, ::space)
                    val result = migration.build(key, progress, verifyNow = false)
                    boundary(Step.STAGED)
                    ready(generation)
                    check(!PortableRestoreProcessGate.blocksCurrentProcess(app))
                    check(DurableRecoveryFileOps.syncFile(stage))
                    val files = checkNotNull(Journal.evidence(stage))
                    val hash = files.single().also { check(it.suffix.isEmpty() && it.size > 0) }.sha256
                    val evidence = Journal.keyEvidence(key)
                    val record = Journal.Record(
                        UUID.randomUUID().toString(), BackupType.CHATS, Journal.SourceKind.DATABASE_SNAPSHOT,
                        hash, active.canonicalPath, stage.canonicalPath, stage.canonicalPath,
                        false, false, evidence, evidence, emptyList(), files, Journal.Phase.PREPARED,
                        migration = true
                    )
                    check(Journal.write(app, record))
                    boundary(Step.PREPARED)
                    check(Journal.evidence(active)?.isEmpty() == true)
                    check(DurableRecoveryFileOps.atomicReplace(stage, active))
                    boundary(Step.INSTALLED)
                    check(Journal.matches(active, files))
                    boundary(Step.BEFORE_COMPARE)
                    // Compare the installed bytes with the current source, not
                    // a retained snapshot. No second full comparison during copy.
                    inspect(app, record) { migration.recheck(it) }
                    ready(generation)
                    check(Journal.write(app, record.copy(phase = Journal.Phase.VERIFIED)))
                    writes.publishWhileIdle {
                        check(ChatSetSourceGeneration.advance(app) != null)
                        ChatStorageAuthority.publishMigration(app)
                    }
                    boundary(Step.PUBLISHED)
                    check(Journal.delete(app, BackupType.CHATS))
                    result
                } catch (failure: Exception) {
                    Journal.read(app, BackupType.CHATS)?.takeIf { it.migration }?.let { recover(app, it) }
                    throw failure
                } finally {
                    key.fill(0)
                }
            }
        }

    companion object {
        private fun inspect(app: Context, record: Journal.Record, compare: (ChatStore) -> Unit) {
            check(File(record.activePath).let { it.isFile && it.length() > 0 })
            val key = checkNotNull(DatabaseKeys.readExisting(app, DatabaseKeys.KEY_CHATS))
            try {
                check(Journal.keyMatches(key, record.intendedKey))
                val store = ChatStore.open(app, key.copyOf(), ChatStore.CloseOnCorruption)
                try {
                    check(store.integrityOk())
                    compare(store)
                } finally { store.close() }
            } finally { key.fill(0) }
        }

        fun recover(app: Context, record: Journal.Record): Boolean = synchronized(ChatPreferences.CHAT_LIST_LOCK) {
            try {
                check(record.migration)
                val active = File(record.activePath)
                val stage = File(record.stagedPath)
                when (ChatStorageAuthority.current(app)) {
                    Authority.LEGACY -> {
                        check(ChatStorageAuthority.confirmLegacy(app))
                        if (active.exists()) {
                            check(Journal.matches(active, record.installedFiles))
                            check(Journal.evidence(stage)?.isEmpty() == true)
                            check(DurableRecoveryFileOps.atomicReplace(active, stage))
                        } else {
                            check(Journal.evidence(active)?.isEmpty() == true)
                            check(Journal.matches(stage, record.installedFiles))
                        }
                    }
                    Authority.DATABASE -> {
                        check(record.phase == Journal.Phase.VERIFIED)
                        check(Journal.matches(active, record.installedFiles))
                        inspect(app, record) {}
                    }
                    Authority.UNREADABLE -> return@synchronized false
                }
                Journal.delete(app, BackupType.CHATS)
            } catch (_: Exception) { false }
        }
    }
}
