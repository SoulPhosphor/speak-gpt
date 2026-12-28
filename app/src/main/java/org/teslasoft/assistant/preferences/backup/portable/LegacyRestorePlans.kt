package org.teslasoft.assistant.preferences.backup.portable

import android.content.Context
import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import org.teslasoft.assistant.preferences.chatstore.ChatSources
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority

/** The preflight owns scratch databases until it hands them to the transaction.
 * Restart uses the participant's sealed rollback files. */
internal class LegacyRestorePlans(private val context: Context) : Closeable {
    var capturedAuthority: ChatStorageAuthority.Authority? = null
        private set
    var capturedToken: String? = null
        private set

    private val stages = mutableListOf<ChatDatabaseRestoreStage.Prepared>()

    fun read(file: File): PortableChatRestorePlan.Plan {
        check(file.isFile && file.length() in 1L..PortableRecoveryLimits.CHATS_JSON_BYTES)
        check(context.filesDir.usableSpace > file.length())
        return stage { file.inputStream() }
    }

    private fun stage(open: () -> InputStream): PortableChatRestorePlan.Plan {
        val key = ByteArray(32).also(SecureRandom()::nextBytes)
        val stage = try { ChatDatabaseRestoreStage.build(context, key, open) }
            finally { key.fill(0) }
        stages.add(stage)
        return ChatDatabaseMerge.plan(stage.store, stage, stage::settingsFor).copy(
            sourceFormat = stage.format, duplicateRowsConsolidated = stage.duplicateRows
        )
    }

    /** Use the same v3 snapshot and consistency checks as backup. Never put a
     * decoded copy in the durable transaction or retain it across a UI wait. */
    fun current(root: File): PortableChatRestorePlan.Plan = captureAuthoritative(context, root, this).first!!

    companion object {
        /** Archive-only callers cannot publish or roll back a database. */
        fun capture(context: Context, root: File, owner: LegacyRestorePlans?): Pair<PortableChatRestorePlan.Plan?, String> {
            check(ChatStorageAuthority.legacy(context))
            return captureFor(context, root, owner, ChatStorageAuthority.Authority.LEGACY)
        }

        /** Only the unified participant has both publication and rollback paths. */
        fun captureAuthoritative(
            context: Context, root: File, owner: LegacyRestorePlans?
        ): Pair<PortableChatRestorePlan.Plan?, String> =
            when (ChatStorageAuthority.current(context)) {
                ChatStorageAuthority.Authority.LEGACY -> capture(context, root, owner)
                ChatStorageAuthority.Authority.DATABASE ->
                    captureFor(context, root, owner, ChatStorageAuthority.Authority.DATABASE)
                ChatStorageAuthority.Authority.UNREADABLE -> error("chat storage unavailable")
            }

        /** Verification passes need only the exact v3 byte digest, not another
         * SQLCipher stage or a string containing all documents and settings. */
        private fun captureFor(
            context: Context, root: File, owner: LegacyRestorePlans?, authority: ChatStorageAuthority.Authority
        ): Pair<PortableChatRestorePlan.Plan?, String> {
            var liveFolders: List<PortableChatRestorePlan.FolderPlan>? = null
            fun write(target: OutputStream): String {
                val digest = MessageDigest.getInstance("SHA-256")
                var prefix = ""
                DigestOutputStream(target, digest).bufferedWriter().use { writer ->
                    check(ChatSources.authoritative(context) { storage ->
                        check(ChatStorageAuthority.current(context) == authority)
                        if (authority == ChatStorageAuthority.Authority.DATABASE) {
                            // Portable artifacts omit empty folders. Borrow the same
                            // handle so conflict planning sees the whole live catalog.
                            // List writes advance the generation in this receipt.
                            if (owner != null) {
                                liveFolders = ChatSources.withInstalled(context, ChatDatabaseMerge::folders)
                            }
                            val receipt = storage.receiptSource
                            prefix = "db:${checkNotNull(receipt.storeId)}:${checkNotNull(receipt.generation)}:"
                        }
                        ChatsArtifactWriter.write(context, storage.source, writer)
                    } is ChatsArtifactWriter.Result.Ok)
                }
                return prefix + digest.digest().joinToString("") { "%02x".format(it) }
            }
            if (owner == null) return null to write(object : OutputStream() {
                override fun write(value: Int) = Unit
                override fun write(bytes: ByteArray, offset: Int, length: Int) = Unit
            })
            val file = File.createTempFile("capture-", ".json", root)
            try {
                // Both scan handles refer to the same inode. Unlink BEFORE the
                // first byte is written so even process death leaves no plaintext.
                file.inputStream().use { first ->
                    file.inputStream().use { second ->
                        val digest = file.outputStream().use { output ->
                            check(file.delete())
                            write(output)
                        }
                        check(context.filesDir.usableSpace > first.channel.size())
                        val reads = listOf(first, second).iterator()
                        val plan = owner.stage { reads.next() }
                        owner.capturedAuthority = authority
                        owner.capturedToken = digest
                        return plan.copy(folders = liveFolders ?: plan.folders) to digest
                    }
                }
            } finally { file.delete() }
        }
    }

    override fun close() {
        stages.forEach { it.discard() }
        stages.clear()
    }
}

/** Same display budget as the conflict dialog. Retain only the fields the dialog uses. */
internal const val CHAT_PREVIEW_CHARACTER_LIMIT = 250_000

internal fun ChatLogicalImportPlan.ChatPlan.preview(): ChatLogicalImportPlan.ChatPlan {
    val rows = org.json.JSONArray()
    var remaining = CHAT_PREVIEW_CHARACTER_LIMIT
    visitMessages { row ->
        val bot = row.optBoolean("isBot", false)
        val text = row.optString("message", "")
        // Include enough of the last message for the UI to display its existing truncation notice.
        rows.put(org.json.JSONObject().put("isBot", bot).put("message", text.take(remaining + 1)))
        remaining -= text.length + (if (bot) 12 else 6)
        remaining >= 0
    }
    return copy(messagesJson = rows.toString(), storedHistory = null)
}
