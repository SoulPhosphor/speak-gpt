package org.teslasoft.assistant.preferences.chatsearch

import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchableMessageProjectionTest {
    @Test fun fingerprintsMatchPersistedFormatForEveryByteAndTheWholeProjection() {
        val seen = mutableSetOf<Byte>()
        fun legacy(input: String): String = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte ->
                seen.add(byte)
                "%02x".format(byte)
            }

        val rows = List(601) { i -> mapOf<String, Any>("message" to "雪 🎤 $i", "isBot" to (i % 2 == 1)) }
        val expected = rows.mapIndexed { i, row ->
            val role = if (i % 2 == 1) "assistant" else "user"
            val input = "$role\u001f" + row.getValue("message")
            val hash = legacy(input)
            assertEquals(hash, SearchableMessageProjection.fingerprint(input))
            "$i\u001f$role\u001f\u001f$hash"
        }
        assertEquals(256, seen.size)
        assertEquals(legacy(expected.joinToString("\u001e")), SearchableMessageProjection.projectionFingerprint(rows))
    }

    @Test fun indexesOnlyVisiblePersistedUserAndAssistantText() {
        val rows = listOf(
            hashMapOf<String, Any>("message" to "Visible user", "isBot" to false, "includes" to "secret body", "message_id" to "not-a-uuid"),
            hashMapOf<String, Any>("message" to "Partial", "isBot" to true, "state" to "streaming"),
            hashMapOf<String, Any>("message" to "~file:/private/image.png", "isBot" to true),
            hashMapOf<String, Any>("message" to "Visible assistant", "isBot" to true, "state" to "done")
        )
        val projected = SearchableMessageProjection.project(rows)
        assertEquals(listOf("Visible user", "Visible assistant"), projected.map { it.text })
        assertNull(projected.first().messageId)
    }

    @Test fun duplicateStableIdsFallBackForEveryAmbiguousRow() {
        val id = "123e4567-e89b-12d3-a456-426614174000"
        val rows = listOf(
            hashMapOf<String, Any>("message" to "One", "isBot" to false, "message_id" to id),
            hashMapOf<String, Any>("message" to "Two", "isBot" to true, "message_id" to id)
        )
        val projected = SearchableMessageProjection.project(rows)
        assertNull(projected[0].messageId)
        assertNull(projected[1].messageId)
    }
}
