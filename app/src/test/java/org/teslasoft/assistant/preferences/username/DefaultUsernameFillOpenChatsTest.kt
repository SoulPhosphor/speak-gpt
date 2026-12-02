package org.teslasoft.assistant.preferences.username

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.preferences.ChatPreferences

/**
 * Closing a chat screen runs on the main thread. The chat list lock can be
 * held for seconds by a disk commit or a backup, so closing must never wait
 * for it, while opening still waits for an in-progress fill.
 */
class DefaultUsernameFillOpenChatsTest {

    private fun holdChatListLock(release: CountDownLatch): CountDownLatch {
        val held = CountDownLatch(1)
        Thread {
            synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                held.countDown()
                release.await(10, TimeUnit.SECONDS)
            }
        }.apply { isDaemon = true }.start()
        assertTrue(held.await(5, TimeUnit.SECONDS))
        return held
    }

    @Test
    fun closingAChatNeverWaitsForTheChatListLock() {
        val chatId = "close-${System.nanoTime()}"
        DefaultUsernameFill.markOpen(chatId)
        val release = CountDownLatch(1)
        try {
            holdChatListLock(release)
            val closed = CountDownLatch(1)
            Thread { DefaultUsernameFill.markClosed(chatId); closed.countDown() }.start()
            assertTrue("closing waited for the chat list lock", closed.await(2, TimeUnit.SECONDS))
            assertFalse(DefaultUsernameFill.isOpen(chatId))
        } finally {
            release.countDown()
        }
    }

    @Test
    fun openingAChatStillWaitsForAnInProgressFill() {
        val chatId = "open-${System.nanoTime()}"
        val release = CountDownLatch(1)
        val opened = CountDownLatch(1)
        try {
            holdChatListLock(release)
            Thread { DefaultUsernameFill.markOpen(chatId); opened.countDown() }.start()
            assertFalse("opening did not wait for the fill", opened.await(300, TimeUnit.MILLISECONDS))
            assertFalse(DefaultUsernameFill.isOpen(chatId))
        } finally {
            release.countDown()
        }
        assertTrue(opened.await(5, TimeUnit.SECONDS))
        assertTrue(DefaultUsernameFill.isOpen(chatId))
        DefaultUsernameFill.markClosed(chatId)
    }

    @Test
    fun aChatOpenedTwiceStaysOpenUntilBothClose() {
        val chatId = "twice-${System.nanoTime()}"
        DefaultUsernameFill.markOpen(chatId)
        DefaultUsernameFill.markOpen(chatId)
        DefaultUsernameFill.markClosed(chatId)
        assertTrue(DefaultUsernameFill.isOpen(chatId))
        DefaultUsernameFill.markClosed(chatId)
        assertFalse(DefaultUsernameFill.isOpen(chatId))
    }
}
