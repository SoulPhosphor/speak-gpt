package org.teslasoft.assistant.conversation.recall

import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.conversation.index.*
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.preferences.memory.ConversationRecallPreferences

class RecallAssemblyTest {
    private fun pair(id: String, text: String = id) = listOf(
        IndexSourceMessage(id, false, text, false, null, 1000, null, "Writer"),
        IndexSourceMessage(id + "a", true, "Answer for " + text, false, MessageCompletionState.DONE, 2000, null, "Guide")
    )
    private fun found(id: String, position: Int, messages: List<IndexSourceMessage>) = RecalledExchange(
        id, messages.mapIndexed { i, m -> RecalledMessage(m.messageId, Speaker.of(m.isBot), m.timeMillis, position + i) },
        RecallOrigin.OWN, 1.0, null, emptyList(), 1, false, 0.0
    )
    private fun snapshot(messages: List<IndexSourceMessage>) = ChatSnapshot(messages, "version")
    private val limits = ConversationRecallPreferences()

    @Test fun bestMatchesAreLimitedThenDisplayedInConversationOrderWithOriginalWords() {
        val messages = (1..4).flatMap { pair("u$it") }
        val source = snapshot(messages)
        val found = listOf(4, 2, 1, 3).map { n -> found("u$n", (n - 1) * 2, pair("u$n")) }
        val result = RecallAssembly.assemble(found, source, source, emptySet(), limits)
        assertEquals(listOf("u4", "u2", "u1"), result.exchanges.map { it.exchangeId })
        val text = result.text!!
        assertTrue(text.indexOf("u1") < text.indexOf("u2"))
        assertTrue(text.indexOf("u2") < text.indexOf("u4"))
        assertTrue(text.contains("Human (Writer) — 1970-01-01T00:00:01Z\nu1"))
        assertTrue(text.contains("Companion (Guide)"))
        assertEquals("Exchange limit", result.excluded.single().second)
    }

    @Test fun summariesDoNotCountAsHavingSentTheOriginalButFullHistoryDoes() {
        val messages = pair("old")
        val s = snapshot(messages)
        val f = listOf(found("old", 0, messages))
        assertEquals(1, RecallAssembly.assemble(f, s, s, setOf("recent"), limits).exchanges.size)
        assertTrue(RecallAssembly.assemble(f, s, s, setOf("old"), limits).exchanges.isEmpty())
    }

    @Test fun editingHidingDeletingOrChangingTheExchangeDuringAWaitDropsIt() {
        val messages = pair("old")
        val s = snapshot(messages)
        val f = listOf(found("old", 0, messages))
        val changed = listOf(
            messages.drop(1), messages.take(1),
            listOf(messages[0].copy(modelText = "edited"), messages[1]),
            listOf(messages[0], messages[1].copy(hiddenFromAi = true)),
            listOf(messages[0], messages[1].copy(completionState = MessageCompletionState.STREAMING)),
            messages + messages[1].copy(messageId = "extra")
        )
        for (now in changed) assertTrue(RecallAssembly.assemble(f, s, snapshot(now), emptySet(), limits).exchanges.isEmpty())
    }

    @Test fun identicalCopiesAreDeliveredOnlyOnce() {
        val a = pair("u1", "same")
        val b = pair("u2", "same")
        val s = snapshot(a + b)
        val result = RecallAssembly.assemble(listOf(found("u1", 0, a), found("u2", 2, b)), s, s, emptySet(), limits)
        assertEquals(1, result.exchanges.size)
        assertEquals("Duplicate exchange", result.excluded.single().second)
    }

    @Test fun requestCapacityRemovesOnlyTheLowestPriorityRecall() {
        val a = pair("u1")
        val b = pair("u2")
        val s = snapshot(a + b)
        val result = RecallAssembly.assemble(listOf(found("u1", 0, a), found("u2", 2, b)), s, s, emptySet(), limits) {
            !it.contains("u2")
        }
        assertEquals(listOf("u1"), result.exchanges.map { it.exchangeId })
        val empty = RecallAssembly.assemble(listOf(found("u1", 0, a)), s, s, emptySet(), limits) { false }
        assertNull(empty.text)
    }

