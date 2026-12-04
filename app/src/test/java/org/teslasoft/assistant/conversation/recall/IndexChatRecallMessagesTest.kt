package org.teslasoft.assistant.conversation.recall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.conversation.index.IndexChatSource
import org.teslasoft.assistant.conversation.index.IndexSourceMessage

/** Recall reads the chat's newest copy while its save is still on the way to storage (hands-free right after a reply). */
class IndexChatRecallMessagesTest {

    private fun message(id: String, text: String, bot: Boolean = false) =
        IndexSourceMessage(id, bot, text, false, null, 100L, null)

    /** Stored chat: readable only while no save waits, as the index's reader is. */
    private inner class Stored : IndexChatSource {
        var messages = listOf(message("u1", "first question"), message("b1", "first answer", bot = true))
        var version = 1
        var changes = 0L
        var reads = 0
        override fun read(chatId: String): IndexChatSource.Read {
            reads++
            beforeStoredRead?.invoke()
            if (saves.waitingSeq != null) return IndexChatSource.Read.Unavailable
            return IndexChatSource.Read.Messages(version.toString(), changes, messages)
        }
        override fun chatVersion(chatId: String) = version.toString()
        override fun changeCount(chatId: String) = changes
        override fun chatIdsNewestFirst(): List<String> = listOf(CHAT)
        override fun currentMessage(chatId: String, messageId: String): IndexSourceMessage? = null
    }

    /** The chat screen's copy waiting to be saved. */
    private inner class Saves : WaitingChatSave {
        var waitingSeq: Long? = null
        var waitingMessages: List<IndexSourceMessage> = emptyList()
        override fun seq(chatId: String) = waitingSeq
        override fun read(chatId: String) = waitingSeq?.let { it to waitingMessages }

        fun queue(seq: Long, messages: List<IndexSourceMessage>) {
            waitingSeq = seq; waitingMessages = messages; stored.changes++
        }

        fun land() {
            stored.messages = waitingMessages; stored.version++; waitingSeq = null
        }
    }

    private var beforeStoredRead: (() -> Unit)? = null
    private val saves = Saves()
    private val stored = Stored()
    private val source = IndexChatRecallMessages(stored, saves)

    private val withReply = listOf(
        message("u1", "first question"), message("b1", "first answer", bot = true),
        message("u2", "second question"), message("b2", "the reply that just finished", bot = true)
    )

    @Test fun aChatWhoseSaveIsStillWaitingIsReadFromItsNewestCopyNotSkipped() {
        saves.queue(7, withReply)
        val read = source.read(CHAT)!!
        assertEquals(withReply, read.messages)
        assertEquals("storage is not read while its copy is older", 0, stored.reads)
    }

    @Test fun aMessageDeletedButNotYetSavedIsNotInTheRead() {
        saves.queue(7, listOf(message("u1", "first question")))
        assertEquals(listOf("u1"), source.read(CHAT)!!.messages.map { it.messageId })
    }

    @Test fun theWaitingCopyIsUnchangedUntilANewerCopyIsQueuedOrTheSaveLands() {
        saves.queue(7, withReply)
        val read = source.read(CHAT)!!
        assertFalse(source.changedSince(CHAT, read))

        saves.queue(8, withReply.dropLast(1))
        assertTrue("a newer copy is a change", source.changedSince(CHAT, read))

        val newer = source.read(CHAT)!!
        saves.land()
        assertTrue("the save landing is a change, so the stored chat is read again", source.changedSince(CHAT, newer))
        val after = source.read(CHAT)!!
        assertEquals(withReply.dropLast(1), after.messages)
        assertFalse(source.changedSince(CHAT, after))
    }

    @Test fun aSaveQueuedAfterAStoredReadIsAChange() {
        val read = source.read(CHAT)!!
        assertFalse(source.changedSince(CHAT, read))
        saves.queue(3, withReply)
        assertTrue(source.changedSince(CHAT, read))
    }

    @Test fun aSaveQueuedBetweenTheTwoReadsIsReadFromItsCopy() {
        beforeStoredRead = { if (saves.waitingSeq == null) saves.queue(4, withReply) }
        assertEquals(withReply, source.read(CHAT)!!.messages)
    }

    @Test fun anUnreadableChatWithNoWaitingCopyIsStillSkipped() {
        val locked = object : IndexChatSource by stored {
            override fun read(chatId: String): IndexChatSource.Read = IndexChatSource.Read.Unavailable
        }
        assertNull(IndexChatRecallMessages(locked, saves).read(CHAT))
    }

    private companion object {
        const val CHAT = "chat-a"
    }
}
