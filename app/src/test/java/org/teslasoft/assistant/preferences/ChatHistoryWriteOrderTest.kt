package org.teslasoft.assistant.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*

class ChatHistoryWriteOrderTest {
    @Test fun receiptReportsOnlyTheSnapshotThatActuallyCommitted() = runBlocking {
        val storage = Storage().apply { failuresLeft = 2 }
        val order = ChatHistoryWriteOrder(scheduler = null)
        val receipt = ChatHistoryWriteOrder.Receipt()
        order.saveInBackground(chat, order.claimWithReceipt(chat, receipt), rows("original"), false, storage.writer)
        order.saveInBackground(chat, order.claim(chat), rows("replacement"), false, storage.writer)
        assertFalse(receipt.result.isCompleted)
        order.attemptNow(chat)
        assertTrue(receipt.result.isCompleted)
        assertEquals(rows("replacement"), receipt.result.await())
        assertTrue(receipt.current())
        order.discard(listOf(chat))
        order.claim(chat)
        assertFalse(receipt.current())
    }

    @Test fun withdrawalCancelsCleanupEvenIfTheRenamedWriteLaterSucceeds() {
        for (action in listOf("delete", "restore", "rename")) {
            val storage = Storage().apply { failuresLeft = 1 }
            val order = ChatHistoryWriteOrder(scheduler = null)
            val receipt = ChatHistoryWriteOrder.Receipt()
            order.saveInBackground(chat, order.claimWithReceipt(chat, receipt), rows("old"), false, storage.writer)
            when (action) {
                "delete" -> order.discard(listOf(chat))
                "restore" -> order.discardAll()
                else -> order.rename(chat, "new")
            }
            assertTrue(receipt.result.isCancelled)
            assertFalse(receipt.current())
            if (action == "rename") assertEquals(listOf("old"), storage.stored["new"])
        }
    }

    @Test fun aQueuedRequestIsCancelledWhenItsChatOrChatSetIsRemoved() = runBlocking {
        for (wholeSet in listOf(false, true)) {
            val storage = Storage().apply { failuresLeft = 1 }
            val order = ChatHistoryWriteOrder(scheduler = null)
            order.saveInBackground(chat, order.claim(chat), rows("kept"), false, storage.writer)
            var dispatched = false
            val request = launch(start = CoroutineStart.UNDISPATCHED) {
                order.awaitSaved(chat)
                dispatched = true
            }
            if (wholeSet) order.discardAll() else order.discard(listOf(chat))
            request.join()
            assertTrue(request.isCancelled)
            assertFalse(dispatched)
        }
    }
    @Test fun anExternalMutationRetriesWhenADeletionWasQueuedDuringItsRead() {
        val storage = Storage().apply { failuresLeft = 1 }
        val order = ChatHistoryWriteOrder(scheduler = null)
        val mutation = order.claim(chat)
        order.saveInBackground(chat, order.claim(chat), rows("kept"), false, storage.writer)
        val outcome = order.writeIfNewest(chat, mutation, { it },
            stillWanted = { order.isLatestClaim(chat, mutation) }) {
            storage.writer.write(chat, rows("kept", "deleted"), false)
        }
        assertNull(outcome)
        assertTrue(order.hasPending(chat))
        order.attemptNow(chat)
        assertEquals(listOf("kept"), storage.stored[chat])
    }