    @Test fun longExchangeUsesLabelledOriginalExcerptsWithinIndependentSpace() {
        val text = (1..600).joinToString(" ") { "word$it" }
        val messages = pair("u1", text)
        val s = snapshot(messages)
        val result = RecallAssembly.assemble(listOf(found("u1", 0, messages)), s, s, emptySet(),
            ConversationRecallPreferences(3, 1000))
        assertTrue(result.text!!.length <= 1000)
        assertTrue(result.text!!.contains("Excerpt — the rest of this exchange was left out."))
        val excerpt = RecallAssembly.excerpt(text, 120, text.indexOf("word300"))!!
        assertTrue(text.contains(excerpt))
        assertTrue(excerpt.contains("word300"))
        assertTrue(excerpt.split(" ").all { it.matches(Regex("word[0-9]+")) })
    }

    @Test fun aVeryLargeSingleWordCannotBlockALaterExchangeThatFits() {
        val a = pair("large", "x".repeat(10000))
        val b = pair("small", "Fits here")
        val s = snapshot(a + b)
        val result = RecallAssembly.assemble(listOf(found("large", 0, a), found("small", 2, b)), s, s, emptySet(),
            ConversationRecallPreferences(3, 1000))
        assertEquals(listOf("small"), result.exchanges.map { it.exchangeId })
    }

    @Test fun durableDeliveryKeepsTheOriginalAfterTheSourceChanges() {
        val original = pair("u1")
        val s = snapshot(original)
        val assembled = RecallAssembly.assemble(listOf(found("u1", 0, original)), s, s, emptySet(), limits)
        val delivery = LiveRecallDelivery(assembled, "original-chat") { true }
        assertTrue(delivery.valid(s))
        assertFalse(delivery.valid(s, "another-chat"))
        assertFalse(LiveRecallDelivery(assembled) { false }.valid(s))
        assertFalse(delivery.valid(snapshot(pair("u1", "edited"))))
        assertFalse(delivery.valid(snapshot(pair("inserted") + original)))
        assertEquals(assembled.exchanges.single().text, delivery.references.single().sentText)
    }

    @Test fun aShortQuestionGivesTheSpaceItDoesNotNeedToTheLongReplyWithinTheSameLimit() {
        val reply = (1..2_000).joinToString(" ") { "word$it" }
        val messages = listOf(
            IndexSourceMessage("q", false, "Tell the long story.", false, null, 1000, null, null),
            IndexSourceMessage("qa", true, reply, false, MessageCompletionState.DONE, 2000, null, null)
        )
        val s = snapshot(messages)
        val result = RecallAssembly.assemble(listOf(found("q", 0, messages)), s, s, emptySet(),
            ConversationRecallPreferences(roomForRecalledText = 6_000))
        val text = result.text!!
        assertTrue(text.length <= 6_000)
        // The question is kept whole, and the reply's excerpt uses nearly all the rest of the space,
        // not half of it as an even split between the two messages would.
        assertTrue(text.contains("Tell the long story."))
        val kept = text.substringAfter("Companion — ").substringAfter("\n")
        assertTrue(reply.startsWith(kept))
        assertTrue("reply kept ${kept.length}", kept.length > 5_000)
    }

    @Test fun sharesGiveUnusedRoomToLongerMessagesAndNeverExceedTheSpace() {
        assertEquals(listOf(20, 980), RecallAssembly.shares(listOf(20, 5_000), 1_000))
        assertEquals(listOf(500, 500), RecallAssembly.shares(listOf(5_000, 5_000), 1_000))
        assertEquals(listOf(10, 495, 495), RecallAssembly.shares(listOf(10, 4_000, 3_000), 1_000))
        assertEquals(listOf(30, 40), RecallAssembly.shares(listOf(30, 40), 1_000))
        for (lengths in listOf(listOf(1, 2, 3), listOf(999, 1, 5_000, 7), listOf(333, 333, 333))) {
            assertTrue(RecallAssembly.shares(lengths, 1_000).sum() <= 1_000)
        }
    }
}
