package org.teslasoft.assistant.preferences.chatsearch

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import org.teslasoft.assistant.preferences.MessageCompletionState

object SearchableMessageProjection {
    const val MESSAGE_ID_KEY = "message_id"
    private const val MESSAGE_TIME_KEY = "messageTime"
    private const val IMAGE_CONFIRMATION_KEY = "imageConfirmationCard"
    private const val IMAGE_PROGRESS_KEY = "imageProgressCard"

    data class Projected(
        val ordinal: Int,
        val role: String,
        val text: String,
        val messageId: String?,
        val timestamp: Long?,
        val fingerprint: String
    )

    fun project(messages: List<Map<String, Any>>, locale: Locale = Locale.getDefault()): List<Projected> {
        val result = ArrayList<Projected>(messages.size)
        visit(messages) { ordinal, role, text, id, row, hash ->
            result.add(Projected(ordinal, role, text, id, row[MESSAGE_TIME_KEY]?.toString()?.toLongOrNull(), hash))
        }
        return result
    }

    // Count IDs across all rows, including excluded ones. The save path needs
    // the same bytes as project().joinToString(), without building that list.
    private inline fun visit(
        messages: List<Map<String, Any>>,
        emit: (Int, String, String, String?, Map<String, Any>, String) -> Unit
    ) {
        val counts = HashMap<String, Int>(messages.size)
        for (row in messages) {
            val id = row[MESSAGE_ID_KEY]?.toString() ?: continue
            counts[id] = (counts[id] ?: 0) + 1
        }
        val digest = MessageDigest.getInstance("SHA-256")
        messages.forEachIndexed { ordinal, row ->
            if (row[IMAGE_CONFIRMATION_KEY].asBoolean() || row[IMAGE_PROGRESS_KEY].asBoolean()) return@forEachIndexed
            val isBot = row["isBot"].asBoolean()
            if (isBot && row[MessageCompletionState.KEY_STATE]?.toString() == MessageCompletionState.STREAMING)
                return@forEachIndexed
            val text = row["message"]?.toString().orEmpty()
            if (text.isBlank() || text.trimStart().startsWith("~file:")) return@forEachIndexed
            val id = row[MESSAGE_ID_KEY]?.toString()?.takeIf { counts[it] == 1 && isUuid(it) }
            val role = if (isBot) "assistant" else "user"
            emit(ordinal, role, text, id, row, fingerprint("$role\u001f$text", digest))
        }
    }

    fun projectionFingerprint(messages: List<Map<String, Any>>): String {
        val encoded = StringBuilder()
        visit(messages) { ordinal, role, _, id, _, hash ->
            if (encoded.isNotEmpty()) encoded.append('\u001e')
            encoded.append(ordinal).append('\u001f').append(role).append('\u001f')
                .append(id.orEmpty()).append('\u001f').append(hash)
        }
        return fingerprint(encoded.toString())
    }

    fun documentKey(chatId: String, projected: Projected): String = projected.messageId?.let {
        "message:$chatId:$it"
    } ?: "legacy:$chatId:${projected.ordinal}:${projected.role}:${projected.timestamp ?: 0}:${projected.fingerprint}"

    private const val HEX = "0123456789abcdef"

    fun fingerprint(value: String): String = fingerprint(value, MessageDigest.getInstance("SHA-256"))

    private fun fingerprint(value: String, sha: MessageDigest): String {
        val digest = sha.digest(value.toByteArray(StandardCharsets.UTF_8))
        // Persisted search revisions depend on exactly two lowercase digits per byte.
        val result = CharArray(digest.size * 2)
        digest.forEachIndexed { index, byte ->
            val unsigned = byte.toInt() and 0xff
            result[index * 2] = HEX[unsigned ushr 4]
            result[index * 2 + 1] = HEX[unsigned and 0xf]
        }
        return result.concatToString()
    }

    private fun Any?.asBoolean(): Boolean = this == true || toString() == "true"

    private fun isUuid(value: String): Boolean {
        if (value.length != 36) return false
        for (i in value.indices) {
            val c = value[i]
            if (i == 8 || i == 13 || i == 18 || i == 23) {
                if (c != '-') return false
            } else if (c !in '0'..'9' && c !in 'a'..'f' && c !in 'A'..'F') return false
        }
        return true
    }
}
