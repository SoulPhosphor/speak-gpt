package org.teslasoft.assistant.conversation

import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.preferences.ChatPreferences

/**
 * Closing a screen on a new, unsaved chat never waits for the chat list lock
 * (a disk commit or a backup can hold it for seconds); the cleanup runs later,
 * in order, under that lock, and reusing the startup chat waits for it.
 */
class PendingConversationCleanupTest {

    private fun holdChatListLock(release: CountDownLatch) {
        val held = CountDownLatch(1)
        Thread {
            synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                held.countDown()
                release.await(10, TimeUnit.SECONDS)
            }
        }.apply { isDaemon = true }.start()
        assertTrue(held.await(5, TimeUnit.SECONDS))
    }

    @Test fun askingForACleanupNeverWaitsForTheChatListLock() {
        val release = CountDownLatch(1)
        val ran = CountDownLatch(1)
        try {
            holdChatListLock(release)
            val started = System.nanoTime()
            PendingConversationCleanup.run { ran.countDown() }
            assertTrue("asking waited", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) < 500)
            assertFalse("the cleanup ran while the lock was held", ran.await(300, TimeUnit.MILLISECONDS))
        } finally {
            release.countDown()
        }
        assertTrue("the cleanup runs once the lock is free", ran.await(5, TimeUnit.SECONDS))
    }

    @Test fun cleanupsRunInOrderUnderTheChatListLock() {
        val order = Collections.synchronizedList(ArrayList<Int>())
        val underLock = Collections.synchronizedList(ArrayList<Boolean>())
        for (i in 1..5) PendingConversationCleanup.run {
            underLock += Thread.holdsLock(ChatPreferences.CHAT_LIST_LOCK)
            order += i
        }
        PendingConversationCleanup.awaitQueued()
        assertEquals(listOf(1, 2, 3, 4, 5), order)
        assertTrue(underLock.all { it })
    }

    @Test fun reusingTheStartupChatWaitsForACleanupAskedForEarlier() {
        val release = CountDownLatch(1)
        val done = CountDownLatch(1)
        var cleaned = false
        holdChatListLock(release)
        PendingConversationCleanup.run { cleaned = true }
        val waiter = Thread { PendingConversationCleanup.awaitQueued(); done.countDown() }.apply { start() }
        assertFalse("did not wait for the queued cleanup", done.await(300, TimeUnit.MILLISECONDS))
        release.countDown()
        assertTrue(done.await(5, TimeUnit.SECONDS))
        assertTrue(cleaned)
        waiter.join(1000)
    }
}
