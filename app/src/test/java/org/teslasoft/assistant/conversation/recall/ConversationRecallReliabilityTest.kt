package org.teslasoft.assistant.conversation.recall

import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.conversation.index.*
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.preferences.memory.ConversationRecallPreferences

/** Natural-text indexing -> keyword retrieval -> delivered prompt, with no invented similarities. */
class ConversationRecallReliabilityTest {
    private val now = 1_800_000_000_000L
    private val reader = SearchTextReader("fixture", 2, 256, { "" }, { it.split(Regex("\\s+")).size })

    private fun user(id: String, text: String, time: Long? = null) =
        IndexSourceMessage(id, false, text, false, null, time, null)
    private fun reply(id: String, text: String) =
        IndexSourceMessage(id, true, text, false, MessageCompletionState.DONE, null, null)

    private class Fixture(val snapshot: ChatSnapshot, val index: RecallIndex, val source: RecallMessageSource)

    private fun indexed(messages: List<IndexSourceMessage>): Fixture {
        val snapshot = ChatSnapshot(messages, "1")
        val entries = mutableListOf<Pair<RecallPassage, Set<String>>>()
        var exchange: String? = null
        messages.forEachIndexed { position, message ->
            if (!message.isBot) exchange = message.messageId
            val passages = PassageSearchText.build(message.modelText, "Speaker", reader, 256, 20)
            for (p in passages.passages) entries.add(RecallPassage(entries.size + 1L, message.messageId,
                p.order, p.start, p.end, exchange, Speaker.of(message.isBot), "Speaker", message.timeMillis,
                position, IndexFingerprint.of(message.modelText), "fixture", 2) to p.keywords.split(' ').toSet())
        }
        val index = object : RecallIndex {
            override fun passages(chatId: String) = entries.map { it.first }
            override fun rowsWithTerm(chatId: String, term: String) =
                entries.filter { term in it.second }.map { it.first.rowId }.toSet()
            override fun vectors(chatId: String, vectorModel: String, vectorDimensions: Int, afterRowId: Long, limit: Int): List<RecallIndex.RowVector> =
                error("A cold reader must not scan passage vectors")
        }
        val source = object : RecallMessageSource {
            override fun read(chatId: String) = snapshot
            override fun changedSince(chatId: String, snapshot: ChatSnapshot) = false
        }
        return Fixture(snapshot, index, source)
    }

    private fun search(f: Fixture, question: String, vectorReader: QueryVectorReader? = null,
        budget: RecallBudget = RecallBudget.unlimited(), tuning: RecallTuning = RecallTuning()): RecallResult.Found =
        RecallEngine(f.index, f.source, vectorReader, tuning).search(
            RecallRequest("chat", question, null, now, ZoneOffset.UTC, "fixture", 2,
                SentInFull.Messages(emptySet())), budget) as RecallResult.Found

    @Test fun wordFormsFindTheSameIndexedPassageInBothDirectionsWithoutPrefixCollisions() {
        for ((a, b) in listOf("squeaky" to "squeaking", "run" to "running", "rename" to "renaming", "fix" to "fixed")) {
            for ((stored, query) in listOf(a to b, b to a)) {
                val f = indexed(listOf(user("match", stored), user("noise", "catalogue planet unrelated")))
                assertEquals("$query should find $stored", listOf("match"), search(f, query).exchanges.map { it.exchangeId })
            }
        }
        val f = indexed(listOf(user("noise", "catalogue planet unrelated")))
        assertTrue(search(f, "cat").exchanges.isEmpty())
    }

    @Test fun changedPlanRanksTheLaterCorrectionFirstAndThePromptShowsBothInOrder() {
        val f = indexed(listOf(
            user("old", "The export format will be XML.", now - 90L * 86_400_000),
            reply("old-a", "Agreed, XML export format."),
            user("new", "Correction: the export format will be JSON. The XML plan is cancelled.", now),
            reply("new-a", "JSON is the final export format.")
        ))
        val result = search(f, "export format")
        assertEquals("new", result.exchanges.first().exchangeId)
        val prompt = RecallAssembly.assemble(result.exchanges, f.snapshot, f.snapshot, emptySet(), ConversationRecallPreferences()).text!!
        assertTrue(prompt.indexOf("will be XML") < prompt.indexOf("will be JSON"))
        assertTrue(prompt.contains("Message 1"))
        assertTrue(prompt.contains("Message 3"))
        assertTrue(prompt.contains("Later corrections supersede earlier plans"))
    }

