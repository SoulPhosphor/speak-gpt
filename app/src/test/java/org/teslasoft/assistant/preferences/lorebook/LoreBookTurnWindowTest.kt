/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.preferences.lorebook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.conversation.recall.RecallCompanion
import org.teslasoft.assistant.preferences.dto.LoreBookEntry
import org.teslasoft.assistant.preferences.includes.CanonicalConversationMessage
import org.teslasoft.assistant.preferences.memory.scan.ScanMessageScope

class LoreBookTurnWindowTest {

    private fun entry(id: String, label: String, vararg triggers: String) = LoreBookEntry(
        id = id,
        lorebookId = "book-1",
        label = label,
        content = "$label details",
        triggers = ArrayList(triggers.toList()),
        enabled = true
    )

    @Test
    fun slatePersistsAcrossPronounFollowUpsAndRefreshesWhenAiMentionsHer() {
        val slate = entry("slate", "Slate", "Slate")
        val tavern = entry("tavern", "Rusty Anchor", "tavern")
        val byBook = mapOf("book-1" to listOf(slate, tavern))

        // Turn 1: user mentions Slate -> triggers Slate.
        val t1 = LoreBookTurnWindow.messagesNewestFirst("How is Slate doing?", emptyList(), 3)
        assertEquals(listOf("slate"), LoreBookTurnWindow.match(t1, listOf("book-1"), byBook).map { it.entry.id })

        // Turn 2: user says "she" without naming Slate -> Slate stays active from Turn 1.
        val historyBeforeT2 = listOf(
            LoreBookTurnWindow.TurnMessage(true, "How is Slate doing?"),
            LoreBookTurnWindow.TurnMessage(false, "She is sharpening her blade.")
        )
        val t2 = LoreBookTurnWindow.messagesNewestFirst("Does she still have her silver dagger?", historyBeforeT2, 3)
        assertEquals(listOf("slate"), LoreBookTurnWindow.match(t2, listOf("book-1"), byBook).map { it.entry.id })

        // Turn 2 AI reply mentions Slate -> refreshes Slate's window.
        val historyBeforeT4 = historyBeforeT2 + listOf(
            LoreBookTurnWindow.TurnMessage(true, "Does she still have her silver dagger?"),
            LoreBookTurnWindow.TurnMessage(false, "Yes, Slate keeps it hidden in her boot."),
            LoreBookTurnWindow.TurnMessage(true, "Tell her to wait by the gate."),
            LoreBookTurnWindow.TurnMessage(false, "She nods and heads toward the gate.")
        )
        // Turn 4: Turn 1 fell out of the 3-turn window, but Turn 2's AI reply refreshed Slate.
        // Tavern is in the current message so Tavern ranks first, Slate second.
        val t4 = LoreBookTurnWindow.messagesNewestFirst("Now let's head to the tavern.", historyBeforeT4, 3)
        assertEquals(listOf("tavern", "slate"), LoreBookTurnWindow.match(t4, listOf("book-1"), byBook).map { it.entry.id })

        // Turn 5: neither Turn 3 nor Turn 4 mentioned Slate -> Slate drops off cleanly.
        val historyBeforeT5 = historyBeforeT4 + listOf(
            LoreBookTurnWindow.TurnMessage(true, "Now let's head to the tavern."),
            LoreBookTurnWindow.TurnMessage(false, "The room is warm and noisy.")
        )
        val t5 = LoreBookTurnWindow.messagesNewestFirst("What drinks are on tap?", historyBeforeT5, 3)
        assertEquals(listOf("tavern"), LoreBookTurnWindow.match(t5, listOf("book-1"), byBook).map { it.entry.id })
    }

    @Test
    fun activeTurnsOfOneMatchesOnlyTheCurrentUserMessage() {
        val slate = entry("slate", "Slate", "Slate")
        val byBook = mapOf("book-1" to listOf(slate))
        val prior = listOf(
            LoreBookTurnWindow.TurnMessage(true, "How is Slate doing?"),
            LoreBookTurnWindow.TurnMessage(false, "Slate is fine.")
        )
        val window = LoreBookTurnWindow.messagesNewestFirst("Where is she now?", prior, activeTurns = 1)
        assertEquals(listOf("Where is she now?"), window)
        assertTrue(LoreBookTurnWindow.match(window, listOf("book-1"), byBook).isEmpty())
    }

