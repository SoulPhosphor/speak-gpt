package org.teslasoft.assistant.providers.gemini

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GeminiPdfWireTest {
    private val url = "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"
    private fun body(streaming: Boolean = false) = JSONObject().put("model", "gemini-3-pro").put("stream", streaming)
        .put("messages", JSONArray().put(JSONObject().put("role", "system").put("content", "System instructions"))
            .put(JSONObject().put("role", "user").put("content", JSONArray()
                .put(JSONObject().put("type", "text").put("text", "Read this"))
                .put(JSONObject().put("type", "file").put("file", JSONObject().put("file_data", "data:application/pdf;base64,JVBERi0=")))
                .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/png;base64,QUJD"))))))

    @Test fun originalPdfAndImagesReachNativeApiInOrderWithSettingsAndSystemInstructions() {
        val original = body(true).put("temperature", 0.25).put("top_p", 0.9).put("max_tokens", 1234)
            .put("reasoning_effort", "high")
        val request = GeminiPdfWire.prepare(url, original.toString())!!
        assertEquals("https://generativelanguage.googleapis.com/v1beta/models/gemini-3-pro:streamGenerateContent?alt=sse", request.url)
        val native = JSONObject(request.body)
        assertEquals("System instructions", native.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text"))
        val parts = native.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        assertEquals("Read this", parts.getJSONObject(0).getString("text"))
        assertEquals("JVBERi0=", parts.getJSONObject(1).getJSONObject("inlineData").getString("data"))
        assertEquals("application/pdf", parts.getJSONObject(1).getJSONObject("inlineData").getString("mimeType"))
        assertEquals("image/png", parts.getJSONObject(2).getJSONObject("inlineData").getString("mimeType"))
        val config = native.getJSONObject("generationConfig")
        assertEquals(0.25, config.getDouble("temperature"), 0.0)
        assertEquals(1234, config.getInt("maxOutputTokens"))
        assertEquals("high", config.getJSONObject("thinkingConfig").getString("thinkingLevel"))
        assertFalse(native.has("messages"))
    }

    @Test fun automaticEffortCanStillReturnVisibleThoughts() {
        val native = JSONObject(GeminiPdfWire.prepare(url, body().toString(), includeThoughts = true)!!.body)
        val thinking = native.getJSONObject("generationConfig").getJSONObject("thinkingConfig")
        assertTrue(thinking.getBoolean("includeThoughts"))
        assertFalse(thinking.has("thinkingLevel"))
        assertFalse(thinking.has("thinkingBudget"))
    }

    @Test fun textOnlyAndOtherEndpointsKeepTheirExistingTransport() {
        assertNull(GeminiPdfWire.prepare("https://other.example/v1/chat/completions", body().toString()))
        assertNull(GeminiPdfWire.prepare("https://notgenerativelanguage.googleapis.com/v1/chat/completions", body().toString()))
        assertNull(GeminiPdfWire.prepare(url, """{"model":"gemini-3-pro","messages":[{"role":"user","content":"hello"}]}"""))
    }

    @Test fun multiplePdfsStayInTheSameRequestAndHistoryStaysInOrder() {
        val root = body()
        val messages = root.getJSONArray("messages")
        messages.put(JSONObject().put("role", "assistant").put("content", "Previous answer"))
        messages.put(JSONObject().put("role", "user").put("content", JSONArray().put(JSONObject()
            .put("type", "file").put("file", JSONObject().put("file_data", "data:application/pdf;base64,QUJD")))))
        val native = JSONObject(GeminiPdfWire.prepare(url, root.toString())!!.body).getJSONArray("contents")
        assertEquals(3, native.length())
        assertEquals("model", native.getJSONObject(1).getString("role"))
        assertEquals("QUJD", native.getJSONObject(2).getJSONArray("parts").getJSONObject(0).getJSONObject("inlineData").getString("data"))
    }

    @Test fun responsePreservesAnswerReasoningUsageAndFinishReason() {
        val native = """{"responseId":"reply-1","modelVersion":"gemini-example","candidates":[{"content":{"parts":[{"text":"Thinking","thought":true},{"text":"Answer"}]},"finishReason":"MAX_TOKENS"}],"usageMetadata":{"promptTokenCount":100,"candidatesTokenCount":20,"thoughtsTokenCount":5,"cachedContentTokenCount":40,"totalTokenCount":125}}"""
        for (streaming in listOf(false, true)) {
            val root = JSONObject(GeminiPdfWire.Response("gemini-example").convert(native, streaming))
            val choice = root.getJSONArray("choices").getJSONObject(0)
            val message = choice.getJSONObject(if (streaming) "delta" else "message")
            assertEquals("Answer", message.getString("content"))
            assertEquals("Thinking", message.getString("reasoning_content"))
            assertEquals("length", choice.getString("finish_reason"))
            assertEquals(25, root.getJSONObject("usage").getInt("completion_tokens"))
            assertEquals(40, root.getJSONObject("usage").getJSONObject("prompt_tokens_details").getInt("cached_tokens"))
        }
    }

    @Test fun signedToolCallsRoundTripThroughTheExistingContinuationState() {
        val response = JSONObject(GeminiPdfWire.Response("gemini-3-pro").convert("""{"candidates":[{"content":{"parts":[{"functionCall":{"name":"create_image","args":{"prompt":"cat"}},"thoughtSignature":"opaque-signature"}]},"finishReason":"STOP"}]}""", false))
        val assistant = response.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
        // The typed client drops extra_content; the existing reasoning-details observer retains it.
        assistant.getJSONArray("tool_calls").getJSONObject(0).remove("extra_content")
        val root = body()
        root.getJSONArray("messages").put(assistant).put(JSONObject().put("role", "tool")
            .put("tool_call_id", "gemini-call-0").put("content", "Image created"))
        val contents = JSONObject(GeminiPdfWire.prepare(url, root.toString())!!.body).getJSONArray("contents")
        val call = contents.getJSONObject(1).getJSONArray("parts").getJSONObject(0)
        assertEquals("opaque-signature", call.getString("thoughtSignature"))
        assertEquals("cat", call.getJSONObject("functionCall").getJSONObject("args").getString("prompt"))
        val result = contents.getJSONObject(2).getJSONArray("parts")
        assertEquals(1, result.length())
        assertEquals("Image created", result.getJSONObject(0).getJSONObject("functionResponse").getJSONObject("response").getString("result"))
    }

    @Test fun toolIndexesAdvanceAcrossStreamEventsAndEofDoesNotInventAStop() {
        val mapper = GeminiPdfWire.Response("gemini-3-pro")
        val event = """{"candidates":[{"content":{"parts":[{"functionCall":{"name":"create_image","args":{}}}]}}]}"""
        for (i in 0..1) {
            val choice = JSONObject(mapper.convert(event, true)).getJSONArray("choices").getJSONObject(0)
            assertTrue(choice.isNull("finish_reason"))
            assertEquals(i, choice.getJSONObject("delta").getJSONArray("tool_calls").getJSONObject(0).getInt("index"))
        }
    }

    @Test fun protocolFailuresKeepTheirCauseAndBilledUsageInsteadOfBeingLabeledAsFiltering() {
        for (reason in listOf("MISSING_THOUGHT_SIGNATURE", "MALFORMED_FUNCTION_CALL", "OTHER", "CONTINUATION")) {
            val input = JSONObject().put("candidates", JSONArray().put(JSONObject()
                .put("finishReason", reason).put("finishMessage", "Details from Google")))
                .put("usageMetadata", JSONObject().put("promptTokenCount", 12).put("candidatesTokenCount", 3))
            val result = JSONObject(GeminiPdfWire.Response("gemini-3-pro").convert(input.toString(), true))
            assertEquals("error", result.getJSONArray("choices").getJSONObject(0).getString("finish_reason"))
            assertTrue(result.getJSONObject("error").getString("message").contains(reason))
            assertTrue(result.getJSONObject("error").getString("message").contains("Details from Google"))
            assertEquals(12, result.getJSONObject("usage").getInt("prompt_tokens"))
            assertEquals(3, result.getJSONObject("usage").getInt("completion_tokens"))
        }
    }

    @Test fun blockedRequestIsAnExplicitFailure() {
        val input = JSONObject().put("promptFeedback", JSONObject().put("blockReason", "SAFETY"))
        val result = JSONObject(GeminiPdfWire.Response("gemini-3-pro").convert(input.toString(), false))
        assertEquals("error", result.getJSONArray("choices").getJSONObject(0).getString("finish_reason"))
        assertEquals("SAFETY", result.getJSONObject("error").getString("code"))
    }

    @Test(expected = IllegalStateException::class) fun unrecognizedFileShapeCannotSilentlyDropThePdf() {
        val root = body()
        root.getJSONArray("messages").getJSONObject(1).getJSONArray("content").getJSONObject(1)
            .getJSONObject("file").put("file_data", "https://example.com/file.pdf")
        GeminiPdfWire.prepare(url, root.toString())
    }
}