    @Test fun aQueuedNewTurnDoesNotWaitOnTheMainThreadAndItsDispatchWaitIsCancellable() = runBlocking {
        val scheduler = Executors.newSingleThreadScheduledExecutor()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val storage = Storage()
        val slowWriter = ChatHistoryWriteOrder.Writer { chatId, messages, bookmark ->
            entered.countDown()
            check(release.await(5, TimeUnit.SECONDS))
            storage.writer.write(chatId, messages, bookmark)
        }
        try {
            val order = ChatHistoryWriteOrder(scheduler)
            order.saveInBackground(chat, order.claim(chat), rows("kept"), false, slowWriter)
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            assertTrue(order.hasBackgroundWork())
            order.saveInBackground(chat, order.claim(chat), rows("kept", "new turn"), false, storage.writer)
            val waiter = launch(start = CoroutineStart.UNDISPATCHED) { order.awaitSaved(chat) }
            assertFalse(waiter.isCompleted)
            waiter.cancelAndJoin()
            assertTrue(order.hasPending(chat))
            release.countDown()
            withTimeout(5_000) { order.awaitSaved(chat) }
            assertEquals(listOf("kept", "new turn"), storage.stored[chat])
            assertFalse(order.hasBackgroundWork())
        } finally {
            release.countDown()
            scheduler.shutdownNow()
        }
    }
    @Test fun aReplacementScreenCanReadTheWaitingReplyBeforeItsFirstTokenIsSaved() {
        val order = ChatHistoryWriteOrder(scheduler = null)
        val live = listOf(
            hashMapOf<String, Any>("isBot" to false, "message" to "question"),
            hashMapOf<String, Any>(
                "isBot" to true,
                "message" to "",
                MessageIdentity.KEY to "waiting-reply",
                MessageCompletionState.KEY_STATE to MessageCompletionState.STREAMING
            )
        )
        // Neither the initial save nor the replacement screen's read can
        // write yet. The kept snapshot must still carry a retry target.
        order.saveInBackground(chat, order.claim(chat),
            ChatHistoryWriteOrder.snapshotOf(live), false,
            ChatHistoryWriteOrder.Writer { _, _, _ -> false })
        live.last()["message"] = "late token on the old screen"

        val reopened = requireNotNull(order.beforeRead(chat))
        val reply = reopened.last()
        assertEquals(2, reopened.size)
        assertEquals(true, reply["isBot"])
        assertEquals("", reply["message"])
        assertEquals("waiting-reply", reply[MessageIdentity.KEY])
        assertEquals(MessageCompletionState.INTERRUPTED,
            MessageCompletionState.reconcileOnLoad(reply[MessageCompletionState.KEY_STATE]?.toString()))
        assertTrue(order.hasPending(chat))
    }

    private val chat = "chat-a"

    /** Stands in for stored history: the last list written per chat. */
    private class Storage {
        val stored = HashMap<String, List<String>>()
        var failuresLeft = 0
        val attempts = AtomicInteger()
        val writer = ChatHistoryWriteOrder.Writer { chatId, messages, _ ->
            attempts.incrementAndGet()
            synchronized(this) {
                if (failuresLeft > 0) { failuresLeft--; false }
                else { stored[chatId] = messages.map { it["message"].toString() }; true }
            }
        }
    }

    private fun rows(vararg text: String) = text.map { hashMapOf<String, Any>("message" to it) }

    private fun foreground(order: ChatHistoryWriteOrder, storage: Storage, vararg text: String): Boolean? {
        val seq = order.claim(chat)
        return order.writeIfNewest(chat, seq, { it }) { storage.writer.write(chat, rows(*text), false) }
    }

    @Test fun anOlderBackgroundSnapshotNeverReplacesANewerSave() {
        val storage = Storage()
        val order = ChatHistoryWriteOrder(scheduler = null)
        // The deletion's snapshot is claimed first but written after a newer save.
        val deletionSeq = order.claim(chat)
        assertEquals(true, foreground(order, storage, "kept", "new message"))
        order.saveInBackground(chat, deletionSeq, rows("kept"), false, storage.writer)
        assertEquals(listOf("kept", "new message"), storage.stored[chat])
        assertFalse(order.hasPending(chat))
    }

    @Test fun aDeletionPersistsWithoutAnyLaterMessage() {
        val storage = Storage()
        val order = ChatHistoryWriteOrder(scheduler = null)
        order.saveInBackground(chat, order.claim(chat), rows("kept"), false, storage.writer)
        assertEquals(listOf("kept"), storage.stored[chat])
        assertFalse(order.hasPending(chat))
    }

    @Test fun aFailedBackgroundSaveIsKeptRetriedAndServedToReaders() {
        val storage = Storage().apply { failuresLeft = 2 }
        val order = ChatHistoryWriteOrder(scheduler = null)
        storage.stored[chat] = listOf("kept", "deleted")
        order.saveInBackground(chat, order.claim(chat), rows("kept"), false, storage.writer)
        assertTrue(order.hasPending(chat))
        // A reader still sees the deletion even though storage refused it.
        val read = order.beforeRead(chat)
        assertEquals(listOf("kept"), read?.map { it["message"] })
        assertEquals(listOf("kept", "deleted"), storage.stored[chat])
        // The next attempt succeeds; nothing is kept any more.
        order.attemptNow(chat)
        assertEquals(listOf("kept"), storage.stored[chat])
        assertFalse(order.hasPending(chat))
        assertNull(order.beforeRead(chat))
    }

    @Test fun aNewerSuccessfulSaveEndsTheRetryWithoutWritingTheOlderSnapshot() {
        val storage = Storage().apply { failuresLeft = 1 }
        val order = ChatHistoryWriteOrder(scheduler = null)
        order.saveInBackground(chat, order.claim(chat), rows("kept"), false, storage.writer)
        assertTrue(order.hasPending(chat))
        assertEquals(true, foreground(order, storage, "kept", "new message"))
        assertFalse(order.hasPending(chat))
        val before = storage.attempts.get()
        order.attemptNow(chat)
        assertEquals(before, storage.attempts.get())
        assertEquals(listOf("kept", "new message"), storage.stored[chat])
    }

