package org.teslasoft.assistant.conversation.recall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.teslasoft.assistant.conversation.index.IndexSourceMessage

class OneSendChatReadsTest {

    /** A stored chat whose version changes with every save, counting how often it is really read. */
    private class Stored {
        var version = 1
        var readable = true
        var reads = 0
        val messages = arrayListOf(IndexSourceMessage("a", false, "hello", false, null, null, null))

        val source = object : RecallMessageSource {
            override fun read(chatId: String): ChatSnapshot? {
                reads++
                return if (readable) ChatSnapshot(ArrayList(messages), "$chatId|$version") else null
            }
            override fun changedSince(chatId: String, snapshot: ChatSnapshot) =
                !readable || snapshot.version != "$chatId|$version"
        }

        fun save(text: String) {
            messages.add(IndexSourceMessage("m$version", true, text, false, null, null, null))
            version++
        }
    }

    @Test fun anUnchangedChatIsReadOnceForTheWholeSend() {
        val stored = Stored()
        val reads = OneSendChatReads(stored.source)
        val first = reads.read("chat")
        assertSame(first, reads.read("chat"))
        assertSame(first, reads.read("chat"))
        assertEquals(1, stored.reads)
    }

    @Test fun aSaveDuringTheSendIsReadAgainAndTheNewCopyIsThenReused() {
        val stored = Stored()
        val reads = OneSendChatReads(stored.source)
        val before = reads.read("chat")!!
        stored.save("a new reply")
        val after = reads.read("chat")!!
        assertEquals(2, after.messages.size)
        assertEquals(true, reads.changedSince("chat", before))
        assertSame(after, reads.read("chat"))
        assertEquals(2, stored.reads)
    }

    @Test fun aChatThatCannotBeReadIsNeverServedFromAnEarlierCopy() {
        val stored = Stored()
        val reads = OneSendChatReads(stored.source)
        reads.read("chat")
        stored.readable = false
        assertNull(reads.read("chat"))
        stored.readable = true
        reads.read("chat")
        assertEquals(3, stored.reads)
    }

    @Test fun anotherChatIsNeverServedFromTheKeptCopy() {
        val stored = Stored()
        val reads = OneSendChatReads(stored.source)
        val a = reads.read("a")!!
        val b = reads.read("b")!!
        assertEquals("b|1", b.version)
        assertEquals("a|1", a.version)
        assertEquals(2, stored.reads)
    }
}
