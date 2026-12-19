package org.teslasoft.assistant.ui.activities

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.atomic.AtomicInteger
import org.teslasoft.assistant.preferences.MessageNumbers
import org.teslasoft.assistant.preferences.chatnavigation.ChatListIndex
import android.os.Handler
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aallam.openai.api.http.Timeout
import com.aallam.openai.client.OpenAI
import com.aallam.openai.client.OpenAIConfig
import com.aallam.openai.client.OpenAIHost
import com.aallam.openai.client.RetryStrategy
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.writeStringUtf8
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.preferences.ChatHistoryWriteOrder
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation

/**
 * The save made every two seconds while a reply streams in runs on the save
 * thread: a slow whole-history write never makes the screen wait, and the
 * partial and finished reply still reach storage in order.
 */
@RunWith(AndroidJUnit4::class)
class StreamingReplySaveInstrumentedTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app: Context = instrumentation.targetContext.applicationContext
    private val chats get() = ChatPreferences.getChatPreferences()
    private val main = Handler(Looper.getMainLooper())
    private val chatIds = ArrayList<String>()
    private val sessions = ArrayList<ChatSession>()
    @Volatile private var streamingModel: String? = null
    private val stream = ByteChannel(autoFlush = true)

    @Before fun setUp() {
        ChatStorageAuthority.clearForTest(app)
    }

    @After fun tearDown() {
        stream.close(null)
        onMain { sessions.forEach { if (!it.closed) { it.releaseConversation("test ended"); it.close() } } }
        ChatHistoryWriteOrder.shared.discard(chatIds)
        chatIds.forEach { id ->
            SecurePrefs.get(app, "chat_$id").edit().clear().commit()
            SecurePrefs.get(app, "settings.$id").edit().clear().commit()
        }
    }

    private fun storedChat(): String {
        val id = UUID.randomUUID().toString().also(chatIds::add)
        Preferences.getPreferences(app, id).setStreaming(true)
        val rows = arrayListOf(
            hashMapOf<String, Any>("message" to "Hello there.", "isBot" to false,
                MessageIdentity.KEY to UUID.randomUUID().toString(), "timestamp" to System.currentTimeMillis()),
            hashMapOf<String, Any>("message" to "Hello! How can I help?", "isBot" to true,
                MessageIdentity.KEY to UUID.randomUUID().toString(), "timestamp" to System.currentTimeMillis(),
                MessageCompletionState.KEY_STATE to MessageCompletionState.DONE)
        )
        assertEquals(org.teslasoft.assistant.preferences.ChatStorageHealth.WriteOutcome.OK,
            chats.saveChatHistory(app, id, rows, synchronous = true))
        return id
    }

    private fun stored(chatId: String) =
        chats.getChatByIdResult(app, chatId, DamagedChatOperation.OPENING_A_CHAT).messages

    private fun chunk(model: String, content: String?, finish: String?) = JSONObject()
        .put("id", "c").put("object", "chat.completion.chunk").put("created", 1).put("model", model)
        .put("choices", JSONArray().put(JSONObject().put("index", 0)
            .put("delta", if (content == null) JSONObject() else JSONObject().put("role", "assistant").put("content", content))
            .put("finish_reason", finish ?: JSONObject.NULL)))

    /** A provider whose streamed reply arrives only when the test writes it. */
    private fun streamingServer() = OpenAI(OpenAIConfig(
        token = "test-key",
        host = OpenAIHost("https://streaming-save-test.invalid/v1/"),
        timeout = Timeout(socket = 60.seconds),
        retry = RetryStrategy(maxRetries = 0),
        engine = MockEngine { request ->
            val body = JSONObject(request.body.toByteArray().decodeToString())
            if (body.optBoolean("stream", false)) {
                streamingModel = body.getString("model")
                respond(stream, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
            } else {
                val whole = JSONObject().put("id", "c").put("object", "chat.completion").put("created", 1)
                    .put("model", body.getString("model")).put("choices", JSONArray().put(JSONObject().put("index", 0)
                        .put("message", JSONObject().put("role", "assistant").put("content", "Story"))
                        .put("finish_reason", "stop")))
                respond(whole.toString(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
    ))

    private fun send(piece: String) = runBlocking { stream.writeStringUtf8("data: ${chunk(MODEL, piece, null)}\n\n") }

    private fun finish() = runBlocking {
        stream.writeStringUtf8("data: ${chunk(MODEL, null, "stop")}\n\ndata: [DONE]\n\n")
        stream.close(null)
    }

    private fun session(chatId: String): ChatSession = onMain {
        ChatSession(app).apply {
            this.chatId = chatId
            chatName = "Streaming save test"
            preferences = Preferences.getPreferences(app, chatId)
            model = MODEL
            ai = streamingServer()
            messages = ArrayList(stored(chatId).map { HashMap(it) })
        }.also(sessions::add)
    }

    @Test fun aSaveDueWhileStorageIsBusyNeverMakesTheScreenWaitAndTheReplyStillReachesStorageInOrder() {
        val chatId = storedChat()
        val session = session(chatId)
        onMain {
            session.heldComposerText = QUESTION
            session.prepareTypedTurn(QUESTION)
        }

        // The first piece: its save is due at once and carries the streaming marker.
        send(FIRST)
        waitFor("the partial reply is saved as streaming") {
            stored(chatId).lastOrNull()?.let {
                it["isBot"] == true && it["message"].toString().contains(FIRST) &&
                    it[MessageCompletionState.KEY_STATE] == MessageCompletionState.STREAMING
            } == true
        }

        // A long write holds the chat storage lock when the next save is due.
        val held = CountDownLatch(1)
        val release = CountDownLatch(1)
        val holder = thread(name = "slow-chat-write") {
            synchronized(ChatPreferences.CHAT_LIST_LOCK) { held.countDown(); release.await(60, TimeUnit.SECONDS) }
        }
        try {
            assertTrue(held.await(10, TimeUnit.SECONDS))
            Thread.sleep(STREAM_SAVE_WAIT_MILLIS)
            send(SECOND)
            waitFor("the second piece is shown and its save waits on the save thread") {
                val shown = answerFromMain { session.messages.lastOrNull()?.get("message")?.toString().orEmpty() }
                    ?: throw AssertionError("the main thread did not answer within $MAIN_ANSWER_MILLIS ms while storage was busy")
                shown.contains(SECOND) && ChatHistoryWriteOrder.shared.hasPending(chatId)
            }
            // The screen keeps answering while the save still waits for storage.
            repeat(5) {
                assertTrue("the main thread answers while the save waits",
                    answerFromMain { true } == true)
                Thread.sleep(100)
            }
        } finally {
            release.countDown()
            holder.join(10_000)
        }

        finish()
        waitFor("the finished reply is saved last", timeoutMillis = 60_000) {
            !ChatHistoryWriteOrder.shared.hasPending(chatId) && stored(chatId).lastOrNull()?.let {
                it["isBot"] == true && it["message"].toString().contains(FIRST + SECOND) &&
                    it[MessageCompletionState.KEY_STATE] == MessageCompletionState.DONE
            } == true
        }
        assertEquals("the stored chat has the question and one reply after the original pair", 4, stored(chatId).size)
    }

    // Observe real encrypted history writes and drawer reads, including saves
    // outside the session writer (terminal, handoff). Never count apply as commit.
    private fun measure(id: String, label: String, exercise: () -> String) {
        val file = "chat_$id"
        ChatListIndex.runOnWorkerForTest { Unit }
        val prefs = SecurePrefs.get(app, file)
        @Suppress("UNCHECKED_CAST")
        val cache = SecurePrefs::class.java.getDeclaredField("cache").apply { isAccessible = true }
            .get(SecurePrefs) as MutableMap<String, SharedPreferences>
        val commits = AtomicInteger()
        val applies = AtomicInteger()
        val reads = AtomicInteger()
        val probe = object : SharedPreferences by prefs {
            override fun getString(key: String?, defValue: String?): String? {
                if (key == "chat" && Thread.currentThread().name == "chat-list-details") reads.incrementAndGet()
                return prefs.getString(key, defValue)
            }
            override fun edit(): SharedPreferences.Editor {
                val editor = prefs.edit()
                return object : SharedPreferences.Editor by editor {
                    private var history = false
                    override fun putString(key: String?, value: String?) = apply {
                        if (key == "chat") history = true
                        editor.putString(key, value)
                    }
                    override fun putLong(key: String?, value: Long) = apply { editor.putLong(key, value) }
                    override fun remove(key: String?) = apply { editor.remove(key) }
                    override fun commit() = editor.commit().also { if (history && it) commits.incrementAndGet() }
                    override fun apply() {
                        editor.apply()
                        if (history) applies.incrementAndGet()
                    }
                }
            }
        }
        synchronized(SecurePrefs) { cache[file] = probe }
        try {
            val trace = exercise()
            ChatListIndex.runOnWorkerForTest { Unit }
            synchronized(SecurePrefs) { assertTrue(cache[file] === probe) }
            instrumentation.sendStatus(0, android.os.Bundle().apply {
                putString("stream_$label", "$trace commits=$commits applies=$applies drawerReads=$reads")
            })
        } finally {
            synchronized(SecurePrefs) { if (cache[file] === probe) cache[file] = prefs }
        }
    }

    @Test fun compareOriginalAndRegularCheckpointsOnTheSameClock() {
        val order = ChatHistoryWriteOrder.shared
        for (legacy in listOf(true, false)) {
            val id = storedChat()
            val s = session(id)
            onMain {
                s.putMessage(QUESTION, false)
                s.putMessage("", true)
                s.markLastAssistantStreaming()
                s.saveSettings(synchronous = true)
            }
            measure(id, if (legacy) "original" else "regular") {
                var snapshots = 0
                val times = listOf(2000L, 2010L, 2020L, 2030L, 4030L)
                times.forEachIndexed { i, now ->
                    onMain {
                        s.messages.last()["message"] = "x".repeat(i + 1)
                        if (legacy) s.saveSettings() else synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                            s.saveRegularProgressIfDue(now)
                            if (order.hasPending(id)) snapshots++
                        }
                    }
                    runBlocking { kotlinx.coroutines.withTimeout(10000) { order.awaitSaved(id) } }
                    ChatListIndex.runOnWorkerForTest { Unit }
                }
                assertEquals(if (legacy) 0 else 2, snapshots)
                assertEquals("xxxxx", stored(id).last()["message"])
                "changes=${times.size} snapshots=$snapshots"
            }
        }
    }

    @Test fun legacyCompletionWithBiasIdAndStreamingOff() = legacyReply("done", configured = true)
    @Test fun legacyCompletionStopped() = legacyReply("stop")
    @Test fun legacyCompletionInterrupted() = legacyReply("interrupt")
    @Test fun legacyCompletionWithdrawn() = legacyReply("delete")
    @Test fun legacyCompletionHandedOff() = legacyReply("handoff")

    private fun legacyReply(end: String, configured: Boolean = false) {
        val id = storedChat()
        val s = session(id)
        val order = ChatHistoryWriteOrder.shared
        val modelId = if (configured) "ft:fixture" else "fixture:ft"
        onMain {
            s.model = modelId
            s.preferences!!.setStreaming(!configured)
            s.preferences!!.setLogitBiasesConfigId(if (configured) "fixture" else "")
            s.heldComposerText = QUESTION
            s.prepareTypedTurn(QUESTION)
        }
        waitFor("legacy streaming request") { streamingModel == modelId }
        fun emit(text: String, last: Boolean = false) = runBlocking {
            val event = JSONObject().put("id", "cmpl-1").put("object", "text_completion")
                .put("created", 1).put("model", modelId)
                .put("choices", JSONArray().put(JSONObject().put("index", 0).put("text", text)
                    .put("logprobs", JSONObject.NULL).put("finish_reason", if (last) "stop" else JSONObject.NULL)))
            stream.writeStringUtf8("data: $event\n\n")
            if (last) {
                stream.writeStringUtf8("data: [DONE]\n\n")
                stream.close(null)
            }
        }
        val commits = AtomicInteger()
        val writer = s.historyWriter
        s.historyWriter = ChatHistoryWriteOrder.Writer { chat, rows, bookmark ->
            writer.write(chat, rows, bookmark).also { if (it) commits.incrementAndGet() }
        }
        measure(id, end) {
            var changes = 0
            var snapshots = 0
            var incoming = 0
            var expected = ""
            fun deliver(piece: String) {
                emit(piece)
                incoming++
                expected += piece
                waitFor("observed legacy text $expected") {
                    answerFromMain { s.messages.last()["message"] } == expected
                }
                changes++
                val pending = requireNotNull(order.waiting(id))
                assertEquals(expected, pending.messages.last()["message"])
                snapshots++
            }
            // Hold disk, not the screen. Release each provider event only once
            // the prior one was observed. A delayed worker must write the latest.
            synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                repeat(4) { deliver("x") }
                if (end == "delete") {
                    onMain { s.blockWritesForRemoval() }
                    order.discard(listOf(id))
                }
            }
            if (end == "delete") {
                onMain { s.chatRemoved() }
                assertEquals(0, commits.get())
                assertEquals(3, stored(id).size)
            } else {
                waitFor("burst committed") { !order.hasPending(id) }
                assertEquals(1, commits.get())
                val partial = stored(id).last()
                assertTrue(MessageIdentity.idOf(partial).isNotBlank())
                assertTrue(MessageNumbers.numberOf(partial) != null)
                assertEquals(expected, partial["message"])
                assertEquals(MessageCompletionState.STREAMING, partial[MessageCompletionState.KEY_STATE])
                ChatListIndex.runOnWorkerForTest { Unit }
                synchronized(ChatPreferences.CHAT_LIST_LOCK) { deliver("x") }
                waitFor("next partial committed") { !order.hasPending(id) }
                assertEquals(2, commits.get())
                assertEquals(expected, stored(id).last()["message"])
                val state = when (end) {
                    "interrupt", "stop" -> {
                        onMain {
                            s.userRequestedStop = end == "stop"
                            requireNotNull(s.replyJob).cancel()
                        }
                        if (end == "stop") MessageCompletionState.STOPPED else MessageCompletionState.FAILED
                    }
                    else -> {
                        if (end == "handoff") onMain {
                            s.handOffRunningReply()
                            assertTrue(s.replyRun.handedOff)
                        }
                        if (end == "handoff") expected += "!"
                        emit(if (end == "handoff") "!" else "", last = true)
                        incoming++
                        MessageCompletionState.DONE
                    }
                }
                waitFor("terminal $end", 60000) {
                    !order.hasPending(id) && stored(id).last()[MessageCompletionState.KEY_STATE] == state
                }
                val saved = stored(id)
                assertEquals(4, saved.size)
                assertEquals(expected, saved.last()["message"].toString().trimEnd())
                assertEquals(MessageIdentity.idOf(partial), MessageIdentity.idOf(saved.last()))
                assertEquals(MessageNumbers.numberOf(partial), MessageNumbers.numberOf(saved.last()))
            }
            "events=$incoming changes=$changes screenPartialSnapshots=$snapshots partialCommits=$commits"
        }
    }

    // --- Helpers -------------------------------------------------------------

    /** Runs [block] on the main thread, or null when it does not answer in time. */
    private fun <T> answerFromMain(block: () -> T): T? {
        val done = CountDownLatch(1)
        var result: Result<T>? = null
        main.post { result = runCatching(block); done.countDown() }
        return if (done.await(MAIN_ANSWER_MILLIS, TimeUnit.MILLISECONDS)) result!!.getOrThrow() else null
    }

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun waitFor(what: String, timeoutMillis: Long = 30_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        var last: Throwable? = null
        while (System.currentTimeMillis() < deadline) {
            val ok = try { condition() } catch (e: AssertionError) { throw e } catch (e: Exception) { last = e; false }
            if (ok) return
            Thread.sleep(100)
        }
        throw AssertionError("Timed out waiting for: $what${last?.let { " (last error: $it)" }.orEmpty()}")
    }

    companion object {
        private const val MODEL = "streaming-save-test-model"
        private const val QUESTION = "Tell me a short story."
        private const val FIRST = "Once upon a time, "
        private const val SECOND = "a lighthouse keeper found a map."
        /** Longer than the two seconds between saves while a reply streams. */
        private const val STREAM_SAVE_WAIT_MILLIS = 2_300L
        private const val MAIN_ANSWER_MILLIS = 1_000L
    }
}
