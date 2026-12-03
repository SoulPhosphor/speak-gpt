package org.teslasoft.assistant.ui.activities

import android.content.Context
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