    @Test fun aNewerFailedSaveDoesNotCancelTheDeletionsRetry() {
        val storage = Storage().apply { failuresLeft = 2 }
        val order = ChatHistoryWriteOrder(scheduler = null)
        storage.stored[chat] = listOf("kept", "deleted")
        order.saveInBackground(chat, order.claim(chat), rows("kept"), false, storage.writer)
        assertEquals(false, foreground(order, storage, "kept", "new message"))
        order.attemptNow(chat)
        assertEquals(listOf("kept"), storage.stored[chat])
        // The newer save then lands after it, never before it.
        assertEquals(true, foreground(order, storage, "kept", "new message"))
        assertEquals(listOf("kept", "new message"), storage.stored[chat])
    }

    @Test fun deletingTheChatDropsAKeptSnapshot() {
        val storage = Storage().apply { failuresLeft = 1 }
        val order = ChatHistoryWriteOrder(scheduler = null)
        order.saveInBackground(chat, order.claim(chat), rows("kept"), false, storage.writer)
        order.discard(listOf(chat))
        assertFalse(order.hasPending(chat))
        order.attemptNow(chat)
        assertNull(storage.stored[chat])
    }

    @Test fun aRenamedChatCarriesItsKeptSnapshot() {
        val storage = Storage().apply { failuresLeft = 1 }
        val order = ChatHistoryWriteOrder(scheduler = null)
        order.saveInBackground(chat, order.claim(chat), rows("kept"), false, storage.writer)
        order.rename(chat, "chat-b")
        assertFalse(order.hasPending(chat))
        assertEquals(listOf("kept"), storage.stored["chat-b"])
    }

    @Test fun retriesRunOnTheSaveThreadUntilTheyLand() {
        val storage = Storage().apply { failuresLeft = 3 }
        val scheduler = Executors.newSingleThreadScheduledExecutor()
        try {
            val order = ChatHistoryWriteOrder(scheduler) { 1L }
            order.saveInBackground(chat, order.claim(chat), rows("kept"), false, storage.writer)
            val deadline = System.currentTimeMillis() + 5_000
            while (order.hasPending(chat) && System.currentTimeMillis() < deadline) Thread.sleep(5)
            assertFalse(order.hasPending(chat))
            assertEquals(listOf("kept"), storage.stored[chat])
            assertEquals(4, storage.attempts.get())
        } finally {
            scheduler.shutdownNow()
        }
    }

    @Test fun aForegroundSaveWaitsForARunningBackgroundWriteAndLandsAfterIt() {
        val storage = Storage()
        val scheduler = Executors.newSingleThreadScheduledExecutor()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val slowWriter = ChatHistoryWriteOrder.Writer { chatId, messages, bookmark ->
            entered.countDown()
            release.await(5, TimeUnit.SECONDS)
            storage.writer.write(chatId, messages, bookmark)
        }
        try {
            val order = ChatHistoryWriteOrder(scheduler)
            order.saveInBackground(chat, order.claim(chat), rows("kept"), false, slowWriter)
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            val newer = order.claim(chat)
            val foregroundDone = CountDownLatch(1)
            Thread {
                order.writeIfNewest(chat, newer, { it }) { storage.writer.write(chat, rows("kept", "new message"), false) }
                foregroundDone.countDown()
            }.start()
            release.countDown()
            assertTrue(foregroundDone.await(5, TimeUnit.SECONDS))
            assertEquals(listOf("kept", "new message"), storage.stored[chat])
        } finally {
            scheduler.shutdownNow()
        }
    }

    @Test fun snapshotsAreIndependentOfLaterEditsIncludingNestedValues() {
        val nested = arrayListOf<Any>("a")
        val row = hashMapOf<String, Any>("message" to "m", "list" to nested, "map" to hashMapOf("k" to "v"))
        val snapshot = ChatHistoryWriteOrder.snapshotOf(listOf(row))
        row["message"] = "changed"
        nested.add("b")
        @Suppress("UNCHECKED_CAST")
        (row["map"] as HashMap<String, String>)["k"] = "changed"
        assertEquals("m", snapshot.single()["message"])
        assertEquals(listOf("a"), snapshot.single()["list"])
        assertEquals(mapOf("k" to "v"), snapshot.single()["map"])
        assertNotSame(row, snapshot.single())
    }

