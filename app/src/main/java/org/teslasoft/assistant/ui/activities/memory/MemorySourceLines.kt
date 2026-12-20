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

package org.teslasoft.assistant.ui.activities.memory

import android.app.Activity
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.TextAppearanceSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.memory.MemorySource
import org.teslasoft.assistant.preferences.memory.MemorySourceRules
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.ui.activities.ChatActivity

/** One presentation for Pending's information panel and saved memories.
 * Only the conversation link uses current chat data. Scan dates are snapshots,
 * never inferred from today's conversation or the current scanner settings. */
object MemorySourceLines {
    sealed class Conversation {
        data class Present(val chatId: String, val chatName: String) : Conversation()
        object Deleted : Conversation()
        object Unavailable : Conversation()
    }

    enum class Label { SOURCE, SCANNER, SCANNED, DATE, CONVERSATION_START, CONVERSATION_END }
    sealed class Line {
        data class Labeled(val label: Label, val value: String?) : Line()
        data class Open(val chatId: String, val chatName: String) : Line()
        object Imported : Line()
        object HandEntered : Line()
        data class MissingConversation(val name: String?, val deleted: Boolean) : Line()
    }

    fun groups(
        sources: List<MemorySource>,
        conversation: (MemorySource) -> Conversation?,
        formatDay: (String?) -> String?
    ): List<List<Line>> = MemorySourceRules.displayOrder(sources).map { s ->
        when (s.kind) {
            MemorySource.KIND_IMPORT -> listOfNotNull(
                Line.Imported, formatDay(s.attachedAt)?.let { Line.Labeled(Label.DATE, it) }
            )
            MemorySource.KIND_USER_ENTRY -> listOf(
                Line.HandEntered, Line.Labeled(Label.DATE, formatDay(s.statedAt ?: s.attachedAt))
            )
            MemorySource.KIND_CONVERSATION, MemorySource.KIND_CHAT_MESSAGE -> listOf(
                Line.Labeled(Label.SCANNER, s.scannerModel),
                Line.Labeled(Label.SCANNED, formatDay(s.scannedAt ?: s.attachedAt)),
                when (val c = conversation(s)) {
                    is Conversation.Present -> Line.Open(c.chatId, c.chatName)
                    else -> Line.MissingConversation(s.conversationName, c == Conversation.Deleted)
                },
                Line.Labeled(Label.CONVERSATION_START, formatDay(s.conversationStartedAt)),
                Line.Labeled(Label.CONVERSATION_END, formatDay(s.conversationEndedAt))
            )
            else -> listOf(Line.Labeled(Label.SOURCE, null))
        }
    }

    /** Worker thread only. Reading the chat list resolves names and whether a
     * link can open; it never opens or indexes conversation history. */
    fun load(activity: Activity, store: MemoryStore, memoryId: String): List<List<Line>> {
        val sources = store.memorySources(memoryId)
        if (sources.isEmpty()) {
            val memory = store.getMemory(memoryId) ?: return emptyList()
            // Older generated records may have no source row. The legacy
            // origin placeholder is never evidence of hand entry.
            return if (memory.status == "draft" || memory.origin == "archivist") listOf(listOf(
                Line.Labeled(Label.SCANNER, null), Line.Labeled(Label.SCANNED, null),
                Line.MissingConversation(null, false), Line.Labeled(Label.CONVERSATION_START, null),
                Line.Labeled(Label.CONVERSATION_END, null)
            )) else listOf(listOf(Line.Labeled(Label.SOURCE, null)))
        }
        val list = if (sources.any { it.chatId != null }) runCatching {
            ChatPreferences.getChatPreferences().getChatListResult(activity, includeFirstMessage = false)
        }.getOrNull() else null
        val readable = list != null && ChatStorageHealth.isAuthoritative(list.state)
        val names = list?.chats.orEmpty().associate { ChatPreferences.storedChatId(it) to it["name"].orEmpty() }
        return groups(sources, conversation = { s ->
            when {
                !readable || s.chatId.isNullOrBlank() -> Conversation.Unavailable
                !names.containsKey(s.chatId) -> Conversation.Deleted
                else -> Conversation.Present(s.chatId, names.getValue(s.chatId))
            }
        }, formatDay = { MemoryDateFormatter.formatNumericDay(it) })
    }

