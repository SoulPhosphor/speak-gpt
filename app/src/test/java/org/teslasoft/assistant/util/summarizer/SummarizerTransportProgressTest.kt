package org.teslasoft.assistant.util.summarizer

import android.app.Application
import android.os.Looper
import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.ChatRole
import com.google.gson.JsonParser
import kotlinx.coroutines.*
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.preferences.FakeSharedPreferences
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.usage.UsageFunction
import org.teslasoft.assistant.util.summarizer.SummarizerProgress.Stage
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** Real local HTTP responses through the production completion helper, without a paid model. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class SummarizerTransportProgressTest {
    private val batchChatId = "progress-batches-${java.util.UUID.randomUUID()}"
    private val server = MockWebServer()
    private val responses = LinkedBlockingQueue<MockResponse>()
    private val requests = LinkedBlockingQueue<String>()
    private val stages = ArrayList<Stage>()
    private val app get() = RuntimeEnvironment.getApplication()

    @Before fun start() {
        SecurePrefs.clearCacheForTest()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path?.endsWith("/models") == true) return json("""{"data":[]}""")
                requests.add(request.body.readUtf8())
                return responses.poll(5, TimeUnit.SECONDS) ?: MockResponse().setResponseCode(500)
            }
        }
        server.start()
    }
    private var endpointStoreBefore: ApiEndpointPreferences? = null
    private var replacedEndpointStore = false
    private var runningController: SummarizerController? = null
    @After fun stop() {
        runningController?.cancel()
        shadowOf(Looper.getMainLooper()).idle()
        if (replacedEndpointStore) endpointStoreField().set(null, endpointStoreBefore)
        server.shutdown()
        SecurePrefs.clearCacheForTest()
    }

    private fun endpointStoreField() = ApiEndpointPreferences::class.java
        .getDeclaredField("apiEndpointPreferences").apply { isAccessible = true }

    private fun batchedFixture(average: Int, maximum: Int): Pair<SummarizerController, MutableList<SummarizerController.OperationState>> {
        val credentials = HashMap<String, String>()
        val store = ApiEndpointPreferences.createForTest(FakeSharedPreferences(), object : ApiEndpointPreferences.SecretStore {
            override fun get(key: String) = credentials[key].orEmpty()
            override fun set(key: String, value: String) { credentials[key] = value }
        })
        endpointStoreBefore = endpointStoreField().get(null) as? ApiEndpointPreferences
        replacedEndpointStore = true
        endpointStoreField().set(null, store)
        val endpointId = store.setApiEndpoint(ApiEndpointObject("Fixture", server.url("/v1/").toString(), "fixture-key", id = "fixture"))
        Preferences.getPreferences(app, "").apply {
            setSummarizerEndpointId(endpointId)
            setSummarizerModel("fixture")
            setSummarizerStreaming(false)
            setCompactionAverageTokens(average)
            setCompactionMaximumTokens(maximum)
            assertEquals(average, getCompactionAverageTokens())
            assertEquals(maximum, getCompactionMaximumTokens())
        }
        assertEquals(0, Preferences.getPreferences(app, batchChatId).getSummarizerFoldedCount())
        val observed = ArrayList<SummarizerController.OperationState>()
        val controller = SummarizerController(app) { batchChatId }
        controller.listener = object : SummarizerController.Listener {
            override fun onSummarizerStateChanged() {}
            override fun onSummarizerErrorEpisode() {}
            override fun onSummarizerOperationChanged(state: SummarizerController.OperationState) { observed.add(state) }
        }
        runningController = controller
        return controller to observed
    }

    private fun awaitRun(controller: SummarizerController) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        do {
            shadowOf(Looper.getMainLooper()).idle()
            if (!controller.isRunning()) return
            Thread.sleep(5)
        } while (System.nanoTime() < deadline)
        fail("Controller did not finish: ${controller.currentOperationState()}")
    }


    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)
    private fun completed(content: String = "summary"): MockResponse {
        val root = JsonParser.parseString("""{"id":"fixture","object":"chat.completion","created":1,"model":"fixture","choices":[{"index":0,"message":{"role":"assistant","content":"summary"},"finish_reason":"stop"}]}""").asJsonObject
        root.getAsJsonArray("choices")[0].asJsonObject.getAsJsonObject("message").addProperty("content", content)
        return json(root.toString())
    }

    private suspend fun complete(stream: Boolean, report: suspend (Stage) -> Unit = { stages.add(it) }): String {
        Preferences.getPreferences(app, "").setSummarizerStreaming(stream)
        val endpoint = ApiEndpointObject("Fixture", server.url("/v1/").toString(), "fixture-key", id = "fixture")
        return SummarizerController(app) { "progress-fixture" }.summarizerCompletion(
            Preferences(FakeSharedPreferences(), FakeSharedPreferences(), "progress-fixture"),
            endpoint, "fixture", "", null, UsageFunction.COMPACTING,
            SummarizerDiagnostics.RequestEvidence(), listOf(ChatMessage(role = ChatRole.User, content = "conversation")),
            onProgress = report
        )
    }

    @Test fun streamingReportsReceivingOnceForContentAndIgnoresRoleOnlyAndEmptyEvents() = runBlocking {
        val events = listOf(
            """{"role":"assistant"}""", """{"content":""}""",
            """{"content":"first"}""", """{"content":" second"}"""
        ).joinToString("") { delta ->
            "data: {\"id\":\"fixture\",\"object\":\"chat.completion.chunk\",\"created\":1,\"model\":\"fixture\",\"choices\":[{\"index\":0,\"delta\":$delta}]}\n\n"
        } + "data: [DONE]\n\n"
        responses.add(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(events))
        assertEquals("first second", complete(true))
        assertEquals(listOf(Stage.SENDING, Stage.WAITING, Stage.RECEIVING, Stage.PROCESSING), stages)
    }

    @Test fun nonStreamingReportsWaitingThenProcessingWithoutInventingReceiving() = runBlocking {
        responses.add(completed())
        assertEquals("summary", complete(false))
        assertEquals(listOf(Stage.SENDING, Stage.WAITING, Stage.PROCESSING), stages)
    }

    @Test fun anActualParameterRetryReportsRetryingAndUsesItsExistingNonStreamingFallback() = runBlocking {
        responses.add(json("""{"error":{"message":"stream is not supported","param":"stream","type":"invalid_request_error"}}""").setResponseCode(400))
        responses.add(completed())
        assertEquals("summary", complete(true))
        assertEquals(listOf(Stage.SENDING, Stage.WAITING, Stage.RETRYING, Stage.WAITING, Stage.PROCESSING), stages)
        assertTrue(JsonParser.parseString(requests.poll(1, TimeUnit.SECONDS)).asJsonObject.get("stream").asBoolean)
        assertFalse(JsonParser.parseString(requests.poll(1, TimeUnit.SECONDS)).asJsonObject.get("stream")?.asBoolean == true)
    }

    @Test fun otherFailuresNeverPretendARetryOrReceivingOccurred() = runBlocking {
        responses.add(json("""{"error":{"message":"unavailable","type":"server_error"}}""").setResponseCode(500))
        try { complete(false); fail("Expected service failure") } catch (expected: Exception) {
            assertFalse(expected is CancellationException)
        }
        assertEquals(listOf(Stage.SENDING, Stage.WAITING), stages)
        assertEquals(1, requests.size)
    }

    @Test fun cancellationWhileWaitingCannotPublishAResponseOrARetry() = runBlocking {
        val waiting = CompletableDeferred<Unit>()
        val hold = CompletableDeferred<Unit>()
        val work = launch {
            complete(false) { stage ->
                stages.add(stage)
                if (stage == Stage.WAITING) { waiting.complete(Unit); hold.await() }
            }
        }
        withTimeout(5000) { waiting.await() }
        work.cancelAndJoin()
        assertEquals(listOf(Stage.SENDING, Stage.WAITING), stages)
    }
    @Test fun emptyBatchesAndOversizedMessagePiecesHaveContiguousRequestNumbers() {
        val (controller, observed) = batchedFixture(2, 4)
        repeat(40) { responses.add(completed()) }
        val entries = listOf(SummarizerController.Entry(false, "", "empty"),
            SummarizerController.Entry(false, "First long sentence. Second long sentence. Third long sentence.", "large"),
            SummarizerController.Entry(false, "Last message.", "last"))
        controller.runManualCompaction(SummarizerController.Snapshot(entries, 1), "fixture", { true }, {})
        awaitRun(controller)
        assertTrue(controller.currentOperationState() is SummarizerController.OperationState.Succeeded)
        val sent = observed.filterIsInstance<SummarizerController.OperationState.Running>()
            .mapNotNull { it.progress }.filter { it.stage == Stage.SENDING }.map { it.chunk }.distinct()
        assertTrue(sent.size > 1)
        assertEquals((1..requests.size).toList(), sent)
        assertTrue(observed.filterIsInstance<SummarizerController.OperationState.Running>().any {
            it.progress?.stage == Stage.SAVING_COMPACTION
        })
    }

    @Test fun aSizeRejectionKeepsItsChunkNumberWhileReducingThenContinues() {
        val (controller, observed) = batchedFixture(100, 100)
        responses.add(json("""{"error":{"message":"Request too large","type":"invalid_request_error"}}""").setResponseCode(413))
        repeat(10) { responses.add(completed()) }
        val entries = (1..4).map { SummarizerController.Entry(false, "Message $it.", "$it") }
        controller.runManualCompaction(SummarizerController.Snapshot(entries, 1), "fixture", { true }, {})
        awaitRun(controller)
        assertTrue(controller.currentOperationState() is SummarizerController.OperationState.Succeeded)
        val progress = observed.filterIsInstance<SummarizerController.OperationState.Running>().mapNotNull { it.progress }
        assertEquals(1, progress.first { it.stage == Stage.REDUCING }.chunk)
        assertEquals(1, progress.first { it.stage == Stage.RETRYING }.chunk)
        assertTrue(progress.any { it.stage == Stage.SENDING && it.chunk == 2 })
        assertEquals(1, progress.map { it.startedAt }.distinct().size)
    }

    @Test fun anOutlineFinishesOnlyAfterItsApplicableTagRequestAndSave() {
        val (controller, observed) = batchedFixture(100, 100)
        Preferences.getPreferences(app, batchChatId).setChatOutlineTags("")
        responses.add(completed("""{"section_edits":[],"new_sections":"## Topic\nOutline text"}"""))
        responses.add(completed("Fixture, Topic"))
        controller.runOutline(SummarizerController.Snapshot(
            listOf(SummarizerController.Entry(false, "Message.", "first")), 1), "fixture",
            SummarizerController.OutlineMode.GENERATE_NEW)
        awaitRun(controller)
        assertTrue(controller.currentOperationState() is SummarizerController.OperationState.Succeeded)
        assertEquals(2, requests.size)
        val progress = observed.filterIsInstance<SummarizerController.OperationState.Running>().mapNotNull { it.progress }
        assertTrue(progress.any { it.stage == Stage.SAVING_OUTLINE && !it.outlineTags })
        assertTrue(progress.any { it.stage == Stage.GENERATING_TAGS })
        assertTrue(progress.any { it.stage == Stage.WAITING && it.outlineTags })
        assertEquals(1, progress.maxOf { it.chunk })
        assertEquals("Fixture, Topic", Preferences.getPreferences(app, batchChatId).getChatOutlineTags())
        assertTrue(observed.last() is SummarizerController.OperationState.Succeeded)
    }

}
