@file:OptIn(com.aallam.openai.api.BetaOpenAI::class)
package org.teslasoft.assistant.conversation.recall

import com.aallam.openai.api.chat.*
import com.aallam.openai.api.model.ModelId
import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.preferences.memory.ActiveMemoryAttribution
import org.teslasoft.assistant.util.FrozenNativeDocumentPayload

class LiveRecallDeliveryTest {
    private val base = listOf(
        ChatMessage(role = ChatRole.System, content = "Saved memories and scene"),
        ChatMessage(role = ChatRole.System, content = "Summary"),
        ChatMessage(role = ChatRole.User, content = "Recent history"),
        ChatMessage(role = ChatRole.User, content = "Newest message"))
    private val delivery = LiveRecallDelivery(RecallAssemblyResult(listOf(
        DeliveredExchange("exchange", 0, "Human — Date unavailable\nOriginal\n\nCompanion — Date unavailable\nReply", emptyList())
    ))) { true }

    @Test fun bothPathsGetTheSameRecallBesideMemoriesAndKeepEveryBaseMessage() {
        val typed = delivery.messages(base)
        val handsFree = delivery.messages(base.toList())
        assertEquals(typed, handsFree)
        assertEquals(base.dropLast(1), typed.dropLast(2))
        assertEquals(base.last(), typed.last())
        assertEquals(delivery.prompt, typed[typed.lastIndex - 1].content)
        assertEquals(base, typed.filterNot { it.role == ChatRole.System && it.content == delivery.prompt })
    }

    @Test fun disabledOrUnavailableRecallLeavesTheOriginalListAndAttributionEmpty() {
        val empty = LiveRecallDelivery()
        assertSame(base, empty.messages(base))
        assertTrue(empty.references.isEmpty())
        assertNull(empty.prompt)
    }

    @Test fun snapshotsRoundTripEvenWhenOriginalSourcesNoLongerExist() {
        val json = ActiveMemoryAttribution.encode(delivery.references)
        assertEquals(delivery.references, ActiveMemoryAttribution.decode(json))
        assertTrue(ActiveMemoryAttribution.decode(json).single().sentText!!.contains("Original"))
    }

    @Test fun wholeRequestCapacityCountsSavedContentSummaryHistoryOutputAndNativeDocuments() {
        val request = ChatCompletionRequest(ModelId("test"), messages = base, maxTokens = 100)
        assertFalse(LiveConversationRecall.fits(request, delivery.prompt!!, 1))
        assertFalse(LiveConversationRecall.fits(request, delivery.prompt!!, 500,
            listOf(FrozenNativeDocumentPayload(1000, 10000))))
        assertTrue(LiveConversationRecall.fits(request, delivery.prompt!!, 10000))
        assertEquals(base, request.messages)
    }

    @Test fun continuityIsCommittedOnlyWhenTheSendCallsCommitAndCanBeCleared() {
        RecallContinuity.shared.clear()
        assertTrue(RecallContinuity.shared.carried("chat").isEmpty())
        delivery.commit("chat", RecallMode.CODE_BASED)
        assertEquals(listOf("exchange"), RecallContinuity.shared.carried("chat"))
        delivery.commit("chat", RecallMode.OFF)
        assertTrue(RecallContinuity.shared.carried("chat").isEmpty())
    }

    @Test fun changingMessagesPreservesEverySerializedRequestParameter() {
        val request = ChatCompletionRequest(model = ModelId("test"), messages = base,
            temperature = 0.4, topP = 0.8, n = 2, stop = listOf("stop"),
            maxTokens = 123, presencePenalty = 0.2, frequencyPenalty = -0.1,
            logitBias = mapOf("7" to 5), user = "fictional-user",
            responseFormat = ChatResponseFormat.JsonObject,
            tools = listOf(Tool.function(name = "fictional_lookup",
                parameters = com.aallam.openai.api.core.Parameters.fromJsonString("{}"))),
            toolChoice = ToolChoice.Auto, seed = 42, logprobs = true, topLogprobs = 3,
            instanceId = "fictional-instance", streamOptions = StreamOptions(includeUsage = true))
        val changed = LiveConversationRecall.withMessages(request, delivery.messages(base))
        val before = kotlinx.serialization.json.Json.encodeToJsonElement(ChatCompletionRequest.serializer(), request)
            .let { it as kotlinx.serialization.json.JsonObject }.filterKeys { it != "messages" }
        val after = kotlinx.serialization.json.Json.encodeToJsonElement(ChatCompletionRequest.serializer(), changed)
            .let { it as kotlinx.serialization.json.JsonObject }.filterKeys { it != "messages" }
        assertEquals(before, after)
        assertEquals(base, request.messages)
        assertEquals(delivery.prompt, changed.messages[changed.messages.lastIndex - 1].content)
    }

    @Test fun secondaryTitleRequestsNeverReceiveRecallEvenWhenThePrimaryKeepsIt() {
        val primary = delivery.messages(base)
        assertTrue(primary.any { it.role == ChatRole.System && it.content == delivery.prompt })
        assertEquals(base, delivery.withoutRecall(primary))
        assertSame(base, LiveRecallDelivery().withoutRecall(base))
        // The same removal is used when source/settings revalidation rejects
        // the primary request after a prepared-send wait.
        val rejected = LiveConversationRecall.withMessages(
            ChatCompletionRequest(model = ModelId("test"), messages = primary),
            delivery.withoutRecall(primary))
        assertEquals(base, rejected.messages)
    }
}