    /** beforeOpen saves outstanding edits, then invokes the supplied navigation.
     * Failed saves must leave navigation uninvoked. */
    fun render(
        activity: Activity, container: LinearLayout, groups: List<List<Line>>,
        includeHeading: Boolean = true, beforeOpen: ((() -> Unit) -> Unit)? = null
    ) {
        container.removeAllViews()
        if (groups.isEmpty()) { container.visibility = View.GONE; return }
        val inflater = LayoutInflater.from(activity)
        if (includeHeading) container.addView(
            (inflater.inflate(R.layout.item_memory_source_line, container, false) as TextView).apply {
                setText(R.string.memory_source_origin)
                setTextAppearance(R.style.TextAppearance_App_SourceLine_Label)
            }
        )
        groups.forEachIndexed { index, lines ->
            val group = inflater.inflate(
                if (index == 0) R.layout.item_memory_source_group else R.layout.item_memory_source_group_following,
                container, false
            ) as ViewGroup
            for (line in lines) group.addView(lineView(activity, inflater, group, line, beforeOpen))
            container.addView(group)
        }
        container.visibility = View.VISIBLE
    }

    private fun lineView(
        activity: Activity, inflater: LayoutInflater, parent: ViewGroup, line: Line,
        beforeOpen: ((() -> Unit) -> Unit)?
    ): View = when (line) {
        is Line.Labeled -> labeled(activity, inflater, parent, activity.getString(when (line.label) {
            Label.SOURCE -> R.string.memory_source_label
            Label.SCANNER -> R.string.memory_source_scanner
            Label.SCANNED -> R.string.memory_source_scanned
            Label.DATE -> R.string.memory_source_date
            Label.CONVERSATION_START -> R.string.memory_source_conversation_start
            Label.CONVERSATION_END -> R.string.memory_source_conversation_end
        }), line.value ?: activity.getString(R.string.memory_source_unavailable))
        Line.Imported -> labeled(activity, inflater, parent, activity.getString(R.string.memory_source_label),
            activity.getString(R.string.memory_source_imported))
        Line.HandEntered -> labeled(activity, inflater, parent, activity.getString(R.string.memory_source_label),
            activity.getString(R.string.memory_source_hand_entered))
        is Line.Open -> (inflater.inflate(R.layout.item_memory_source_link, parent, false) as TextView).apply {
            text = activity.getString(R.string.memory_source_line,
                activity.getString(R.string.memory_source_chat_label), line.chatName)
            setOnClickListener {
                val open = { activity.startActivity(ChatActivity.rootIntent(activity, line.chatId, line.chatName)) }
                if (beforeOpen != null) beforeOpen(open) else open()
            }
        }
        is Line.MissingConversation -> {
            val state = activity.getString(if (line.deleted) R.string.memory_source_deleted else R.string.memory_source_unavailable)
            labeled(activity, inflater, parent, activity.getString(R.string.memory_source_chat_label),
                line.name?.takeIf { it.isNotBlank() }?.let { "$it ($state)" } ?: state)
        }
    }

    private fun labeled(activity: Activity, inflater: LayoutInflater, parent: ViewGroup, label: String, value: String): TextView {
        val view = inflater.inflate(R.layout.item_memory_source_line, parent, false) as TextView
        val text = SpannableStringBuilder(activity.getString(R.string.memory_source_line, label, value))
        val start = text.indexOf(label)
        if (start >= 0) text.setSpan(TextAppearanceSpan(activity, R.style.TextAppearance_App_SourceLine_Label),
            start, (start + label.length + 1).coerceAtMost(text.length), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        view.text = text
        return view
    }
}
