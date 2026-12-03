package org.teslasoft.assistant.preferences

import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.conversation.index.ConversationRecallIndexPolicy
import org.teslasoft.assistant.preferences.memory.MemoryConfiguration

class ConversationRecallPreferencesTest {
    @Test fun recallLimitsPersistGloballyWithoutChangingSavedMemoryLimits() {
        val global = FakeSharedPreferences()
        val first = Preferences(FakeSharedPreferences(), global, "one")
        assertFalse(first.getConversationRecallEnabled())
        assertEquals(3, first.getConversationRecallMaximumExchanges())
        assertEquals(6000, first.getConversationRecallCharacters())
        val saved = MemoryConfiguration.resolve().preferences.savedMemory
        first.setConversationRecallEnabled(true)
        first.setConversationRecallMaximumExchanges(5)
        first.setConversationRecallCharacters(9000)
        val reopened = Preferences(FakeSharedPreferences(), global, "two")
        assertTrue(reopened.getConversationRecallEnabled())
        assertEquals(5, reopened.getConversationRecallMaximumExchanges())
        assertEquals(9000, reopened.getConversationRecallCharacters())
        assertEquals(saved, MemoryConfiguration.resolve().preferences.savedMemory)
    }

    @Test fun invalidStoredLimitsUseDefaultsAndInvalidWritesAreRejected() {
        val global = FakeSharedPreferences()
        val prefs = Preferences(FakeSharedPreferences(), global, "")
        global.edit().putString("conversation_recall_maximum_exchanges", "0")
            .putString("conversation_recall_characters", "-4").commit()
        assertEquals(3, prefs.getConversationRecallMaximumExchanges())
        assertEquals(6000, prefs.getConversationRecallCharacters())
        for (value in listOf(-1, 0, 11)) {
            assertTrue(runCatching { prefs.setConversationRecallMaximumExchanges(value) }.isFailure)
        }
        for (value in listOf(0, 999, 32001)) {
            assertTrue(runCatching { prefs.setConversationRecallCharacters(value) }.isFailure)
        }
    }

    @Test fun indexingCannotBeStoppedWhileRagOrRecallRequiresIt() {
        for (engine in listOf("associative", "both", "full"))
            assertTrue(ConversationRecallIndexPolicy.requiresIndex(engine, false))
        for (engine in listOf("none", "lorebooks")) {
            assertFalse(ConversationRecallIndexPolicy.requiresIndex(engine, false))
            assertTrue(ConversationRecallIndexPolicy.requiresIndex(engine, true))
        }
    }
}
