package org.teslasoft.assistant.conversation.recall

import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.conversation.index.IndexSourceMessage
import org.teslasoft.assistant.conversation.index.SpeakerTitlePolicy
import org.teslasoft.assistant.conversation.recall.eval.*
import org.teslasoft.assistant.preferences.memory.librarian.EmbeddingModels

class RecallAlreadyReadEvaluationTest {
    @Test fun anAlreadySentCorrectionIsNotCountedAsMissedWhenNoIndexedPassageMatches() {
        val text = javaClass.classLoader!!.getResource("recall_test_set/conversations.json")!!.readText()
        val fixtures = RecallFixtures.load(text)
        val chats = HashMap<String, List<IndexSourceMessage>>()
        val backend = object : RecallEvalBackend {
            override val name = "Empty index, existing live request"
            override val vectorModel = EmbeddingModels.GEMMA_Q4.embeddingTag
            override val vectorDimensions = 256
            override fun index(indexChatId: String, messages: List<IndexSourceMessage>, titles: SpeakerTitlePolicy) { chats[indexChatId] = messages }
            override fun makeVectors() = Unit
            override fun queryVector(text: String): Pair<FloatArray?, Long> = null to 0L
            override val recallIndex = object : RecallIndex {
                override fun passages(chatId: String): List<RecallPassage> = emptyList()
                override fun rowsWithTerm(chatId: String, term: String): Set<Long> = emptySet()
                override fun vectors(chatId: String, vectorModel: String, vectorDimensions: Int, afterRowId: Long, limit: Int): List<RecallIndex.RowVector> = emptyList()
            }
            override val messages = object : RecallMessageSource {
                override fun read(chatId: String) = chats[chatId]?.let { ChatSnapshot(it, "1") }
                override fun changedSince(chatId: String, snapshot: ChatSnapshot) = false
            }
        }
        val evaluation = RecallEvaluation(fixtures, backend, onlyChats = setOf("chat-portugal-trip"))
        evaluation.buildIndex()
        val question = fixtures.questions.single { it.id == "q-trip-decision-train" }
        val result = evaluation.questions().single { it.id == question.id && it.variant == "A" }
        assertTrue(result.returned.isEmpty())
        assertTrue(result.alreadySent.contains(question.later))
        assertFalse(result.missed.contains(question.later))
        assertTrue(result.missed.contains(question.early))
    }
}
