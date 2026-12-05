package org.teslasoft.assistant.ui.chat.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.MessageVisibility
import org.teslasoft.assistant.ui.adapters.chat.ChatAdapter

class ChatSearchSourceTest {
    private fun message(text: String, bot: Boolean = false, vararg extra: Pair<String, Any>) =
        hashMapOf<String, Any>("message" to text, "isBot" to bot, MessageIdentity.KEY to "id-$text").apply { putAll(extra) }

    @Test fun onlyTheRegeneratedVersionThatIsShownIsSearched() {
        val variants = ChatAdapter.variantsToJson(listOf(
            mapOf("message" to "An older garden reply"),
            mapOf("message" to "The chosen reply")
        ))
        val shown = message("The chosen reply", bot = true,
            ChatAdapter.KEY_VARIANTS to variants, ChatAdapter.KEY_CANONICAL_VARIANT to "1")
        assertEquals("The chosen reply", ChatSearchSource.row(0, shown)?.text)

        shown[ChatAdapter.KEY_DISPLAY_VARIANT] = "0"
        assertEquals("An older garden reply", ChatSearchSource.row(0, shown)?.text)
    }

    @Test fun thinkingIsNotSearched() {
        val reply = message("The answer", bot = true, ChatAdapter.KEY_MESSAGE_REASONING to "garden thoughts")
        assertEquals("The answer", ChatSearchSource.row(0, reply)?.text)
    }

    @Test fun aMessageHiddenFromTheAiIsSearched() {
        val hidden = message("A private garden", false, MessageVisibility.KEY to true)
        assertTrue(MessageVisibility.isHidden(hidden))
        assertEquals("A private garden", ChatSearchSource.row(3, hidden)?.text)
    }

    @Test fun rowsWithoutMessageTextHaveNothingToSearch() {
        assertNull(ChatSearchSource.row(0, message("~file:image.png", bot = true)))
        assertNull(ChatSearchSource.row(0, message("   ")))
        assertNull(ChatSearchSource.row(0, message("", bot = true, ChatAdapter.KEY_IMAGE_CONFIRMATION to true)))
        assertNull(ChatSearchSource.row(0, message("", bot = true, ChatAdapter.KEY_IMAGE_PROGRESS to true)))
    }

    @Test fun assistantRowsAreReadAsMarkdownAndUserRowsAsTyped() {
        val rows = ChatSearchSource.rows(listOf(message("**hi**"), message("~file:x", bot = true), message("**hi** there", bot = true)))
        assertEquals(listOf(0, 2), rows.map { it.position })
        assertFalse(rows[0].markdown)
        assertTrue(rows[1].markdown)
        assertEquals("id-**hi**", rows[0].messageId)
    }
}
