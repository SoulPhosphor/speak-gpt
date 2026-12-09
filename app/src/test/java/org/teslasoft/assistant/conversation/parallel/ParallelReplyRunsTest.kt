package org.teslasoft.assistant.conversation.parallel

import android.app.Application
import android.content.Context
import android.os.Looper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.conversation.responsegroups.*
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.usage.TokenPricingCatalog
import java.time.Duration
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.teslasoft.assistant.preferences.ChatPreferences

/** A chat's parallel requests with no screen showing them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class ParallelReplyRunsTest {
    private val app: Context get() = RuntimeEnvironment.getApplication()
    private fun id() = UUID.randomUUID().toString()

    private fun lookupWhileBackupHoldsStorage(chatId: String): ParallelReplyRuns.Entry? {
        val renderer = Executors.newSingleThreadExecutor()
        return try {
            synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                renderer.submit<ParallelReplyRuns.Entry?> { ParallelReplyRuns.find(chatId) }
                    .get(2, TimeUnit.SECONDS)
            }
        } finally {
            renderer.shutdownNow()
            renderer.awaitTermination(2, TimeUnit.SECONDS)
        }
    }

    /** Saves fail until [failing] is turned off. */
    private class FlakyStore(group: ResponseGroup) : ParallelGroupPersistence {
        @Volatile var failing = false
        @Volatile var rows: List<Map<String, Any>> = listOf(
            mapOf("message_id" to group.userMessageId, "isBot" to false, "message" to "input"),
            mapOf("message_id" to group.assistantMessageId, "isBot" to true, "message" to ""))
        override fun read(target: ResponseGroupTarget) =
            (ResponseGroupCodec.read(rows.last()) as ResponseGroupRead.Valid).group
        override fun update(target: ResponseGroupTarget, transform: (ResponseGroup?) -> ResponseGroup): ResponseGroup = synchronized(this) {
            if (failing) throw ParallelPersistenceException("fixture_write_failure")
            val old = (ResponseGroupCodec.read(rows.last()) as? ResponseGroupRead.Valid)?.group
            val next = transform(old)
            rows = ResponseGroupHistory.replace(target.chatId, rows, target, rows.last()[ResponseGroupCodec.KEY] as String?, next).messages
            next
        }
    }

    private fun waitFor(check: () -> Boolean) {
        val until = System.currentTimeMillis() + 20_000
        while (!check()) {
            assertTrue("timed out", System.currentTimeMillis() < until)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            Thread.sleep(10)
        }
    }

    @Test fun aFinalSaveThatFailsWithNoScreenIsRetriedUntilItLandsAndOnlyThenAreTheRequestsReleased() {
        val chatId = "chat-" + id()
        val current = ParallelChatSnapshot.text("user", "input")
        val group = ParallelInput.freeze(id(), id(), "full_history", emptyList(), listOf(current),
            (0 until 2).map { index -> ParallelSlotInput(ResponseModelAssignment("model-$index", "Model $index", "endpoint-$index",
                "https://fixture.invalid/v1/", "chat_completions", emptyMap(), emptyMap(), emptyMap(), emptyMap()), listOf(current)) }, 0, 100)
        val store = FlakyStore(group)
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val entry = ParallelReplyRuns.obtain(app, chatId) { created ->
            ParallelRequestCoordinator(created.owner, store, { _, _ -> null }, { ParallelTransport { _, out ->
                out.text("the whole answer")
                release.await()
            } }, { TokenPricingCatalog(it.assignment.modelId) })
        }
        assertSame(entry, lookupWhileBackupHoldsStorage(chatId))
        val target = ResponseGroupTarget(chatId, group.assistantMessageId, group.groupId)
        val run = runBlocking { entry.coordinator.dispatch(chatId, group) {} }
        // No screen shows the chat; the request's final save fails.
        store.failing = true
        release.complete(Unit)
        runBlocking { run.await() }
        waitFor { entry.coordinator.unsavedRequestIds().isNotEmpty() }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        // Its only copy is kept, not dropped.
        assertSame(entry, ParallelReplyRuns.find(chatId))
        assertTrue(store.read(target).slots.all { it.versions.single().fields["state"] == MessageCompletionState.STREAMING })

        // A screen reopening now leaves that reply's row alone: its save is still on its way.
        val reopened = object : ParallelScreenLink {
            override val persistence: ParallelGroupPersistence get() = store
            override val conversationOwner: org.teslasoft.assistant.conversation.voice.SessionOwner? get() = null
            override suspend fun confirmImage(request: ParallelRequest, prompt: String) = false
            override fun keepsAfterClose(target: ResponseGroupTarget) = false
            override fun keepsAnyAfterClose() = false
            override fun install(groups: Collection<ResponseGroup>) = emptyList<Int>()
        }
        assertEquals(setOf(group.assistantMessageId), ParallelReplyRuns.link(chatId, reopened) { true })
        ParallelReplyRuns.unlink(chatId, reopened, keepsWriting = false)

        store.failing = false
        waitFor { ParallelReplyRuns.find(chatId) == null }
        store.read(target).slots.forEach { slot ->
            assertEquals(MessageCompletionState.DONE, slot.versions.single().fields["state"])
            assertEquals("the whole answer", slot.versions.single().fields["message"])
        }
    }

    @Test fun theNotificationsHangUpStopsTheRequestsWhileTheyHoldItAndOnlyForItsOwnConversation() {
        val owner = org.teslasoft.assistant.conversation.voice.SessionOwner("chat", "the-requests-conversation")
        var stops = 0
        val hangUp = ParallelHangUp(app, owner) { stops++ }
        fun press(who: org.teslasoft.assistant.conversation.voice.SessionOwner) {
            app.sendBroadcast(who.putInto(android.content.Intent(
                org.teslasoft.assistant.ui.activities.ChatActivity.ACTION_HANG_UP).setPackage(app.packageName)))
            shadowOf(Looper.getMainLooper()).idle()
        }
        press(org.teslasoft.assistant.conversation.voice.SessionOwner("chat", "another-conversation"))
        assertEquals(0, stops)
        press(owner)
        assertEquals(1, stops)
        hangUp.close()
        press(owner)
        assertEquals(1, stops)
    }
}
