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

package org.teslasoft.assistant.conversation.reply

import android.content.Context
import android.util.Log
import com.aallam.openai.api.chat.ChatCompletionRequest
import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.ChatRole
import com.aallam.openai.api.chat.ToolCall
import com.aallam.openai.api.chat.ToolId
import com.aallam.openai.api.chat.FunctionCall
import com.aallam.openai.client.OpenAI
import kotlinx.coroutines.flow.collect
import org.teslasoft.assistant.conversation.recall.LiveConversationRecall
import org.teslasoft.assistant.providers.ProviderFailureLoggingPolicy
import org.teslasoft.assistant.preferences.documents.DocumentTools
import org.teslasoft.assistant.preferences.documents.DocumentTurn
import org.teslasoft.assistant.preferences.documents.DocumentApproval
import org.teslasoft.assistant.preferences.documents.CreationDeclined
import org.teslasoft.assistant.preferences.documents.DocumentAlignmentConflict
import org.teslasoft.assistant.preferences.documents.logDocumentFailure
import org.teslasoft.assistant.preferences.includes.NativePdfPayload
import com.aallam.ktoken.Encoding
import com.aallam.ktoken.Tokenizer
import com.aallam.openai.api.logging.Logger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import org.teslasoft.assistant.imagegen.ToolCapabilityStore
import org.teslasoft.assistant.imagegen.ToolCapabilityScope
import org.teslasoft.assistant.imagegen.ToolCapability
import org.teslasoft.assistant.preferences.PersonaPreferences
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.util.RequestCapacity
import org.teslasoft.assistant.util.chatMessage
import org.teslasoft.assistant.util.providerDetailBlock
import org.teslasoft.assistant.util.providerLimitMessage
import org.teslasoft.assistant.util.reachedServer
import org.teslasoft.assistant.R
import org.teslasoft.assistant.usage.GenerationAttemptFailureException
import org.teslasoft.assistant.util.GenerationErrorClassifier
import org.teslasoft.assistant.imagegen.StreamedToolCallAssembler
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.launch
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.conversation.responsegroups.*
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.preferences.ResponseLifecycle
import org.teslasoft.assistant.preferences.ResponseLifecycleRecorder
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.providers.PromptCachingCatalogEvidence
import org.teslasoft.assistant.providers.ProviderDiagnosticSnapshot
import org.teslasoft.assistant.tts.api.*
import org.teslasoft.assistant.ui.adapters.chat.ChatAdapter
import org.teslasoft.assistant.ui.chat.parallel.*
import org.teslasoft.assistant.usage.ProviderUsageAttempt
import org.teslasoft.assistant.usage.ProviderUsageSnapshot
import org.teslasoft.assistant.usage.TokenCounts
import org.teslasoft.assistant.usage.TokenPricingCatalog
import org.teslasoft.assistant.usage.TokenPricingCatalogClient
import org.teslasoft.assistant.usage.TokenPricingSnapshot
import org.teslasoft.assistant.usage.TokenUsageAccounting
import org.teslasoft.assistant.usage.TurnUsageRecord
import org.teslasoft.assistant.usage.UsageCategory
import org.teslasoft.assistant.usage.UsageFunction
import org.teslasoft.assistant.usage.UsageLog
import org.teslasoft.assistant.usage.UsageLogStore

/**
 * What a reply's bookkeeping needs from the conversation it belongs to: the
 * rows, their storage and the turn's identity. The chat screen provides it
 * while it shows the chat.
 */
internal interface ReplyRunHost {
    /** The model the chat is set to. */
    val model: String
    /** True while the chat's stored history may not be written. */
    val storageUnavailable: Boolean
    /** The conversation's rows as they stand (read-only use). */
    fun conversationSnapshot(): List<Map<String, Any>>
    /** The conversation's last row, or null when it is empty. */
    fun lastRow(): HashMap<String, Any>?
    /** Whether [row] (this exact object) is still in the conversation. */
    fun containsRow(row: Map<String, Any>?): Boolean
    /** Saves the conversation without making the caller wait. */
    fun saveInBackground()
    suspend fun awaitSaved() {}
    fun reconcileInto(history: MutableList<HashMap<String, Any>>) {}
    /** The row a reply's usage is recorded on, chosen before anything waits. */
    fun usageCarrier(): HashMap<String, Any>?
    /** The id shared by this turn's requests in the Response Lifecycle Log. */
    fun lifecycleTurnId(): String
    /** Shows (and, when due, saves) the reply's text as it arrives. Main thread. */
    fun replyUpdated(text: String)
    /** The reply's ending was written. Main thread. */
    fun replyFinished()
    fun documentApprovalChanged() {}
    /** Another host took over this reply: stop saving it. Main thread. */
    fun released() {}
    /** Saves [row] (another row of the conversation, by its permanent ID). */
    fun saveRow(row: HashMap<String, Any>)
    /** Removes [row] from the conversation and its storage. */
    fun removeRow(row: HashMap<String, Any>)
    /** The provider's reasoning for this reply arrived. Main thread. */
    fun reasoningObserved(
        observation: ReasoningObservationContext,
        learnedCapability: org.teslasoft.assistant.reasoning.ReasoningCapability?
    )
    /** A chat reply automatically switched to a fallback provider. Main thread. */
    fun providerAutoSwitched(failedProvider: String, activeProvider: String) {}
}

/**
 * One reply's usage, pricing and lifecycle bookkeeping: the provider usage
 * attempt and its price lookup, the completed request waiting to be recorded,
 * the Response Lifecycle entry, provider warnings and the usage log. Uses the
 * chat's [ChatRequestState] and [ChatRequestHooks], never the chat screen.
 */
