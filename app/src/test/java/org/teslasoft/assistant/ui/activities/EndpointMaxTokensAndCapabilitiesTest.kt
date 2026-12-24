/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.ui.activities

import android.app.Application
import com.aallam.openai.api.chat.ChatCompletionRequest
import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.ChatRole
import com.aallam.openai.api.chat.StreamOptions
import com.aallam.openai.api.logging.LogLevel
import com.aallam.openai.api.logging.Logger
import com.aallam.openai.api.model.ModelId
import com.aallam.openai.client.LoggingConfig
import com.aallam.openai.client.OpenAI
import com.aallam.openai.client.OpenAIConfig
import com.aallam.openai.client.OpenAIHost
import com.aallam.openai.client.RetryStrategy
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.util.Collections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.conversation.parallel.ParallelChatSnapshot
import org.teslasoft.assistant.conversation.reply.ReplyPiece
import org.teslasoft.assistant.conversation.reply.ReplyRunRegistry
import org.teslasoft.assistant.conversation.setup.ExperimentalSetup
import org.teslasoft.assistant.conversation.setup.SetupModel
import org.teslasoft.assistant.imagegen.ToolCapability
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.FakeSharedPreferences
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.documents.DocumentTurn
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.preferences.includes.ImageCapability
import org.teslasoft.assistant.preferences.includes.ImageCapabilityStore
import org.teslasoft.assistant.preferences.includes.PdfCapability
import org.teslasoft.assistant.preferences.includes.PdfCapabilityStore
import org.teslasoft.assistant.ui.chat.parallel.ParallelTurnBase
import org.teslasoft.assistant.ui.chat.parallel.ParallelTurnPreparation
import org.teslasoft.assistant.util.FrozenChatPayload
import org.teslasoft.assistant.util.FrozenPayloadMessage
import android.os.Looper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.robolectric.Shadows.shadowOf
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Loopback-only regression tests for profile-ID-keyed maximum response tokens
 * and atomic capability persistence. Uses two profiles sharing the exact same
 * base URL with distinct dummy API keys.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class EndpointMaxTokensAndCapabilitiesTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private class FakeSecrets : ApiEndpointPreferences.SecretStore {
        private val values = HashMap<String, String>()
        override fun get(key: String): String = values[key].orEmpty()
        override fun set(key: String, value: String) {
            values[key] = value
        }
    }

    private fun testEndpointStore(): ApiEndpointPreferences =
        ApiEndpointPreferences.createForTest(FakeSharedPreferences(), FakeSecrets())

    /**
     * Save a loopback test profile with explicit IDENTITY_OPENROUTER so metadata
     * clients treat the local MockWebServer as OpenRouter, plus a dummy key stored
     * under the profile's own ID.
     */
    private fun saveOpenRouterProfile(
        store: ApiEndpointPreferences,
        id: String,
        label: String,
        host: String,
        apiKey: String,
        maxTokens: Int
    ) {
        val profile = ApiEndpointObject(
            label = label,
            host = host,
            apiKey = apiKey,
            model = "test-model",
            maxTokens = maxTokens,
            id = id,
            identity = ApiEndpointObject.IDENTITY_OPENROUTER
        )
        store.setApiEndpointDefinition(profile)
        // Once identity is OPENROUTER, setApiEndpoint preserves it and stores apiKey under id.
        store.setApiEndpoint(profile)
    }

    private fun clientFor(endpoint: ApiEndpointObject): OpenAI = OpenAI(
        OpenAIConfig(
            token = endpoint.apiKey,
            logging = LoggingConfig(LogLevel.None, Logger.Simple),
            host = OpenAIHost(endpoint.host),
            retry = RetryStrategy(maxRetries = 0)
        )
    )

    private fun sseToolCall(id: String, name: String, arguments: String): MockResponse {
        val escapedArgs = arguments.replace("\\", "\\\\").replace("\"", "\\\"")
        val chunk1 = """{"id":"$id","object":"chat.completion.chunk","created":1700000000,"model":"test-model","choices":[{"index":0,"delta":{"role":"assistant","tool_calls":[{"index":0,"id":"call-$id","type":"function","function":{"name":"$name","arguments":"$escapedArgs"}}]},"finish_reason":null}]}"""
        val chunk2 = """{"id":"$id","object":"chat.completion.chunk","created":1700000000,"model":"test-model","choices":[{"index":0,"delta":{},"finish_reason":"tool_calls"}]}"""
        return MockResponse()
            .setHeader("Content-Type", "text/event-stream")
            .setBody("data: $chunk1\n\ndata: $chunk2\n\ndata: [DONE]\n\n")
    }

    private fun sseTextReply(id: String, text: String): MockResponse {
        val chunk1 = """{"id":"$id","object":"chat.completion.chunk","created":1700000000,"model":"test-model","choices":[{"index":0,"delta":{"role":"assistant","content":"$text"},"finish_reason":null}]}"""
        val chunk2 = """{"id":"$id","object":"chat.completion.chunk","created":1700000000,"model":"test-model","choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}"""
        return MockResponse()
            .setHeader("Content-Type", "text/event-stream")
            .setBody("data: $chunk1\n\ndata: $chunk2\n\ndata: [DONE]\n\n")
    }

    private fun takeRequest(server: MockWebServer): RecordedRequest =
        requireNotNull(server.takeRequest(5, TimeUnit.SECONDS)) { "Expected an outbound provider request" }

    private fun maxTokensOf(request: RecordedRequest): Int {
        val body = JsonParser.parseString(request.body.readUtf8()).asJsonObject
        return body.get("max_tokens").asInt
    }

    private fun newBotRow(): HashMap<String, Any> {
        val row = hashMapOf<String, Any>("isBot" to true, "message" to "")
        MessageIdentity.ensure(listOf(row))
        return row
    }

    private fun awaitDocumentFollowUp(block: suspend () -> Boolean): Boolean {
        val result = CompletableDeferred<Boolean>()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                result.complete(block())
            } catch (t: Throwable) {
                result.completeExceptionally(t)
            }
        }
        val deadline = System.currentTimeMillis() + 10_000L
        while (!result.isCompleted && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
        check(result.isCompleted) { "Timed out waiting for document follow-up" }
        return runBlocking { result.await() }
    }

    @Test
    fun outboundRequestsAndDocumentFollowUpsHonorSelectedProfileByIdAndIgnoreStaleChatCopy() = runBlocking {
        MockWebServer().use { server ->
            val chatRequests = Collections.synchronizedList(ArrayList<RecordedRequest>())
            val chatResponses = Collections.synchronizedList(ArrayList<MockResponse>())
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (request.path?.contains("/chat/completions") == true) {
                        chatRequests.add(request)
                        return synchronized(chatResponses) {
                            if (chatResponses.isNotEmpty()) chatResponses.removeAt(0)
                            else MockResponse().setResponseCode(500).setBody("unexpected chat request")
                        }
                    }
                    // Ignore background pricing catalog lookups so they never consume chat SSE fixtures.
                    return MockResponse().setResponseCode(404)
                }
            }
            server.start()
            val sharedUrl = server.url("/v1/").toString()
            val store = testEndpointStore()
            val defaultId = ApiEndpointObject.DEFAULT_ENDPOINT_ID
            val otherId = "ep-openrouter-test"
            val chatId = "chat-${UUID.randomUUID()}"

            saveOpenRouterProfile(store, defaultId, "Default", sharedUrl, "dummy-key-default", maxTokens = 4000)
            saveOpenRouterProfile(store, otherId, "OpenRouter", sharedUrl, "dummy-key-other", maxTokens = 20000)

            val chatPrefs = Preferences.getPreferences(app, chatId)
            chatPrefs.setChatExperimentalMode(false)
            chatPrefs.setApiEndpointId(defaultId)
            chatPrefs.setModel("test-model")
            // Stale per-chat copy from before the fix must be ignored.
            chatPrefs.setMaxTokens(1500)

            val session = ChatSession(app).apply {
                this.chatId = chatId
                this.preferences = chatPrefs
                this.apiEndpointPreferences = store
                this.model = "test-model"
            }

            try {
                // --- Turn 1: starts on Default (4,000, dummy-key-default) ---
                val turn1Profile = store.getApiEndpoint(defaultId)
                session.apiEndpointObject = turn1Profile
                val turn1Client = clientFor(turn1Profile)
                session.ai = turn1Client
                val turn1Row = newBotRow()
                session.messages.clear()
                session.messages.add(turn1Row)

                val turn1Max = session.activeEndpointMaxTokens()
                assertEquals(4000, turn1Max)
                val turn1Doc = DocumentTurn.forTest(chatId) { calls ->
                    calls.map { """[{"passage":"p1","text":"Line one"}]""" }
                }
                val turn1Messages = mutableListOf(ChatMessage(role = ChatRole.User, content = "Read notes"))
                val turn1Tools = turn1Doc.append(null, turn1Messages)
                val turn1Request = ChatCompletionRequest(
                    model = ModelId("test-model"),
                    maxTokens = turn1Max,
                    messages = turn1Messages,
                    tools = turn1Tools,
                    streamOptions = StreamOptions(includeUsage = true)
                )

                val readArgs = """{"id":"doc-1","start":1,"count":5}"""
                chatResponses.add(sseToolCall("t1-first", "read_document", readArgs))
                chatResponses.add(sseTextReply("t1-followup", "Done reading."))

                val run1 = session.newReplyRun()
                session.currentReplyRun = run1
                run1.claimRow(MessageIdentity.idOf(turn1Row))
                run1.bindDocuments(turn1Doc, turn1Request, turn1Client, emptyList())
                withTimeout(10_000) {
                    run1.relay(turn1Client.chatCompletions(turn1Request)) { ReplyPiece.of(it) }.collect {}
                }

                // Change settings and switch active profile BEFORE the document follow-up runs.
                // The in-flight follow-up must keep Default's dummy key and 4,000 limit.
                store.setApiEndpoint(store.getApiEndpoint(defaultId).apply { maxTokens = 9000 })
                chatPrefs.setApiEndpointId(otherId)

                assertTrue(awaitDocumentFollowUp { run1.finishDocumentCalls() })
                assertEquals(2, chatRequests.size)
                assertEquals("Bearer dummy-key-default", chatRequests[0].getHeader("Authorization"))
                assertEquals(4000, maxTokensOf(chatRequests[0]))
                assertEquals("Bearer dummy-key-default", chatRequests[1].getHeader("Authorization"))
                assertEquals(4000, maxTokensOf(chatRequests[1]))

                ReplyRunRegistry.unregister(chatId, run1)

                // --- Turn 2: next send picks up the newly selected profile (20,000, dummy-key-other) ---
                val turn2Profile = store.getApiEndpoint(chatPrefs.getApiEndpointId())
                session.apiEndpointObject = turn2Profile
                val turn2Client = clientFor(turn2Profile)
                session.ai = turn2Client
                val turn2Row = newBotRow()
                session.messages.add(turn2Row)

                val turn2Max = session.activeEndpointMaxTokens()
                assertEquals(20000, turn2Max)
                val turn2Doc = DocumentTurn.forTest(chatId) { calls ->
                    calls.map { """[{"passage":"p1","text":"Line one"}]""" }
                }
                val turn2Messages = mutableListOf(ChatMessage(role = ChatRole.User, content = "Read notes again"))
                val turn2Tools = turn2Doc.append(null, turn2Messages)
                val turn2Request = ChatCompletionRequest(
                    model = ModelId("test-model"),
                    maxTokens = turn2Max,
                    messages = turn2Messages,
                    tools = turn2Tools,
                    streamOptions = StreamOptions(includeUsage = true)
                )

                chatResponses.add(sseToolCall("t2-first", "read_document", readArgs))
                chatResponses.add(sseTextReply("t2-followup", "Read again."))

                val run2 = session.newReplyRun()
                session.currentReplyRun = run2
                run2.claimRow(MessageIdentity.idOf(turn2Row))
                run2.bindDocuments(turn2Doc, turn2Request, turn2Client, emptyList())
                withTimeout(10_000) {
                    run2.relay(turn2Client.chatCompletions(turn2Request)) { ReplyPiece.of(it) }.collect {}
                }
                assertTrue(awaitDocumentFollowUp { run2.finishDocumentCalls() })
                assertEquals(4, chatRequests.size)
                assertEquals("Bearer dummy-key-other", chatRequests[2].getHeader("Authorization"))
                assertEquals(20000, maxTokensOf(chatRequests[2]))
                assertEquals("Bearer dummy-key-other", chatRequests[3].getHeader("Authorization"))
                assertEquals(20000, maxTokensOf(chatRequests[3]))

                ReplyRunRegistry.unregister(chatId, run2)

                // --- Turn 3: switching back to Default sees the mid-conversation edit (9,000) ---
                chatPrefs.setApiEndpointId(defaultId)
                assertEquals(9000, session.activeEndpointMaxTokens())
                // Missing/deleted profile falls back to DEFAULT_MAX_TOKENS.
                assertEquals(ApiEndpointObject.DEFAULT_MAX_TOKENS, session.activeEndpointMaxTokens("missing-id"))
                // Legacy per-chat key was never overwritten.
                assertEquals(1500, chatPrefs.getMaxTokens())
            } finally {
                session.close()
            }
        }
    }

    @Test
    fun capabilitySavesAfterSettingsEditNeverRevertMaxTokens() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val sharedUrl = server.url("/v1/").toString()
            val store = testEndpointStore()
            val defaultId = ApiEndpointObject.DEFAULT_ENDPOINT_ID
            val otherId = "ep-openrouter-test"
            val chatId = "chat-${UUID.randomUUID()}"

            saveOpenRouterProfile(store, defaultId, "Default", sharedUrl, "dummy-key-default", maxTokens = 20000)
            saveOpenRouterProfile(store, otherId, "OpenRouter", sharedUrl, "dummy-key-other", maxTokens = 20000)

            val chatPrefs = Preferences.getPreferences(app, chatId)
            chatPrefs.setApiEndpointId(defaultId)
            chatPrefs.setModel("test-model")

            // Open chat while Default is still at 20,000.
            val staleOpenEndpoint = store.getApiEndpoint(defaultId)
            assertEquals(20000, staleOpenEndpoint.maxTokens)

            val session = ChatSession(app).apply {
                this.chatId = chatId
                this.preferences = chatPrefs
                this.apiEndpointPreferences = store
                this.apiEndpointObject = staleOpenEndpoint
                this.model = "test-model"
            }

            try {
                // User edits Default in Settings to 4,000 while the chat keeps its stale snapshot (20,000).
                store.setApiEndpoint(store.getApiEndpoint(defaultId).apply { maxTokens = 4000 })
                assertEquals(4000, store.getApiEndpoint(defaultId).maxTokens)
                assertEquals(20000, session.apiEndpointObject?.maxTokens)

                val modelsJson = """{"data":[{"id":"test-model","architecture":{"input_modalities":["text","image","file"]}}]}"""
                server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(modelsJson))
                server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(modelsJson))

                // Trigger PDF capability metadata save, image capability metadata save,
                // learned vision capability save, and learned tool capability save.
                session.resolvePdfCapability("test-model")
                session.resolveImageCapability("test-model")
                session.recordVisionCapability(ImageCapability.SUPPORTED)
                session.newReplyRun().recordChatToolCapability("test-model", ToolCapability.SUPPORTED)

                // Default profile must still have 4,000 (not reverted to 20,000) and carry the saved capabilities.
                val savedDefault = store.getApiEndpoint(defaultId)
                assertEquals(4000, savedDefault.maxTokens)
                assertEquals("dummy-key-default", savedDefault.apiKey)
                assertEquals(PdfCapability.SUPPORTED, PdfCapabilityStore.getMetadata(savedDefault.pdfCapabilityByModel, "test-model"))
                assertEquals(ImageCapability.SUPPORTED, ImageCapabilityStore.getMetadata(savedDefault.imageCapabilityByModel, "test-model"))
                assertTrue(savedDefault.toolCapabilityByModel.isNotBlank())

                // Sibling profile sharing the exact same URL must be completely untouched.
                val savedOther = store.getApiEndpoint(otherId)
                assertEquals(20000, savedOther.maxTokens)
                assertEquals("dummy-key-other", savedOther.apiKey)
                assertEquals("", savedOther.pdfCapabilityByModel)
                assertEquals("", savedOther.imageCapabilityByModel)
                assertEquals("", savedOther.toolCapabilityByModel)

                // Next turn on Default reads 4,000 even though the cached object started at 20,000.
                assertEquals(4000, session.activeEndpointMaxTokens())
            } finally {
                session.close()
            }
        }
    }

    @Test
    fun parallelSlotsUseTheirOwnEndpointProfileMaxTokens() = runBlocking {
        val sharedUrl = "https://same-host.invalid/v1/"
        val endpointPrefs = testEndpointStore()
        val firstId = "ep-parallel-a-${UUID.randomUUID()}"
        val secondId = "ep-parallel-b-${UUID.randomUUID()}"
        val chatId = "chat-parallel-${UUID.randomUUID()}"

        endpointPrefs.setApiEndpoint(
            ApiEndpointObject("Default", sharedUrl, "dummy-a", model = "model-a", maxTokens = 4000, id = firstId)
        )
        endpointPrefs.setApiEndpoint(
            ApiEndpointObject("OpenRouter", sharedUrl, "dummy-b", model = "model-b", maxTokens = 20000, id = secondId)
        )

        fun setupModel(slotId: String, modelId: String, endpointId: String, label: String): SetupModel {
            val settings = Gson().toJson(FavoriteModelObject(modelId, endpointId))
            return SetupModel(
                id = slotId,
                endpointId = endpointId,
                modelId = modelId,
                endpointHost = sharedUrl,
                chatPath = ApiEndpointObject.DEFAULT_CHAT_ENDPOINT,
                authType = ApiEndpointObject.AUTH_BEARER,
                endpointIdentity = ApiEndpointObject.IDENTITY_GENERIC,
                settingsJson = settings,
                endpointLabel = label
            )
        }

        val setup = ExperimentalSetup(
            mode = ExperimentalSetup.Mode.PARALLEL,
            models = listOf(
                setupModel("slot-a", "model-a", firstId, "Default"),
                setupModel("slot-b", "model-b", secondId, "OpenRouter")
            ),
            primaryId = "slot-a",
            allowImages = false
        )
        val base = ParallelTurnBase(
            payload = FrozenChatPayload(
                model = "model-a",
                messages = listOf(FrozenPayloadMessage("user", "Hello")),
                maximumResponseTokens = 999,
                temperature = null,
                topP = null,
                frequencyPenalty = null,
                presencePenalty = null,
                seed = null,
                logitBias = null
            ),
            nativePdfs = emptyList(),
            includes = emptyList(),
            stableSystemMessages = 0,
            attribution = emptyMap(),
            commitContext = {}
        )

        val prepared = ParallelTurnPreparation.prepare(app, chatId, setup, base, endpointPrefs) { true }
        val byProfile = prepared.slots.associate { slot ->
            val options = JsonParser.parseString(
                slot.assignment.parameters.getValue(ParallelChatSnapshot.OPTIONS)
            ).asJsonObject
            slot.assignment.endpointProfileId to options.get("max_tokens").asInt
        }
        assertEquals(4000, byProfile[firstId])
        assertEquals(20000, byProfile[secondId])
    }

    @Test
    fun documentContinuationOutputLimitWithZeroTextSurfacesActionableError() = runBlocking {
        MockWebServer().use { server ->
            val chatResponses = Collections.synchronizedList(ArrayList<MockResponse>())
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (request.path?.contains("/chat/completions") == true) {
                        return synchronized(chatResponses) {
                            if (chatResponses.isNotEmpty()) chatResponses.removeAt(0)
                            else MockResponse().setResponseCode(500).setBody("unexpected chat request")
                        }
                    }
                    return MockResponse().setResponseCode(404)
                }
            }
            server.start()
            val sharedUrl = server.url("/v1/").toString()
            val store = testEndpointStore()
            val endpointId = "ep-doc-limit-${UUID.randomUUID()}"
            val chatId = "chat-doc-limit-${UUID.randomUUID()}"
            saveOpenRouterProfile(store, endpointId, "Default", sharedUrl, "dummy-key", maxTokens = 20000)

            val chatPrefs = Preferences.getPreferences(app, chatId)
            chatPrefs.setChatExperimentalMode(false)
            chatPrefs.setApiEndpointId(endpointId)
            chatPrefs.setModel("google/gemini-4-carbon")

            val session = ChatSession(app).apply {
                this.chatId = chatId
                this.preferences = chatPrefs
                this.apiEndpointPreferences = store
                this.model = "google/gemini-4-carbon"
            }

            try {
                val profile = store.getApiEndpoint(endpointId)
                session.apiEndpointObject = profile
                val client = clientFor(profile)
                session.ai = client
                val row = newBotRow()
                session.messages.clear()
                session.messages.add(row)

                val docTurn = DocumentTurn.forTest(chatId) { calls ->
                    calls.map { "[lines 1-1 of 1]\np1: Long letter text" }
                }
                val messages = mutableListOf(ChatMessage(role = ChatRole.User, content = "Rewrite the whole letter"))
                val tools = docTurn.append(null, messages)
                val request = ChatCompletionRequest(
                    model = ModelId("google/gemini-4-carbon"),
                    maxTokens = 20000,
                    messages = messages,
                    tools = tools,
                    streamOptions = StreamOptions(includeUsage = true)
                )

                val readArgs = """{"id":"doc-1"}"""
                chatResponses.add(sseToolCall("primary-1", "read_document", readArgs))
                // Simulate provider hitting Finish Reason: length after spending all maxTokens on reasoning,
                // emitting 0 visible content characters and no tool calls.
                val lengthBody = buildString {
                    append("""data: {"id":"cont-len","object":"chat.completion.chunk","created":1,"model":"google/gemini-4-carbon","choices":[{"index":0,"delta":{"role":"assistant","reasoning":"Deep thinking..."},"finish_reason":null}]}""")
                    append("\n\n")
                    append("""data: {"id":"cont-len","object":"chat.completion.chunk","created":1,"model":"google/gemini-4-carbon","choices":[{"index":0,"delta":{},"finish_reason":"length"}]}""")
                    append("\n\n")
                    append("data: [DONE]\n\n")
                }
                chatResponses.add(MockResponse().setResponseCode(200).addHeader("Content-Type", "text/event-stream").setBody(lengthBody))

                val run = session.newReplyRun()
                session.currentReplyRun = run
                run.claimRow(MessageIdentity.idOf(row))
                run.bindDocuments(docTurn, request, client, emptyList())
                withTimeout(10_000) {
                    run.relay(client.chatCompletions(request)) { ReplyPiece.of(it) }.collect {}
                }

                assertTrue(awaitDocumentFollowUp { run.finishDocumentCalls() })
                val notice = run.takeDocumentNotice()
                assertEquals(org.teslasoft.assistant.R.string.doc_output_limit, notice?.messageRes)
                assertEquals(20000, notice?.arg)
                assertTrue(run.documentFailureMessage.orEmpty().contains("20000"))

                ReplyRunRegistry.unregister(chatId, run)
            } finally {
                session.close()
            }
        }
    }
}
