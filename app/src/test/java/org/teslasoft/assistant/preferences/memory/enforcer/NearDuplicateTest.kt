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

package org.teslasoft.assistant.preferences.memory.enforcer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NearDuplicateTest {
    private fun duplicates(memory: String, lore: String): Boolean =
        NearDuplicate(listOf(LoreNote("Label", lore)))
            .duplicateOf(AssembledMemory("id", memory, scope = "real_life")) != null

    @Test fun formattingAndBoundedParaphrasesStillMatch() {
        assertTrue(duplicates("  The  appointment is on Monday at 10. ", "the appointment is scheduled for Monday at 10"))
        assertTrue(duplicates("Jo’s book.", "Jo's book"))
        assertFalse(duplicates("The appointment is on Monday at 10", "The appointment is scheduled for Monday at 11"))
        assertFalse(duplicates("Pepper is the user's grey cat and he hates the vacuum.",
            "Pepper is the user's grey cat and she hates the vacuum."))
        assertFalse(duplicates("", ""))
    }

    @Test fun matchingBodyAloneCannotCoverContextOrHandling() {
        val note = LoreNote("Jo", "The letter arrived.")
        val index = NearDuplicate(listOf(note))
        val plain = AssembledMemory("id", note.content, scope = "global")
        assertEquals(note, index.duplicateOf(plain))
        for (scope in listOf("project", "companion", "world", "campaign", "rp_character")) {
            assertEquals(null, index.duplicateOf(plain.copy(scope = scope)))
        }
        assertEquals(null, index.duplicateOf(plain.copy(content = "Jo: The letter arrived.")))
        assertEquals(null, index.duplicateOf(plain.copy(vibe = "Serious")))
        assertEquals(null, index.duplicateOf(plain.copy(neverAssume = listOf("good news"))))
    }

    @Test fun backfillSkipsOnlyTheRepeatAndRendersTheCorrection() {
        val index = NearDuplicate(listOf(LoreNote("Club", "The book club meets on Monday at 10")))
        val repeat = AssembledMemory("a", "The book club meets on Monday at 10.", scope = "global")
        val update = repeat.copy(memoryId = "b", content = "The book club meets on Monday at 11")
        val kept = RetrievalBackfill.select(listOf(repeat, update, repeat.copy(memoryId = "c", content = "Other")), 1) {
            index.duplicateOf(it) == null
        }.kept
        assertEquals(listOf(update), kept)
        val prompt = PromptAssembler.render(AssemblyComponents(memories = kept))
        assertTrue(prompt.contains(update.content))
        assertFalse(prompt.contains(repeat.content))
    }

    @Test fun similarWordingCannotEraseChanges() {
        for ((memory, lore) in listOf(
            "The book club meets on Monday at 10" to "The book club meets on Monday at 11",
            "The cabin booking is not confirmed" to "The cabin booking is confirmed",
            "The studio appointment is on Friday" to "The studio appointment is on Monday",
            "Jo is waiting for the letter" to "Jo received the letter",
            "I like the new club" to "I no longer like the new club",
            "You may share my photo" to "You may not share my photo",
            "You may share my photo" to "You may share my photo only if I ask",
            "Jo got the apartment" to "Bo got the apartment",
            "Jo called Bo about the trip" to "Bo called Jo about the trip",
            "Jo: I own the house" to "Bo: I own the house",
            "Meet in Paris on 1/2 at 10:30" to "Meet in Paris on 2/1 at 10:30",
            "Meet in Paris" to "Meet in Rome",
            "The ticket costs $15.50" to "The ticket costs $1550",
            "The range is -3 to 5" to "The range is 3 to 5",
            "The cable is 2 m" to "The cable is 2 cm",
            "The booking is confirmed" to "The booking is cancelled",
            "I used to prefer tea" to "I prefer tea",
            "I prefer tea again" to "I prefer tea",
            "I prefer tea" to "I prefer tea?",
            "The password is Ax" to "The password is AX"
        )) {
            assertFalse(memory, duplicates(memory, lore))
            assertFalse(lore, duplicates(lore, memory))
        }
    }

    @Test
    fun theSameFactInNearlyTheSameWordsIsADuplicate() {
        assertTrue(duplicates(
            "Pepper is the user's grey cat who hates the vacuum.",
            "Pepper is the user's grey cat and she hates the vacuum."
        ))
    }

    @Test
    fun aRelatedMemoryThatAddsNewDetailIsNotADuplicate() {
        assertFalse(duplicates(
            "Pepper was taken to the vet on Tuesday for a sore paw and needs drops twice a day.",
            "Pepper is the user's grey cat and she hates the vacuum."
        ))
    }

    @Test
    fun aShortMemoryRepeatingMostOfAShortEntryIsADuplicate() {
        assertTrue(duplicates("The user's sister is named Dana.", "the user's sister Dana."))
    }

    @Test
    fun sharingOnlyANameIsNotADuplicate() {
        assertFalse(duplicates(
            "Dana is moving to Denver in the spring for a new nursing job.",
            "the user's sister Dana."
        ))
    }
}
