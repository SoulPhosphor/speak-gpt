package org.teslasoft.assistant.providers.gemini

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.observer.ResponseObserver
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.http.content.TextContent
import io.ktor.utils.io.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.toList
import com.aallam.openai.client.OpenAI
import com.aallam.openai.client.OpenAIConfig
import com.aallam.openai.client.OpenAIHost
import com.aallam.openai.api.chat.ChatCompletionRequest
import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.ChatRole
import com.aallam.openai.api.model.ModelId
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GeminiPdfTransportTest {
    private val url = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"
    private fun request(streaming: Boolean) = """{"model":"gemini-3-pro","stream":$streaming,"messages":[{"role":"user","content":[{"type":"file","file":{"file_data":"data:application/pdf;base64,JVBERi0="}}]}]}"""
    private val answer = """{"candidates":[{"content":{"parts":[{"text":"Answer"}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":8,"candidatesTokenCount":2,"totalTokenCount":10}}"""
    private fun client(engine: MockEngine, observation: CompletableDeferred<String>? = null) = HttpClient(engine) {
        GeminiPdfTransport.install(this)
        if (observation != null) install(ResponseObserver) {
            onResponse { observation.complete(it.bodyAsText()) }
        }
        install(createClientPlugin("NativePdfSendTest") {
            on(Send) { request -> GeminiPdfTransport.prepare(request); proceed(request) }
        })
    }

    @Test fun actualTypedClientConsumesNativeStreamAndCompletedReplyWithItsBearerAuth(): Unit = runBlocking {
        for (streaming in listOf(false, true)) {
            val engine = MockEngine { req ->
                assertEquals("test-key", req.headers["x-goog-api-key"])
                assertNull(req.headers[HttpHeaders.Authorization])
                respond(if (streaming) "data: $answer\n\n" else answer, HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, if (streaming) "text/event-stream" else "application/json"))
            }
            val ai = OpenAI(OpenAIConfig(token = "test-key", engine = engine,
                host = OpenAIHost("https://generativelanguage.googleapis.com/v1beta/openai/"),
                httpClientConfig = {
                    GeminiPdfTransport.install(this)
                    install(createClientPlugin("TypedNativePdfSendTest") {
                        on(Send) { req ->
                            req.setBody(TextContent(request(streaming), ContentType.Application.Json))
                            GeminiPdfTransport.prepare(req)
                            proceed(req)
                        }
                    })
                }))
            try {
                val req = ChatCompletionRequest(ModelId("gemini-3-pro"), listOf(ChatMessage(ChatRole.User, "Read PDF")))
                if (streaming) {
                    val chunks = ai.chatCompletions(req).toList()
                    assertEquals("Answer", chunks.single().choices.single().delta?.content)
                } else assertEquals("Answer", ai.chatCompletion(req).choices.single().message.content)
            } finally { ai.close() }
        }
    }

    @Test fun nativeRequestUsesSameClientAndBothConsumerAndObserverReceiveNormalizedJson(): Unit = runBlocking {
        val observed = CompletableDeferred<String>()
        val engine = MockEngine { request ->
            assertEquals("/v1beta/models/gemini-3-pro:generateContent", request.url.encodedPath)
            assertEquals("test-key", request.headers["x-goog-api-key"])
            assertNull(request.headers[HttpHeaders.Authorization])
            val parts = JSONObject((request.body as TextContent).text).getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
            assertEquals("JVBERi0=", parts.getJSONObject(0).getJSONObject("inlineData").getString("data"))
            respond(answer, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        client(engine, observed).use { client ->
            val response = client.post(url) { header(HttpHeaders.Authorization, "Bearer test-key"); setBody(TextContent(request(false), ContentType.Application.Json)) }
            val body = response.bodyAsText()
            assertEquals("Answer", JSONObject(body).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content"))
            assertEquals(body, withTimeout(3000) { observed.await() })
        }
    }

    @Test fun firstStreamChunkArrivesBeforeTheProviderCompletesAndStopCancelsTheCall(): Unit = runBlocking {
        val firstRead = CompletableDeferred<Unit>()
        val upstream = ByteChannel(autoFlush = true)
        val engine = MockEngine { request ->
            assertEquals("sse", request.url.parameters["alt"])
            respond(upstream, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream"))
        }
        client(engine).use { client ->
            val call = async {
                client.preparePost(url) { header("x-api-key", "test-key"); setBody(TextContent(request(true), ContentType.Application.Json)) }.execute { response ->
                    val content = response.bodyAsChannel()
                    assertTrue(content.readUTF8Line()!!.contains("Answer"))
                    assertEquals("", content.readUTF8Line())
                    firstRead.complete(Unit)
                    // Wait for another event; cancellation must release this reader.
                    content.readUTF8Line()
                }
            }
            upstream.writeStringUtf8("data: $answer\n\n")
            yield()
            withTimeout(3000) { firstRead.await() }
            call.cancelAndJoin()
            assertTrue(call.isCancelled)
            upstream.close()
        }
    }

    @Test fun providerHttpFailuresRemainFailuresAndNeverTriggerAnOcrRetry(): Unit = runBlocking {
        var requests = 0
        val error = """{"error":{"code":400,"message":"Invalid PDF","status":"INVALID_ARGUMENT"}}"""
        val engine = MockEngine { requests++; respond(error, HttpStatusCode.BadRequest, headersOf(HttpHeaders.ContentType, "application/json")) }
        client(engine).use { client ->
            val response = client.post(url) { header("api-key", "test-key"); setBody(TextContent(request(false), ContentType.Application.Json)) }
            assertEquals(HttpStatusCode.BadRequest, response.status)
            assertEquals(error, response.bodyAsText())
        }
        assertEquals(1, requests)
    }

    @Test fun largeResponsesAreDrainedByTheObserverWithoutStallingTheVisibleStream(): Unit = runBlocking {
        val observed = CompletableDeferred<String>()
        val event = answer.replace("Answer", "a".repeat(10000))
        val engine = MockEngine { respond("data: $event\n\n", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "text/event-stream")) }
        client(engine, observed).use { client ->
            val visible = withTimeout(3000) { client.post(url) { header(HttpHeaders.Authorization, "Bearer test-key"); setBody(TextContent(request(true), ContentType.Application.Json)) }.bodyAsText() }
            assertTrue(visible.contains("a".repeat(10000)))
            assertEquals(visible, withTimeout(3000) { observed.await() })
        }
    }
}
