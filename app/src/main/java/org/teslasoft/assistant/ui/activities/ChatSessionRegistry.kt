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

package org.teslasoft.assistant.ui.activities

import android.os.Handler
import android.os.Looper
import org.teslasoft.assistant.conversation.voice.SessionOwner

/** Live sessions and the explicit owner of the one microphone, including attached screens. */
internal object ChatSessionRegistry {
    private val main = Handler(Looper.getMainLooper())
    private val sessions = LinkedHashSet<ChatSession>()
    private var microphoneOwner: SessionOwner? = null
    @Synchronized fun register(session: ChatSession) { sessions.add(session) }
    @Synchronized fun continuing(chatId: String?): ChatSession? = sessions.firstOrNull {
        !it.closed && it.chatId == chatId && it.continuesWithoutScreen()
    }
    @Synchronized fun current(): ChatSession? = sessions.firstOrNull {
        !it.closed && it.owner == microphoneOwner && it.screen == null && it.continuesWithoutScreen()
    }
    @Synchronized fun keep(session: ChatSession) { register(session) }
    @Synchronized fun closed(session: ChatSession) { sessions.remove(session); releaseMicrophone(session) }
    @Synchronized fun anyHandsFreeEngaged(): Boolean = sessions.any { !it.closed && it.isHandsFreeEngaged() }
    /** Only activity labels, never chat names, identifiers or message content. */
    @Synchronized fun memorySamplingActivity(): String = sessions.filter { !it.closed }.flatMap {
        buildList {
            if (it.transcriptionInProgress) add("transcribing")
            else if (it.isRecording) add("listening")
            if (it.handsFreeReadbackExpected || it.readbackKeepAliveActive) add("reading reply aloud")
            if (it.requestPreparationInProgress || it.generationRequestActive)
                add("generating response")
            if (it.isHandsFreeEngaged() && isEmpty()) add("hands-free active")
        }
    }.distinct().joinToString(", ")
    @Synchronized fun ownsMicrophone(session: ChatSession): Boolean = microphoneOwner == session.owner
    @Synchronized fun releaseMicrophone(session: ChatSession) { if (microphoneOwner == session.owner) microphoneOwner = null }
    /** A retry uses the shared decoder but must never hang up a different chat. */
    @Synchronized fun claimForRetry(session: ChatSession): Boolean {
        if (session.closed || session.isRecording || session.transcriptionInProgress ||
            session.isHandsFreeEngaged()) return false
        val other = sessions.firstOrNull { it.owner == microphoneOwner && it !== session && !it.closed }
        if (other != null && (other.isRecording || other.transcriptionInProgress ||
                other.isHandsFreeEngaged())) return false
        microphoneOwner = session.owner
        return true
    }
    /** Called after the new microphone start has passed configuration and permission checks. */
    @Synchronized fun microphoneWanted(starting: ChatSession) {
        register(starting)
        val previous = microphoneOwner
        if (previous == starting.owner) return
        sessions.firstOrNull { it.owner == previous && !it.closed }?.hangUpForMicrophone()
        microphoneOwner = starting.owner
    }
    @Synchronized fun mayStart(owner: SessionOwner): Boolean = microphoneOwner == owner &&
        sessions.any { !it.closed && it.owner == owner && it.isHandsFreeEngaged() }
    @Synchronized fun serviceEnded(owner: SessionOwner) {
        val session = sessions.firstOrNull { it.owner == owner && !it.closed } ?: return
        main.post {
            if (!session.closed && session.owner == owner &&
                !org.teslasoft.assistant.service.HandsFreeService.runningFor(owner)) {
                session.endWithoutScreen("the hands-free service ended")
            }
        }
    }
    @Synchronized fun chatsDeleted(chatIds: Set<String>) {
        val affected = sessions.filter { it.chatId in chatIds }
        affected.forEach { it.blockWritesForRemoval() }
        main.post { affected.forEach { it.chatRemoved() } }
    }
    @Synchronized fun chatSetReplaced() {
        val affected = sessions.toList()
        affected.forEach { it.blockWritesForRemoval() }
        main.post { affected.forEach { it.chatRemoved() } }
    }
}
