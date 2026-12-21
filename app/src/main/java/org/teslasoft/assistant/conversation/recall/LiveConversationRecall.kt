@file:OptIn(com.aallam.openai.api.BetaOpenAI::class)

package org.teslasoft.assistant.conversation.recall

import kotlinx.serialization.encodeToString
import android.content.Context
import com.aallam.openai.api.chat.ChatCompletionRequest
import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.ChatRole
import java.time.ZoneId
import org.teslasoft.assistant.conversation.index.*
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.memory.*
import org.teslasoft.assistant.preferences.memory.librarian.EmbeddingModelStorage
import org.teslasoft.assistant.preferences.memory.librarian.Librarian
import org.teslasoft.assistant.util.*

data class RecallContext(val helperQuery: String? = null, val memorySubjectChanged: Boolean? = null)

/** Lives with a frozen request, including through a capacity-confirmation wait. */
class LiveRecallDelivery(
    val assembly: RecallAssemblyResult = RecallAssemblyResult(),
    val chatId: String? = null,
    private val enabled: () -> Boolean = { false }
) {
    val prompt: String? get() = assembly.text
    val references: List<ActiveMemoryReference> get() = assembly.exchanges
        .sortedBy { it.position }.map {
            ActiveMemoryReference(ActiveMemoryReference.SOURCE_CONVERSATION, it.exchangeId,
                "Recalled Exchange", it.text)
        }

    fun valid(current: ChatSnapshot, currentChatId: String? = chatId): Boolean =
        assembly.exchanges.isEmpty() || ((chatId == null || currentChatId == chatId) &&
            enabled() && assembly.exchanges.all { RecallAssembly.stillEligible(it, current) })

    fun commit(chatId: String, mode: RecallMode) {
        if (mode == RecallMode.CODE_BASED) RecallContinuity.shared.delivered(chatId, assembly.exchanges.map { it.exchangeId })
        else RecallContinuity.shared.forget(chatId)
    }

    fun withoutRecall(messages: List<ChatMessage>): List<ChatMessage> {
        val text = prompt ?: return messages
        return messages.filterNot { it.role == ChatRole.System && it.content == text }
    }

    fun messages(base: List<ChatMessage>): List<ChatMessage> {
        val text = prompt ?: return base
        if (base.isEmpty()) return base
        return base.dropLast(1) + ChatMessage(role = ChatRole.System, content = text) + base.last()
    }
}

/** One optional hook. Neither scanner settings nor saved-memory provisioning gates recall. */
object LiveConversationRecall {
    /** Opening a recall-enabled chat starts preparation before typing/sending. */
    fun warmUp(context: Context, chatId: String) {
        try {
            val app = context.applicationContext
            if (!enabled(app, chatId)) return
            EmbeddingModelStorage.activeModel(app)?.let {
                org.teslasoft.assistant.preferences.memory.librarian.EmbeddingRuntimeDiagnostics.shared.selectedModel(it.id)
            }
            val manager = app.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            val memory = android.app.ActivityManager.MemoryInfo()
            manager?.getMemoryInfo(memory)
            if (manager != null && memory.lowMemory) return
            Librarian.getInstance(app).warmUpForRecall()
        } catch (e: java.util.concurrent.CancellationException) { throw e }
          catch (_: Exception) { /* optional preparation never blocks opening a chat */ }
    }

    fun mode(preferences: Preferences): RecallMode = when {
        !preferences.getMemoryContextHelperEnabled() -> RecallMode.OFF
        preferences.getMemoryContextHelperMethod() == "api_ai" -> RecallMode.API_AI
        preferences.getMemoryContextHelperMethod() == "code_based" -> RecallMode.CODE_BASED
        else -> RecallMode.OFF
    }