    @Test
    fun newestMessageMatchesTakePriorityUnderEntryLimit() {
        val slate = entry("slate", "Slate", "Slate")
        val harbor = entry("harbor", "Harbor", "harbor")
        val byBook = mapOf("book-1" to listOf(slate, harbor))
        val prior = listOf(
            LoreBookTurnWindow.TurnMessage(true, "Slate walked past."),
            LoreBookTurnWindow.TurnMessage(false, "She vanished into the fog.")
        )
        val window = LoreBookTurnWindow.messagesNewestFirst("Tell me about the harbor.", prior, activeTurns = 3)
        val matches = LoreBookTurnWindow.match(window, listOf("book-1"), byBook)
        assertEquals(listOf("harbor", "slate"), matches.map { it.entry.id })
        val limited = LorebookLimits.select(matches, LorebookLimits.Limits(maxEntries = 1, maxCharacters = null, activeTurns = 3))
        assertEquals(listOf("harbor"), limited.kept.map { it.entry.id })
    }

    @Test
    fun lorebookLimitsResolvesDefaultThreeTurnsAndValidatesRange() {
        assertEquals(3, LorebookLimits.resolve(LorebookLimits.Settings(), memoryActive = false).activeTurns)
        assertEquals(5, LorebookLimits.resolve(LorebookLimits.Settings(activeTurns = 5), memoryActive = false).activeTurns)
        assertEquals(3, LorebookLimits.resolve(LorebookLimits.Settings(activeTurns = 0), memoryActive = false).activeTurns)
        assertEquals(3, LorebookLimits.resolve(LorebookLimits.Settings(activeTurns = 99), memoryActive = false).activeTurns)
    }

    @Test
    fun canonicalPriorTurnsSurviveSummarizerFoldingWhilePreservingHiddenAndCompanionIsolation() {
        val compA = ScanMessageScope(companionPersonaId = "persona-a")
        val compB = ScanMessageScope(companionPersonaId = "persona-b")
        val viewerB = RecallCompanion("persona-b")
        val slate = entry("slate", "Slate", "Slate")
        val dragon = entry("dragon", "Dragon", "dragon")
        val byBook = mapOf("book-1" to listOf(slate, dragon))

        // Canonical history before summarizer folding: Companion A talked about a dragon,
        // then Companion B mentioned Slate 4 turns ago (which a small summarizer window would fold),
        // with a hidden blank row in between, followed by Companion B's recent turns and the current draft.
        val canonical = listOf(
            CanonicalConversationMessage(isBot = false, text = "Tell me about the dragon.", memoryScope = compA),
            CanonicalConversationMessage(isBot = true, text = "The dragon sleeps.", memoryScope = compA),
            CanonicalConversationMessage(isBot = false, text = "How is Slate doing?", memoryScope = compB),
            CanonicalConversationMessage(isBot = true, text = "She is keeping watch.", memoryScope = compB),
            CanonicalConversationMessage(isBot = false, text = "", memoryScope = null), // hidden row
            CanonicalConversationMessage(isBot = false, text = "Any news at the gate?", memoryScope = compB),
            CanonicalConversationMessage(isBot = true, text = "All quiet.", memoryScope = compB),
            CanonicalConversationMessage(isBot = false, text = "Let's check the bridge.", memoryScope = compB),
            CanonicalConversationMessage(isBot = true, text = "The bridge is clear.", memoryScope = compB),
            CanonicalConversationMessage(isBot = false, text = "Does she still carry the silver dagger?", memoryScope = null)
        )

        val prior = LoreBookTurnWindow.priorTurns(canonical) { viewerB.allows(it) }
        val window = LoreBookTurnWindow.messagesNewestFirst("Does she still carry the silver dagger?", prior, activeTurns = 5)
        val matched = LoreBookTurnWindow.match(window, listOf("book-1"), byBook).map { it.entry.id }
        assertEquals(listOf("slate"), matched)
    }
}
