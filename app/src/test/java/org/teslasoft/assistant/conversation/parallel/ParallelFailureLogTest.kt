package org.teslasoft.assistant.conversation.parallel

import android.app.Application
import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R
import org.teslasoft.assistant.conversation.responsegroups.ResponseGroupTarget
import org.teslasoft.assistant.conversation.responsegroups.ResponseModelAssignment
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.usage.ProviderUsageAttempt
import java.io.IOException

/** A Parallel Responses request's ending goes to the same logs, with the same entries, as a regular reply's. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class ParallelFailureLogTest {
    private val app: Context get() = RuntimeEnvironment.getApplication()
    private val model = "liquid/lfm-3-1.7b:free"
    private val baseUrl = "https://openrouter.ai/api/v1/"

    private class Record : ParallelFailureLog.Sink {
        val errors = ArrayList<Pair<String, String>>()
        val providerFailures = ArrayList<ParallelFailureLog.ProviderFailure>()
        override fun errorLog(tag: String, text: String) { errors += tag to text }
        override fun providerFailureLog(entry: ParallelFailureLog.ProviderFailure) { providerFailures += entry }
    }

    private fun request(usage: ProviderUsageAttempt) = ParallelRequest(
        ResponseGroupTarget("chat", "reply", "group"), "slot", "version", usage.attemptId,
        ResponseModelAssignment(model, model, "profile-not-saved", baseUrl, "chat_completions",
            emptyMap(), emptyMap(), emptyMap(), emptyMap()),
        emptyList(), emptyMap(), usage)

    private fun log(record: Record, logChatFailures: Boolean) =
        ParallelFailureLog(app, { "chat" }, { logChatFailures }, record)

    private fun rateLimited(): ProviderUsageAttempt = ProviderUsageAttempt(model, "Not Reported", baseUrl).apply {
        beginObservation(429)
        noteHttpResponse(429, """{"error":{"code":429,"message":"Rate limit exceeded: free-models-per-min."}}""")
        finishObservation()
    }

    @Test fun aRateLimitIsOnlyAProviderFailureWhenThatLogIsOn() = runBlocking {
        val record = Record()
        val usage = rateLimited()
        val failure = ParallelTransportFailure("http_error")
        val shown = log(record, logChatFailures = true).ended(request(usage), MessageCompletionState.FAILED, "http_error", failure)
        // The reply shows the same explanation and provider detail a regular reply shows.
        assertNotNull(shown)
        assertTrue(shown!!, shown.contains("Rate limit exceeded: free-models-per-min."))

        assertTrue(record.errors.isEmpty())

        val provider = record.providerFailures.single()
        assertEquals(model, provider.model)
        assertEquals(app.getString(R.string.provider_function_chat), provider.function)
        assertEquals(429, provider.outerHttpStatus)
        assertEquals("Rate limit exceeded: free-models-per-min.", provider.providerError)
        assertEquals(usage.attemptId, provider.attemptId)
    }

    @Test fun withProviderFailureLoggingOffProviderErrorsAreNotRerouted() = runBlocking {
        val record = Record()
        log(record, logChatFailures = false).ended(request(rateLimited()), MessageCompletionState.FAILED,
            "http_error", ParallelTransportFailure("http_error"))
        assertTrue(record.errors.isEmpty())
        assertTrue(record.providerFailures.isEmpty())
    }

    @Test fun upstream503OnlyGoesToProviderFailureLogWithChatFunction() = runBlocking {
        val record = Record()
        val usage = ProviderUsageAttempt(model, "Not Reported", baseUrl).apply {
            beginObservation(503)
            noteHttpResponse(503, """{"error":{"code":503,"message":"Service temporarily overloaded","metadata":{"provider_name":"Example Provider"}}}""")
            finishObservation()
        }
        val shown = log(record, true).ended(request(usage), MessageCompletionState.FAILED,
            "http_error", ParallelTransportFailure("http_error"))
        assertTrue(shown.orEmpty().contains("Service temporarily overloaded"))
        assertTrue(record.errors.isEmpty())
        val entry = record.providerFailures.single()
        assertEquals("Chat", entry.function)
        assertEquals(503, entry.outerHttpStatus)
        assertEquals("Example Provider", entry.modelServiceProvider)
    }

    @Test fun aFailureThatNeverReachedTheProviderIsNotAProviderFailureAndKeepsItsCause() = runBlocking {
        val record = Record()
        val usage = ProviderUsageAttempt(model, "Not Reported", baseUrl)
        log(record, logChatFailures = true).ended(request(usage), MessageCompletionState.FAILED, "transport_failure",
            ParallelTransportFailure("transport_failure", IOException("Software caused connection abort")))
        val (tag, text) = record.errors.single()
        assertEquals("GenError", tag)
        // The actual cause, not the parallel wrapper, is what the entry reports.
        assertTrue(text, text.contains("Software caused connection abort"))

        // A failure with no underlying exception still names what failed.
        val incomplete = Record()
        log(incomplete, logChatFailures = true).ended(request(ProviderUsageAttempt(model, "Not Reported", baseUrl)),
            MessageCompletionState.FAILED, "incomplete_stream", ParallelTransportFailure("incomplete_stream"))
        assertTrue(incomplete.errors.single().second, incomplete.errors.single().second.contains("incomplete_stream"))
        assertTrue(record.providerFailures.isEmpty())
    }

    @Test fun anInterruptionByTheAppIsLoggedWithItsReasonAndAStopIsNotLogged() = runBlocking {
        val record = Record()
        val log = log(record, logChatFailures = true)
        val reason = log.ended(request(ProviderUsageAttempt(model, "Not Reported", baseUrl)), MessageCompletionState.INTERRUPTED,
            MessageCompletionState.DETAIL_SCREEN_CLOSED, null)
        assertEquals(app.getString(R.string.gen_interrupt_reason_screen_closed), reason)
        val (tag, text) = record.errors.single()
        assertEquals("GenInterrupted", tag)
        assertTrue(text, text.startsWith("app interrupted the reply: " + app.getString(R.string.gen_interrupt_reason_screen_closed)))
        assertTrue(text, text.contains("\nModel: $model"))

        log.ended(request(ProviderUsageAttempt(model, "Not Reported", baseUrl)), MessageCompletionState.STOPPED,
            MessageCompletionState.DETAIL_USER_STOP, null)
        assertEquals(1, record.errors.size)
        assertTrue(record.providerFailures.isEmpty())
    }
}