    fun enabled(context: Context, chatId: String): Boolean = try {
        val prefs = Preferences.getPreferences(context, chatId)
        prefs.getChatMemoryEnabled() && prefs.getConversationRecallEnabled() &&
            ConversationIndexSetting.isOn(context) &&
            !ConversationIndexConditions.rebuilding && !ConversationIndexConditions.recoveryFailed(context) &&
            !ConversationIndexConditions.recoveryPending(context) &&
            EmbeddingModelStorage.activeModel(context) != null
    } catch (e: java.util.concurrent.CancellationException) { throw e }
      catch (_: Exception) { false }

    private fun viewer(app: Context, chatId: String): RecallCompanion? {
        val persona = Preferences.getPreferences(app, chatId).getPersonaId()
        val linked = if (persona.isBlank() || !MemoryStore.isProvisioned(app)) null
            else MemoryStore.getInstance(app).findCompanionByAppCharacterId(persona)
        if (linked != null && (linked.status == "draft" || linked.memoryParticipation != "full")) return null
        return RecallCompanion(persona, linked?.companionId)
    }

    fun prepare(
        context: Context, chatId: String, message: String,
        sentMessageIds: Set<String>, currentMessageId: String?,
        handsFree: Boolean, experimental: Boolean,
        deadline: PreSendDeadline, assistance: RecallContext,
        fits: (String) -> Boolean
    ): LiveRecallDelivery {
        val app = context.applicationContext
        if (experimental || !enabled(app, chatId) || deadline.remainingMillis() <= 0) return LiveRecallDelivery()
        return try {
            val active = viewer(app, chatId) ?: return LiveRecallDelivery()
            val configuration = MemoryConfiguration.read(app)
            val budget = RecallBudget.forSend(handsFree, deadline, configuration.recallTuning)
            val source = OneSendChatReads(IndexChatRecallMessages(SavedChatIndexSource(app), SavedChatWaitingSave(app)))
            val searched = source.read(chatId) ?: return LiveRecallDelivery()
            val model = EmbeddingModelStorage.activeModel(app) ?: return LiveRecallDelivery()
            org.teslasoft.assistant.preferences.memory.librarian.EmbeddingRuntimeDiagnostics.shared.selectedModel(model.id)
            if (!ConversationIndexStore.exists(app) || budget.expired()) return LiveRecallDelivery()
            // Opening/read access never waits behind index recovery.
            val store = ConversationIndexAccess.sharedIfFree { ConversationIndexStore.get(app) }
                ?: return LiveRecallDelivery()
            val prefs = Preferences.getPreferences(app, chatId)
            val mode = mode(prefs)
            // A null reader is the readiness check: never wait on model loading/self-check
            // during a send. The existing loader continues; this turn uses 100% keywords.
            val queryReader = Librarian.getInstance(app).recallQueryReader(model.embeddingTag)
            org.teslasoft.assistant.preferences.memory.librarian.EmbeddingRuntimeDiagnostics.shared.recallMode(
                if (queryReader == null) "keywords-model-not-ready" else "hybrid")
            val result = RecallEngine(StoreRecallIndex(store, active), source,
                queryReader,
                configuration.recallTuning).search(
                RecallRequest(chatId, message, currentMessageId, System.currentTimeMillis(),
                    ZoneId.systemDefault(), model.embeddingTag.takeIf { queryReader != null }, model.dimensions,
                    SentInFull.Messages(sentMessageIds),
                    mode = mode, helperQuery = assistance.helperQuery,
                    carriedExchangeIds = if (mode == RecallMode.CODE_BASED) RecallContinuity.shared.carried(chatId) else emptyList(),
                    memorySubjectChanged = assistance.memorySubjectChanged, companion = active),
                budget
            )
            if (result !is RecallResult.Found || budget.expired() || !enabled(app, chatId) ||
                EmbeddingModelStorage.activeModel(app)?.embeddingTag != model.embeddingTag) return LiveRecallDelivery()
            val current = source.read(chatId) ?: return LiveRecallDelivery()
            val assembly = RecallAssembly.assemble(result.exchanges, searched, current, sentMessageIds,
                configuration.preferences.conversationRecall, fits)
            if (budget.expired() || source.changedSince(chatId, current)) return LiveRecallDelivery()
            LiveRecallDelivery(assembly, chatId) {
                enabled(app, chatId) && viewer(app, chatId) == active &&
                    EmbeddingModelStorage.activeModel(app)?.embeddingTag == model.embeddingTag &&
                    MemoryConfiguration.read(app).preferences.conversationRecall == configuration.preferences.conversationRecall &&
                    LiveConversationRecall.mode(Preferences.getPreferences(app, chatId)) == mode
            }
        } catch (e: java.util.concurrent.CancellationException) { throw e }
          catch (_: Exception) { LiveRecallDelivery() }
    }

