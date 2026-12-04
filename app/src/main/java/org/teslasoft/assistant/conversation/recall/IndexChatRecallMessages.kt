/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.conversation.recall

import android.content.Context
import org.teslasoft.assistant.conversation.index.IndexChatSource
import org.teslasoft.assistant.conversation.index.IndexSourceMessage
import org.teslasoft.assistant.conversation.index.IndexSourceMessages
import org.teslasoft.assistant.preferences.ChatHistoryWriteOrder

/** The chat's newest copy while a save of it is still on its way to storage. Holds no content itself. */
interface WaitingChatSave {
    /** The save number of the copy waiting to be saved, or null when none waits. */
    fun seq(chatId: String): Long?

    /** That copy's messages as the index reads them, with its save number; null when none waits or it cannot be read. */
    fun read(chatId: String): Pair<Long, List<IndexSourceMessage>>?

    companion object {
        val NONE = object : WaitingChatSave {
            override fun seq(chatId: String): Long? = null
            override fun read(chatId: String): Pair<Long, List<IndexSourceMessage>>? = null
        }
    }
}

/** The chat screen's copies waiting in [ChatHistoryWriteOrder]; never written from here. */
class SavedChatWaitingSave(context: Context) : WaitingChatSave {
    private val app = context.applicationContext

    override fun seq(chatId: String): Long? = ChatHistoryWriteOrder.shared.waitingSeq(chatId)

    override fun read(chatId: String): Pair<Long, List<IndexSourceMessage>>? {
        val waiting = ChatHistoryWriteOrder.shared.waiting(chatId) ?: return null
        return try {
            waiting.seq to IndexSourceMessages.fromStored(app, waiting.messages)
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * Recall reads the chat through the same reader the index uses
 * ([org.teslasoft.assistant.conversation.index.SavedChatIndexSource]): the
 * model-facing text, eligibility and scope of every message, never writing
 * to the chat.
 *
 * While a save of the chat is still on its way to storage (a reply just
 * finished, or a confirmed deletion), recall reads the copy waiting to be
 * saved instead of skipping the chat: it is the newest version, so a
 * deleted message is already gone from it and a just-finished reply is in it.
 * The index's own reads still wait for the save to land.
 *
 * A read's version is the chat's stored version, or the waiting copy's save
 * number, with the count of changes reported while the app runs, both taken
 * before the messages were read. A save that lands, or a newer copy queued,
 * during a search is therefore seen as a change.
 */
class IndexChatRecallMessages(
    private val source: IndexChatSource,
    private val waiting: WaitingChatSave = WaitingChatSave.NONE
) : RecallMessageSource {
    override fun read(chatId: String): ChatSnapshot? {
        // A save can be queued between the two reads; one more try then reads its waiting copy.
        repeat(2) {
            val changes = source.changeCount(chatId)
            waiting.read(chatId)?.let { (seq, messages) -> return ChatSnapshot(messages, waitingVersion(seq, changes)) }
            when (val read = source.read(chatId)) {
                is IndexChatSource.Read.Messages -> return ChatSnapshot(read.messages, version(read.version, read.changeCount))
                else -> if (waiting.seq(chatId) == null) return null
            }
        }
        return null
    }

    override fun changedSince(chatId: String, snapshot: ChatSnapshot): Boolean {
        val seq = waiting.seq(chatId)
        val changes = source.changeCount(chatId)
        val now = if (seq != null) waitingVersion(seq, changes) else version(source.chatVersion(chatId), changes)
        return now != snapshot.version
    }

    private fun version(stored: String, changes: Long) = "$stored|$changes"

    private fun waitingVersion(seq: Long, changes: Long) = "$WAITING$seq|$changes"

    private companion object {
        const val WAITING = "waiting:"
    }
}
