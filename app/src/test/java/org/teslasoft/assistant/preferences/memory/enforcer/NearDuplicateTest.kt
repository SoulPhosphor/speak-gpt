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
            assertFalse(memory, NearDuplicate.isTextNearDup(memory, lore))
            assertFalse(lore, NearDuplicate.isTextNearDup(lore, memory))
        }
    }

    @Test
    fun theSameFactInNearlyTheSameWordsIsADuplicate() {
        assertTrue(NearDuplicate.isTextNearDup(
            "Pepper is the user's grey cat who hates the vacuum.",
            "Pepper: Pepper is the user's grey cat and she hates the vacuum."
        ))
    }

    @Test
    fun aRelatedMemoryThatAddsNewDetailIsNotADuplicate() {
        assertFalse(NearDuplicate.isTextNearDup(
            "Pepper was taken to the vet on Tuesday for a sore paw and needs drops twice a day.",
            "Pepper: Pepper is the user's grey cat and she hates the vacuum."
        ))
    }

    @Test
    fun aShortMemoryRepeatingMostOfAShortEntryIsADuplicate() {
        assertTrue(NearDuplicate.isTextNearDup("The user's sister is named Dana.", "Dana: the user's sister Dana."))
    }

    @Test
    fun sharingOnlyANameIsNotADuplicate() {
        assertFalse(NearDuplicate.isTextNearDup(
            "Dana is moving to Denver in the spring for a new nursing job.",
            "Dana: the user's sister Dana."
        ))
    }
}
