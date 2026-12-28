package org.teslasoft.assistant.util

import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.ChatRole
import com.aallam.openai.api.chat.ImagePart
import com.aallam.openai.api.chat.TextPart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestCapacityTest {

    private fun payload(
        content: String = "hello",
        message: FrozenPayloadMessage = FrozenPayloadMessage("user", content)
    ) = FrozenChatPayload(
        model = "exact-model-id",
        messages = listOf(message),
        maximumResponseTokens = 1500,
        temperature = null,
        topP = null,
        frequencyPenalty = null,
        presencePenalty = null,
        seed = null,
        logitBias = null
    )

    @Test
    fun `measurement counts escaped JSON and UTF8 without building it`() {
        val measured = RequestCapacity.measure(payload("line one\n漢😀"))
        val expected =
            """{"model":"exact-model-id","max_tokens":1500,"messages":[{"role":"user","content":"line one\n漢😀"}],"stream":true}"""
        assertEquals(expected.length.toLong(), measured.requestCharacters)
        assertEquals(
            expected.toByteArray(Charsets.UTF_8).size.toLong(),
            measured.serializedUtf8Bytes
        )
    }

    @Test
    fun `multimodal message freezes without using text-only content accessor`() {
        val message = ChatMessage(
            role = ChatRole.User,
            content = listOf(
                TextPart("what is this?"),
                ImagePart("data:image/png;base64,YWJj", detail = "low")
            )
        )

        assertEquals(
            FrozenPayloadMessage(
                role = "user",
                content = "",
                parts = listOf(
                    FrozenTextPayloadPart("what is this?"),
                    FrozenImagePayloadPart("data:image/png;base64,YWJj", "low")
                )
            ),
            RequestMessageSnapshot.freeze("user", message)
        )
    }

    @Test
    fun `measurement counts multimodal content as structured JSON`() {
        val message = FrozenPayloadMessage(
            role = "user",
            content = "",
            parts = listOf(
                FrozenTextPayloadPart("look"),
                FrozenImagePayloadPart("data:image/png;base64,YWJj", "low")
            )
        )
        val measured = RequestCapacity.measure(payload(message = message))
        val expected =
            """{"model":"exact-model-id","max_tokens":1500,"messages":[{"role":"user","content":[{"type":"text","text":"look"},{"type":"image_url","image_url":{"url":"data:image/png;base64,YWJj","detail":"low"}}]}],"stream":true}"""

        assertEquals(expected.length.toLong(), measured.requestCharacters)
        assertEquals(
            expected.toByteArray(Charsets.UTF_8).size.toLong(),
            measured.serializedUtf8Bytes
        )
    }


    @Test
    fun `native documents count toward serialized size and input tokens`() {
        val without = payload()
        val withDocument = without.copy(
            nativeDocuments = listOf(
                FrozenNativeDocumentPayload(
                    base64Characters = 4_000L,
                    estimatedDocumentTokens = 1_500
                )
            )
        )

        val withoutMeasurement = RequestCapacity.measure(without)
        val withMeasurement = RequestCapacity.measure(withDocument)
        assertEquals(
            withoutMeasurement.requestCharacters + 4_256L,
            withMeasurement.requestCharacters
        )
        assertEquals(
            withoutMeasurement.serializedUtf8Bytes + 4_256L,
            withMeasurement.serializedUtf8Bytes
        )
        val withoutTokens = RequestCapacity.approximateInputTokens(without) as TokenMeasurement.Approximate
        val withTokens = RequestCapacity.approximateInputTokens(withDocument) as TokenMeasurement.Approximate
        assertEquals(withoutTokens.value + 1_500, withTokens.value)
    }

    @Test
    fun `request fits up to remaining heap including copies bytes and overhead`() {
        val mib = 1024L * 1024L
        val measurement = SerializedRequestMeasurement(2 * mib, 2 * mib)
        assertEquals(11 * mib, RequestCapacity.estimatedAdditionalMemory(measurement))
        val exact = RequestHeapState(heapLimit = 64 * mib, heapUsed = 53 * mib)
        assertTrue(RequestCapacity.canAssemble(measurement, exact))
        assertFalse(RequestCapacity.canAssemble(measurement, exact.copy(heapUsed = exact.heapUsed + 1)))
    }

    @Test
    fun `small document requests fit above the former percentage cutoff`() {
        val mib = 1024L * 1024L
        val measurement = RequestCapacity.measure(
            payload("First 📄\n\nSecond 🦊").copy(maximumResponseTokens = 150_000)
        )
        for (used in listOf(176L, 192L, 195L, 212L)) {
            assertTrue(RequestCapacity.canAssemble(measurement, RequestHeapState(256 * mib, used * mib)))
        }
    }

    @Test
    fun `document continuation rechecks only a failed heap sample`() {
        val mib = 1024L * 1024L
        val measurement = SerializedRequestMeasurement(2 * mib, 2 * mib)
        val low = RequestHeapState(128 * mib, 118 * mib)
        val enough = RequestHeapState(128 * mib, 115 * mib)
        fun checkSamples(expected: Boolean, vararg samples: RequestHeapState) {
            var reads = 0
            var collections = 0
            val failure = RequestCapacity.heapFailureAfterRecheck(
                measurement,
                sample = { samples[reads++] },
                reclaim = { assertEquals(1, reads); collections++ }
            )
            assertEquals(expected, failure == null)
            if (!expected) assertEquals(RequestCapacity.HeapFailure(samples.first(), samples.last()), failure)
            assertEquals(samples.size, reads)
            assertEquals(samples.size - 1, collections)
        }
        checkSamples(true, enough)
        checkSamples(true, low, enough)
        checkSamples(false, low.copy(heapUsed = 122 * mib), low)
    }

    @Test
    fun `exact overflow blocks`() {
        assertEquals(
            ModelContextDecision.Block(9_500, 8_000),
            ModelContextCapacity.decide(8_000, TokenMeasurement.Exact(8_000), 1_500)
        )
    }

    @Test
    fun `range wholly below sends and wholly above blocks`() {
        assertEquals(
            ModelContextDecision.Send,
            ModelContextCapacity.decide(10_000, TokenMeasurement.Range(4_000, 8_000), 1_000)
        )
        assertEquals(
            ModelContextDecision.Block(11_000, 10_000),
            ModelContextCapacity.decide(10_000, TokenMeasurement.Range(10_000, 12_000), 1_000)
        )
    }

    @Test
    fun `range crossing the limit warns`() {
        assertEquals(
            ModelContextDecision.WarnRange(9_000, 11_000, 10_000),
            ModelContextCapacity.decide(10_000, TokenMeasurement.Range(8_000, 10_000), 1_000)
        )
    }

    @Test
    fun `approximate overflow warns but never hard blocks`() {
        assertEquals(
            ModelContextDecision.WarnApproximate(11_000, 10_000),
            ModelContextCapacity.decide(
                10_000,
                TokenMeasurement.Approximate(9_500),
                1_500
            )
        )
    }

    @Test
    fun `unknown context and unknown tokenization do not warn`() {
        assertEquals(
            ModelContextDecision.Send,
            ModelContextCapacity.decide(null, TokenMeasurement.Approximate(500_000), 1_500)
        )
        assertEquals(
            ModelContextDecision.Send,
            ModelContextCapacity.decide(8_000, TokenMeasurement.Unknown, 1_500)
        )
    }
}
