package org.teslasoft.assistant.providers.gemini

import io.ktor.client.HttpClientConfig
import io.ktor.client.call.HttpClientCall
import io.ktor.client.request.HttpRequest
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpReceivePipeline
import io.ktor.client.statement.HttpResponse
import io.ktor.http.*
import io.ktor.http.content.TextContent
import io.ktor.util.AttributeKey
import io.ktor.util.InternalAPI
import io.ktor.utils.io.*
import io.ktor.utils.io.core.readText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Adapts at the existing client boundary, retaining its timeouts, cancellation and observers. */
internal object GeminiPdfTransport {
    private data class Owner(val streaming: Boolean, val model: String)
    private val owner = AttributeKey<Owner>("GeminiPdfResponse")

    fun prepare(request: HttpRequestBuilder, includeThoughts: Boolean = false) {
        if (request.attributes.contains(owner)) return
        val text = (request.body as? TextContent)?.text ?: return
        val native = GeminiPdfWire.prepare(request.url.buildString(), text, includeThoughts) ?: return
        val key = request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")
            ?: request.headers["x-api-key"] ?: request.headers["api-key"] ?: request.headers["x-goog-api-key"]
            ?: error("Gemini API key is missing")
        for (header in listOf(HttpHeaders.Authorization, "x-api-key", "api-key", "x-goog-api-key")) request.headers.remove(header)
        request.headers.append("x-goog-api-key", key)
        request.url.takeFrom(native.url)
        request.setBody(TextContent(native.body, ContentType.Application.Json))
        request.attributes.put(owner, Owner(native.streaming, JSONObject(text).getString("model")))
    }

    @OptIn(InternalAPI::class)
    fun install(config: HttpClientConfig<*>) {
        config.install("GeminiPdfResponses") {
            receivePipeline.intercept(HttpReceivePipeline.Before) { response ->
                val binding = response.call.request.attributes.getOrNull(owner)
                if (binding == null || !response.status.isSuccess()) return@intercept
                val output = ByteChannel(autoFlush = true)
                val mapper = GeminiPdfWire.Response(binding.model)
                CoroutineScope(response.coroutineContext).launch {
                    try {
                        if (binding.streaming) {
                            val event = StringBuilder()
                            suspend fun emitEvent() {
                                if (event.isEmpty()) return
                                val converted = mapper.convert(event.toString(), true)
                                event.setLength(0)
                                output.writeStringUtf8("data: $converted\n\n")
                            }
                            while (true) {
                                val line = response.content.readUTF8Line() ?: break
                                if (line.isEmpty()) emitEvent()
                                else if (line.startsWith("data:")) {
                                    if (event.isNotEmpty()) event.append('\n')
                                    event.append(line.substring(5).trimStart())
                                }
                            }
                            emitEvent()
                            // Do not invent [DONE]: a truncated upstream stream must remain detectable.
                        } else output.writeStringUtf8(mapper.convert(response.content.readRemaining().readText(), false))
                        output.close()
                    } catch (e: Throwable) { output.close(e) }
                }
                proceedWith(NormalizedCall(response.call, output).response)
            }
        }
    }

    @OptIn(InternalAPI::class)
    private class NormalizedCall(origin: HttpClientCall, bytes: ByteReadChannel) : HttpClientCall(origin.client) {
        init {
            request = object : HttpRequest by origin.request { override val call: HttpClientCall = this@NormalizedCall }
            response = object : HttpResponse() {
                private val original = origin.response
                override val call: HttpClientCall = this@NormalizedCall
                override val content = bytes
                override val coroutineContext = original.coroutineContext
                override val status = original.status
                override val version = original.version
                override val requestTime = original.requestTime
                override val responseTime = original.responseTime
                override val headers = Headers.build {
                    original.headers.forEach { name, values ->
                        if (!name.equals(HttpHeaders.ContentLength, true)) appendAll(name, values)
                    }
                }
            }
        }
    }
}