    @Test fun retryDelaysGrowAndAreCapped() {
        assertEquals(250L, ChatHistoryWriteOrder.defaultRetryDelayMs(1))
        assertEquals(500L, ChatHistoryWriteOrder.defaultRetryDelayMs(2))
        assertEquals(30_000L, ChatHistoryWriteOrder.defaultRetryDelayMs(50))
    }

    @Test fun aSnapshotPickedUpBeforeTheChatIsDeletedWritesNothingAfterIt() {
        val storage = Storage().apply { failuresLeft = 1 }
        val order = ChatHistoryWriteOrder(scheduler = null)
        order.saveInBackground(chat, order.claim(chat), rows("kept"), false, storage.writer)
        val holding = CountDownLatch(1)
        val release = CountDownLatch(1)
        // Another writer holds the history lock.
        val holder = Thread {
            synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                holding.countDown()
                release.await(5, TimeUnit.SECONDS)
                // The whole chat is deleted while the reader below waits.
                order.discard(listOf(chat))
            }
        }
        holder.start()
        assertTrue(holding.await(5, TimeUnit.SECONDS))
        // A reader picks up the kept snapshot, then waits for the lock.
        val reader = Thread { order.beforeRead(chat) }
        reader.start()
        val deadline = System.currentTimeMillis() + 5_000
        while (reader.state != Thread.State.BLOCKED && System.currentTimeMillis() < deadline) Thread.sleep(2)
        assertEquals(Thread.State.BLOCKED, reader.state)
        release.countDown()
        holder.join(5_000)
        reader.join(5_000)
        assertNull("a deleted chat's history is never written back", storage.stored[chat])
    }

    @Test fun aSnapshotWithdrawnByARenameIsNotWrittenUnderTheOldId() {
        val storage = Storage().apply { failuresLeft = 2 }
        val order = ChatHistoryWriteOrder(scheduler = null)
        order.saveInBackground(chat, order.claim(chat), rows("kept"), false, storage.writer)
        order.rename(chat, "chat-b")
        // A retry still addressed to the old id finds nothing to write.
        order.attemptNow(chat)
        assertNull(storage.stored[chat])
        order.attemptNow("chat-b")
        assertEquals(listOf("kept"), storage.stored["chat-b"])
    }

    @Test fun aReaderServesANewerKeptSnapshotThatReplacedTheOneItTried() {
        // The first deletion's save, the second deletion's save and the
        // reader's attempt all fail.
        val storage = Storage().apply { failuresLeft = 3 }
        storage.stored[chat] = listOf("a", "b", "c")
        val order = ChatHistoryWriteOrder(scheduler = null)
        order.saveInBackground(chat, order.claim(chat), rows("a", "b"), false, storage.writer)
        val holding = CountDownLatch(1)
        val release = CountDownLatch(1)
        val holder = Thread {
            synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                holding.countDown()
                release.await(5, TimeUnit.SECONDS)
                // A second deletion replaces the kept snapshot while the reader waits.
                order.saveInBackground(chat, order.claim(chat), rows("a"), false, storage.writer)
            }
        }
        holder.start()
        assertTrue(holding.await(5, TimeUnit.SECONDS))
        var served: List<Any?>? = null
        val reader = Thread { served = order.beforeRead(chat)?.map { it["message"] } }
        reader.start()
        val deadline = System.currentTimeMillis() + 5_000
        while (reader.state != Thread.State.BLOCKED && System.currentTimeMillis() < deadline) Thread.sleep(2)
        assertEquals(Thread.State.BLOCKED, reader.state)
        release.countDown()
        holder.join(5_000)
        reader.join(5_000)
        assertEquals(listOf("a"), served)
    }

    @Test fun aReaderGetsACopyOfTheWaitingSnapshotAndItsNumberUntilItIsSaved() {
        val storage = Storage().apply { failuresLeft = 1 }
        val order = ChatHistoryWriteOrder(scheduler = null)
        assertNull(order.waiting(chat))
        val seq = order.claim(chat)
        order.saveInBackground(chat, seq, rows("kept", "reply"), false, storage.writer)
        val waiting = order.waiting(chat)!!
        assertEquals(seq, waiting.seq)
        assertEquals(seq, order.waitingSeq(chat))
        assertEquals(listOf("kept", "reply"), waiting.messages.map { it["message"] })
        (waiting.messages[0] as HashMap<String, Any>)["message"] = "changed by the reader"
        assertEquals("the copy never changes what is saved", "kept", order.waiting(chat)!!.messages[0]["message"])
        order.attemptNow(chat)
        assertEquals(listOf("kept", "reply"), storage.stored[chat])
        assertNull(order.waiting(chat))
        assertNull(order.waitingSeq(chat))
    }
}
