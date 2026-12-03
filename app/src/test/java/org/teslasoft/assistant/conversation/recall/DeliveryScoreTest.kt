package org.teslasoft.assistant.conversation.recall

import org.junit.Assert.assertEquals
import org.junit.Test
import org.teslasoft.assistant.conversation.index.IndexSourceMessage
import org.teslasoft.assistant.conversation.index.Speaker
import org.teslasoft.assistant.conversation.recall.eval.DeliveryScore
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.preferences.memory.ConversationRecallPreferences

/** The delivery score counts what assembly hands on, using assembly's own limits and exclusions. */
class DeliveryScoreTest {
    private fun pair(id: String, text: String = id) = listOf(
        IndexSourceMessage(id, false, text, false, null, 1000, null, null),
        IndexSourceMessage(id + "a", true, "Answer for $text", false, MessageCompletionState.DONE, 2000, null, null)
    )
    private fun found(id: String, position: Int, messages: List<IndexSourceMessage>) = RecalledExchange(
        id, messages.mapIndexed { i, m -> RecalledMessage(m.messageId, Speaker.of(m.isBot), m.timeMillis, position + i) },
        RecallOrigin.OWN, 1.0, null, emptyList(), 1, false, 0.0
    )

    private val chat = (1..5).flatMap { pair("u$it") }
    private val snapshot = ChatSnapshot(chat, "1")
    private fun ranked(vararg n: Int) = n.map { found("u$it", (it - 1) * 2, pair("u$it")) }

    @Test fun anExpectedExchangeCutByTheExchangeLimitIsMissedAndCountedAsCut() {
        val assembly = RecallAssembly.assemble(ranked(3, 1, 4, 2), snapshot, snapshot, emptySet(), ConversationRecallPreferences(maximumExchanges = 3))
        val score = DeliveryScore.of("q", "frozen", "question", listOf("u1", "u2"), listOf("u4"), emptySet(), assembly)
        assertEquals(listOf("u1"), score.found)
        assertEquals(listOf("u2"), score.missed)
        assertEquals(listOf("u2"), score.cutByLimit)
        assertEquals(listOf("u3", "u4"), score.wrong)
        assertEquals(listOf("u4"), score.mustNotDelivered)
    }

    @Test fun anExpectedExchangeTheAiAlreadyReadsIsNeitherFoundNorMissedAndIsNeverDelivered() {
        val alreadyRead = setOf("u5", "u5a")
        val assembly = RecallAssembly.assemble(ranked(5, 1), snapshot, snapshot, alreadyRead, ConversationRecallPreferences())
        val score = DeliveryScore.of("q", "holdout", "question", listOf("u5", "u1"), emptyList(), alreadyRead, assembly)
        assertEquals(listOf("u1"), score.delivered)
        assertEquals(listOf("u5"), score.alreadyRead)
        assertEquals(emptyList<String>(), score.missed)
        assertEquals("holdout", DeliveryScore.setGroup(score.set))
    }

    @Test fun anExchangeShortenedToFitTheRecallSpaceIsCountedAsExcerpted() {
        val long = pair("u1", "word ".repeat(400).trim())
        val s = ChatSnapshot(long, "1")
        val assembly = RecallAssembly.assemble(listOf(found("u1", 0, long)), s, s, emptySet(), ConversationRecallPreferences(roomForRecalledText = 1_000))
        val score = DeliveryScore.of("q", "frozen", "question", listOf("u1"), emptyList(), emptySet(), assembly)
        assertEquals(listOf("u1"), score.found)
        assertEquals(listOf("u1"), score.excerpted)
        assertEquals("chosen", DeliveryScore.setGroup(score.set))
    }
}
