package org.teslasoft.assistant.providers.gemini

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/** Native Gemini is used only when the frozen chat contains original PDF bytes. */
internal object GeminiPdfWire {
    const val HOST = "generativelanguage.googleapis.com"

    data class Request(val url: String, val body: String, val streaming: Boolean)

    fun prepare(url: String, body: String, includeThoughts: Boolean = false): Request? {
        val uri = URI(url)
        if (!uri.host.equals(HOST, true)) return null
        val root = JSONObject(body)
        val messages = root.optJSONArray("messages") ?: return null
        var hasPdf = false
        for (i in 0 until messages.length()) {
            val parts = messages.getJSONObject(i).optJSONArray("content") ?: continue
            for (j in 0 until parts.length()) {
                val p = parts.getJSONObject(j)
                if (p.optString("type") == "file") hasPdf = true
            }
        }
        if (!hasPdf) return null
        require(uri.scheme == "https") { "Native Gemini requires HTTPS" }
        val model = root.getString("model").removePrefix("models/")
        require(model.matches(Regex("[A-Za-z0-9._-]+"))) { "Invalid Gemini model ID" }
        val streaming = root.optBoolean("stream")
        val native = JSONObject()
        val contents = JSONArray()
        val system = JSONArray()
        val callNames = mutableMapOf<String, String>()
        for (i in 0 until messages.length()) {
            val message = messages.getJSONObject(i)
            val role = message.getString("role")
            val parts = JSONArray()
            when (val content = message.opt("content")) {
                is String -> if (content.isNotEmpty()) parts.put(JSONObject().put("text", content))
                is JSONArray -> for (j in 0 until content.length()) {
                    val part = content.getJSONObject(j)
                    parts.put(when (part.getString("type")) {
                        "text" -> JSONObject().put("text", part.getString("text"))
                        "file" -> inline(part.getJSONObject("file").getString("file_data"), "application/pdf")
                        "image_url" -> inline(part.getJSONObject("image_url").getString("url"))
                        else -> error("Unsupported Gemini content part")
                    })
                }
            }
            message.optJSONArray("tool_calls")?.let { calls ->
                for (j in 0 until calls.length()) {
                    val call = calls.getJSONObject(j)
                    val fn = call.getJSONObject("function")
                    val id = call.getString("id")
                    callNames[id] = fn.getString("name")
                    parts.put(JSONObject().put("functionCall", JSONObject()
                        .put("id", id).put("name", fn.getString("name"))
                        .put("args", JSONObject(fn.optString("arguments").ifBlank { "{}" }))))
                    message.optJSONArray("reasoning_details")?.let { details ->
                        for (d in 0 until details.length()) {
                            val detail = details.getJSONObject(d)
                            if (detail.optString("type") == "gemini.signature" && detail.optString("id") == id)
                                parts.getJSONObject(parts.length() - 1).put("thoughtSignature", detail.getString("signature"))
                        }
                    }
                    call.optJSONObject("extra_content")?.optJSONObject("google")
                        ?.optString("thought_signature")?.takeIf { it.isNotEmpty() }?.let {
                            parts.getJSONObject(parts.length() - 1).put("thoughtSignature", it)
                        }
                }
            }
            if (role == "tool") {
                val id = message.getString("tool_call_id")
                val text = message.optString("content")
                val result = runCatching { JSONObject(text) }.getOrElse { JSONObject().put("result", text) }
                parts.put(JSONObject().put("functionResponse", JSONObject().put("id", id)
                    .put("name", callNames[id] ?: error("Gemini tool call is missing"))
                    .put("response", result)))
                // A tool result is a functionResponse, never a second plain-text copy.
                while (parts.length() > 1) parts.remove(0)
            }
            if (role == "system" || role == "developer") {
                for (j in 0 until parts.length()) system.put(parts.get(j))
            } else if (parts.length() > 0) {
                val nativeRole = if (role == "assistant") "model" else "user"
                val previous = contents.optJSONObject(contents.length() - 1)
                if (previous?.optString("role") == nativeRole) {
                    for (j in 0 until parts.length()) previous.getJSONArray("parts").put(parts.get(j))
                } else contents.put(JSONObject().put("role", nativeRole).put("parts", parts))
            }
        }
        native.put("contents", contents)
        if (system.length() > 0) native.put("systemInstruction", JSONObject().put("parts", system))
        val config = JSONObject()
        for ((from, to) in mapOf("temperature" to "temperature", "top_p" to "topP", "max_tokens" to "maxOutputTokens",
            "max_completion_tokens" to "maxOutputTokens", "frequency_penalty" to "frequencyPenalty",
            "presence_penalty" to "presencePenalty", "seed" to "seed", "n" to "candidateCount")) {
            if (root.has(from) && !root.isNull(from)) config.put(to, root.get(from))
        }
        root.opt("stop")?.takeUnless { it == JSONObject.NULL }?.let {
            config.put("stopSequences", if (it is JSONArray) it else JSONArray().put(it))
        }
        root.optJSONObject("response_format")?.let { format ->
            when (format.optString("type")) {
                "json_object" -> config.put("responseMimeType", "application/json")
                "json_schema" -> config.put("responseMimeType", "application/json")
                    .put("responseJsonSchema", format.getJSONObject("json_schema").getJSONObject("schema"))
            }
        }
        root.optString("reasoning_effort").takeIf { it.isNotBlank() }?.let { effort ->
            val thinking = JSONObject().put("includeThoughts", true)
            if (model.startsWith("gemini-2.5")) thinking.put("thinkingBudget", when (effort) {
                "none" -> 0; "minimal" -> 1024; "low" -> 1024; "medium" -> 8192; "high" -> 24576; else -> -1
            }) else thinking.put("thinkingLevel", effort)
            config.put("thinkingConfig", thinking)
        }
        if (includeThoughts) {
            val thinking = config.optJSONObject("thinkingConfig") ?: JSONObject()
            thinking.put("includeThoughts", true)
            config.put("thinkingConfig", thinking)
        }
        if (config.length() > 0) native.put("generationConfig", config)
        org.teslasoft.assistant.providers.ServiceTier
            .fromSerialized(root.optString("service_tier"))
            .requestValue()
            ?.let { native.put("serviceTier", it) }
        root.optJSONArray("tools")?.takeIf { it.length() > 0 }?.let { tools ->
            val declarations = JSONArray()
            for (i in 0 until tools.length()) {
                val tool = tools.getJSONObject(i)
                require(tool.getString("type") == "function") { "Unsupported Gemini tool type" }
                val fn = tool.getJSONObject("function")
                val declaration = JSONObject().put("name", fn.getString("name"))
                if (fn.has("description")) declaration.put("description", fn.get("description"))
                if (fn.has("parameters")) declaration.put("parametersJsonSchema", fn.get("parameters"))
                declarations.put(declaration)
            }
            native.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", declarations)))
            root.opt("tool_choice")?.let { choice ->
                val function = JSONObject()
                if (choice is JSONObject) function.put("mode", "ANY").put("allowedFunctionNames",
                    JSONArray().put(choice.getJSONObject("function").getString("name")))
                else function.put("mode", when (choice.toString()) { "none" -> "NONE"; "required" -> "ANY"; else -> "AUTO" })
                native.put("toolConfig", JSONObject().put("functionCallingConfig", function))
            }
        }
        val version = if (uri.path.startsWith("/v1/")) "v1" else "v1beta"
        val action = if (streaming) "streamGenerateContent?alt=sse" else "generateContent"
        return Request("https://$HOST/$version/models/$model:$action", native.toString(), streaming)
    }

