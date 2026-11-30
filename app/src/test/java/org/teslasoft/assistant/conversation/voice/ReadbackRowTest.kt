package org.teslasoft.assistant.conversation.voice

import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ReadbackRowTest {
    private fun row(text: String, bot: Boolean) = hashMapOf<String, Any>("message" to text, "isBot" to bot)

    @Test fun aReplyStoredWithItsTrailingLineBreakIsTheRowItsReadbackReads() {
        val reply = row("The answer.\n", bot = true)
        val messages = listOf(row("A question", bot = false), reply)
        assertSame(reply, ReadbackRow.of(messages, "The answer."))
        assertSame("the stored text itself matches too", reply, ReadbackRow.of(messages, "The answer.\n"))
    }

    @Test fun otherTextIsNeverTreatedAsTheReply() {
        val messages = listOf(row("A question", bot = false), row("The answer.\n", bot = true))
        assertNull("an announcement is not the reply", ReadbackRow.of(messages, "The assistant wants to make an image."))
        assertNull("only one line break is ignored", ReadbackRow.of(messages, "The answer.\n\n"))
        assertNull("an earlier reply is not the latest", ReadbackRow.of(
            listOf(row("Old.\n", true), row("Q", false), row("New.\n", true)), "Old."))
        assertNull(ReadbackRow.of(listOf(row("Only the user", false)), "Only the user"))
    }
}
