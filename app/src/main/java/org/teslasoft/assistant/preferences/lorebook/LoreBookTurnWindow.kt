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

import org.teslasoft.assistant.preferences.dto.LoreBookEntry
import org.teslasoft.assistant.preferences.includes.CanonicalConversationMessage
import org.teslasoft.assistant.preferences.memory.scan.ScanMessageScope

/**
 * Multi-turn Lorebook trigger window (owner-approved, default 3 turns).
 *
 * Builds the ordered list of message texts to scan—newest first—covering the
 * current user message plus up to [activeTurns] - 1 preceding turns (both user
 * messages and AI replies, so either side re-mentioning a trigger refreshes it).
 *
 * Entries matching the current message always rank ahead of entries carried
 * forward from earlier turns so fresh topics win under entry/character limits.
 */
object LoreBookTurnWindow {
    data class TurnMessage(val isUser: Boolean, val text: String)

    /**
     * Extracts prior user and AI turns from the unfolded canonical conversation
     * (before summarizer folding drops older turns), skipping hidden/blank rows,
     * dropping the current message being sent, and stopping at any companion
     * boundary where [allowScope] returns false.
     */
    fun priorTurns(
        canonical: List<CanonicalConversationMessage>,
        allowScope: (ScanMessageScope?) -> Boolean
    ): List<TurnMessage> {
        val visible = canonical.filter { it.text.isNotBlank() || (!it.isBot && it.includes.isNotEmpty()) }
        return visible.dropLast(1)
            .takeLastWhile { allowScope(it.memoryScope) }
            .mapNotNull { msg ->
                val trimmed = msg.text.trim()
                if (trimmed.isEmpty()) null else TurnMessage(isUser = !msg.isBot, text = trimmed)
            }
    }

    /**
     * Returns messages to scan in priority order (newest first):
     *  - index 0 is [currentUserMessage]
     *  - when [activeTurns] == 1, returns only [currentUserMessage]
     *  - when [activeTurns] > 1, walks [priorMessages] (oldest first) backwards,
     *    including both AI replies and user messages until [activeTurns] - 1
     *    prior user turns have been included.
     */
    fun messagesNewestFirst(
        currentUserMessage: String,
        priorMessages: List<TurnMessage>,
        activeTurns: Int
    ): List<String> {
        val turns = activeTurns.coerceIn(LorebookLimits.MIN_ACTIVE_TURNS, LorebookLimits.MAX_ACTIVE_TURNS)
        val out = ArrayList<String>()
        if (currentUserMessage.isNotBlank()) out.add(currentUserMessage)
        if (turns <= 1 || priorMessages.isEmpty()) return out

        val priorUserLimit = turns - 1
        var userTurnsSeen = 0
        for (i in priorMessages.indices.reversed()) {
            val msg = priorMessages[i]
            if (msg.text.isNotBlank()) out.add(msg.text)
            if (msg.isUser) {
                userTurnsSeen++
                if (userTurnsSeen >= priorUserLimit) break
            }
        }
        return out
    }

    /**
     * Matches [messagesNewestFirst] against [entriesByBook] in priority order:
     * current-turn matches come first (preserving [bookOrder]), followed by
     * matches from progressively older messages. Each entry matches at most once.
     */
    fun match(
        messagesNewestFirst: List<String>,
        bookOrder: List<String>,
        entriesByBook: Map<String, List<LoreBookEntry>>
    ): ArrayList<LoreBookMatch> {
        val result = ArrayList<LoreBookMatch>()
        if (messagesNewestFirst.isEmpty() || bookOrder.isEmpty()) return result
        val matchedEntryIds = HashSet<String>()
        for (message in messagesNewestFirst) {
            if (message.isBlank()) continue
            for (bookId in bookOrder) {
                for (entry in entriesByBook[bookId].orEmpty()) {
                    if (entry.id in matchedEntryIds) continue
                    for (trigger in entry.triggers) {
                        if (LoreBookTriggerMatcher.matches(message, trigger)) {
                            matchedEntryIds.add(entry.id)
                            result.add(LoreBookMatch(entry, trigger.trim()))
                            break
                        }
                    }
                }
            }
        }
        return result
    }
}
