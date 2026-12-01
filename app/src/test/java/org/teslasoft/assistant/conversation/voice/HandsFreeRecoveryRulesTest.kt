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

package org.teslasoft.assistant.conversation.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.R

class HandsFreeRecoveryRulesTest {

    private val reply = "First sentence here. Second one follows! And a third? Last part."

    private fun readback(voice: HandsFreeRecoveryState.Voice, offset: Int, text: String = reply) =
        HandsFreeRecoveryState.Readback(voice, "m1", HandsFreeRecoveryState.fingerprint(text), offset)

    @Test fun eachStateHasItsOwnTitleAndTheChatNameUnderIt() {
        assertEquals(HandsFreePhase.READING, HandsFreePhase.of(readingAloud = true, hearingUser = true, turnInProgress = true))
        assertEquals(HandsFreePhase.LISTENING, HandsFreePhase.of(readingAloud = false, hearingUser = true, turnInProgress = true))
        assertEquals(HandsFreePhase.GENERATING, HandsFreePhase.of(readingAloud = false, hearingUser = false, turnInProgress = true))
        // Waiting for a spoken image answer: listening.
        assertEquals(HandsFreePhase.LISTENING, HandsFreePhase.of(readingAloud = false, hearingUser = false, turnInProgress = false))
        assertEquals(R.string.hands_free_state_listening, HandsFreeNotificationText.titleRes(HandsFreePhase.LISTENING))
        assertEquals(HandsFreePhase.TRANSCRIBING, HandsFreePhase.of(readingAloud = false, hearingUser = false, turnInProgress = false, transcribing = true))
        assertEquals(HandsFreePhase.TRANSCRIBING, HandsFreePhase.of(readingAloud = true, hearingUser = true, turnInProgress = true, transcribing = true))
        assertEquals(R.string.hands_free_state_transcribing, HandsFreeNotificationText.titleRes(HandsFreePhase.TRANSCRIBING))
        assertEquals(R.string.hands_free_state_generating, HandsFreeNotificationText.titleRes(HandsFreePhase.GENERATING))
        assertEquals(R.string.hands_free_state_reading, HandsFreeNotificationText.titleRes(HandsFreePhase.READING))
        assertEquals("Trip plans", HandsFreeNotificationText.text("Trip plans", "fallback"))
        assertEquals("fallback", HandsFreeNotificationText.text("  ", "fallback"))
        assertEquals("fallback", HandsFreeNotificationText.text(null, "fallback"))
    }

    @Test fun theSavedStateSurvivesBeingWrittenAndAnUnreadableOneIsIgnored() {
        val state = HandsFreeRecoveryState("c1", "Chat", dismissed = false, notified = true,
            readback = readback(HandsFreeRecoveryState.Voice.DEVICE, 21))
        assertEquals(state, HandsFreeRecoveryState.decode(state.encode()))
        assertNull(HandsFreeRecoveryState.decode("not json"))
        assertNull(HandsFreeRecoveryState.decode(null))
        assertNull(HandsFreeRecoveryState.decode("""{"version":1,"chatId":""}"""))
    }

    @Test fun theNotificationIsPostedOnceAndNeverAfterDismissalOrWhileTheConversationRuns() {
        val state = HandsFreeRecoveryState("c1", "Chat")
        assertTrue(HandsFreeRecoveryRules.notifiesAfterRestart(state, conversationRunning = false))
        assertFalse(HandsFreeRecoveryRules.notifiesAfterRestart(state.copy(notified = true), false))
        assertFalse(HandsFreeRecoveryRules.notifiesAfterRestart(state.copy(dismissed = true), false))
        assertFalse(HandsFreeRecoveryRules.notifiesAfterRestart(state, conversationRunning = true))
        assertFalse(HandsFreeRecoveryRules.notifiesAfterRestart(null, false))
    }

    @Test fun theNextOpeningGoesToTheChatUnlessTheNotificationWasDismissedOrTheChatIsGone() {
        val state = HandsFreeRecoveryState("c1", "Chat")
        assertEquals("c1", HandsFreeRecoveryRules.launchChat(state) { it == "c1" })
        assertNull(HandsFreeRecoveryRules.launchChat(state.copy(dismissed = true)) { true })
        assertNull(HandsFreeRecoveryRules.launchChat(state) { false })
        assertNull(HandsFreeRecoveryRules.launchChat(null) { true })
    }

    @Test fun thePhonesVoiceContinuesFromTheSavedSentenceWithoutRepeatingFinishedOnes() {
        val offset = reply.indexOf("Second")
        val plan = HandsFreeRecoveryRules.readback(readback(HandsFreeRecoveryState.Voice.DEVICE, offset), reply, false)
        assertEquals(ReadbackRecovery.Device(reply.substring(offset), offset), plan)
        // Read to the end already: nothing left to read.
        assertEquals(ReadbackRecovery.None,
            HandsFreeRecoveryRules.readback(readback(HandsFreeRecoveryState.Voice.DEVICE, reply.length), reply, false))
        assertEquals(ReadbackRecovery.None, HandsFreeRecoveryRules.readback(null, reply, false))
    }

    @Test fun aChangedOrMissingReplyIsNeverReadAgain() {
        val saved = readback(HandsFreeRecoveryState.Voice.DEVICE, 5)
        assertEquals(ReadbackRecovery.Skip, HandsFreeRecoveryRules.readback(saved, reply + " edited", false))
        assertEquals(ReadbackRecovery.Skip, HandsFreeRecoveryRules.readback(saved, null, false))
    }

    @Test fun apiAudioIsReplayedOnlyWhenThePreservedAudioStillMatchesAndNeverSynthesizedAgain() {
        val saved = readback(HandsFreeRecoveryState.Voice.API, 0)
        assertEquals(ReadbackRecovery.PreservedAudio, HandsFreeRecoveryRules.readback(saved, reply, preservedAudioMatches = true))
        assertEquals(ReadbackRecovery.Skip, HandsFreeRecoveryRules.readback(saved, reply, preservedAudioMatches = false))
    }

    @Test fun sentenceStartsAreFoundBehindThePositionBeingRead() {
        val text = "One. Two \"quoted.\" Three!\nFour? Five"
        assertEquals(0, SentenceStarts.startOfSentence(text, 2))
        assertEquals(text.indexOf("Two"), SentenceStarts.startOfSentence(text, text.indexOf("Two") + 2))
        assertEquals(text.indexOf("Three"), SentenceStarts.startOfSentence(text, text.indexOf("Three") + 1))
        assertEquals(text.indexOf("Four"), SentenceStarts.startOfSentence(text, text.indexOf("Four") + 1))
        assertEquals(text.indexOf("Five"), SentenceStarts.startOfSentence(text, text.length))
        // A decimal point is not a sentence end.
        assertEquals(0, SentenceStarts.startOfSentence("It costs 3.50 today", 15))
        assertEquals(0, SentenceStarts.startOfSentence("", 4))
    }
}