internal class ReplyRun(
    context: Context,
    val state: ChatRequestState,
    val hooks: ChatRequestHooks,
    val fence: org.teslasoft.assistant.ui.chat.ConversationTurnFence,
    var host: ReplyRunHost
) {
    /** Runs the price lookups for this reply's requests: the reply's own scope, never a screen's. */
    private val scope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    /** The original screen signals after all its cancellation-safe accounting ends. */
    val screenCompletion = CompletableDeferred<Unit>()
    private val ownership = ownerships.incrementAndGet()
    fun claimRow(rowId: String) = ReplyRunRegistry.claimRow(state.chatId, rowId, ownership)
    fun ownsRow(): Boolean = synchronized(org.teslasoft.assistant.preferences.ChatPreferences.CHAT_LIST_LOCK) {
        !retired && ReplyRunRegistry.ownsRow(state.chatId, replyRowId, ownership)
    }

    fun followRename(newId: String) {
        // Keep captured Preferences references pointed at the moved settings,
        // including accounting already waiting on IO or a price lookup.
        state.chatPreferences?.let {
            it.setPreferences(newId, app)
            state.chatPreferences = it
        }
        state.chatId = newId
    }
    private var screenObserver: ReplyRunHost? = null
    private var recordedFailure: FailureRecord? = null

    fun reconcileInto(history: MutableList<HashMap<String, Any>>) = host.reconcileInto(history)

    /** Detach only the display. The same reply state and persistence owner stay alive. */
    fun detachScreen() { screenObserver = null }

    private fun publishText(value: String) {
        host.replyUpdated(value)
        screenObserver?.replyUpdated(value)
    }

    private val app: Context = context.applicationContext

    var pricingCatalog: Deferred<TokenPricingCatalog>? = null
    var pricingCatalogEndpointFingerprint: String? = null
    var pricingCatalogCompletedAtElapsedMs: AtomicLong? = null
    var pricingCatalogServiceTier: org.teslasoft.assistant.providers.ServiceTier =
        org.teslasoft.assistant.providers.ServiceTier.STANDARD
    var pendingUsageSnapshot: ProviderUsageSnapshot? = null
    var pendingPricingCatalog: Deferred<TokenPricingCatalog>? = null
    var pendingPricingCatalogEndpointFingerprint: String? = null
    var pendingPricingCatalogCompletedAtElapsedMs: AtomicLong? = null
    var pendingPricingCatalogServiceTier: org.teslasoft.assistant.providers.ServiceTier =
        org.teslasoft.assistant.providers.ServiceTier.STANDARD
    @Volatile var lastCompletedObservedProvider: String? = null
    @Volatile private var dispatchedConfiguredRoutingSignature: String? = null

    /** True once the request reached the provider (the pre-dispatch boundary). */
    @Volatile var dispatched: Boolean = false

    /** The turn's reasoning accumulator and the end of its observation. */
    @Volatile var turnReasoning: org.teslasoft.assistant.reasoning.ReasoningStreamAccumulator? = null
    @Volatile var turnReasoningObserved: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    /** Runs this reply's provider requests in the reply's own scope, never a screen's. */
    private val requests = RequestRelay(
        CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    )

    /**
     * While false, a reader that stops (Stop, or the screen closing) also
     * stops the provider request. Once true, the request continues and its
     * remaining output stays readable from the same relay.
     */
    private var keepAliveOwner: org.teslasoft.assistant.conversation.voice.SessionOwner? = null
    @Volatile var handedOff: Boolean = false

    // The relay writes on IO. The screen and detached reader can sample
    // concurrently. Only immutable snapshots cross this lock.
    private val documentReply = org.teslasoft.assistant.preferences.documents.DocumentReply()
    private val textLock = Any()
    private var accumulated: StringBuilder? = null
    private var observed: String? = ""
    val text: String
        get() = synchronized(textLock) {
            observed ?: checkNotNull(accumulated).toString().also { observed = it }
        }

    private fun replaceText(value: String) = synchronized(textLock) {
        accumulated = null
        observed = value
    }

    // Only the active reply may retain the request used for a private read.
    @Volatile private var documentTurn: DocumentTurn? = null
    private var documentRequest: ChatCompletionRequest? = null
    private var documentClient: OpenAI? = null
    private var documentPdfs: List<NativePdfPayload> = emptyList()
    private val documentWork = org.teslasoft.assistant.preferences.documents.DocumentWork()

    val documentExchangeStarted get() = documentWork.started

    fun bindDocuments(turn: DocumentTurn?, request: ChatCompletionRequest, client: OpenAI?, pdfs: List<NativePdfPayload>) {
        if (documentTurn !== turn) clearDocuments()
        documentTurn = turn
        if (turn != null) {
            documentRequest = request
            documentClient = client
            documentPdfs = pdfs
        }
    }

    private fun clearDocuments() {
        documentTurn?.close()
        documentTurn = null
        documentRequest = null
        documentClient = null
        documentPdfs = emptyList()
    }

    // Called inside the SQL transaction too. Use the registry's own lock,
    // avoiding the chat list lock held by backup while it reads documents.
    private fun documentActive() = !ended && !retired && !userStopped && !fence.isStale() &&
        state.chatPreferences?.getChatExperimentalMode() == false &&
        ReplyRunRegistry.ownsRow(state.chatId, replyRowId, ownership)

    // A single reply-owned job spans read, model continuation and commit. Closing
    // the screen cancels its await, never the job or the already billed request.
    suspend fun finishDocumentCalls(): Boolean {
        if (!documentWork.started && toolCalls.assembled().none { it.name in DocumentTools.names }) return false
        documentWork.await(scope, Dispatchers.Main + fence.element()) {
            try {
                persistDocumentText()
                runDocumentCalls()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                logDocumentFailure(app, documentStage("continuation"), error)
                throw error
            } finally {
                clearDocuments()
            }
        }
        return true
    }

    private fun persistDocumentText() {
        if (ended || retired || fence.isStale() || text.isEmpty() ||
            !ReplyRunRegistry.ownsRow(state.chatId, replyRowId, ownership)) return
        val row = host.lastRow()?.takeIf { it["isBot"] == true } ?: return
        row["message"] = text
        publishText(text)
        host.saveInBackground()
    }

    internal data class DocumentNotice(val messageRes: Int, val arg: Int? = null)

    private var documentNotice: DocumentNotice? = null
    var documentFailureMessage: String? = null
        private set

    fun takeDocumentNotice(): DocumentNotice? = documentNotice.also { documentNotice = null }

    fun formatDocumentNotice(notice: DocumentNotice): String = when {
        notice.messageRes == R.string.document_limit ->
            app.getString(notice.messageRes, org.teslasoft.assistant.preferences.documents.DocumentPolicy.LIMIT)
        notice.arg != null -> app.getString(notice.messageRes, notice.arg)
        else -> app.getString(notice.messageRes)
    }

    private fun documentStatus(message: Int, arg: Int? = null, failure: Boolean = false) {
        toolCalls = StreamedToolCallAssembler()
        val notice = DocumentNotice(message, arg)
        documentNotice = notice
        if (failure) documentFailureMessage = formatDocumentNotice(notice)
    }

    var documentApproval: DocumentApproval? = null
        private set

    private fun publishApproval(value: DocumentApproval?) {
        documentApproval = value
        host.documentApprovalChanged()
        screenObserver?.documentApprovalChanged()
    }

    private suspend fun confirmCreation(titles: List<String>) = withContext(Dispatchers.Main) {
        check(documentActive())
        val pending = DocumentApproval(titles)
        try {
            publishApproval(pending)
            pending.await()
        } finally {
            publishApproval(null)
        }
    }

    // Keep the last requested operations across the assembler reset for a follow-up.
    // Never log model-supplied names outside the known schema, arguments or results.
    private var documentOperations = "none"

    private fun documentStage(stage: String) = "$stage operations=$documentOperations"

    private fun documentFailure(stage: String, error: Exception? = null) {
        logDocumentFailure(app, documentStage(stage), error)
        documentStatus(R.string.doc_interrupted, failure = true)
    }

    private fun documentOutputLimit(stage: String, maxTokens: Int?) {
        logDocumentFailure(app, documentStage(stage))
        if (maxTokens != null && maxTokens > 0) {
            documentStatus(R.string.doc_output_limit, arg = maxTokens, failure = true)
        } else {
            documentStatus(R.string.doc_output_limit_generic, failure = true)
        }
    }

    private fun computeMaxReadChars(request: ChatCompletionRequest, contextWindow: Int?): Int {
        if (contextWindow == null) return org.teslasoft.assistant.preferences.documents.DocumentPassages.DEFAULT_READ_CHAR_CAP
        val payload = LiveConversationRecall.payload(request, LiveConversationRecall.nativeDocuments(documentPdfs))
        val approxInput = (org.teslasoft.assistant.util.RequestCapacity.approximateInputTokens(payload)
            as org.teslasoft.assistant.util.TokenMeasurement.Approximate).value
        val reservedOutput = (request.maxTokens ?: 0).coerceAtLeast(0).coerceAtMost(contextWindow / 2)
        val remainingTokens = (contextWindow - approxInput - reservedOutput - 2_000).coerceAtLeast(1_000)
        return (remainingTokens.toLong() * 3L)
            .coerceAtMost(org.teslasoft.assistant.preferences.documents.DocumentPassages.DEFAULT_READ_CHAR_CAP.toLong())
            .toInt()
            .coerceAtLeast(org.teslasoft.assistant.preferences.documents.DocumentPassages.MIN_READ_CHAR_CAP)
    }

    private suspend fun runDocumentCalls() {
        val turn = documentTurn ?: return documentFailure("missing documentTurn")
        var request = documentRequest ?: return documentFailure("missing documentRequest")
        val client = documentClient ?: return documentFailure("missing documentClient")
        val phaseReasoningDetails = mutableListOf<com.google.gson.JsonArray?>()
        var lastContinuationFinish: String? = null
        while (documentActive()) {
            val calls = toolCalls.assembled()
            if (calls.isNotEmpty()) {
                documentOperations = calls.groupingBy {
                    if (it.name in DocumentTools.names) it.name else "unknown"
                }.eachCount().entries.joinToString(",") { (name, count) -> "$name($count)" }
            }
            val effectiveFinish = typedFinish?.trim()?.lowercase()?.ifBlank { null } ?: lastContinuationFinish
            val hitOutputLimit = effectiveFinish in setOf("length", "max_tokens")
            if (calls.none { it.name in DocumentTools.names }) {
                if (hitOutputLimit) {
                    if (text.isBlank()) {
                        return documentOutputLimit("empty continuation / output limit", request.maxTokens)
                    }
                    val maxTokens = request.maxTokens
                    if (maxTokens != null && maxTokens > 0) {
                        documentStatus(R.string.doc_output_limit_partial, arg = maxTokens, failure = false)
                    }
                }
                return
            }
            if (!completedToolStream) {
                if (hitOutputLimit) {
                    return documentOutputLimit("incomplete tool response / output limit", request.maxTokens)
                }
                val reason = when (effectiveFinish) {
                    null, "" -> "no finish reason"
                    else -> "unsupported or interrupted finish"
                }
                return documentFailure("incomplete tool response / $reason")
            }
            if (!toolCalls.allNamed()) return documentFailure("unnamed tool")
            if (calls.any { it.name !in DocumentTools.names }) return documentFailure("mixed tools")
            val contextWindow = state.endpoint?.takeIf { it.contextWindowModelId == request.model.id }?.contextWindowTokens
            val maxReadChars = withContext(Dispatchers.Default) { computeMaxReadChars(request, contextWindow) }
            val results = try {
                withContext(Dispatchers.IO) {
                    turn.executeBatch(app, state.chatId, calls, ::confirmCreation, maxReadChars, ::documentActive)
                }
            } catch (cancel: CancellationException) { throw cancel }
              catch (_: CreationDeclined) {
                  toolCalls = StreamedToolCallAssembler()
                  return
              } catch (error: org.teslasoft.assistant.preferences.documents.DocumentLimitReached) {
                  logDocumentFailure(app, documentStage("document limit"), error)
                  return documentStatus(R.string.document_limit, failure = true)
              } catch (error: DocumentAlignmentConflict) {
                  logDocumentFailure(app, documentStage(turn.stage), error)
                  return documentStatus(R.string.doc_alignment_conflict, failure = true)
              } catch (error: Exception) {
                  return documentFailure(turn.stage, error)
              }
            if (!documentActive()) throw CancellationException("Reply ended")
            if (results == null) {
                if (documentActive()) host.lastRow()?.takeIf { it["isBot"] == true &&
                    org.teslasoft.assistant.preferences.MessageIdentity.idOf(it) == replyRowId
                }?.let { row ->
                    row["document_saved_id"] = turn.savedDocumentIds.singleOrNull() ?: "*"
                    host.saveInBackground()
                    publishText(text)
                }
                return documentStatus(R.string.doc_model_saved)
            }
            // Wait for this phase's split reasoning observer before snapshotting its
            // reasoning_details for the assistant tool-call message, then advance so
            // subsequent continuation rounds keep per-turn continuation state cleanly.
            if (state.reasoningObservationActive) {
                kotlinx.coroutines.withTimeoutOrNull(1500L) {
                    turnReasoningObserved?.await()
                }
            }
            phaseReasoningDetails.add(turnReasoning?.snapshotAndAdvancePhase())
            val ids = calls.mapIndexed { index, call ->
                ToolId(call.id?.takeIf { it.isNotBlank() } ?: "document_${request.messages.size}_$index")
            }
            val assistant = ChatMessage(role = ChatRole.Assistant, content = documentReply.current(text),
                toolCalls = calls.mapIndexed { index, call ->
                    ToolCall.Function(id = ids[index], function = FunctionCall(call.name,
                        org.teslasoft.assistant.preferences.documents.documentArguments(call.arguments).toString()))
                })
            val data = results.mapIndexed { index, result ->
                ChatMessage(role = ChatRole.Tool, content = result, toolCallId = ids[index])
            }
            request = LiveConversationRecall.withMessages(request, request.messages + assistant + data)
            val row = host.lastRow() ?: return
            recordTakenUsageSafely(row, mirrorCompactMetadata = false) { listOfNotNull(completePendingUsageRecord()) }
            val delivery = toolTurnRecallDelivery
            if (delivery?.prompt != null) {
                val history = host.conversationSnapshot().map { HashMap(it) }
                val stripped = LiveConversationRecall.withMessages(request, delivery.withoutRecall(request.messages))
                val valid = withContext(Dispatchers.IO) {
                    LiveConversationRecall.validForSend(app, state.chatId, delivery, history) &&
                        LiveConversationRecall.fits(stripped, delivery.prompt!!,
                            contextWindow,
                            LiveConversationRecall.nativeDocuments(documentPdfs), context = app)
                }
                if (!valid) {
                    request = stripped
                    toolTurnRecallDelivery = null
                }
            }
            val savedDelivery = toolTurnSavedMemoryDelivery
            if (savedDelivery != null && (savedDelivery.hasContent || savedDelivery.manualMemoryIds.isNotEmpty())) {
                val revalidation = try {
                    withContext(Dispatchers.IO) { savedDelivery.revalidate(app) }
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) {
                    if (savedDelivery.manualMemoryIds.isNotEmpty()) {
                        org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.InvalidManual(
                            "A selected memory is no longer available."
                        )
                    } else {
                        org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Updated(
                            null, emptyList(),
                            org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.EMPTY
                        )
                    }
                }
                when (revalidation) {
                    is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Unchanged -> Unit
                    is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Updated -> {
                        request = LiveConversationRecall.withMessages(request, savedDelivery.applyTo(request.messages, revalidation))
                        toolTurnMemoryReferences = org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.replaceMemoryReferences(
                            toolTurnMemoryReferences, revalidation.memoryReferences
                        )
                        toolTurnSavedMemoryDelivery = revalidation.delivery.takeIf { it.hasContent || it.manualMemoryIds.isNotEmpty() }
                        val activeRecall = toolTurnRecallDelivery
                        if (activeRecall?.prompt != null) {
                            val stripped = LiveConversationRecall.withMessages(request, activeRecall.withoutRecall(request.messages))
                            val recallFits = withContext(Dispatchers.IO) {
                                LiveConversationRecall.fits(
                                    stripped, activeRecall.prompt!!, contextWindow,
                                    LiveConversationRecall.nativeDocuments(documentPdfs), context = app
                                )
                            }
                            if (!recallFits) {
                                request = stripped
                                toolTurnMemoryReferences = toolTurnMemoryReferences.filterNot {
                                    it.source == org.teslasoft.assistant.preferences.memory.ActiveMemoryReference.SOURCE_CONVERSATION
                                }
                                toolTurnRecallDelivery = null
                            }
                        }
                    }
                    is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.InvalidManual -> {
                        toolTurnSavedMemoryDelivery = null
                        throw IllegalStateException(revalidation.reason)
                    }
                }
            }
            val capacityFailure = withContext(Dispatchers.Default) {
                val payload = LiveConversationRecall.payload(request, LiveConversationRecall.nativeDocuments(documentPdfs))
                val approxInput = (RequestCapacity.approximateInputTokens(payload)
                    as org.teslasoft.assistant.util.TokenMeasurement.Approximate).value.toLong()
                if (contextWindow != null && approxInput >= contextWindow.toLong()) {
                    return@withContext "cause=context estimatedInputTokens=$approxInput contextTokens=$contextWindow"
                }
                val assessment = RequestCapacity.assessHeap(payload)
                if (assessment.tight && !assessment.blocked) {
                    org.teslasoft.assistant.util.ResourceDiagnostics.requestHeapWarning(
                        app, documentStage("continuation"), assessment
                    )
                }
                if (assessment.blocked) assessment.diagnostic() else null
            }
            if (capacityFailure != null) {
                logDocumentFailure(app, documentStage("continuation capacity exceeded") + " $capacityFailure")
                return documentStatus(R.string.doc_context_limit, failure = true)
            }
            val nextObserved = CompletableDeferred<Unit>()
            turnReasoningObserved = nextObserved
            state.reasoningObservationActive = false
            startLifecycle(ResponseLifecycle.PHASE_TOOL_CONTINUATION, request.maxTokens, document = true)
            val context = GenerationRequestContext(
                state.currentUsageAttempt, state.currentLifecycle, pricingCatalog,
                documentPdfs, pricingCatalogEndpointFingerprint, messageId = replyRowId,
                reasoningAccumulator = turnReasoning, reasoningObserved = nextObserved,
                canDeliver = fence.deliveryGuard(), reasoningSink = ::deliverReasoning,
                continuationReasoningDetails = phaseReasoningDetails.toList(),
                serviceTier = pricingCatalogServiceTier
            )
            // Only the current phase belongs in the next tool request.
            // Keep all visible phases in the same assistant row, even on failure.
            documentReply.nextPhase(text)
            typedFinish = null
            lastContinuationFinish = null
            completedToolStream = false
            toolCalls = StreamedToolCallAssembler()
            state.generationRequestActive = true
            try {
                val authorized = withContext(Dispatchers.IO + state.requestContext.asContextElement(context)) {
                    if (!turn.valid(app, state.chatId) || !documentActive()) return@withContext false
                    if (toolTurnStreaming) client.chatCompletions(request).collect { accept(ReplyPiece.of(it)) }
                    else accept(ReplyPiece.of(client.chatCompletion(request)))
                    true
                }
                if (!authorized) {
                    finalizeLifecycleTerminal(ResponseLifecycle.Outcome.INCOMPLETE, "missing", true,
                        ResponseLifecycle.Termination.STREAM_CLOSED, "Document access changed")
                    return documentFailure("access changed before continuation")
                }
            } finally {
                state.generationRequestActive = false
                persistDocumentText()
            }
            val diagnostics = finalizeLifecycleSuccess()
            lastContinuationFinish = diagnostics?.finishReason?.trim()?.lowercase()?.ifBlank { null }
            applyProviderWarnings(diagnostics)
        }
        throw CancellationException("Reply ended")
    }

    @Volatile private var typedFinish: String? = null
    @Volatile var completedToolStream = false
        private set
    @Volatile var toolCalls: StreamedToolCallAssembler = StreamedToolCallAssembler()
        private set

    /**
     * Retain any final text before lifecycle classification can throw.
     * Reject tool execution if the piece ends with a provider error. Called where the
     * request is collected, so the reply stays complete whoever displays it.
     */
    fun accept(piece: ReplyPiece) {
        if (piece.whole) {
            // Only a document turn has prior phases to preserve. For an
            // ordinary response the whole payload replaces the buffer, even if empty.
            replaceText(if (documentTurn != null) documentReply.whole(text, piece.content)
                else piece.content.orEmpty())
            state.currentLifecycle?.markNonStreamingResponse()
        } else {
            val delta = piece.content
            if (!delta.isNullOrEmpty()) synchronized(textLock) {
                val buffer = accumulated ?: StringBuilder(observed.orEmpty()).also { accumulated = it }
                buffer.append(delta)
                observed = null
            }
        }
        noteLifecycleChunk(
            piece.finishReason, piece.id, piece.contentLength,
            piece.promptTokens, piece.completionTokens, piece.totalTokens
        )
        if (!piece.finishReason.isNullOrBlank() || piece.whole) {
            typedFinish = piece.finishReason
            completedToolStream = documentReply.completed(typedFinish, piece.whole)
        }
        piece.toolCalls.forEach { toolCalls.accept(it.index, it.id, it.name, it.arguments) }
    }

    /** Starts a new request phase: no text or tool calls received yet. */
    private fun beginReceiving() {
        documentReply.reset()
        replaceText("")
        typedFinish = null
        completedToolStream = false
        toolCalls = StreamedToolCallAssembler()
    }

    /**
     * Runs the provider request [source] through [RequestRelay] with the
     * current request context (which the request hooks read), recording each
     * piece with [accept] as it arrives. The returned flow delivers the same
     * items, after they are recorded, and the request's failure.
     */
    fun <T> relay(source: kotlinx.coroutines.flow.Flow<T>, piece: (T) -> ReplyPiece): kotlinx.coroutines.flow.Flow<T> {
        requireScreenRequestOwner()
        beginReceiving()
        return requests.relay(
            source.onEach { accept(piece(it)) },
            state.requestContext.asContextElement(state.requestContext.get())
        ) { handedOff }
    }

    /** A completed (non-streaming) provider call, run and recorded like [relay]. */
    suspend fun <T> relayCall(call: suspend () -> T, piece: (T) -> ReplyPiece): T {
        requireScreenRequestOwner()
        beginReceiving()
        return requests.relayCall(
            { call().also { accept(piece(it)) } },
            state.requestContext.asContextElement(state.requestContext.get())
        ) { handedOff }
    }

    /**
     * Runs a chat provider request through [RequestRelay] with automatic
     * fallback to the next configured provider when the active provider is
     * unavailable before any output arrives. Because the retry loop runs
     * inside the reply's own request owner, detached background replies get
     * the exact same fallback behavior as open screens.
     */
    fun <T> relayWithProviderAutoSwitch(
        phase: String,
        requestedMaxOutput: Int?,
        initialRequest: ChatCompletionRequest? = null,
        source: (ChatCompletionRequest?) -> kotlinx.coroutines.flow.Flow<T>,
        piece: (T) -> ReplyPiece
    ): kotlinx.coroutines.flow.Flow<T> {
        requireScreenRequestOwner()
        beginReceiving()
        val initialContext = state.requestContext.get()
        val initialRoutingSnapshot = currentRoutingSnapshot()
        dispatchedConfiguredRoutingSignature = initialRoutingSnapshot?.configuredSignature
        val initialStickyJson = state.chatPreferences?.getPreferredStickyProvider().orEmpty()
        val retryable = kotlinx.coroutines.flow.flow {
            val triedFallbackProviders = HashSet<String>()
            var initialFailedProvider: String? = null
            var attemptContext = initialContext
            var attemptRequest = initialRequest
            var attemptRouting = initialRoutingSnapshot
            var completedTurnAttempt = false
            try {
                while (true) {
                    try {
                        kotlinx.coroutines.flow.flow {
                            state.generationRequestActive = true
                            try {
                                source(attemptRequest).collect { item ->
                                    accept(piece(item))
                                    emit(item)
                                }
                            } finally {
                                if (handedOff && !retired && !fence.isStale()) {
                                    state.generationRequestActive = false
                                }
                            }
                        }
                            .flowOn(state.requestContext.asContextElement(attemptContext))
                            .collect { item -> emit(item) }
                        completedTurnAttempt = true
                        break
                    } catch (e: Throwable) {
                        val switchResult = tryAutoSwitchProvider(
                            e,
                            phase,
                            requestedMaxOutput,
                            attemptContext,
                            attemptRequest,
                            attemptRouting,
                            triedFallbackProviders,
                            initialFailedProvider
                        ) ?: throw e
                        initialFailedProvider = switchResult.initialFailedProvider
                        attemptContext = switchResult.nextContext
                        attemptRequest = switchResult.nextRequest
                        attemptRouting = switchResult.nextRoutingSnapshot
                        beginReceiving()
                    }
                }
            } finally {
                if (initialFailedProvider != null &&
                    initialRoutingSnapshot?.effectiveRouting?.routingType == FavoriteModelObject.ROUTING_PREFERRED
                ) {
                    reconcilePreferredAutoSwitchOverride(
                        initialSnapshot = initialRoutingSnapshot,
                        initialStickyJson = initialStickyJson,
                        finalAttemptSnapshot = attemptRouting,
                        finalAttemptContext = attemptContext,
                        completed = completedTurnAttempt
                    )
                }
            }
        }
        return requests.relay(
            retryable,
            state.requestContext.asContextElement(initialContext)
        ) { handedOff }
    }

    /** Non-streaming counterpart to [relayWithProviderAutoSwitch]. */
    suspend fun <T> relayCallWithProviderAutoSwitch(
        phase: String,
        requestedMaxOutput: Int?,
        initialRequest: ChatCompletionRequest? = null,
        call: suspend (ChatCompletionRequest?) -> T,
        piece: (T) -> ReplyPiece
    ): T = relayWithProviderAutoSwitch(
        phase = phase,
        requestedMaxOutput = requestedMaxOutput,
        initialRequest = initialRequest,
        source = { req -> kotlinx.coroutines.flow.flow { emit(call(req)) } },
        piece = piece
    ).single()

    private data class RoutingRevisionSnapshot(
        val endpointId: String,
        val modelId: String,
        val effectiveRouting: FavoriteModelObject?,
        val storedOverride: String,
        val activeSlug: String,
        val configuredSignature: String
    )

    private data class AutoSwitchAttempt(
        val initialFailedProvider: String,
        val nextContext: GenerationRequestContext?,
        val nextRequest: ChatCompletionRequest?,
        val nextRoutingSnapshot: RoutingRevisionSnapshot?
    )

    private fun configuredRoutingSignature(
        endpointId: String,
        modelId: String,
        configured: FavoriteModelObject?,
        storedOverride: String
    ): String = buildString {
        append(endpointId).append('|').append(modelId).append('|')
        append(storedOverride).append('|')
        append(configured?.routingType.orEmpty()).append('|')
        append(configured?.selectedProvider.orEmpty()).append('|')
        append(configured?.allowFallbacks).append('|')
        append(configured?.providerOrder.orEmpty().joinToString(",")).append('|')
        append(configured?.ignoredProviders.orEmpty().joinToString(",")).append('|')
        append(configured?.autoSwitchProvider).append('|')
        append(configured?.retryPreferredEachTurn)
    }

    private fun currentRoutingSnapshot(): RoutingRevisionSnapshot? {
        val endpoint = state.endpoint ?: return null
        val chatPrefs = state.chatPreferences ?: return null
        val endpointId = endpoint.id
        val usedModel = host.model.ifBlank { chatPrefs.getModel().orEmpty() }
        if (!endpoint.isOpenRouterRouting() || endpointId.isBlank() || usedModel.isBlank()) {
            return null
        }
        val fav = org.teslasoft.assistant.preferences.FavoriteModelsPreferences.getPreferences(
            app, org.teslasoft.assistant.preferences.ModelPickerScope.CHAT
        ).getFavorite(usedModel, endpointId)
        val configured = org.teslasoft.assistant.preferences.ChatModelRouting.configured(
            app, chatPrefs, endpointId, usedModel
        )
        val effective = org.teslasoft.assistant.preferences.ChatModelRouting.effective(
            app, chatPrefs, endpointId, usedModel
        )
        val storedOverride = org.teslasoft.assistant.preferences.ChatModelRouting.storedOverride(chatPrefs)
        val activeSlug = org.teslasoft.assistant.providers.ChatProviderAutoSwitch.activeProviderSlug(effective, fav)
        val signature = configuredRoutingSignature(endpointId, usedModel, configured, storedOverride)
        return RoutingRevisionSnapshot(endpointId, usedModel, effective, storedOverride, activeSlug, signature)
    }

    @OptIn(com.aallam.openai.api.BetaOpenAI::class)
    private fun stripToolsFromRequest(
        original: ChatCompletionRequest,
        requestMessages: List<ChatMessage>
    ): ChatCompletionRequest = ChatCompletionRequest(
        model = original.model,
        messages = requestMessages,
        maxTokens = original.maxTokens,
        temperature = original.temperature,
        topP = original.topP,
        frequencyPenalty = original.frequencyPenalty,
        presencePenalty = original.presencePenalty,
        seed = original.seed,
        logitBias = original.logitBias,
        streamOptions = original.streamOptions
    )

    /**
     * Revalidate every private request augmentation (conversation recall,
     * saved memories, and document authorization) before dispatching a
     * fallback attempt to another provider.
     */
    private suspend fun revalidatePrivateContentForRetry(
        original: ChatCompletionRequest?
    ): ChatCompletionRequest? {
        var request = original ?: return null
        val contextWindow = state.endpoint?.takeIf { it.contextWindowModelId == request.model.id }?.contextWindowTokens

        val delivery = toolTurnRecallDelivery
        if (delivery?.prompt != null) {
            val history = host.conversationSnapshot().map { HashMap(it) }
            val stripped = LiveConversationRecall.withMessages(request, delivery.withoutRecall(request.messages))
            val valid = withContext(Dispatchers.IO) {
                LiveConversationRecall.validForSend(app, state.chatId, delivery, history) &&
                    LiveConversationRecall.fits(
                        stripped, delivery.prompt!!, contextWindow,
                        LiveConversationRecall.nativeDocuments(documentPdfs), context = app
                    )
            }
            if (!valid) {
                request = stripped
                toolTurnMemoryReferences = toolTurnMemoryReferences.filterNot {
                    it.source == org.teslasoft.assistant.preferences.memory.ActiveMemoryReference.SOURCE_CONVERSATION
                }
                toolTurnRecallDelivery = null
            }
        }

        val savedDelivery = toolTurnSavedMemoryDelivery
        if (savedDelivery != null && (savedDelivery.hasContent || savedDelivery.manualMemoryIds.isNotEmpty())) {
            val revalidation = try {
                withContext(Dispatchers.IO) { savedDelivery.revalidate(app) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (savedDelivery.manualMemoryIds.isNotEmpty()) {
                    org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.InvalidManual(
                        "A selected memory is no longer available."
                    )
                } else {
                    org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Updated(
                        null, emptyList(),
                        org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.EMPTY
                    )
                }
            }
            when (revalidation) {
                is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Unchanged -> Unit
                is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.Updated -> {
                    request = LiveConversationRecall.withMessages(
                        request, savedDelivery.applyTo(request.messages, revalidation)
                    )
                    toolTurnMemoryReferences = org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery
                        .replaceMemoryReferences(toolTurnMemoryReferences, revalidation.memoryReferences)
                    toolTurnSavedMemoryDelivery = revalidation.delivery.takeIf {
                        it.hasContent || it.manualMemoryIds.isNotEmpty()
                    }
                    val activeRecall = toolTurnRecallDelivery
                    if (activeRecall?.prompt != null) {
                        val stripped = LiveConversationRecall.withMessages(
                            request, activeRecall.withoutRecall(request.messages)
                        )
                        val recallFits = withContext(Dispatchers.IO) {
                            LiveConversationRecall.fits(
                                stripped, activeRecall.prompt!!, contextWindow,
                                LiveConversationRecall.nativeDocuments(documentPdfs), context = app
                            )
                        }
                        if (!recallFits) {
                            request = stripped
                            toolTurnMemoryReferences = toolTurnMemoryReferences.filterNot {
                                it.source == org.teslasoft.assistant.preferences.memory.ActiveMemoryReference.SOURCE_CONVERSATION
                            }
                            toolTurnRecallDelivery = null
                        }
                    }
                }
                is org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery.Revalidation.InvalidManual -> {
                    toolTurnSavedMemoryDelivery = null
                    throw IllegalStateException(revalidation.reason)
                }
            }
        }

        val authorization = documentTurn
        if (authorization != null) {
            val stillValid = state.chatPreferences?.getChatExperimentalMode() == false &&
                withContext(Dispatchers.IO) { authorization.valid(app, state.chatId) }
            if (!stillValid) {
                request = stripToolsFromRequest(request, authorization.withoutMetadata(request.messages))
                clearDocuments()
                requestCarriedTools = false
                toolTurnRequest = request
            } else {
                documentRequest = request
                toolTurnRequest = stripToolsFromRequest(request, authorization.withoutMetadata(request.messages))
            }
        } else {
            toolTurnRequest = request
        }
        return request
    }

    private suspend fun tryAutoSwitchProvider(
        error: Throwable,
        phase: String,
        requestedMaxOutput: Int?,
        currentContext: GenerationRequestContext?,
        currentRequest: ChatCompletionRequest?,
        dispatchedRouting: RoutingRevisionSnapshot?,
        triedFallbackProviders: MutableSet<String>,
        initialFailedProvider: String?
    ): AutoSwitchAttempt? {
        if (error is CancellationException || userStopped || retired || ended || fence.isStale()) return null
        if (text.isNotEmpty() || toolCalls.assembled().isNotEmpty() || documentExchangeStarted) return null
        if (!org.teslasoft.assistant.providers.ChatProviderAutoSwitch.isProviderUnavailableError(error)) return null
        val attemptDispatched = dispatchedRouting ?: return null

        return withContext(Dispatchers.Main) {
            if (userStopped || retired || ended || fence.isStale()) return@withContext null
            if (text.isNotEmpty() || toolCalls.assembled().isNotEmpty() || documentExchangeStarted) return@withContext null
            val endpoint = state.endpoint ?: return@withContext null
            val chatPrefs = state.chatPreferences ?: return@withContext null
            val endpointId = endpoint.id
            val usedModel = host.model.ifBlank { chatPrefs.getModel().orEmpty() }
            if (!endpoint.isOpenRouterRouting() ||
                endpointId != attemptDispatched.endpointId ||
                usedModel != attemptDispatched.modelId
            ) {
                return@withContext null
            }

            fun routingStillMatchesDispatched(): Boolean {
                val now = currentRoutingSnapshot() ?: return false
                return now.endpointId == attemptDispatched.endpointId &&
                    now.modelId == attemptDispatched.modelId &&
                    now.storedOverride == attemptDispatched.storedOverride &&
                    now.configuredSignature == attemptDispatched.configuredSignature &&
                    now.activeSlug.equals(attemptDispatched.activeSlug, ignoreCase = true)
            }
            if (!routingStillMatchesDispatched()) return@withContext null

            val fav = org.teslasoft.assistant.preferences.FavoriteModelsPreferences.getPreferences(
                app, org.teslasoft.assistant.preferences.ModelPickerScope.CHAT
            ).getFavorite(usedModel, endpointId)
            val routingSource = fav ?: attemptDispatched.effectiveRouting?.copy()?.apply {
                if (favoriteProviders.isEmpty()) {
                    favoriteProviders = org.teslasoft.assistant.preferences.ChatModelRouting
                        .favoriteProviders(app, endpointId, usedModel)
                }
            }
            val switchPlan = org.teslasoft.assistant.providers.ChatProviderAutoSwitch.resolveSwitch(
                routingSource, attemptDispatched.effectiveRouting, triedFallbackProviders
            ) ?: return@withContext null

            // Revalidate private request content (recall, saved memories, documents)
            // before committing a fallback switch or dispatching to another provider.
            val nextRequest = revalidatePrivateContentForRetry(currentRequest)

            finalizeLifecycleTerminal(
                ResponseLifecycle.Outcome.INCOMPLETE, "missing", true,
                ResponseLifecycle.Termination.PROVIDER_ERROR, error.message
            )

            // Re-verify revision and cancellation after the suspension points above so
            // a concurrent routing edit or stop/retire is never overwritten.
            if (userStopped || retired || ended || fence.isStale()) return@withContext null
            if (!routingStillMatchesDispatched()) return@withContext null

            val firstFailed = initialFailedProvider ?: switchPlan.failedProvider
            triedFallbackProviders.add(switchPlan.failedProvider.lowercase())
            triedFallbackProviders.add(switchPlan.nextProvider.lowercase())

            // Apply strictly as a chat-scoped override so the favorite's primary
            // provider is never mutated and a new chat resets to the primary.
            org.teslasoft.assistant.preferences.ChatModelRouting.use(chatPrefs, switchPlan.nextRouting)
            org.teslasoft.assistant.providers.ChatProviderAutoSwitch.saveNotice(
                chatPrefs,
                org.teslasoft.assistant.providers.ChatProviderAutoSwitch.FallbackNotice(
                    failedProvider = firstFailed,
                    activeProvider = switchPlan.nextProvider,
                    modelId = usedModel,
                    endpointId = endpointId
                )
            )
            startLifecycle(phase, requestedMaxOutput, document = false, allowDetached = true)
            dispatched = true
            val nextContext = currentContext?.copy(
                usageAttempt = state.currentUsageAttempt,
                lifecycle = state.currentLifecycle,
                pricingCatalog = pricingCatalog,
                pricingCatalogEndpointFingerprint = pricingCatalogEndpointFingerprint
            )
            val nextRoutingSnapshot = currentRoutingSnapshot()
            host.providerAutoSwitched(switchPlan.failedProvider, switchPlan.nextProvider)
            screenObserver?.providerAutoSwitched(switchPlan.failedProvider, switchPlan.nextProvider)
            AutoSwitchAttempt(firstFailed, nextContext, nextRequest, nextRoutingSnapshot)
        }
    }

    private suspend fun reconcilePreferredAutoSwitchOverride(
        initialSnapshot: RoutingRevisionSnapshot,
        initialStickyJson: String,
        finalAttemptSnapshot: RoutingRevisionSnapshot?,
        finalAttemptContext: GenerationRequestContext?,
        completed: Boolean
    ) {
        val attemptSnapshot = finalAttemptSnapshot ?: return
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) {
            if (retired || org.teslasoft.assistant.preferences.backup.portable.PortableRestoreProcessGate.blocksCurrentProcess(app)) {
                return@withContext
            }
            val endpoint = state.endpoint?.takeIf { it.isOpenRouterRouting() } ?: return@withContext
            val chatPrefs = state.chatPreferences ?: return@withContext
            val usedModel = host.model.ifBlank { chatPrefs.getModel().orEmpty() }
            if (endpoint.id != initialSnapshot.endpointId || usedModel != initialSnapshot.modelId) {
                return@withContext
            }

            val fellBackToAutomatic =
                attemptSnapshot.effectiveRouting?.routingType == FavoriteModelObject.ROUTING_AUTOMATIC
            // Capture the response-reported serving provider BEFORE finalizing reconciliation
            // (finalizeLifecycleSuccess runs after relayWithProviderAutoSwitch returns).
            val observedAutomaticProvider = if (completed && !fence.isStale() && fellBackToAutomatic) {
                lastCompletedObservedProvider
                    ?: (finalAttemptContext?.usageAttempt ?: state.currentUsageAttempt)
                        ?.snapshot()?.observedResponseProvider
            } else {
                null
            }

            synchronized(org.teslasoft.assistant.preferences.ChatPreferences.CHAT_LIST_LOCK) {
                // Re-verify chat lifecycle and revision after any suspension above so a deleted
                // chat is never recreated and a newer concurrent routing edit is never overwritten.
                if (retired || org.teslasoft.assistant.preferences.backup.portable.PortableRestoreProcessGate.blocksCurrentProcess(app)) {
                    return@synchronized
                }
                if (attemptSnapshot.storedOverride.isBlank()) return@synchronized
                if (org.teslasoft.assistant.preferences.ChatModelRouting.storedOverride(chatPrefs) != attemptSnapshot.storedOverride) {
                    return@synchronized
                }

                // Message deletion retires the turn fence while keeping the chat alive:
                // restore the pre-turn routing override cleanly and do not record sticky state.
                if (fence.isStale()) {
                    org.teslasoft.assistant.preferences.ChatModelRouting.restoreOverride(chatPrefs, initialSnapshot.storedOverride)
                    chatPrefs.setPreferredStickyProvider(initialStickyJson)
                    if (initialStickyJson.isBlank() || fellBackToAutomatic) {
                        org.teslasoft.assistant.providers.ChatProviderAutoSwitch.clearNotice(chatPrefs)
                    }
                    return@synchronized
                }

                if (chatPrefs.getApiEndpointId() != endpoint.id || chatPrefs.getModel() != usedModel) {
                    return@synchronized
                }

                org.teslasoft.assistant.preferences.ChatModelRouting.restoreOverride(chatPrefs, initialSnapshot.storedOverride)
                val configured = org.teslasoft.assistant.preferences.ChatModelRouting.configured(
                    app, chatPrefs, endpoint.id, usedModel
                )
                val currentSignature = configuredRoutingSignature(
                    endpoint.id, usedModel, configured, initialSnapshot.storedOverride
                )
                if (currentSignature != initialSnapshot.configuredSignature) {
                    // User edited this model's routing while the turn was in flight; do not overwrite it with stale sticky state.
                    org.teslasoft.assistant.providers.ChatProviderAutoSwitch.clearNotice(chatPrefs)
                    return@synchronized
                }
                val retryEachTurn = configured?.retryPreferredEachTurn == true
                if (completed) {
                    if (retryEachTurn) {
                        org.teslasoft.assistant.providers.PreferredStickyProvider.clear(chatPrefs)
                        org.teslasoft.assistant.providers.ChatProviderAutoSwitch.clearNotice(chatPrefs)
                    } else if (fellBackToAutomatic) {
                        if (!observedAutomaticProvider.isNullOrBlank()) {
                            val names = org.teslasoft.assistant.providers.RecentOnlyProvidersStore.get(app).exportNames()
                            org.teslasoft.assistant.providers.PreferredStickyProvider.recordWorkingProvider(
                                chatPreferences = chatPrefs,
                                endpointId = endpoint.id,
                                modelId = usedModel,
                                routing = configured,
                                reportedProvider = observedAutomaticProvider,
                                knownDisplayNames = names
                            )
                        } else {
                            // Keep Automatic fallback active for this chat when no specific serving provider was reported.
                            org.teslasoft.assistant.preferences.ChatModelRouting.restoreOverride(
                                chatPrefs, attemptSnapshot.storedOverride
                            )
                        }
                    } else {
                        val names = org.teslasoft.assistant.providers.RecentOnlyProvidersStore.get(app).exportNames()
                        org.teslasoft.assistant.providers.PreferredStickyProvider.recordWorkingProvider(
                            chatPreferences = chatPrefs,
                            endpointId = endpoint.id,
                            modelId = usedModel,
                            routing = configured,
                            reportedProvider = attemptSnapshot.activeSlug,
                            knownDisplayNames = names
                        )
                    }
                } else {
                    chatPrefs.setPreferredStickyProvider(initialStickyJson)
                    if (retryEachTurn || fellBackToAutomatic || initialStickyJson.isBlank()) {
                        org.teslasoft.assistant.providers.ChatProviderAutoSwitch.clearNotice(chatPrefs)
                    }
                }
            }
        }
    }

    private fun requireScreenRequestOwner() {
        if (handedOff || ended || retired || fence.isStale())
            throw CancellationException("This reply no longer accepts requests from its original screen")
    }

    /** One reply's usage and lifecycle state, taken off the screen's fields. */
    internal class ClaimedTerminal(
        val attempt: ProviderUsageAttempt?,
        val pricing: Deferred<TokenPricingCatalog>?,
        val pendingPricing: Deferred<TokenPricingCatalog>?,
        val lifecycle: ResponseLifecycleRecorder?,
        /** A completed request whose usage was not recorded yet (deletion only). */
        val completed: ProviderUsageSnapshot? = null,
        val completedFingerprint: String? = null,
        val completedAtElapsedMs: AtomicLong? = null,
        val completedRows: List<Map<String, Any>>? = null,
        val completedServiceTier: org.teslasoft.assistant.providers.ServiceTier =
            org.teslasoft.assistant.providers.ServiceTier.STANDARD
    )

    /** Begin recording one generation request when Response Lifecycle logging is
     *  on. A still-pending recorder (e.g. the §8 first attempt that is about to
     *  be retried) is closed first so its record is never dropped. */
    internal suspend fun startLifecycle(
        phase: String,
        requestedMaxOutput: Int?,
        document: Boolean = false,
        allowDetached: Boolean = false
    ) {
        // A reply retired by a message deletion never starts another request
        // phase, even if a setup step swallowed its cancellation.
        if (fence.isStale()) throw CancellationException("Retired by message deletion")
        if (!document && !allowDetached) {
            requireScreenRequestOwner()
            dispatched = false
        }
        org.teslasoft.assistant.preferences.ChatHistoryWriteOrder.shared.awaitSaved(state.chatId)
        if (!document && !allowDetached) requireScreenRequestOwner()
        else if (document && !documentActive()) throw CancellationException("Document reply ended")
        else if (allowDetached && (retired || userStopped || ended || fence.isStale())) {
            throw CancellationException("Reply ended")
        }
        if (fence.isStale()) throw CancellationException("Retired by message deletion")
        state.currentLifecycle?.let {
            if (!it.finalized) finalizeLifecycleTerminal(
                ResponseLifecycle.Outcome.INCOMPLETE, "missing", true,
                ResponseLifecycle.Termination.STREAM_CLOSED, "superseded by a new request"
            )
        }
        // Reset for THIS request (after any superseded entry above is written
        // with its own result), so the send hook's actual outcome is recorded
        // fresh and a hook that never runs never reports a stale attachment.
        state.lastRoutingAttachment = null
        state.lastReasoningAttachment = null
        state.lastReasoningInbound = null
        lastCompletedObservedProvider = null
        if (!allowDetached) {
            dispatchedConfiguredRoutingSignature = currentRoutingSnapshot()?.configuredSignature
        }
        // Reset the dispatch boundary for THIS attempt regardless of whether
        // lifecycle logging is on, because the Provider Failure Log gate also
        // depends on it.
        val usedModel = host.model.ifBlank { state.chatPreferences?.getModel().orEmpty() }
        state.currentUsageAttempt = ProviderUsageAttempt(
            requestedModel = usedModel,
            fallbackProvider = fallbackServingProvider(),
            apiEndpoint = state.endpoint?.host.orEmpty()
        )
        val pricingEndpoint = state.endpoint
        pricingCatalogEndpointFingerprint = hooks.promptCachingEndpointFingerprint(pricingEndpoint)
        val pricingCompletedAtElapsedMs = AtomicLong(-1L)
        pricingCatalogCompletedAtElapsedMs = pricingCompletedAtElapsedMs
        val pricingServiceTier = hooks.effectiveServiceTier(usedModel)
        pricingCatalogServiceTier = pricingServiceTier
        pricingCatalog = scope.async(Dispatchers.IO) {
            TokenPricingCatalogClient.load(pricingEndpoint, usedModel, pricingServiceTier).also {
                pricingCompletedAtElapsedMs.set(android.os.SystemClock.elapsedRealtime())
            }
        }
        if (state.chatPreferences?.getResponseLifecycleLogging() != true) {
            state.currentLifecycle = null
            return
        }
        val endpoint = state.endpoint
        val apiProvider = endpoint?.provider?.trim()?.ifBlank { null }
            ?: endpoint?.label?.trim()?.ifBlank { null }
            ?: endpoint?.host?.trim().orEmpty()
        state.currentLifecycle = ResponseLifecycleRecorder(
            turnId = host.lifecycleTurnId(),
            phase = phase,
            apiProvider = apiProvider,
            apiEndpoint = endpoint?.host ?: "",
            model = host.model,
            requestedMaxOutput = requestedMaxOutput,
            startUptimeMs = android.os.SystemClock.uptimeMillis()
        )
    }

    internal fun noteLifecycleChunk(
        finishReason: String?, id: String?, contentLength: Int,
        promptTokens: Int?, completionTokens: Int?, totalTokens: Int?
    ) {
        val boundContext = state.requestContext.get()
        val attempt = boundContext?.usageAttempt ?: state.currentUsageAttempt
        attempt?.noteTypedUsage(promptTokens, completionTokens, totalTokens)
        attempt?.noteTypedChunk(finishReason, id, contentLength)
        (boundContext?.lifecycle ?: state.currentLifecycle)?.takeUnless { it.finalized }?.noteChunk(
            finishReason, id, contentLength, promptTokens, completionTokens, totalTokens
        )

        // This gate is always active, independent of the optional Response
        // Lifecycle toggle. The thrown exception carries the exact request
        // owner; its raw SSE observer may finish a few scheduling ticks later,
        // and the catch path awaits that same object's evidence.
        val terminal = finishReason?.trim()?.lowercase()
        if (terminal in setOf("error", "content_filter", "safety", "prohibited_content")) {
            throw org.teslasoft.assistant.preferences.ProviderStreamTerminalException(
                attempt = attempt,
                providerFinishReason = terminal ?: "error"
            )
        }
    }

    /** Finalize a response that ended on its own. Streaming uses the finish
     *  reason/terminal evidence matrix; a successful completed-response call
     *  has provider-completion evidence from the client return itself. */
    internal suspend fun finalizeLifecycleSuccess(): ProviderDiagnosticSnapshot? {
        val usageAttempt = state.currentUsageAttempt
        val providerDiagnostics = usageAttempt?.diagnosticSnapshot()
        // An adapter may omit the final reason from the typed chunks. Accept
        // explicit completion evidence only from this same provider request.
        if (documentTurn != null && toolCalls.hasAnyFragments()) {
            val raw = providerDiagnostics?.finishReason?.takeIf { it.isNotBlank() }
            if (raw != null && (typedFinish.isNullOrBlank() ||
                    raw.lowercase() in setOf("length", "content_filter", "error", "safety", "prohibited_content"))) {
                completedToolStream = documentReply.completed(raw, false)
            }
        }
        usageAttempt?.let {
            val snap = it.snapshot()
            pendingUsageSnapshot = snap
            lastCompletedObservedProvider = snap.observedResponseProvider
            pendingPricingCatalog = pricingCatalog
            pendingPricingCatalogEndpointFingerprint =
                pricingCatalogEndpointFingerprint
            pendingPricingCatalogCompletedAtElapsedMs =
                pricingCatalogCompletedAtElapsedMs
            pendingPricingCatalogServiceTier = pricingCatalogServiceTier
        }
        state.currentUsageAttempt = null
        pricingCatalog = null
        pricingCatalogEndpointFingerprint = null
        pricingCatalogCompletedAtElapsedMs = null
        pricingCatalogServiceTier = org.teslasoft.assistant.providers.ServiceTier.STANDARD
        val r = state.currentLifecycle ?: return providerDiagnostics
        if (r.finalized) return providerDiagnostics
        val n = if (r.nonStreamingResponse) {
            ResponseLifecycle.classifyNonStreamingCompletion(r.lastFinishReason, r.receivedCharacters)
        } else {
            ResponseLifecycle.classifyNormalCompletion(r.lastFinishReason, r.receivedCharacters)
        }
        writeLifecycle(r, n.outcome, n.finishReasonDisplay, n.streamClosed, n.termination, null)
        return providerDiagnostics
    }

    /** Finalize a response cut short by an error, a user stop, or an app cancel —
     *  the terminal values are decided by the caller from what it caught. */
    internal suspend fun finalizeLifecycleTerminal(
        outcome: ResponseLifecycle.Outcome, finishReasonDisplay: String,
        streamClosed: Boolean, termination: ResponseLifecycle.Termination, errorText: String?,
        /** The turn ends here: a completed request whose usage was not
         *  recorded yet is recorded now instead of being dropped. */
        keepCompletedUsage: Boolean = false
    ) {
        // A message deletion that retired this reply finalized it already.
        if (fence.isStale()) return
        val carrier = host.usageCarrier()
        val attached = completeClaimedTerminal(
            claimTerminalState(keepCompletedUsage), carrier,
            outcome, finishReasonDisplay, streamClosed, termination, errorText
        )
        // Retired by a message deletion while the record was being completed:
        // this reply's own save is skipped, so save the usage it added.
        if (attached && fence.isStale() && host.containsRow(carrier)) host.saveInBackground()
    }

    /**
     * Takes the running reply's usage and lifecycle state before anything can
     * wait, so a reply started while this one finishes keeps its own state.
     */
    internal fun claimTerminalState(keepCompletedUsage: Boolean = false): ClaimedTerminal {
        val completed = if (keepCompletedUsage) pendingUsageSnapshot else null
        val claimed = ClaimedTerminal(
            state.currentUsageAttempt, pricingCatalog,
            pendingPricingCatalog, state.currentLifecycle,
            completed = completed,
            completedFingerprint = if (completed != null) pendingPricingCatalogEndpointFingerprint else null,
            completedAtElapsedMs = if (completed != null) pendingPricingCatalogCompletedAtElapsedMs else null,
            completedRows = if (completed != null && !completed.counts.hasAnyValue()) host.conversationSnapshot().map { HashMap(it) } else null,
            completedServiceTier = if (completed != null) pendingPricingCatalogServiceTier else org.teslasoft.assistant.providers.ServiceTier.STANDARD
        )
        state.currentUsageAttempt = null
        pricingCatalog = null
        pricingCatalogEndpointFingerprint = null
        pricingCatalogCompletedAtElapsedMs = null
        pricingCatalogServiceTier = org.teslasoft.assistant.providers.ServiceTier.STANDARD
        pendingUsageSnapshot = null
        pendingPricingCatalog = null
        pendingPricingCatalogEndpointFingerprint = null
        pendingPricingCatalogCompletedAtElapsedMs = null
        pendingPricingCatalogServiceTier = org.teslasoft.assistant.providers.ServiceTier.STANDARD
        state.currentLifecycle = null
        return claimed
    }

    /**
     * Records the claimed reply's usage on [carrier] and writes its lifecycle
     * entry. A carrier deleted meanwhile still has its usage added to the
     * chat's usage log (attachUsageRecords writes the log first).
     */
    internal suspend fun completeClaimedTerminal(
        claimed: ClaimedTerminal,
        carrier: HashMap<String, Any>?,
        outcome: ResponseLifecycle.Outcome, finishReasonDisplay: String,
        streamClosed: Boolean, termination: ResponseLifecycle.Termination, errorText: String?
    ): Boolean = org.teslasoft.assistant.ui.chat.ReplyUsageCompletion.finish {
        val records = run {
            // A completed request the deletion caught before its usage was
            // recorded keeps its own price wait (it owns pendingPricing then).
            val completedRecord = claimed.completed?.let {
                completeUsageRecordFrom(
                    it, claimed.pendingPricing, claimed.completedFingerprint,
                    claimed.completedAtElapsedMs, claimed.completedRows,
                    updateCachingEvidence = false,
                    pricingServiceTier = claimed.completedServiceTier
                )
            }
            listOfNotNull(completedRecord, completeTerminalUsageRecord(claimed.attempt, claimed.pricing))
        }
        claimed.pricing?.cancel()
        claimed.pendingPricing?.cancel()
        var attached = false
        if (records.isNotEmpty()) {
            carrier?.let {
                attachUsageRecords(it, records, it["isBot"] == true)
                mirrorUsageRecordsToCanonicalVariant(it)
                attached = true
                // The append can fail even when the row survives. Retain the
                // receipt independently of both the cancelled caller and disk.
                keepUsageOfDeletedRows(listOf(HashMap(it)))
            }
        }
        val r = claimed.lifecycle
        if (r != null && !r.finalized) {
            writeLifecycle(r, outcome, finishReasonDisplay, streamClosed, termination, errorText)
        }
        attached
    }

    /** A reply with versions is totalled from its version list, and its
     * top-level fields mirror the canonical version. A record added to the
     * top level must therefore also be written into that version, or it would
     * be left out of the totals and lost when another version is shown. */
    internal fun mirrorUsageRecordsToCanonicalVariant(message: HashMap<String, Any>) {
        val variants = ChatAdapter.parseVariants(message[ChatAdapter.KEY_VARIANTS]?.toString())
        if (variants.isEmpty()) return
        val canonical = (message[ChatAdapter.KEY_CANONICAL_VARIANT]?.toString()?.toIntOrNull()
            ?: variants.lastIndex).coerceIn(0, variants.lastIndex)
        val records = message[ChatAdapter.KEY_TOKEN_USAGE_RECORDS]?.toString() ?: return
        variants[canonical][ChatAdapter.KEY_TOKEN_USAGE_RECORDS] = records
        message[ChatAdapter.KEY_VARIANTS] = ChatAdapter.variantsToJson(variants)
    }

    /** A stopped or failed request counts only when the serving API actually
     * returned usage or charged-cost evidence. Never estimate an interrupted
     * request, but never discard a charge merely because no final reply is
     * visible in chat. */
    internal suspend fun completeTerminalUsageRecord(
        attempt: ProviderUsageAttempt?,
        pricingDeferred: Deferred<TokenPricingCatalog>?
    ): TurnUsageRecord? {
        val snapshot = attempt?.snapshot() ?: return null
        if (!snapshot.counts.hasAnyValue() && !snapshot.providerCost.hasAnyValue()) return null
        val catalog = org.teslasoft.assistant.ui.chat.ReplyUsageCompletion.awaitPricing(pricingDeferred, 500L)
        val pricing = catalog
            ?.takeIf { it.model.equals(snapshot.model, ignoreCase = true) }
            ?.pricingFor(snapshot.provider)
            ?: TokenPricingSnapshot()
        return TokenUsageAccounting.createRecord(
            model = snapshot.model,
            provider = snapshot.provider,
            apiEndpoint = snapshot.apiEndpoint,
            counts = snapshot.counts.withDerivedTotal(),
            source = org.teslasoft.assistant.usage.TokenCountSource.PROVIDER_REPORTED,
            pricing = pricing,
            providerCost = snapshot.providerCost
        ).copy(requestId = snapshot.attemptId)
    }

    /** Surface non-fatal provider warnings without contaminating model text. */
    internal fun applyProviderWarnings(snapshot: ProviderDiagnosticSnapshot?) {
        val warnings = snapshot?.warningMessages.orEmpty()
        if (warnings.isEmpty()) return
        val row = host.lastRow() ?: return
        if (row["isBot"] != true) return
        val exact = warnings.joinToString("\n")
        row[MessageCompletionState.KEY_PROVIDER_WARNING_TEXT] = exact
        try {
            val body = StringBuilder("Non-fatal provider warning\n")
            appendProviderEvidence(body, snapshot)
            org.teslasoft.assistant.preferences.Logger.log(
                app, "crash", "GenWarning", "warning", body.toString()
            )
        } catch (_: Throwable) { /* diagnostics must not alter generation */ }
    }

    /** Request intent only; never substituted for the response-derived server. */
    internal fun requestedRoutedProviderForDiagnostics(modelId: String): String? {
        if (state.endpoint?.isOpenRouterRouting() != true) return null
        return org.teslasoft.assistant.util.GenerationLogEntries.requestedRoutedProvider(hooks.favorite(modelId))
    }

    /** Rich technical facts shared by Error Log errors and warnings. */
    internal fun appendProviderEvidence(
        out: StringBuilder,
        snapshot: ProviderDiagnosticSnapshot?
    ) {
        org.teslasoft.assistant.util.GenerationLogEntries.appendProviderEvidence(
            out, snapshot,
            state.endpoint?.label?.trim()?.ifBlank { null } ?: state.endpoint?.host?.trim()?.ifBlank { null },
            requestedRoutedProviderForDiagnostics(host.model)
        )
    }

    internal suspend fun writeLifecycle(
        r: ResponseLifecycleRecorder, outcome: ResponseLifecycle.Outcome,
        finishReasonDisplay: String, streamClosed: Boolean,
        termination: ResponseLifecycle.Termination, errorText: String?
    ) {
        r.markFinalized()
        val durationMs = android.os.SystemClock.uptimeMillis() - r.startUptimeMs
        // The response observer usually records the provider from the first SSE
        // chunk. This bounded wait only closes a scheduling race on extremely
        // short replies, and applies solely while this opt-in log is active.
        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
            r.awaitProviderObservation(250L)
            // Let this turn's reasoning observation finish draining so the entry
            // can report inbound reasoning evidence, not just outbound intent.
            // Bounded so a stalled observer never hangs finalization; skipped
            // when no reasoning observation ran.
            if (state.reasoningObservationActive) {
                kotlinx.coroutines.withTimeoutOrNull(250L) {
                    turnReasoningObserved?.await()
                }
            }
        }
        val body = ResponseLifecycle.format(
            turnId = r.turnId, phase = r.phase, apiProvider = r.apiProvider,
            apiEndpoint = r.apiEndpoint, actualModelProvider = r.actualModelProvider,
            model = r.model,
            outcome = outcome, finishReasonDisplay = finishReasonDisplay,
            streamClosed = streamClosed, termination = termination,
            requestedMaxOutput = r.requestedMaxOutput, promptTokens = r.promptTokens,
            completionTokens = r.completionTokens, totalTokens = r.totalTokens,
            receivedCharacters = r.receivedCharacters, durationMs = durationMs,
            generationId = r.generationId, errorText = errorText,
            attemptId = r.attemptId
        ) + hooks.providerRoutingLogLine(r.model) + hooks.reasoningLogLine()
        if (state.currentLifecycle === r) state.currentLifecycle = null
        org.teslasoft.assistant.preferences.Logger.logResponseLifecycleAsync(app, body)
    }

    /**
     * Completes and attaches usage that [take] removes from the screen's
     * pending state, without letting a cancellation drop it half-way. A
     * carrier deleted meanwhile still has the usage kept in the usage log;
     * a reply retired by a message deletion then stops here.
     */
    internal suspend fun recordTakenUsageSafely(
        carrier: HashMap<String, Any>,
        mirrorCompactMetadata: Boolean = true,
        take: suspend () -> List<TurnUsageRecord>
    ) {
        org.teslasoft.assistant.ui.chat.ReplyUsageCompletion.finish {
            val records = take()
            attachUsageRecords(carrier, records, mirrorCompactMetadata)
            if (records.isNotEmpty()) {
                mirrorUsageRecordsToCanonicalVariant(carrier)
                if (fence.isStale() || !host.containsRow(carrier))
                    keepUsageOfDeletedRows(listOf(HashMap(carrier)))
                // Deletion already saved its earlier snapshot, and the stale
                // completion will not reach its normal save below.
                if (fence.isStale() && host.containsRow(carrier)) host.saveInBackground()
            }
        }
        if (fence.isStale()) throw CancellationException("Retired by message deletion")
    }

    /** Attach only completed requests. Usage-only tool calls use the initiating
     * user message as a durable carrier; visible completions use their assistant
     * message and may mirror compact display metadata. */
    internal suspend fun attachUsageRecords(
        message: HashMap<String, Any>,
        newRecords: List<TurnUsageRecord>,
        mirrorCompactMetadata: Boolean = true
    ) {
        if (newRecords.isEmpty()) return
        // The chat's usage log is the lasting account: deleting or
        // regenerating this message later never removes what was spent.
        appendUsageLog(
            UsageCategory.CHAT,
            org.teslasoft.assistant.preferences.MessageIdentity.idOf(message),
            newRecords
        )
        val records = TokenUsageAccounting.decodeRecords(
            message[ChatAdapter.KEY_TOKEN_USAGE_RECORDS]?.toString()
        ) + newRecords
        message[ChatAdapter.KEY_TOKEN_USAGE_RECORDS] =
            TokenUsageAccounting.encodeRecords(records)
        if (!mirrorCompactMetadata) return
        // Mirror the final completed request's response-reported attribution
        // into the compact metadata. Unknown remains absent.
        records.last().model.takeIf { it != TokenUsageAccounting.MODEL_NOT_REPORTED }
            ?.let { message[ChatAdapter.KEY_MESSAGE_MODEL] = it }
        records.last().provider.takeIf { it != TokenUsageAccounting.PROVIDER_NOT_REPORTED }
            ?.let { message[ChatAdapter.KEY_MESSAGE_PROVIDER] = it }
        // Provider request accounting stays in tokenUsageRecords. The message
        // UI estimates only this bubble's visible text and must not mirror a
        // whole-request or provider-output count into responseTokens.
        message.remove(ChatAdapter.KEY_MESSAGE_TOKENS)
    }

    /** Adds requests to this chat's usage log. Seeding first also repairs any
     * older message-backed request that a previous append failed to persist. */
    internal suspend fun appendUsageLog(
        category: UsageCategory,
        messageId: String?,
        records: List<TurnUsageRecord>,
        function: UsageFunction? = null
    ) {
        val prefs = state.chatPreferences ?: return
        if (records.isEmpty() || host.storageUnavailable || retired) return
        val snapshot = host.conversationSnapshot().map { HashMap(it) }
        withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
            synchronized(org.teslasoft.assistant.preferences.ChatPreferences.CHAT_LIST_LOCK) {
                if (retired || ReplyRunRegistry.isDeleted(state.chatId) ||
                    org.teslasoft.assistant.preferences.backup.portable.PortableRestoreProcessGate.blocksCurrentProcess(app)) return@withContext
                UsageLogStore.seed(prefs, snapshot)
                UsageLogStore.append(
                    prefs,
                    records.map { UsageLog.entry(category, messageId?.ifBlank { null }, it, function = function) }
                )
            }
        }
    }

    internal suspend fun completePendingUsageRecord(): TurnUsageRecord? {
        val snapshot = pendingUsageSnapshot ?: return null
        pendingUsageSnapshot = null
        val pricingDeferred = pendingPricingCatalog
        pendingPricingCatalog = null
        val pricingEndpointFingerprint = pendingPricingCatalogEndpointFingerprint
        pendingPricingCatalogEndpointFingerprint = null
        val pricingCompletedAtElapsedMs = pendingPricingCatalogCompletedAtElapsedMs
        pendingPricingCatalogCompletedAtElapsedMs = null
        val pricingServiceTier = pendingPricingCatalogServiceTier
        pendingPricingCatalogServiceTier = org.teslasoft.assistant.providers.ServiceTier.STANDARD
        val messageSnapshot = if (snapshot.counts.hasAnyValue()) null else host.conversationSnapshot().map { HashMap(it) }
        return completeUsageRecordFrom(
            snapshot, pricingDeferred, pricingEndpointFingerprint, pricingCompletedAtElapsedMs, messageSnapshot,
            pricingServiceTier = pricingServiceTier
        )
    }

    /** A completed request's usage record from its saved snapshot. Rows are
     *  needed only to estimate counts the provider did not report. */
    internal suspend fun completeUsageRecordFrom(
        snapshot: ProviderUsageSnapshot,
        pricingDeferred: Deferred<TokenPricingCatalog>?,
        pricingEndpointFingerprint: String?,
        pricingCompletedAtElapsedMs: AtomicLong?,
        messageSnapshot: List<Map<String, Any>>?,
        updateCachingEvidence: Boolean = true,
        pricingServiceTier: org.teslasoft.assistant.providers.ServiceTier =
            org.teslasoft.assistant.providers.ServiceTier.STANDARD
    ): TurnUsageRecord {
        val pricingEndpoint = org.teslasoft.assistant.ui.chat.ReplyUsageCompletion.pricingEndpoint(
            state.endpoint?.takeIf {
                pricingEndpointFingerprint == null || hooks.promptCachingEndpointFingerprint(it) == pricingEndpointFingerprint
            }, snapshot.apiEndpoint
        )
        val estimate = if (snapshot.counts.hasAnyValue() || messageSnapshot == null) {
            null
        } else {
            withContext(Dispatchers.Default) { estimateLastAssistantUsageCl100k(messageSnapshot) }
        }
        val (counts, source) = TokenUsageAccounting.chooseCounts(snapshot.counts) {
            estimate ?: TokenCounts(null, null, null)
        }
        var catalog = org.teslasoft.assistant.ui.chat.ReplyUsageCompletion.awaitPricing(pricingDeferred, 2000L)
        if (catalog == null) pricingDeferred?.cancel()
        val promptCachingCatalog = catalog
        if (catalog != null && !catalog.model.equals(snapshot.model, ignoreCase = true)) {
            catalog = kotlinx.coroutines.withTimeoutOrNull(2000L) {
                TokenPricingCatalogClient.load(pricingEndpoint, snapshot.model, pricingServiceTier)
            }
        }
        val completedAtElapsedMs = pricingCompletedAtElapsedMs?.get()?.takeIf { it >= 0L }
        if (updateCachingEvidence && !fence.isStale() && promptCachingCatalog != null && pricingEndpointFingerprint != null &&
            completedAtElapsedMs != null
        ) {
            state.lastPromptCachingCatalog = PromptCachingCatalogEvidence(
                pricingEndpointFingerprint,
                promptCachingCatalog,
                completedAtElapsedMs
            )
        }
        val pricing = catalog?.pricingFor(snapshot.provider)
            ?: TokenPricingSnapshot()
        return TokenUsageAccounting.createRecord(
            model = snapshot.model,
            provider = snapshot.provider,
            apiEndpoint = snapshot.apiEndpoint,
            counts = counts,
            source = source,
            pricing = pricing,
            providerCost = snapshot.providerCost
        ).copy(requestId = snapshot.attemptId)
    }

    internal suspend fun estimateLastAssistantUsageCl100k(
        messageSnapshot: List<Map<String, Any>>
    ): TokenCounts {
        val assistantIndex = messageSnapshot.indexOfLast { it["isBot"] == true }
        if (assistantIndex < 0) return TokenCounts(null, null, null)
        val tokenizer = Tokenizer.of(Encoding.CL100K_BASE)
        var input = 0
        messageSnapshot.forEachIndexed { index, message ->
            if (index >= assistantIndex) return@forEachIndexed
            val content = message["message"]?.toString().orEmpty()
            if (!content.trim().startsWith("~file:")) input += tokenizer.encode(content).size
        }
        val outputText = messageSnapshot[assistantIndex]["message"]?.toString().orEmpty()
        val output = if (outputText.trim().startsWith("~file:")) 0
            else tokenizer.encode(outputText).size
        return TokenCounts(input, output, input + output)
    }

    /**
     * The usage of rows that are no longer in the chat can only live in the
     * chat's usage log, so it is written there and retried until the write is
     * committed. The existing usage-log repair adds or enriches each request
     * by its request ID, so a retry never counts anything twice.
     */
    internal fun keepUsageOfDeletedRows(rows: List<Map<String, Any>>) {
        val prefs = state.chatPreferences ?: return
        if (rows.isEmpty()) return
        CoroutineScope(Dispatchers.IO + kotlinx.coroutines.NonCancellable).launch {
            var delayMs = 250L
            while (!retired) {
                val kept = try {
                    synchronized(org.teslasoft.assistant.preferences.ChatPreferences.CHAT_LIST_LOCK) {
                        if (retired || ReplyRunRegistry.isDeleted(state.chatId) ||
                            org.teslasoft.assistant.preferences.backup.portable.PortableRestoreProcessGate.blocksCurrentProcess(app)) true
                        else UsageLogStore.seedChecked(prefs, rows)
                    }
                } catch (_: Exception) { false }
                if (kept) break
                kotlinx.coroutines.delay(delayMs)
                delayMs = (delayMs * 2).coerceAtMost(30_000L)
            }
        }
    }

    /** Best non-response fallback for serving-provider attribution. An
     * OpenRouter Only route cannot fall back, so a successful response came
     * from that selected provider. Automatic/Preferred routing stays honestly
     * Not Reported unless response metadata names the actual route. */
    internal fun fallbackServingProvider(): String {
        val endpoint = state.endpoint
        if (endpoint?.isOpenRouterRouting() == true) {
            val favorite = hooks.favorite(host.model.ifBlank { state.chatPreferences?.getModel().orEmpty() })
            if (favorite?.routingType == FavoriteModelObject.ROUTING_ONLY) {
                return favorite.selectedProvider.trim()
                    .ifBlank { TokenUsageAccounting.PROVIDER_NOT_REPORTED }
            }
            return TokenUsageAccounting.PROVIDER_NOT_REPORTED
        }
        return endpoint?.provider?.trim()?.ifBlank { null }
            ?: endpoint?.label?.trim()?.ifBlank { null }
            ?: TokenUsageAccounting.PROVIDER_NOT_REPORTED
    }

    /** A failed reply's shared record: its classification and the failure text shown with its row. */
    internal class FailureRecord(
        val genError: org.teslasoft.assistant.util.GenErrorResult,
        val text: String,
        val providerEvidence: ProviderDiagnosticSnapshot?
    )

    /**
     * Records a failed reply: classifies [e] from the request's own evidence,
     * routes the failure to its one diagnostic log (or none if provider logging
     * is off), and records the Response Lifecycle entry and reported usage. Returns the failure text for the reply's row.
     */
    internal suspend fun recordFailure(
        e: Throwable,
        logError: (org.teslasoft.assistant.util.GenErrorResult, ProviderDiagnosticSnapshot?, Boolean) -> Unit
    ): FailureRecord {
        recordedFailure?.let { return it }
        val evidenceOwner =
            (e as? org.teslasoft.assistant.preferences.ProviderStreamTerminalException)?.attempt
                ?: (e as? GenerationAttemptFailureException)?.attempt
                ?: state.currentUsageAttempt
        val providerEvidence = evidenceOwner?.diagnosticSnapshot()
        val genError = GenerationErrorClassifier.classify(e, providerEvidence)
        val destination = ProviderFailureLoggingPolicy.generationDestination(
            genError, providerEvidence, dispatched, state.chatPreferences?.getLogChatFailures() == true
        )
        logError(genError, providerEvidence, destination == ProviderFailureLoggingPolicy.Destination.ERROR_LOG)

        // Owner ruling (July 31 2026): beneath the app's own explanation,
        // always show the raw provider detail — the server's error and the
        // provider name (or a truthful placeholder for each).
        val noErrorLog = destination != ProviderFailureLoggingPolicy.Destination.ERROR_LOG
        val appExplanation = genError.providerLimitMessage(app, forErrorLog = noErrorLog)
            ?: genError.chatMessage(app, forErrorLog = noErrorLog)
        // Error responses and failed SSE streams use the same immutable
        // request snapshot. The serving provider is response-derived only.
        state.currentLifecycle?.noteActualModelProvider(providerEvidence?.actualServingProvider)
        // Expanded provider detail (owner ruling, Aug 1 2026): the connection
        // profile's name, the upstream model service the server reported (or
        // "Not Reported" for a direct provider that names none), the model,
        // and the function. Resolved once so the on-screen block and the
        // Provider Failure Log entry are identical.
        val notReported = app.getString(R.string.provider_value_not_reported)
        val apiProviderName = state.endpoint?.label?.trim()?.ifBlank { null }
            ?: state.endpoint?.host?.trim()?.ifBlank { null } ?: notReported
        val modelServiceProvider = providerEvidence?.actualServingProvider
            ?.trim()?.ifBlank { null } ?: notReported
        val requestedRoutedProvider = requestedRoutedProviderForDiagnostics(host.model)
        val modelName = host.model.trim().ifBlank { null }
            ?: state.endpoint?.model?.trim()?.ifBlank { null } ?: notReported
        val functionLabel = app.getString(R.string.provider_function_chat)
        val response = appExplanation + "\n" +
            genError.providerDetailBlock(
                app, e.message, apiProviderName, modelServiceProvider, modelName,
                functionLabel,
                rawProviderMessage = providerEvidence?.errorMessages?.joinToString("\n"),
                providerEvidence = providerEvidence,
                requestedRoutedProvider = requestedRoutedProvider
            )

        recordedFailure = FailureRecord(genError, response, providerEvidence)

        // Lifecycle: an errored reply is Incomplete. The termination source
        // separates a provider error (the server answered with an error)
        // from a dropped connection, a timeout, or a parse failure. The
        // error text is the raw server error / exception, verbatim.
        val lifecycleTermination = if (!dispatched) {
            // Nothing was dispatched to the provider — the attempt ended
            // during request construction. Record only that fact; never a
            // provider, network, parser, or timeout category.
            ResponseLifecycle.Termination.REQUEST_NOT_SENT
        } else when {
            genError.reachedServer() -> ResponseLifecycle.Termination.PROVIDER_ERROR
            (e::class.java.name + " " + (e.message ?: "")).contains("timeout", ignoreCase = true) ->
                ResponseLifecycle.Termination.CLIENT_TIMEOUT
            (e::class.java.name).contains("Serialization", ignoreCase = true) ->
                ResponseLifecycle.Termination.PARSER_ERROR
            else -> ResponseLifecycle.Termination.NETWORK_ERROR
        }
        val lifecycleError = providerEvidence?.errorMessages?.joinToString("\n")
            ?.ifBlank { null } ?: e.message ?: "error"
        finalizeLifecycleTerminal(
            ResponseLifecycle.Outcome.INCOMPLETE,
            providerEvidence?.finishReason ?: state.currentLifecycle?.lastFinishReason ?: "missing",
            true,
            lifecycleTermination, lifecycleError,
            keepCompletedUsage = true
        )

        // Record to the Provider Failure Log when enabled AND the server
        // actually answered — a user stop or a request that never reached a
        // server is not a provider fault and is never logged. The same
        // expanded fields the user sees, plus the server's own error.
        // A pre-dispatch failure contacted no provider, so it is never a
        // provider fault: skip the Provider Failure Log even if a local
        // exception happened to classify as one that "reached" a server.
        if (destination == ProviderFailureLoggingPolicy.Destination.PROVIDER_FAILURE_LOG) {
            val providerErrorRaw = providerEvidence?.errorMessages?.joinToString("\n")
                ?.ifBlank { null } ?: e.message?.trim()?.ifBlank { null } ?: "(no message)"
            org.teslasoft.assistant.preferences.Logger
                .logProviderFailure(
                    app, apiProviderName, modelServiceProvider, modelName,
                    functionLabel, providerErrorRaw,
                    requestedRoutedProvider = requestedRoutedProvider,
                    outerHttpStatus = providerEvidence?.outerHttpStatus ?: genError.httpStatus,
                    embeddedProviderStatus = providerEvidence?.embeddedHttpStatus ?: genError.embeddedProviderStatus,
                    providerCode = providerEvidence?.providerCode,
                    providerType = providerEvidence?.providerType,
                    providerErrorType = providerEvidence?.providerErrorType,
                    contentFilterSide = providerEvidence?.contentFilterSide?.wire,
                    attemptId = providerEvidence?.attemptId
                )
        }
        return FailureRecord(genError, response, providerEvidence)
    }

    /** Writes the Error Log entry for a failed reply (the GenError entry). */
    internal fun logGenerationError(
        result: org.teslasoft.assistant.util.GenErrorResult,
        e: Throwable,
        trigger: String,
        failureSnapshot: org.teslasoft.assistant.util.GenerationFailureSnapshot?,
        providerEvidence: ProviderDiagnosticSnapshot?,
        voiceLive: Boolean,
        voiceContext: String?
    ) {
        try {
            val entry = org.teslasoft.assistant.util.GenerationLogEntries.genError(
                app, result, e, state.endpoint?.label, state.endpoint?.host, host.model,
                voiceLive, trigger,
                org.teslasoft.assistant.util.DeviceStateDiagnostics.screen(app),
                if (failureSnapshot == null) org.teslasoft.assistant.util.DeviceStateDiagnostics.network(app) else "",
                org.teslasoft.assistant.util.DeviceStateDiagnostics.powerSave(app),
                failureSnapshot, providerEvidence,
                state.endpoint?.label?.trim()?.ifBlank { null } ?: state.endpoint?.host?.trim()?.ifBlank { null },
                requestedRoutedProviderForDiagnostics(host.model), voiceContext
            )
            org.teslasoft.assistant.preferences.Logger.log(app, "crash", "GenError", "error", entry)
        } catch (_: Throwable) { /* never let diagnostics crash the error path */ }
    }

    // ---- Continuing with no chat screen -------------------------------

    /** True when Stop was pressed for this reply. */
    @Volatile var userStopped: Boolean = false
        private set

    /** True once the chat or this reply's message was removed: nothing more is written. */
    @Volatile var retired: Boolean = false
        private set

    /** True once the reply's ending was written (or it was retired). */
    @Volatile var ended: Boolean = false
        private set

    /** True when the request carried tool definitions (records tool support on success). */
    @Volatile var requestCarriedTools: Boolean = false

    /** The primary request and its settings, for a tool call that arrives with no screen. */
    @Volatile var toolTurnRequest: com.aallam.openai.api.chat.ChatCompletionRequest? = null
    @Volatile var toolTurnRecallDelivery: org.teslasoft.assistant.conversation.recall.LiveRecallDelivery? = null
    @Volatile var toolTurnSavedMemoryDelivery: org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery? = null
    @Volatile var toolTurnStreaming: Boolean = true
    @Volatile var toolTurnMemoryReferences: List<org.teslasoft.assistant.preferences.memory.ActiveMemoryReference> = emptyList()

    /** The chat's display name, for the reply notification. */
    @Volatile var chatName: String = ""

    /**
     * The chat screen showing this reply closed before the reply ended. The
     * reply keeps receiving, saves itself through [detached] and finishes on
     * its own; a reopened chat screen reconnects with [attach].
     */
    fun handOff(detached: ReplyRunHost, screenReleased: Deferred<Unit>? = null) {
        if (handedOff || ended || retired) return
        claimRow(detached.lastRow()?.let(org.teslasoft.assistant.preferences.MessageIdentity::idOf).orEmpty())
        handedOff = true
        host = detached
        // The reply's own hold keeps the app running until the reply is saved;
        // the closing screen releases its hold separately.
        val owner = org.teslasoft.assistant.conversation.voice.SessionOwner(state.chatId, java.util.UUID.randomUUID().toString())
        keepAliveOwner = owner
        org.teslasoft.assistant.service.GenerationForegroundService.begin(app, state.chatId, chatName, owner = owner)
        ReplyRunRegistry.register(state.chatId, this)
        // Carries the reply's deletion fence, so a deletion that retired it is still seen.
        kotlinx.coroutines.MainScope().launch(fence.element()) { finishOnOwn(screenReleased) }
    }

    /** Attach a display without transferring the authoritative rows or writer. */
    fun attach(next: ReplyRunHost): () -> Unit {
        screenObserver = next
        next.replyUpdated(text)
        next.documentApprovalChanged()
        // A previous screen may be destroyed after its replacement attaches.
        // Its cleanup may remove only its own subscription.
        return { if (screenObserver === next) screenObserver = null }
    }

    /** The permanent ID of the reply's row, or blank. */
    val replyRowId: String
        get() = host.lastRow()?.let { org.teslasoft.assistant.preferences.MessageIdentity.idOf(it) }.orEmpty()

    private fun releaseRequestPayload() {
        documentWork.cancel()
        clearDocuments()
        toolTurnRequest = null
        toolTurnRecallDelivery = null
        toolTurnSavedMemoryDelivery = null
        toolTurnMemoryReferences = emptyList()
        requests.release()
    }

    fun finishWithScreen() {
        ended = true
        releaseRequestPayload()
    }

    /**
     * The chat screen closed while this reply waits for an image approval:
     * nothing is being received and nothing is sent until the user answers
     * (the approval is saved with the chat). The reply ends here, holding no
     * connection, service or screen.
     */
    fun park() {
        handedOff = true
        ended = true
        releaseRequestPayload()
        ReplyRunRegistry.unregister(state.chatId, this)
    }

    /**
     * The response observer finished reading this reply's reasoning. It goes
     * to whichever host has the reply now (the screen, a reopened screen, or
     * no screen), so it is kept even when the screen that sent it closed.
     */
    fun deliverReasoning(
        observation: ReasoningObservationContext,
        learnedCapability: org.teslasoft.assistant.reasoning.ReasoningCapability?
    ) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            if (!retired && observation.canDeliver()) {
                host.reasoningObserved(observation, learnedCapability)
                screenObserver?.reasoningObserved(observation, learnedCapability)
            }
        }
    }

    /** Stop: the request ends now; the text received so far is kept as stopped. */
    fun stopByUser() {
        userStopped = true
        documentWork.cancel()
        requests.cancelCurrent()
    }

    /** The chat or this reply's message was removed: stop and write nothing more. */
    fun retire() {
        retired = true
        detachScreen()
        host.released()
        documentWork.cancel()
        requests.cancelCurrent()
    }

    private suspend fun finishOnOwn(screenReleased: Deferred<Unit>?) {
        try {
            val failure = followRequest()
            // Only one finalizer: the original reader must finish its non-cancellable
            // bookkeeping before this owner claims any still-unrecorded receipt.
            screenReleased?.await()
            if (retired || fence.isStale()) return
            val terminal = host.lastRow()?.get(MessageCompletionState.KEY_STATE)?.toString()
            if (terminal != null && terminal != MessageCompletionState.STREAMING &&
                state.currentUsageAttempt == null && pendingUsageSnapshot == null && toolCalls.assembled().isEmpty()) {
                recordTurnMemoryScope()
                host.saveInBackground()
            } else when {
                failure == null && !userStopped -> finishCompleted()
                userStopped || failure is kotlinx.coroutines.CancellationException -> finishStopped()
                else -> finishFailed(requireNotNull(failure))
            }
            host.awaitSaved()
        } finally {
            ended = true
            releaseRequestPayload()
            ReplyRunRegistry.unregister(state.chatId, this)
            org.teslasoft.assistant.service.GenerationForegroundService.end(app, owner = keepAliveOwner)
            host.replyFinished()
            screenObserver?.replyFinished()
            detachScreen()
        }
    }

    /** Shows and saves the text as it arrives until the request ends; returns its failure. */
    private suspend fun followRequest(): Throwable? = kotlinx.coroutines.coroutineScope {
        val follower = launch {
            var shown: String? = null
            while (true) {
                val current = text
                if (current != shown) {
                    shown = current
                    publishText(current)
                }
                kotlinx.coroutines.delay(FOLLOW_INTERVAL_MS)
            }
        }
        val failure = requests.awaitCurrent()
        follower.cancel()
        publishText(text)
        failure
    }

    private suspend fun finishCompleted() {
        // An exchange already started on screen owns its continuation receipts.
        if (!documentWork.started) {
            val diagnostics = finalizeLifecycleSuccess()
            if (retired || fence.isStale()) return
            applyProviderWarnings(diagnostics)
        }
        if (requestCarriedTools) recordChatToolCapability(host.model, org.teslasoft.assistant.imagegen.ToolCapability.SUPPORTED)
        try {
            finishDocumentCalls()
        } catch (cancel: CancellationException) {
            if (!retired && !fence.isStale()) finishStopped()
            return
        } catch (failure: Exception) {
            finishFailed(failure)
            return
        }
        if (retired || fence.isStale()) return
        val calls = toolCalls.assembled()
        if (calls.isNotEmpty()) {
            finishToolCallsWithoutScreen(calls)
            return
        }
        val row = host.lastRow()?.takeIf { it["isBot"] == true } ?: return
        val visibleText = text
        val docError = documentFailureMessage?.takeIf { documentExchangeStarted && visibleText.isBlank() }
        if (docError != null) {
            row["message"] = ""
            row[MessageCompletionState.KEY_STATE] = MessageCompletionState.FAILED
            row[MessageCompletionState.KEY_STATE_DETAIL] = "document_error"
            row[MessageCompletionState.KEY_ERROR_TEXT] = docError
        } else {
            row["message"] = "$visibleText\n"
            row[MessageCompletionState.KEY_STATE] = MessageCompletionState.DONE
            row.remove(MessageCompletionState.KEY_STATE_DETAIL)
            row.remove(MessageCompletionState.KEY_ERROR_TEXT)
        }
        if (visibleText.isNotBlank() && !visibleText.trim().startsWith("~file:")) {
            val estimate = try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.aallam.ktoken.Tokenizer.of(com.aallam.ktoken.Encoding.CL100K_BASE).encode(visibleText).size
                }
            } catch (_: Exception) {
                null
            }
            estimate?.let { row[org.teslasoft.assistant.ui.adapters.chat.ChatAdapter.KEY_MESSAGE_TOKEN_ESTIMATE] = it.toString() }
        }
        recordTakenUsageSafely(row) { listOfNotNull(completePendingUsageRecord()) }
        if (docError == null) {
            recordPreferredStickyProvider()
            recordLastSuccessfulConfig()
        }
        try {
            org.teslasoft.assistant.preferences.ChatPreferences.getChatPreferences()
                .putTimestampToChatById(app, state.chatId)
        } catch (_: Exception) { }
        recordTurnMemoryScope()
        host.saveInBackground()
    }

    private suspend fun finishFailed(e: Throwable) {
        val failure = recordFailure(e) { genError, evidence, writeErrorLog ->
            if (writeErrorLog) logGenerationError(genError, e, "message", null, evidence, voiceLive = false, voiceContext = null)
        }
        if (retired || fence.isStale()) return
        val row = host.lastRow()?.takeIf { it["isBot"] == true } ?: return
        row["message"] = text
        row[MessageCompletionState.KEY_STATE] = MessageCompletionState.FAILED
        row[MessageCompletionState.KEY_STATE_DETAIL] = failure.genError.code.code
        row[MessageCompletionState.KEY_ERROR_TEXT] = failure.text
        recordTurnMemoryScope()
        host.saveInBackground()
    }

    /**
     * The model asked to use a tool while no screen showed the reply. Its
     * text is finished as the chat screen would (an empty reply is not kept;
     * its usage goes on the user's message). With Ask Before Creating on, the
     * image request is saved waiting for the user's Create or Cancel, and
     * nothing is generated or sent. With it off, the image is created as it
     * would be on screen; the follow-up request needs the screen and is not
     * sent.
     */
    private suspend fun finishToolCallsWithoutScreen(calls: List<StreamedToolCallAssembler.AssembledToolCall>) {
        val row = host.lastRow()?.takeIf { it["isBot"] == true }
        if (text.isEmpty()) {
            val rows = host.conversationSnapshot()
            val replyIndex = rows.indexOfFirst { it === row }.let { if (it < 0) rows.size else it }
            @Suppress("UNCHECKED_CAST")
            val userRow = rows.take(replyIndex).lastOrNull { it["isBot"] != true } as? HashMap<String, Any>
            if (userRow != null) {
                recordTakenUsageSafely(userRow, mirrorCompactMetadata = false) {
                    listOfNotNull(completePendingUsageRecord())
                }
                host.saveRow(userRow)
            } else {
                completePendingUsageRecord()
            }
            row?.let { host.removeRow(it) }
        } else if (row != null) {
            row["message"] = "$text\n"
            row[MessageCompletionState.KEY_STATE] = MessageCompletionState.DONE
            row.remove(MessageCompletionState.KEY_STATE_DETAIL)
            recordTakenUsageSafely(row) { listOfNotNull(completePendingUsageRecord()) }
            host.saveInBackground()
        }
        if (retired || fence.isStale()) return
        recordPreferredStickyProvider()
        try {
            org.teslasoft.assistant.preferences.ChatPreferences.getChatPreferences()
                .putTimestampToChatById(app, state.chatId)
        } catch (_: Exception) { }
        recordTurnMemoryScope()

        // Deletion/restore and the resulting tool decision share the history
        // lock. A late finalizer cannot recreate approval settings or start
        // a new paid image job after it has lost ownership.
        synchronized(org.teslasoft.assistant.preferences.ChatPreferences.CHAT_LIST_LOCK) {
            if (retired || userStopped || fence.isStale() || !ownsRow() ||
                org.teslasoft.assistant.preferences.backup.portable.PortableRestoreProcessGate.blocksCurrentProcess(app)) return
            val global = org.teslasoft.assistant.preferences.Preferences.getPreferences(app, "")
            if (global.getAskBeforeAiImages()) {
                val endpointId = state.endpoint?.id.orEmpty()
                val approval = org.teslasoft.assistant.imagegen.PendingImageApproval.of(
                    java.util.UUID.randomUUID().toString(), calls, text, host.model, endpointId
                )
                state.chatPreferences?.setPendingImageApproval(approval.encode())
                toolTurnRequest?.let { request ->
                    PendingToolTurns.keep(
                        state.chatId,
                        ToolTurnContext(approval.id, endpointId, request, toolTurnStreaming, toolTurnMemoryReferences, turnReasoning, toolTurnRecallDelivery, toolTurnSavedMemoryDelivery)
                    )
                }
            } else {
                val call = calls.firstOrNull { it.name == org.teslasoft.assistant.imagegen.CreateImageTool.NAME } ?: return
                val valid = org.teslasoft.assistant.imagegen.CreateImageTool.validate(call.arguments)
                    as? org.teslasoft.assistant.imagegen.CreateImageTool.Validation.Valid ?: return
                val request = org.teslasoft.assistant.imagegen.CreateImageTool.requestFor(valid, global) ?: return
                org.teslasoft.assistant.imagegen.ImageGenerationJobRegistry.start(
                    app, state.chatId, chatName, request,
                    org.teslasoft.assistant.imagegen.ImageGenerationJobRegistry.Origin.TOOL
                )
            }
        }
    }

    /** Stop pressed on a reopened chat (or the request ended without a provider result). */
    private suspend fun finishStopped() {
        val row = host.lastRow()?.takeIf { it["isBot"] == true }
        val plan = org.teslasoft.assistant.ui.chat.CancelledReplyTerminal.plan(
            userStopped, destroying = false, replyStarted = row != null, requestDispatched = dispatched,
            screenClosedReason = app.getString(R.string.gen_interrupt_reason_screen_closed)
        )
        finalizeLifecycleTerminal(
            plan.outcome, "missing", true, plan.termination, plan.lifecycleError,
            keepCompletedUsage = true
        )
        if (retired || fence.isStale() || row == null) return
        val target = row
        target["message"] = text
        val existing = target[MessageCompletionState.KEY_STATE]?.toString()
        if (existing == MessageCompletionState.STREAMING || existing.isNullOrBlank()) {
            target[MessageCompletionState.KEY_STATE] = plan.state
            target[MessageCompletionState.KEY_STATE_DETAIL] = plan.detail
            if (!plan.reason.isNullOrBlank()) target[MessageCompletionState.KEY_ERROR_TEXT] = plan.reason
        }
        if (plan.logAsError) {
            try {
                org.teslasoft.assistant.preferences.Logger.log(
                    app, "crash", plan.errorTag, "error",
                    plan.errorSummary +
                        "\nModel: ${host.model.ifBlank { "unknown" }}" +
                        "\nScreen: ${org.teslasoft.assistant.util.DeviceStateDiagnostics.screen(app)}" +
                        "\nNetwork: ${org.teslasoft.assistant.util.DeviceStateDiagnostics.network(app)}"
                )
            } catch (_: Throwable) { }
        }
        recordTurnMemoryScope()
        host.saveInBackground()
    }

    /** The finished turn's memory scope, as the chat screen records it at the end of every turn. */
    private fun recordTurnMemoryScope() {
        try {
            val scope = org.teslasoft.assistant.ui.chat.ChatTurnMemoryScope.current(state.chatPreferences)
            @Suppress("UNCHECKED_CAST")
            val rows = host.conversationSnapshot().filterIsInstance<HashMap<String, Any>>()
            if (org.teslasoft.assistant.ui.chat.ChatTurnMemoryScope.stamp(rows, scope)) {
                rows.dropLast(1).lastOrNull { it["isBot"] != true }?.let(host::saveRow)
            }
            val personaId = scope.companionPersonaId
            scopeForBackground.launch {
                try {
                    if (retired) return@launch
                    org.teslasoft.assistant.ui.chat.ChatTurnMemoryScope.ensureCompanion(app, personaId)
                    org.teslasoft.assistant.service.MemoryScanAutoResume.onChatReplyFinished(app)
                } catch (_: Exception) { }
            }
        } catch (_: Exception) { }
    }

    /** Persist a learned tool capability for this chat's exact
     *  endpoint/model pair — same persistence shape as vision capability.
     *  Learning must never break a turn. */
    internal fun recordChatToolCapability(selectedModel: String, capability: ToolCapability) {
        try {
            val chatEndpointId = state.chatPreferences?.getApiEndpointId().orEmpty()
            if (chatEndpointId.isEmpty() || selectedModel.isBlank()) return
            val prefs = state.endpointPreferences ?: ApiEndpointPreferences.getApiEndpointPreferences(app)
            val scopeKey = chatToolCapabilityScopeKey(selectedModel)
            val updated = prefs.updateToolCapabilityByModel(chatEndpointId) { current ->
                ToolCapabilityStore.set(current, scopeKey, capability)
            }
            if (updated != null && state.endpoint?.id == chatEndpointId) {
                state.endpoint?.toolCapabilityByModel = updated
            }
        } catch (_: Exception) { /* capability learning must never break a turn */ }
    }

    /** §8: UNKNOWN tries the tool, SUPPORTED keeps sending it, UNSUPPORTED
     *  withholds it until the endpoint editor's reset forgets the record. */
    internal fun chatToolCapabilityScopeKey(selectedModel: String): String {
        val endpoint = state.endpoint
        val favorite = hooks.favorite(selectedModel)
        return ToolCapabilityScope.key(
            selectedModel,
            openRouterRouting = endpoint?.isOpenRouterRouting() == true,
            routingType = favorite?.routingType ?: FavoriteModelObject.ROUTING_AUTOMATIC,
            selectedProvider = favorite?.selectedProvider.orEmpty(),
            allowFallbacks = favorite?.allowFallbacks != false,
            providerOrder = favorite?.providerOrder ?: emptyList(),
            ignoredProviders = favorite?.ignoredProviders ?: emptyList()
        )
    }

    /** Remember the provider, model, routing, and companion that just produced
     *  a successful reply. All values must come from this same chat; an empty or
     *  deleted companion leaves the prior complete snapshot unchanged. */
    internal fun recordLastSuccessfulConfig() {
        val endpointId = state.endpoint?.id?.takeIf { it.isNotBlank() }
            ?: state.chatPreferences?.getApiEndpointId().orEmpty()
        val usedModel = host.model.ifBlank { state.chatPreferences?.getModel().orEmpty() }
        val personaId = state.chatPreferences?.getPersonaId().orEmpty()
        val personaExists = personaId.isNotBlank() &&
            PersonaPreferences.getPersonaPreferences(app).getPersona(personaId).label.isNotBlank()
        if (endpointId.isBlank() || usedModel.isBlank() || !personaExists) return
        val routing = hooks.favorite(usedModel)?.routingType
            ?: FavoriteModelObject.ROUTING_AUTOMATIC
        val hasFallbackNotice = state.chatPreferences?.let { prefs ->
            org.teslasoft.assistant.providers.ChatProviderAutoSwitch.activeNotice(
                prefs, endpointId, usedModel, hooks.favorite(usedModel)
            ) != null
        } == true
        val routingOverride = if (hasFallbackNotice) {
            ""
        } else {
            state.chatPreferences?.takeIf {
                org.teslasoft.assistant.preferences.ChatModelRouting.overrideFor(it, endpointId, usedModel) != null
            }?.let { org.teslasoft.assistant.preferences.ChatModelRouting.storedOverride(it) }.orEmpty()
        }
        state.chatPreferences?.setLastSuccessfulConfig(endpointId, usedModel, routing, personaId, routingOverride)
    }

    internal fun recordPreferredStickyProvider(
        observedServingProvider: String? = lastCompletedObservedProvider
    ) {
        if (retired || userStopped || fence.isStale()) return
        val endpoint = state.endpoint?.takeIf { it.isOpenRouterRouting() } ?: return
        val chatPrefs = state.chatPreferences ?: return
        val usedModel = host.model.ifBlank { chatPrefs.getModel().orEmpty() }
        if (usedModel.isBlank()) return
        if (chatPrefs.getApiEndpointId() != endpoint.id || chatPrefs.getModel() != usedModel) return
        val configured = org.teslasoft.assistant.preferences.ChatModelRouting.configured(
            app, chatPrefs, endpoint.id, usedModel
        ) ?: return
        val expectedSignature = dispatchedConfiguredRoutingSignature
        if (expectedSignature != null) {
            val currentSignature = configuredRoutingSignature(
                endpoint.id,
                usedModel,
                configured,
                org.teslasoft.assistant.preferences.ChatModelRouting.storedOverride(chatPrefs)
            )
            if (currentSignature != expectedSignature) return
        }
        val names = org.teslasoft.assistant.providers.RecentOnlyProvidersStore.get(app).exportNames()
        org.teslasoft.assistant.providers.PreferredStickyProvider.recordWorkingProvider(
            chatPreferences = chatPrefs,
            endpointId = endpoint.id,
            modelId = usedModel,
            routing = configured,
            reportedProvider = observedServingProvider,
            knownDisplayNames = names
        )
    }

    private val scopeForBackground = CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)

    private companion object {
        val ownerships = AtomicLong(0)
        /** How often the reply's text is shown and saved while it arrives with no screen. */
        const val FOLLOW_INTERVAL_MS = 250L
    }
}
