package org.teslasoft.assistant.conversation.parallel

import android.app.Application
import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.conversation.responsegroups.*
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.usage.TokenPricingCatalog
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A Parallel Responses turn through the real transport against loopback
 * servers: what each request observed reaches the Error Log entry, the cause
 * under the reply and ONE Response Lifecycle entry for the whole turn.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class ParallelEndingEvidenceTest {
    private val app: Context get() = RuntimeEnvironment.getApplication()
    private fun id() = UUID.randomUUID().toString()

    private class Store(group: ResponseGroup) : ParallelGroupPersistence {
        @Volatile var rows: List<Map<String, Any>> = listOf(
            mapOf("message_id" to group.userMessageId, "isBot" to false, "message" to "fixture input"),
            mapOf("message_id" to group.assistantMessageId, "isBot" to true, "message" to ""))
        override fun read(target: ResponseGroupTarget) =
            (ResponseGroupCodec.read(rows.last()) as ResponseGroupRead.Valid).group
        override fun update(target: ResponseGroupTarget, transform: (ResponseGroup?) -> ResponseGroup): ResponseGroup = synchronized(this) {
            val old = (ResponseGroupCodec.read(rows.last()) as? ResponseGroupRead.Valid)?.group
            val next = transform(old)
            rows = ResponseGroupHistory.replace(target.chatId, rows, target, rows.last()[ResponseGroupCodec.KEY] as String?, next).messages
            next
        }
    }

    private class Record : ParallelFailureLog.Sink {
        val errors = CopyOnWriteArrayList<Pair<String, String>>()
        override fun errorLog(tag: String, text: String) { errors += tag to text }
        override fun providerFailureLog(entry: ParallelFailureLog.ProviderFailure) {}
    }

    private fun assignment(server: MockWebServer, index: Int): ResponseModelAssignment {
        val endpoint = ApiEndpointObject("fixture", server.url("/v1/").toString(), "fixture-only-$index", id = "endpoint-$index")
        val original = ResponseModelAssignment("model-$index", "Model $index", endpoint.id, endpoint.host, "chat_completions",
            emptyMap(), emptyMap(), emptyMap(), emptyMap())
        val options = JsonObject().apply {
            addProperty("model", original.modelId); addProperty("stream", true); addProperty("max_tokens", 900)
            add("messages", JsonArray())
        }
        return ParallelChatSnapshot.assignment(original, endpoint, options.toString(), showReasoning = true)
    }

    @Test fun aReplyCutOffMidSentenceIsRecordedPreciselyAndTheTurnIsOneLifecycleEntry() = runBlocking {
        withTimeout(30_000) {
            val servers = List(2) { MockWebServer().apply { start() } }
            try {
                // The first model's stream closes mid-sentence: no finish reason, no [DONE].
                servers[0].enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                    "data: {\"id\":\"gen-0\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"The answer stops in the mid\"}}]}\n\n"))
                servers[1].enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                    "data: {\"id\":\"gen-1\",\"choices\":[{\"index\":0,\"delta\":{\"content\":\"A whole answer.\"},\"finish_reason\":\"stop\"}]}\n\ndata: [DONE]\n\n"))
                val current = ParallelChatSnapshot.text("user", "same frozen input")
                val group = ParallelInput.freeze(id(), id(), "full_history", emptyList(), listOf(current),
                    servers.mapIndexed { i, server -> ParallelSlotInput(assignment(server, i), listOf(current)) }, 0, 100)
                val store = Store(group)
                val evidence = ParallelRequestEvidence(app, { "chat" }) { true }
                val errors = Record()
                val written = CopyOnWriteArrayList<String>()
                val engine = ParallelRequestCoordinator(this, store, { _, _ -> null }, { ParallelChatTransport(evidence) { "fixture-only" } },
                    { TokenPricingCatalog(it.assignment.modelId) },
                    report = ParallelEndings(evidence, ParallelFailureLog(app, { "chat" }, { false }, errors), ParallelLifecycleLog(app) { written += it }))
                engine.dispatch("chat", group) {}.await()
                while (written.isEmpty()) delay(10)

                val saved = store.read(ResponseGroupTarget("chat", group.assistantMessageId, group.groupId))
                val cut = saved.slots[0].versions.single()
                assertEquals(MessageCompletionState.FAILED, cut.fields["state"])
                assertEquals("The answer stops in the mid", cut.fields["message"])
                // The reply shows why, as a regular reply does.
                assertTrue(cut.fields[MessageCompletionState.KEY_ERROR_TEXT].orEmpty().contains("incomplete_stream"))

                // The Error Log entry names the failure and carries the network facts a regular reply's has.
                val (tag, text) = errors.errors.single()
                assertEquals("GenError", tag)
                assertTrue(text, text.contains("Model: model-0\n"))
                assertTrue(text, text.contains("incomplete_stream"))
                assertTrue(text, text.contains("Network at dispatch: "))
                assertTrue(text, text.contains("Network transitions: "))
                assertTrue(text, text.contains("Generation keep-alive: "))

                // One Response Lifecycle entry holds both models, in the models' order.
                val entry = written.single()
                assertEquals(2, Regex("Turn ID: ${group.groupId}").findAll(entry).count())
                val first = entry.substringBefore("Model: model-1")
                val second = entry.substring(first.length)
                assertTrue(first, first.contains("Model: model-0\n"))
                assertTrue(first, first.contains("Outcome: Incomplete\n"))
                assertTrue(first, first.contains("Termination Source: premature_stream_close\n"))
                assertTrue(first, first.contains("Received Done: false\n"))
                assertTrue(first, first.contains("Requested Max Output: 900\n"))
                assertTrue(first, first.contains("Reasoning (outbound intent): "))
                assertTrue(second, second.contains("Outcome: Complete\n"))
                assertTrue(second, second.contains("Finish Reason: stop\n"))
                assertTrue(second, second.contains("Received Done: true\n"))
            } finally { servers.forEach { it.shutdown() } }
        }
    }
}