    /** The source/settings guard also runs after waiting for an image tool. */
    fun validForSend(context: Context, chatId: String, delivery: LiveRecallDelivery, currentMessages: List<Map<String, Any>>): Boolean =
        try {
            delivery.valid(ChatSnapshot(IndexSourceMessages.fromStored(context, currentMessages), "live"), chatId)
        } catch (e: java.util.concurrent.CancellationException) { throw e }
          catch (_: Exception) { false }

    /** The pinned API request is a regular class. Preserve every non-message field. */
    @Suppress("DEPRECATION")
    fun withMessages(original: ChatCompletionRequest, messages: List<ChatMessage>) = ChatCompletionRequest(
        model = original.model, messages = messages,
        temperature = original.temperature, topP = original.topP,
        n = original.n, stop = original.stop, maxTokens = original.maxTokens,
        presencePenalty = original.presencePenalty, frequencyPenalty = original.frequencyPenalty,
        logitBias = original.logitBias, user = original.user,
        functions = original.functions, functionCall = original.functionCall,
        responseFormat = original.responseFormat, tools = original.tools, toolChoice = original.toolChoice,
        seed = original.seed, logprobs = original.logprobs, topLogprobs = original.topLogprobs,
        instanceId = original.instanceId, streamOptions = original.streamOptions
    )

    /** Same provider-neutral measurement as the existing typed-send preflight. */
    fun payload(request: ChatCompletionRequest,
        nativeDocuments: List<FrozenNativeDocumentPayload> = emptyList()
    ) = FrozenChatPayload(
        model = request.model.id,
        messages = request.messages.map { RequestMessageSnapshot.freeze(when (it.role) {
            ChatRole.System -> "system"; ChatRole.User -> "user"; ChatRole.Assistant -> "assistant";
            ChatRole.Tool -> "tool"; else -> it.role.toString()
        }, it) },
        maximumResponseTokens = request.maxTokens ?: 0,
        temperature = request.temperature, topP = request.topP,
        frequencyPenalty = request.frequencyPenalty, presencePenalty = request.presencePenalty,
        seed = request.seed, logitBias = request.logitBias, nativeDocuments = nativeDocuments,
        toolDefinitions = request.tools?.let { kotlinx.serialization.json.Json.encodeToString(it) }
    )

    fun nativeDocuments(pdfs: List<org.teslasoft.assistant.preferences.includes.NativePdfPayload>) = pdfs.map { pdf ->
        FrozenNativeDocumentPayload(
            pdf.base64Data.length.toLong().takeIf { it > 0 } ?: ((pdf.originalByteSize + 2L) / 3L * 4L),
            maxOf(pdf.pageCount.toLong().coerceAtLeast(1L) * 1500L, (pdf.originalByteSize + 3L) / 4L)
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
    }

    fun fits(request: ChatCompletionRequest, text: String, contextWindow: Int?,
        nativeDocuments: List<FrozenNativeDocumentPayload> = emptyList()
    ): Boolean {
        val messages = request.messages.dropLast(1) +
            ChatMessage(role = ChatRole.System, content = text) + request.messages.takeLast(1)
        val payload = payload(withMessages(request, messages), nativeDocuments)
        return RequestCapacity.canAssemble(RequestCapacity.measure(payload), RequestHeapState.current()) &&
            (contextWindow == null || (RequestCapacity.approximateInputTokens(payload) as TokenMeasurement.Approximate).value.toLong() +
                payload.maximumResponseTokens <= contextWindow.toLong())
    }
}
