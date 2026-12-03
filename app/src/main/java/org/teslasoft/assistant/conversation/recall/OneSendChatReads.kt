/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.conversation.recall

/**
 * The chat reads of one send. Preparing recall, searching and assembling each
 * ask for the chat as stored now; a repeat request returns the copy already
 * read while [RecallMessageSource.changedSince] says the chat is unchanged
 * since it, so a long chat is decrypted and converted once per send rather
 * than once per step. Any change (a save landed or still on its way, a
 * restore, another chat version) makes the next request read again, exactly
 * as an uncached reader would.
 *
 * Made for one send and dropped with it; never shared between sends.
 */
class OneSendChatReads(private val source: RecallMessageSource) : RecallMessageSource {
    private class Kept(val chatId: String, val snapshot: ChatSnapshot)

    @Volatile private var kept: Kept? = null

    override fun read(chatId: String): ChatSnapshot? {
        kept?.let { if (it.chatId == chatId && !source.changedSince(chatId, it.snapshot)) return it.snapshot }
        val read = source.read(chatId)
        kept = read?.let { Kept(chatId, it) }
        return read
    }

    override fun changedSince(chatId: String, snapshot: ChatSnapshot): Boolean = source.changedSince(chatId, snapshot)
}