    @Test fun eightBugFixesSurviveHugeRepliesAndAreDeliveredChronologically() {
        val fixes = listOf("microphone", "transcription", "export", "palette", "navigation", "backup", "provider", "recall")
        val messages = fixes.flatMapIndexed { i, name -> listOf(
            user("fix$i", "We fixed the $name bug."),
            reply("answer$i", "Background explanation. ".repeat(800) + "The $name bug is fixed. " + "Extra details. ".repeat(800))
        ) }
        val f = indexed(messages)
        val found = search(f, "what bugs have we fixed?")
        val assembled = RecallAssembly.assemble(found.exchanges, f.snapshot, f.snapshot, emptySet(), ConversationRecallPreferences())
        assertEquals(8, assembled.exchanges.size)
        val prompt = assembled.text!!
        assertTrue(prompt.length <= 6_000)
        for (name in fixes) assertTrue("Missing $name", prompt.contains("$name bug"))
        assertTrue(fixes.zipWithNext().all { (a, b) -> prompt.indexOf("$a bug") < prompt.indexOf("$b bug") })
        assertTrue(assembled.exchanges.all { it.text.length <= 1_200 })
    }

    @Test fun aMatchBuriedDeepInAnAnswerIsDeliveredInsteadOfTheAnswerOpening() {
        val answer = "Background detail without the answer. ".repeat(500) +
            "The quasar switch fixed the microphone deadlock. " + "Unrelated follow-on explanation. ".repeat(500)
        val f = indexed(listOf(user("question", "What was the solution?"), reply("answer", answer)))
        val found = search(f, "quasar microphone deadlock")
        assertTrue(found.exchanges.single().best!!.passage.start > 5_000)
        val prompt = RecallAssembly.assemble(found.exchanges, f.snapshot, f.snapshot, emptySet(), ConversationRecallPreferences()).text!!
        assertTrue(prompt.contains("quasar switch fixed the microphone deadlock"))
        assertTrue(prompt.length <= 6_000)
    }

    @Test fun coldOrFailedQueryReaderUsesFullStrengthKeywordsAndStillDeliversRecall() {
        val f = indexed(listOf(user("chair", "The squeaking chair needs oil."), user("noise", "The weather forecast is sunny.")))
        for (reader in listOf(null, QueryVectorReader { _, _ -> null }, QueryVectorReader { _, _ -> throw IllegalStateException("warming") })) {
            val found = search(f, "squeaky chair", reader)
            val best = found.exchanges.single().best!!
            assertEquals(1.0, best.combined, 0.000001)
            assertNull(best.similarity)
            assertNotNull(RecallAssembly.assemble(found.exchanges, f.snapshot, f.snapshot, emptySet(), ConversationRecallPreferences()).text)
        }
    }

    @Test fun aTimedOutEmbeddingAttemptLeavesTimeForKeywordRecall() {
        var tick = 0L
        val clock = RecallClock { tick * 1_000_000 }
        val budget = RecallBudget(750, minOptionalMillis = 300, clock = clock)
        val f = indexed(listOf(user("chair", "The squeaking chair needs oil.")))
        val found = search(f, "squeaky chair", QueryVectorReader { _, allowance ->
            assertTrue(allowance <= 450)
            tick += allowance
            null
        }, budget)
        assertEquals("chair", found.exchanges.single().exchangeId)
        assertFalse(budget.expired())
    }

    @Test fun aLaterCorrectionThatFailsStandaloneRetrievalStillTravelsWithTheOldPlan() {
        val messages = listOf(
            user("old", "We chose the gateway provider. It will use the blue endpoint."),
            reply("answer", "Confirmed."),
            user("update", "Correction: for the gateway provider, use the red endpoint.")
        )
        val f = indexed(messages)
        val result = search(f, "blue endpoint")
        val update = result.exchanges.single { it.exchangeId == "update" }
        assertEquals(RecallOrigin.UPDATE, update.origin)
        assertEquals(setOf("old"), update.updatesExchangeIds)
        val assembly = RecallAssembly.assemble(result.exchanges, f.snapshot, f.snapshot, emptySet(), ConversationRecallPreferences())
        assertTrue(assembly.text!!.contains("[Earlier]"))
        assertTrue(assembly.text!!.contains("[Later Update]"))
        assertTrue(assembly.text!!.contains("red endpoint"))
        // If that correction becomes hidden during assembly, never send its superseded plan alone.
        val changed = ChatSnapshot(messages.map { if (it.messageId == "update") it.copy(hiddenFromAi = true) else it }, "2")
        assertNull(RecallAssembly.assemble(result.exchanges, f.snapshot, changed, emptySet(), ConversationRecallPreferences()).text)
    }

    @Test fun anUnrelatedNewerCorrectionDoesNotAttachItselfToTheRetrievedPlan() {
        val f = indexed(listOf(user("old", "The gateway provider uses the blue endpoint."),
            reply("answer", "Confirmed."), user("unrelated", "Actually, the dishwasher needs a new hose instead.")))
        assertEquals(listOf("old"), search(f, "blue endpoint").exchanges.map { it.exchangeId })
    }

    @Test fun fallbackKeepsShortTopicWordsWithoutReintroducingEmptyConversationalWords() {
        val f = indexed(listOf(user("ui", "UI settings"), user("db", "DB migration")))
        assertEquals(listOf("ui"), search(f, "UI").exchanges.map { it.exchangeId })
        assertTrue(search(f, "What about that?").exchanges.isEmpty())
    }

