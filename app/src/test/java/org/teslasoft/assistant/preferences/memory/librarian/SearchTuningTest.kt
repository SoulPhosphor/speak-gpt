package org.teslasoft.assistant.preferences.memory.librarian

import org.junit.Assert.assertEquals
import org.junit.Test
import org.json.JSONObject
import org.teslasoft.assistant.conversation.recall.RecallTuning
import org.teslasoft.assistant.preferences.memory.MemoryConfiguration
import org.teslasoft.assistant.preferences.memory.ConversationRecallPreferences

/**
 * [SearchTuning.normalized] applies the same bounds chats apply when reading
 * the stored policy, so the Memory Search Test screen never tests or saves a
 * combination that chats would read differently.
 */
class SearchTuningTest {

    @Test
    fun inRangeTuningIsUnchanged() {
        val t = SearchTuning()
        assertEquals(t, t.normalized())
    }

    @Test
    fun fullStrengthBelowTheMinimumIsRaisedAsChatsWouldRaiseIt() {
        val t = SearchTuning(params = LiveRetrieval.Params(similarityFloor = 0.5, fullStrengthSimilarity = 0.4))
        val n = t.normalized()
        assertEquals(0.51, n.params.fullStrengthSimilarity, 1e-9)
        assertEquals(0.5, n.params.similarityFloor, 1e-9)
    }

    @Test
    fun limitsOutsideTheirRangesAreClamped() {
        val n = SearchTuning(maxMemories = 500, memorySpace = 10).normalized()
        assertEquals(SearchTuning.MAX_MEMORIES_RANGE.last, n.maxMemories)
        assertEquals(SearchTuning.MEMORY_SPACE_RANGE.first, n.memorySpace)
    }

    @Test
    fun modelProfilesKeepSavedMemoryAndRecallIndependent() {
        val baseline = MemoryConfiguration.EMBEDDING_GEMMA
        val profile = baseline.copy(calibration = baseline.calibration.copy(
            savedMemory = baseline.calibration.savedMemory.copy(similarityFloor = 0.72, topMatchStandout = 3.1),
            conversationRecall = baseline.calibration.conversationRecall.copy(similarityFloor = 0.28)
        ))
        val resolved = MemoryConfiguration.resolve(profile = profile)
        assertEquals(0.72, resolved.preferences.savedMemory.params.similarityFloor, 0.0)
        assertEquals(3.1, resolved.preferences.savedMemory.normalized().params.topMatchStandout, 0.0)
        assertEquals(0.28, resolved.recallTuning.similarityFloor, 0.0)
        assertEquals(0.35, MemoryConfiguration.resolve().preferences.savedMemory.params.similarityFloor, 0.0)
        assertEquals(RecallTuning(), MemoryConfiguration.resolve().recallTuning)
    }

    @Test
    fun storedOverridesRoundTripWithoutChangingOtherPolicyData() {
        val tuning = SearchTuning(
            LiveRetrieval.Params(0.42, 3.2, 0.7, 0.08, 12, 0.46, 0.75, 0.2, 0.15),
            maxMemories = 17, memorySpace = 9000
        )
        val policy = SearchTuning.mergeIntoPolicyJson("""{"unrelated":{"keep":17}}""", tuning)
        val resolved = MemoryConfiguration.resolve(policyJson = policy)
        assertEquals(tuning, resolved.preferences.savedMemory)
        assertEquals(17, JSONObject(policy).getJSONObject("unrelated").getInt("keep"))
        val reset = SearchTuning.mergeIntoPolicyJson(policy, MemoryConfiguration.resolve().preferences.savedMemory)
        assertEquals(SearchTuning(), MemoryConfiguration.resolve(policyJson = reset).preferences.savedMemory)
        assertEquals(17, JSONObject(reset).getJSONObject("unrelated").getInt("keep"))
    }

    @Test
    fun trialChangesStayTemporaryAndRecallRoomNeverUsesMemorySpace() {
        val stored = SearchTuning(maxMemories = 12, memorySpace = 12000)
        val policy = SearchTuning.mergeIntoPolicyJson(null, stored)
        val trial = stored.copy(maxMemories = 2, params = stored.params.copy(agreementBonus = 0.4))
        val resolved = MemoryConfiguration.resolve(policyJson = policy, temporarySearchTuning = trial,
            recallPreferences = ConversationRecallPreferences(maximumExchanges = 4))
        assertEquals(trial, resolved.preferences.savedMemory)
        assertEquals(4, resolved.preferences.conversationRecall.maximumExchanges)
        assertEquals(
            MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.retrievalMaximumExchanges,
            resolved.recallTuning.maxExchanges
        )
        assertEquals(ConversationRecallPreferences().roomForRecalledText, resolved.preferences.conversationRecall.roomForRecalledText)
        assertEquals(stored, MemoryConfiguration.resolve(policyJson = policy).preferences.savedMemory)
    }
}
