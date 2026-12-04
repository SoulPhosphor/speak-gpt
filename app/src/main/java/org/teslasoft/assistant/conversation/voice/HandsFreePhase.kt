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
    /** The captured recording is being converted to text. */
    TRANSCRIBING,
    /** The user's turn was sent and its reply (text, or an image the AI creates) is on its way. */
    GENERATING,
    /** The reply is being read aloud. */
    READING;

    companion object {
        /**
         * Transcription has its own phase, even if capture/readback flags have
         * not finished settling. Reading aloud otherwise wins over bookkeeping.
         * An open microphone is listening. A turn being prepared, sent or received is generating,
         * and anything else is listening (an image approval waits for the
         * next spoken answer).
         */
        fun of(readingAloud: Boolean, hearingUser: Boolean, turnInProgress: Boolean,
               transcribing: Boolean = false): HandsFreePhase = when {
            transcribing -> TRANSCRIBING
            readingAloud -> READING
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

    /**
     * The lines under the title, top first: while memory functions are
     * limited for lack of memory, [limitedNotice] first (shown as a temporary
     * problem), then the chat line. [notice] is the index of the notice, or -1.
     */
    class Lines(val lines: List<String>, val notice: Int)

    fun lines(chatLine: String, memoryLimited: Boolean, limitedNotice: String): Lines =
        if (memoryLimited) Lines(listOf(limitedNotice, chatLine), 0) else Lines(listOf(chatLine), -1)
}