    @Test fun aNarrowQuestionDropsWeakExtrasWhileAnExplicitBroadQuestionKeepsIndependentMatches() {
        val f = indexed((1..20).map { user("noise$it", "Weather forecast number $it") } + listOf(
            user("exact", "Quasar solved the microphone deadlock at the gateway endpoint."),
            user("partial", "The microphone deadlock was at the gateway.")
        ))
        val question = "quasar microphone deadlock gateway endpoint"
        val withoutCutoff = search(f, question, tuning = RecallTuning(scoreDropRatio = 0.0))
        assertEquals(setOf("exact", "partial"), withoutCutoff.exchanges.map { it.exchangeId }.toSet())
        assertEquals(listOf("exact"), search(f, question).exchanges.map { it.exchangeId })
        assertEquals(setOf("exact", "partial"), search(f, "all $question").exchanges.map { it.exchangeId }.toSet())
    }

    @Test fun aBroadCategoryDoesNotQualifyAnExchangeFromAnIncidentalWordInItsReply() {
        val f = indexed(listOf(user("screen", "Let's design the settings screen."), reply("screen-a", "Use grouped controls."),
            user("icon", "Ideas for the app icon?"), reply("icon-a", "Try a simple symbol that works on a small screen.")))
        assertEquals(listOf("screen"), search(f, "What screens have we designed?").exchanges.map { it.exchangeId })
    }

    @Test fun aTravelPlanChangeIsLinkedThroughTheDestinationAfterTheTransportChanges() {
        val f = indexed(listOf(
            user("train", "For getting from Lisbon to Porto, let's take the train. The Alfa Pendular in first class looks comfortable and it's under three hours."),
            reply("train-a", "The Alfa Pendular runs from Santa Apolonia and Oriente."),
            user("car", "Change of plan for getting north: let's rent a car so we can stop in Coimbra and Aveiro on the way to Porto.")
        ))
        assertEquals(setOf("train", "car"), search(f, "How were we taking the Alfa Pendular train to Porto?").exchanges.map { it.exchangeId }.toSet())
    }

    @Test fun aShortAdjacentCorrectionCannotIntroduceAnExplicitUnrelatedSubject() {
        val f = indexed(listOf(user("gateway", "The gateway provider uses the blue endpoint."),
            reply("gateway-a", "Confirmed."), user("dishwasher", "Actually, use stainless steel for the dishwasher.")))
        val found = search(f, "blue endpoint")
        assertEquals(listOf("gateway"), found.exchanges.map { it.exchangeId })
        assertNull(found.exchanges.single().supersededByExchangeId)
    }

    @Test fun aShortImplicitCorrectionStillReachesTheRequestWithoutRepeatingTheSubject() {
        for (correction in listOf("No, use JSON instead.", "No, use JSON for Friday.")) {
            val f = indexed(listOf(user("export", "The export format will be XML."), reply("export-a", "Confirmed."),
                user("json", correction)))
            val result = search(f, "XML export")
            val assembly = RecallAssembly.assemble(result.exchanges, f.snapshot, f.snapshot, emptySet(), ConversationRecallPreferences())
            assertTrue(assembly.text!!.contains(correction))
            assertTrue(assembly.text!!.contains("[Later Update]"))
            assertEquals(setOf("export", "json"), assembly.exchanges.map { it.exchangeId }.toSet())
        }
    }

    @Test fun repeatedImplicitCorrectionsReachTheLatestDecisionBeforeSpendingSpaceOnOldVersions() {
        val f = indexed(listOf(user("blue", "The gateway provider uses the blue endpoint."), reply("blue-a", "Confirmed."),
            user("red", "Actually, use red instead."), reply("red-a", "Confirmed."),
            user("green", "Actually, use green instead."), reply("green-a", "Confirmed.")))
        val result = search(f, "blue endpoint")
        val assembly = RecallAssembly.assemble(result.exchanges, f.snapshot, f.snapshot, emptySet(), ConversationRecallPreferences())
        assertEquals(setOf("blue", "red", "green"), assembly.exchanges.map { it.exchangeId }.toSet())
        val text = assembly.text!!
        assertTrue(text.indexOf("blue endpoint") < text.indexOf("use red"))
        assertTrue(text.indexOf("use red") < text.indexOf("use green"))
        assertTrue(text.contains("[Earlier Update]"))
        val tight = RecallAssembly.assemble(result.exchanges, f.snapshot, f.snapshot, emptySet(), ConversationRecallPreferences(maximumExchanges = 2))
        assertEquals(setOf("red", "green"), tight.exchanges.map { it.exchangeId }.toSet())
        val changed = ChatSnapshot(f.snapshot.messages.map { if (it.messageId == "green") it.copy(hiddenFromAi = true) else it }, "2")
        assertNull(RecallAssembly.assemble(result.exchanges, f.snapshot, changed, emptySet(), ConversationRecallPreferences()).text)
    }
}
