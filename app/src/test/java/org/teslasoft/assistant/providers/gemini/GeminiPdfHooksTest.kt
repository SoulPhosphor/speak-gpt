package org.teslasoft.assistant.providers.gemini

import android.app.Application
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import io.ktor.http.takeFrom
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.conversation.reply.ChatRequestHooks
import org.teslasoft.assistant.conversation.reply.ChatRequestState
import org.teslasoft.assistant.conversation.reply.GenerationRequestContext
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.includes.NativePdfPayload
import org.teslasoft.assistant.reasoning.ReasoningStreamAccumulator

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class GeminiPdfHooksTest {
    @Test fun nativePdfReasoningIsObservedEvenWhenCompatibilityPathCannotReturnIt() {
        for (nativePdf in listOf(false, true)) {
            val state = ChatRequestState().apply {
                endpoint = ApiEndpointObject("Gemini", "https://generativelanguage.googleapis.com/v1beta/openai/", "test-key")
                generationRequestActive = true
                requestContext.set(GenerationRequestContext(null, null, null,
                    if (nativePdf) listOf(NativePdfPayload("pdf", "document.pdf", "JVBERi0=")) else emptyList(),
                    reasoningAccumulator = ReasoningStreamAccumulator()))
            }
            try {
                val hooks = ChatRequestHooks(RuntimeEnvironment.getApplication(), state)
                val request = HttpRequestBuilder().apply {
                    url.takeFrom("https://generativelanguage.googleapis.com/v1beta/openai/chat/completions")
                    setBody(TextContent("""{"model":"gemini-3-pro","stream":true,"messages":[{"role":"user","content":"Read document"}]}""", ContentType.Application.Json))
                }
                hooks.bindLifecycleRecorderToGenerationRequest(request)
                hooks.augmentRequestWithReasoning(request)
                val observation = request.attributes.getOrNull(ChatRequestHooks.reasoningObservationAttribute)
                if (nativePdf) assertTrue(observation?.showReasoning == true)
                else assertNull(observation)
            } finally { state.requestContext.remove() }
        }
    }
}