    private fun inline(value: String, expectedMime: String? = null): JSONObject {
        val match = Regex("data:([^;,]+);base64,([A-Za-z0-9+/=\\r\\n]+)").matchEntire(value)
            ?: error("Gemini requires inline attachment bytes")
        val mime = match.groupValues[1]
        require(expectedMime == null || mime == expectedMime) { "Unexpected Gemini attachment type" }
        return JSONObject().put("inlineData", JSONObject().put("mimeType", mime).put("data", match.groupValues[2]))
    }

    /** One mapper per HTTP response; streamed function-call indexes remain stable. */
    class Response(private val model: String) {
        private val toolIndexes = mutableMapOf<Int, Int>()
        private val candidatesWithTools = mutableSetOf<Int>()
        fun convert(body: String, streaming: Boolean): String {
            val root = JSONObject(body)
            var failure = root.optJSONObject("error")
            root.optJSONObject("promptFeedback")?.optString("blockReason")?.takeIf { it.isNotBlank() }?.let {
                failure = JSONObject().put("message", "Gemini rejected the document request: $it").put("code", it)
            }
            val choices = JSONArray()
            root.optJSONArray("candidates")?.let { candidates ->
                for (i in 0 until candidates.length()) {
                    val candidate = candidates.getJSONObject(i)
                    val candidateIndex = candidate.optInt("index", i)
                    val node = JSONObject()
                    if (!streaming) node.put("role", "assistant")
                    val text = StringBuilder()
                    val thoughts = StringBuilder()
                    val calls = JSONArray()
                    val signatures = JSONArray()
                    candidate.optJSONObject("content")?.optJSONArray("parts")?.let { parts ->
                        for (j in 0 until parts.length()) {
                            val p = parts.getJSONObject(j)
                            if (p.has("text")) (if (p.optBoolean("thought")) thoughts else text).append(p.getString("text"))
                            p.optJSONObject("functionCall")?.let { fn ->
                                val index = toolIndexes.getOrDefault(candidateIndex, 0)
                                toolIndexes[candidateIndex] = index + 1
                                val call = JSONObject().put("id", fn.optString("id").ifBlank { "gemini-call-$index" })
                                    .put("type", "function").put("function", JSONObject().put("name", fn.getString("name"))
                                        .put("arguments", fn.optJSONObject("args")?.toString() ?: "{}"))
                                if (streaming) call.put("index", index)
                                p.optString("thoughtSignature").takeIf { it.isNotEmpty() }?.let {
                                    call.put("extra_content", JSONObject().put("google", JSONObject().put("thought_signature", it)))
                                    signatures.put(JSONObject().put("type", "gemini.signature")
                                        .put("id", call.getString("id")).put("signature", it))
                                }
                                calls.put(call); candidatesWithTools += candidateIndex
                            }
                        }
                    }
                    if (text.isNotEmpty() || !streaming) node.put("content", text.toString())
                    if (thoughts.isNotEmpty()) node.put("reasoning_content", thoughts.toString())
                    if (calls.length() > 0) node.put("tool_calls", calls)
                    if (signatures.length() > 0) node.put("reasoning_details", signatures)
                    val finish = candidate.optString("finishReason")
                    choices.put(JSONObject().put("index", candidateIndex)
                        .put(if (streaming) "delta" else "message", node)
                        .put("finish_reason", when {
                            finish.isBlank() -> JSONObject.NULL
                            finish == "MAX_TOKENS" -> "length"
                            finish == "STOP" -> if (candidateIndex in candidatesWithTools) "tool_calls" else "stop"
                            finish in setOf("SAFETY", "RECITATION", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII",
                                "IMAGE_SAFETY", "IMAGE_PROHIBITED_CONTENT", "IMAGE_RECITATION") -> "content_filter"
                            else -> {
                                failure = JSONObject().put("code", finish).put("message",
                                    "Gemini ended the document request: $finish" +
                                        candidate.optString("finishMessage").takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty())
                                "error"
                            }
                        }))
                }
            }
            val out = JSONObject().put("id", root.optString("responseId").ifBlank { "gemini-pdf" })
                .put("object", if (streaming) "chat.completion.chunk" else "chat.completion")
                .put("created", 0).put("model", root.optString("modelVersion").ifBlank { model }).put("choices", choices)
            root.optJSONObject("usageMetadata")?.let { usage ->
                val input = usage.optLong("promptTokenCount")
                val output = usage.optLong("candidatesTokenCount") + usage.optLong("thoughtsTokenCount")
                out.put("usage", JSONObject().put("prompt_tokens", input).put("completion_tokens", output)
                    .put("total_tokens", usage.optLong("totalTokenCount", input + output))
                    .put("prompt_tokens_details", JSONObject().put("cached_tokens", usage.optLong("cachedContentTokenCount")))
                    .put("completion_tokens_details", JSONObject().put("reasoning_tokens", usage.optLong("thoughtsTokenCount"))))
            }
            failure?.let { error ->
                // Keep billed usage on the terminal event. ReplyRun records typed usage
                // before failing on finish_reason=error; raw observers retain the cause.
                out.put("error", error)
                if (choices.length() == 0) choices.put(JSONObject().put("index", 0)
                    .put(if (streaming) "delta" else "message", JSONObject().put("role", "assistant").put("content", ""))
                    .put("finish_reason", "error"))
            }
            return out.toString()
        }
    }
}
