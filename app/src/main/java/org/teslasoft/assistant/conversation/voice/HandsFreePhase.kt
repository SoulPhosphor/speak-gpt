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

import org.teslasoft.assistant.R

/** What a hands-free conversation is doing now, as its notification names it. */
enum class HandsFreePhase {
    /** The microphone is open for the user. */
    LISTENING,
    /** The recording is becoming text; the microphone is no longer listening. */
    TRANSCRIBING,
    /** The user's turn was sent and its reply (text, or an image the AI creates) is on its way. */
    GENERATING,
    /** The reply is being read aloud. */
    READING;

    companion object {
        /**
         * The phase for the conversation's state. Reading aloud wins: a reply
         * can still be finishing its bookkeeping while it is read. Hearing the
         * user means the microphone is open. Transcription has its own state,
         * before the recording flag (which can still be set during shutdown).
         * A turn being prepared, sent or received is generating,
         * and anything else is listening (an image approval waits for the
         * next spoken answer).
         */
        fun of(
            readingAloud: Boolean,
            hearingUser: Boolean,
            turnInProgress: Boolean,
            transcribing: Boolean = false
        ): HandsFreePhase = when {
            readingAloud -> READING
            transcribing -> TRANSCRIBING
            hearingUser -> LISTENING
            turnInProgress -> GENERATING
            else -> LISTENING
        }
    }
}

/** The hands-free notification's words for each phase. */
object HandsFreeNotificationText {

    /** The notification's title: the conversation's state. */
    fun titleRes(phase: HandsFreePhase): Int = when (phase) {
        HandsFreePhase.LISTENING -> R.string.hands_free_state_listening
        HandsFreePhase.TRANSCRIBING -> R.string.hands_free_state_transcribing
        HandsFreePhase.GENERATING -> R.string.hands_free_state_generating
        HandsFreePhase.READING -> R.string.hands_free_state_reading
    }

    /** The line under the title: the chat's name, or the existing return hint when it has none. */
    fun text(chatName: String?, fallback: String): String =
        chatName?.takeIf { it.isNotBlank() } ?: fallback
}
