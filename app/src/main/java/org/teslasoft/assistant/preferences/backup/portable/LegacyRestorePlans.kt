package org.teslasoft.assistant.preferences.backup.portable

import android.content.Context
import java.io.Closeable
import java.io.File
import java.security.SecureRandom
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.preferences.chatstore.LegacyChatSource

/** The preflight owns scratch databases until it hands them to the transaction.
 * Only encrypted preference archives are needed after stage(), including on restart. */
internal class LegacyRestorePlans(private val context: Context) : Closeable {
    private val stages = mutableListOf<ChatDatabaseRestoreStage.Prepared>()

    fun read(file: File): PortableChatRestorePlan.Plan {
        check(file.isFile && file.length() in 1L..PortableRecoveryLimits.CHATS_JSON_BYTES)
        check(context.filesDir.usableSpace > file.length())
        val key = ByteArray(32).also(SecureRandom()::nextBytes)
        val stage = try { ChatDatabaseRestoreStage.build(context, file, key) }
            finally { key.fill(0) }
        stages.add(stage)
        return ChatDatabaseMerge.plan(stage.store, stage::settingsFor)
    }

    /** Use the same v3 snapshot and consistency checks as backup. Never put a
     * decoded copy in the durable transaction or retain it across a UI wait. */
    fun current(root: File): PortableChatRestorePlan.Plan {
        check(ChatStorageAuthority.current(context) == ChatStorageAuthority.Authority.LEGACY)
        val source = LegacyChatSource(context, isolatedReads = true)
        val file = File.createTempFile("capture-", ".json", root)
        try {
            file.bufferedWriter().use { check(ChatsArtifactWriter.write(context, source, it) is ChatsArtifactWriter.Result.Ok) }
            return read(file)
        } finally { check(file.delete() || !file.exists()) }
    }

    override fun close() {
        stages.forEach { it.discard() }
        stages.clear()
    }
}
