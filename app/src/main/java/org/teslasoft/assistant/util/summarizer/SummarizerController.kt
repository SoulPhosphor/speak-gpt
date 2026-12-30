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

package org.teslasoft.assistant.util.summarizer

import org.teslasoft.assistant.providers.ProviderFailureLoggingPolicy
import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.teslasoft.assistant.util.summarizer.SummarizerProgress.Stage
import com.aallam.openai.api.chat.ChatCompletionRequest
import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.ChatRole
import com.aallam.openai.api.chat.StreamOptions
import com.aallam.openai.api.http.Timeout
import com.aallam.openai.api.logging.LogLevel
import com.aallam.openai.api.model.ModelId
import com.aallam.openai.client.LoggingConfig
import com.aallam.openai.client.OpenAI
import com.aallam.openai.client.OpenAIConfig
import com.aallam.openai.client.OpenAIHost
import com.aallam.openai.client.RetryStrategy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.FavoriteModelParameters
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.DedicatedModelRouting
import org.teslasoft.assistant.preferences.ModelPickerScope
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.providers.DedicatedModelRoutingPolicy
import org.teslasoft.assistant.providers.ModelParameterRejection
import org.teslasoft.assistant.providers.ModelRequestParameters
import org.teslasoft.assistant.providers.ModelSupportedParametersStore
import org.teslasoft.assistant.providers.ProviderRoutingResolver
import org.teslasoft.assistant.providers.ProviderRoutingSerializer
import org.teslasoft.assistant.providers.RoutingBlock
import org.teslasoft.assistant.util.GenerationErrorClassifier
import org.teslasoft.assistant.providers.ReportedProviderParser
import org.teslasoft.assistant.usage.AuxiliaryUsage
import org.teslasoft.assistant.usage.ProviderUsageAttempt
import org.teslasoft.assistant.usage.TokenPricingCatalogClient
import org.teslasoft.assistant.usage.TokenUsageAccounting
import org.teslasoft.assistant.usage.UsageCategory
import org.teslasoft.assistant.usage.UsageFunction
import org.teslasoft.assistant.usage.UsageLog
import org.teslasoft.assistant.usage.UsageLogStore
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.observer.ResponseObserver
import io.ktor.client.request.setBody
import io.ktor.http.charset
import io.ktor.utils.io.core.readText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import kotlin.time.Duration.Companion.seconds

/**
 * The background fold-in engine (conversation-summary-plan.md decisions 2,
 * 10, 15, 16 and the whole of conversation-summary-errors.md).
 *
 * A cycle folds messages that have aged past the chat's Complete Messages
 * window into the rolling summary, one batched call at a time. The bookmark
 * advances only after a returned summary has been validated AND committed
 * together with the bookmark; until then every message after the bookmark
 * keeps being sent to the chat model in full, so a slow or failing
 * summarizer never blocks, delays, or drops conversation content.
 *
 * Steady state waits for a full batch (ten messages) before calling, so the
 * request prefix stays byte-stable between batches and provider prompt
 * caching keeps applying. A forced cycle (first enable catch-up finishing,
 * or the summary view's Update Now) also folds the final partial batch.
 */
class SummarizerController(
    private val appContext: Context,
    /** Read per batch, not captured: auto-naming can rename the chat (and
     *  move its settings file) while a catch-up is still running. */
    private val chatIdProvider: () -> String
) {

    enum class OperationKind { SUMMARIZING, COMPACTING, OUTLINING }

    /** What a Chat Outline run does with its result. */
    enum class OutlineMode { GENERATE_NEW, REDO }

    /** What a batched request is for: its request text and usage label. */
    private enum class FoldPurpose { COMPACTION, OUTLINE }

    sealed interface OperationState {
        data object Idle : OperationState
        data class Running(
            val kind: OperationKind,
            val chatName: String,
            val requestedMessages: Int,
            val successfulMessages: Int,
            val progress: SummarizerProgress? = null
        ) : OperationState {
            /** How far through the run is, from messages actually done. */
            val percent: Int
                get() = if (requestedMessages <= 0) 0
                else (successfulMessages.toLong() * 100 / requestedMessages).toInt().coerceIn(0, 100)
        }
        data class Succeeded(
            val kind: OperationKind, val chatName: String,
            val progress: SummarizerProgress? = null
        ) : OperationState
        /**
         * An automatic summary that saved some sections while others it made
         * were discarded because the conversation changed (Owner, 2026-11-25).
         * The saved sections stay; this is not success and not an error.
         */
        data class PartiallyUpdated(val kind: OperationKind, val chatName: String) : OperationState
        data class Failed(
            val kind: OperationKind,
            val chatName: String,
            val category: SummarizerErrorCategory,
            /** The AI service's own error text, when it sent one. */
            val providerError: String? = null,
            val model: String = ""
        ) : OperationState
        data class Cancelled(
            val kind: OperationKind,
            val chatName: String,
            val savedMessages: Int
        ) : OperationState
    }

    /** Callbacks arrive on the main thread. */
    interface Listener {
        /** Summary, bookmark, or error log changed — refresh icons/badge. */
        fun onSummarizerStateChanged()

        /** A new failure episode began — play the dedicated sound once. */
        fun onSummarizerErrorEpisode()

        fun onSummarizerOperationChanged(state: OperationState) {}
    }

    /**
     * A snapshot of the chat for one fold-in step: one entry per STORED
     * message, in order, so indexes stay aligned with the fold-in bookmark.
     * [text] is the model-facing content ("" for messages the projection
     * skips — they still advance the bookmark but are not sent).
     */
    data class Entry(
        val isBot: Boolean,
        val text: String,
        /** The stored message's permanent ID (MessageIdentity). */
        val id: String = "",
        val timeMillis: Long? = null
    )

    data class Snapshot(val entries: List<Entry>, val window: Int) {
        fun sources(): List<SummarySections.SourceMessage> =
            entries.map { SummarySections.SourceMessage(it.id, it.isBot, it.text, it.timeMillis) }
    }

    private data class FoldRuntime(
        val prefs: Preferences,
        val endpoint: ApiEndpointObject,
        val model: String,
        val providerJson: com.google.gson.JsonObject?,
        val requestedProvider: String,
        val prompt: String
    )

    private sealed interface FoldBatchResult {
        data class Advanced(
            /** The compaction's new part for this batch, to be appended. */
            val summary: String,
            val foldedCount: Int,
            /** The token amount still allowed for the next request. */
            val tokenBudget: Int
        ) : FoldBatchResult

        data object Failed : FoldBatchResult
    }

    var listener: Listener? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var manualCompactionRunning = false
    private var outlineRunning = false
    @Volatile private var operationState: OperationState = OperationState.Idle
    private var lastFailureCategory: SummarizerErrorCategory? = null
    private var lastFailureModel = ""
    private var lastFailureProviderError: String? = null
    private var terminalClearJob: Job? = null
    private var progressSequence = 0L

    companion object {
        /** Which kind of work [state] reports, or null for Idle. */
        fun kindOf(state: OperationState): OperationKind? = when (state) {
            is OperationState.Running -> state.kind
            is OperationState.Succeeded -> state.kind
            is OperationState.PartiallyUpdated -> state.kind
            is OperationState.Failed -> state.kind
            is OperationState.Cancelled -> state.kind
            OperationState.Idle -> null
        }

        /** Internal fold-in batch size (decision 15) — not a user setting. */
        const val BATCH_SIZE = 10

        /** True when a summarizer endpoint profile and model resolve — the
         *  gate for showing the Quick Settings toggle (decision 8). */
        fun isConfigured(context: Context): Boolean = try {
            val prefs = Preferences.getPreferences(context, "")
            val endpointId = prefs.getSummarizerEndpointId()
            if (endpointId.isBlank()) {
                false
            } else {
                val endpoint = ApiEndpointPreferences.getApiEndpointPreferences(context)
                    .getApiEndpoint(context, endpointId)
                val model = prefs.getSummarizerModel()
                val routingReady = if (endpoint.isOpenRouterRouting() && model.isNotBlank()) {
                    ProviderRoutingResolver.resolve(
                        true, DedicatedModelRouting.SUMMARIZER.effective(context, endpointId, model)
                    ).block == RoutingBlock.NONE
                } else {
                    true
                }
                endpoint.host.isNotBlank() && model.isNotBlank() && routingReady
            }
        } catch (_: Exception) {
            false
        }
    }

    fun isRunning(): Boolean = job?.isActive == true

    // Review must be read-only from acceptance, even before the foreground run starts.
    internal fun reviewWorkKind(): OperationKind? = when {
        manualCompactionRunning -> OperationKind.COMPACTING
        summaryRecordHolder != null -> OperationKind.SUMMARIZING
        else -> null
    }

    fun isManualCompactionRunning(): Boolean = manualCompactionRunning

    fun isOutlineRunning(): Boolean = outlineRunning

    fun currentOperationState(): OperationState = operationState

    /**
     * Deliberate cancellation (leaving the chat, turning the toggle off, a
     * settings change) — never an error, never a log entry, bookmark
     * untouched (errors doc §4).
     */
    fun cancel() {
        job?.cancel()
        job = null
    }

    data class CompactionRequest(
        val targetCount: Int,
        val fromScratch: Boolean,
        val redoNewest: Boolean
    )

    /** The most recent manual compaction request, kept on the process-wide
     *  controller so a reopened chat screen can still Retry after a failure. */
    @Volatile
    var lastCompactionRequest: CompactionRequest? = null
        private set

    private data class CompactionUndoCheckpoint(
        val before: Map<String, String?>,
        val after: Map<String, String?>,
        val chatId: String
    )

    /** The chat's state from before and immediately after the last finished
     *  compaction, held until the user answers Cancel or Okay (or mutates the
     *  chat/compaction state, which invalidates undo). */
    private var finishedCompactionCheckpoint: CompactionUndoCheckpoint? = null

    /** True only when the finished compaction's committed state is still
     *  untouched and can safely be rolled back. */
    fun canDiscardFinishedCompaction(): Boolean {
        val held = finishedCompactionCheckpoint ?: return false
        if (held.chatId != chatIdProvider()) return false
        return Preferences.getPreferences(appContext, held.chatId).compactionCheckpoint() == held.after
    }

    /** Cancel after "Compaction complete!": puts the chat back exactly as it
     *  was before compacting (owner ruling, Oct 4 2026), provided no later
     *  summary edit, version switch, or message deletion modified the
     *  committed compaction state. */
    fun discardFinishedCompaction(): Boolean {
        val held = finishedCompactionCheckpoint
        finishedCompactionCheckpoint = null
        val restored = if (held != null && held.chatId == chatIdProvider()) {
            val prefs = Preferences.getPreferences(appContext, held.chatId)
            if (prefs.compactionCheckpoint() == held.after) {
                prefs.restoreCompactionCheckpoint(held.before)
            } else {
                false
            }
        } else {
            false
        }
        dismissFinishedProgress()
        if (restored) notifyStateChanged()
        return restored
    }

    /** Okay after "Compaction complete!": the compaction stays. */
    fun keepFinishedCompaction() {
        finishedCompactionCheckpoint = null
        dismissFinishedProgress()
    }

    fun dismissFinishedProgress() {
        if (operationState is OperationState.Succeeded) setOperationState(OperationState.Idle)
    }

    fun dismissFailedProgress() {
        if (operationState is OperationState.Failed) setOperationState(OperationState.Idle)
    }

    /** The compaction regeneration lock when the current run started. */
    private var runStartLock: Int? = null

    /** Puts back the regeneration lock a stopped run's finished batches
     *  advanced. Never raises it, so a deletion's realignment stands. */
    private fun restoreRunLock(prefs: Preferences, startLock: Int) {
        val current = prefs.getCompactionRegenerationLockBoundary()
        if (current > startLock) prefs.setCompactionRegenerationLockBoundary(startLock)
    }

    /**
     * Stops an automatic summary update and waits until its cancellation
     * cleanup has finished, so the caller can change the stored messages
     * and bookmark afterwards (owner ruling, Oct 3 2026: deleting messages
     * stops summarizing). The unfinished batch is discarded. A user-started
     * compaction is left alone: it already discards its result if the
     * messages it froze were changed.
     */
    /** [cancelSummarizingAndWait] without the wait, for the main thread: the
     *  cycle stops at its next suspension, before it can save a section. */
    fun cancelSummarizing() {
        if (manualCompactionRunning || outlineRunning) return
        job?.cancel()
    }

    suspend fun cancelSummarizingAndWait() {
        if (manualCompactionRunning || outlineRunning) return
        val running = job ?: return
        running.cancelAndJoin()
        if (job === running) job = null
    }

    /**
     * Starts a fold-in cycle. [snapshotProvider] runs on the main thread and
     * returns the current chat snapshot, or null when the chat is no longer
     * available; it is re-read before every batch so catch-up always works
     * against live state. With [force] the final partial batch is folded
     * too (Update Now / completing a catch-up); otherwise the cycle stops
     * when fewer than [BATCH_SIZE] messages wait past the window.
     */
    fun runCycle(
        force: Boolean,
        chatName: String = "",
        snapshotProvider: () -> Snapshot?,
        onFinished: ((Boolean) -> Unit)? = null,
        /**
         * Whether the chat's stored messages cannot be read now (an actual
         * failure), as opposed to the chat having changed or closed. Read
         * only when [snapshotProvider] returns null.
         */
        storageUnavailable: () -> Boolean = { false }
    ) {
        if (manualCompactionRunning || outlineRunning || isRunning()) return
        lastFailureModel = ""
        lastFailureProviderError = null
        lastFailureCategory = null
        cycleResult = SummaryCycleResult()
        this.storageUnavailable = storageUnavailable
        // The record this cycle creates, so its own clean-up removes it however its state is masked.
        val cycleRecord = arrayOfNulls<String>(1)
        summaryRecordHolder = cycleRecord
        job = scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            val ticket = SummaryWorkQueue.Ticket()
            try {
                var advancedAny = false
                try {
                    val waited = ticket.enter()
                    kotlinx.coroutines.yield()
                    if (waited) {
                        val id = chatIdProvider()
                        if (id.isBlank() || !Preferences.getPreferences(appContext, id)
                                .getUseSummarizedConversationProjection()) return@launch
                    }
                    while (true) {
                        val advanced = buildOneSection(force, chatName, snapshotProvider)
                        if (!advanced) break
                        advancedAny = true
                    }
                } catch (_: CancellationException) {
                    // Deliberate cancellation — not a Summarizer Error (§4). Each
                    // section is saved on its own, so finished sections stay and
                    // the unfinished one is simply discarded.
                    if (summaryRecordHolder === cycleRecord) summaryRecordHolder = null
                    setOperationState(
                        OperationState.Cancelled(
                            OperationKind.SUMMARIZING,
                            chatName,
                            (operationState as? OperationState.Running)?.successfulMessages ?: 0
                        )
                    )
                } catch (e: Exception) {
                    recordUnexpectedFailure(e, OperationKind.SUMMARIZING, chatName)
                } finally {
                    val result = cycleResult
                    val ownsCycle = summaryRecordHolder === cycleRecord
                    if (ownsCycle) summaryRecordHolder = null
                    if (operationState is OperationState.Running) {
                        val failure = lastFailureCategory
                        setOperationState(
                            when (SummaryCycleResult.endOf(result, failure != null)) {
                                SummaryCycleResult.End.FAILED -> OperationState.Failed(
                                    OperationKind.SUMMARIZING, chatName, failure ?: SummarizerErrorCategory.UNEXPECTED,
                                    lastFailureProviderError, lastFailureModel
                                )
                                SummaryCycleResult.End.SUCCEEDED -> OperationState.Succeeded(OperationKind.SUMMARIZING, chatName)
                                SummaryCycleResult.End.PARTIAL -> OperationState.PartiallyUpdated(OperationKind.SUMMARIZING, chatName)
                                SummaryCycleResult.End.SUPERSEDED -> OperationState.Cancelled(
                                    OperationKind.SUMMARIZING,
                                    chatName,
                                    (operationState as? OperationState.Running)?.successfulMessages ?: 0
                                )
                            }
                        )
                    }
                    // A paused or no-longer-eligible cycle never published Running.
                    // Release a review opened during its wait without claiming success.
                    else if (ownsCycle && SummarizerReviewGate.isOpen(chatIdProvider())) {
                        setOperationState(OperationState.Cancelled(OperationKind.SUMMARIZING, chatName, 0))
                    }
                    endRun(OperationKind.SUMMARIZING, cycleRecord[0])
                    // A catch-up is complete only when nothing this run made was thrown away.
                    onFinished?.invoke(advancedAny && lastFailureCategory == null && result.discarded == 0 && !result.stoppedEarly)
                }
            } finally {
                ticket.release()
                org.teslasoft.assistant.service.SummarizerForegroundService.finishHandoff(appContext)
            }
        }
    }

    /**
     * Compacts one immutable conversation snapshot through its final stored
     * message, whether or not automatic Summarizer mode is enabled. Every
     * intermediate batch remains in memory; persisted summary state and the
     * visible manual boundary are committed together only after the complete
     * operation succeeds and [stillCurrent] confirms the frozen prefix has not
     * been edited or removed. New messages appended after the snapshot are
     * allowed and remain outside this manual checkpoint.
     */
    fun runManualCompaction(
        snapshot: Snapshot,
        chatName: String,
        stillCurrent: () -> Boolean,
        onFinished: (Boolean) -> Unit,
        /** Rewrite the compacted text from the first message instead of
         *  adding to it (Recompact after compacted messages were deleted). */
        fromScratch: Boolean = false,
        /** Redo This Summary: run only the newest compaction step again,
         *  from the text it started from, replacing that newest version. */
        redoNewest: Boolean = false
    ) {
        if (manualCompactionRunning || outlineRunning) return
        cancel()
        manualCompactionRunning = true
        lastFailureCategory = null
        lastFailureModel = ""
        lastCompactionRequest = CompactionRequest(snapshot.entries.size, fromScratch, redoNewest)
        lastFailureProviderError = null
        runStartLock = null
        job = scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            val ticket = SummaryWorkQueue.Ticket()
            try {
                var committed = false
                var compactionRecord: String? = null
                try {
                    val waited = ticket.enter()
                    if (waited && !stillCurrent()) {
                        manualCompactionRunning = false
                        setOperationState(OperationState.Cancelled(OperationKind.COMPACTING, chatName, 0))
                        return@launch
                    }
                    setOperationState(
                        OperationState.Running(
                            OperationKind.COMPACTING,
                            chatName,
                            snapshot.entries.size,
                            0
                        )
                    )
                    compactionRecord = runToken(OperationKind.COMPACTING)
                    committed = compactSnapshot(
                        snapshot,
                        chatName,
                        stillCurrent,
                        fromScratch,
                        redoNewest
                    )
                } catch (_: CancellationException) {
                    // Release review even when cancelled before the first provider call.
                    manualCompactionRunning = false
                    if (operationState !is OperationState.Cancelled || compactionRecord == null) {
                        setOperationState(OperationState.Cancelled(OperationKind.COMPACTING, chatName, 0))
                    }
                } catch (e: Exception) {
                    recordUnexpectedFailure(e, OperationKind.COMPACTING, chatName)
                } finally {
                    manualCompactionRunning = false
                    if (operationState is OperationState.Running) {
                        // A failed run saves nothing and puts back the lock.
                        if (!committed) {
                            val chatId = chatIdProvider()
                            val startLock = runStartLock
                            if (chatId.isNotBlank() && startLock != null) {
                                restoreRunLock(Preferences.getPreferences(appContext, chatId), startLock)
                            }
                        }
                        setOperationState(
                            if (committed) {
                                OperationState.Succeeded(OperationKind.COMPACTING, chatName)
                            } else {
                                OperationState.Failed(
                                    OperationKind.COMPACTING,
                                    chatName,
                                    lastFailureCategory ?: SummarizerErrorCategory.UNEXPECTED,
                                    lastFailureProviderError, lastFailureModel
                                )
                            }
                        )
                    }
                    endRun(OperationKind.COMPACTING, compactionRecord)
                    onFinished(committed)
                }
            } finally {
                ticket.release()
                org.teslasoft.assistant.service.SummarizerForegroundService.finishHandoff(appContext)
            }
        }
    }

    /**
     * Writes a Chat Outline of [snapshot] (owner request, Nov 13 2026). Like a
     * compaction run it goes through the conversation oldest first, in
     * batches sized by the compaction token settings, shows its percentage,
     * and keeps running in the background. Each reply is added after the
     * outline so far. Nothing is saved until every batch has succeeded; a
     * cancelled or failed run keeps nothing. [mode] decides where the new
     * outline goes; [redoIndex] is the tab Redo This Outline replaces;
     * [promptId] is the outline prompt to use (null: the chat's chosen one). An
     * automatic summary update in progress is stopped first and picks up
     * again on its next cycle. After saving, an empty Tags line is filled
     * with suggested tags; a failed suggestion leaves it empty.
     */
    fun runOutline(
        snapshot: Snapshot,
        chatName: String,
        mode: OutlineMode,
        redoIndex: Int = -1,
        promptId: String? = null,
        onFinished: (Boolean) -> Unit = {}
    ) {
        if (manualCompactionRunning || outlineRunning) return
        cancel()
        outlineRunning = true
        lastFailureCategory = null
        lastFailureProviderError = null
        setOperationState(
            OperationState.Running(OperationKind.OUTLINING, chatName, snapshot.entries.size, 0)
        )
        val outlineRecord = runToken(OperationKind.OUTLINING)
        job = scope.launch {
            var committed = false
            try {
                val saved = outlineSnapshot(snapshot, chatName, mode, redoIndex, promptId)
                committed = saved != null
                // The outline is saved and the run counts as done from here.
                // Tags are separate work after it: cancelling them only
                // leaves the Tags line empty.
                if (saved != null) fillEmptyOutlineTags(saved)
            } catch (_: CancellationException) {
                // A cancelled outline keeps nothing; a cancelled tag
                // suggestion after the outline was saved keeps the outline.
            } catch (e: Exception) {
                recordUnexpectedFailure(e, OperationKind.OUTLINING, chatName)
            } finally {
                outlineRunning = false
                if (operationState is OperationState.Running) {
                    setOperationState(
                        if (committed) {
                            OperationState.Succeeded(OperationKind.OUTLINING, chatName)
                        } else {
                            OperationState.Failed(
                                OperationKind.OUTLINING,
                                chatName,
                                lastFailureCategory ?: SummarizerErrorCategory.UNEXPECTED,
                                lastFailureProviderError
                            )
                        }
                    )
                }
                endRun(OperationKind.OUTLINING, outlineRecord)
                onFinished(committed)
            }
        }
    }

    private suspend fun outlineSnapshot(
        snapshot: Snapshot,
        chatName: String,
        mode: OutlineMode,
        redoIndex: Int,
        promptId: String?
    ): String? {
        val chatId = chatIdProvider()
        if (chatId.isBlank() || snapshot.entries.isEmpty()) return null
        val prefs = Preferences.getPreferences(appContext, chatId)
        val target = snapshot.entries.size
        var outline = ""
        var done = 0
        val configuredBatchTokens = prefs.getCompactionAverageTokens()
        val maximumTokens = prefs.getCompactionMaximumTokens()
        var tokenBudget = configuredBatchTokens
        // The prompt is fixed when the run starts; its name names a new tab.
        val prompt = SummarizerPromptSets.activeVariant(
            prefs, SummarizerPromptSets.Kind.CHAT_OUTLINE, chatId, promptId
        )
        try {
            val runtime = resolveFoldRuntime(prefs, SummarizerPromptSets.Kind.CHAT_OUTLINE, prompt.text)
                ?: return null
            while (done < target) {
                when (val result = foldBatch(
                    runtime = runtime,
                    entries = snapshot.entries,
                    folded = done,
                    target = target,
                    summary = outline,
                    tokenBudget = tokenBudget,
                    configuredBatchTokens = configuredBatchTokens,
                    maximumTokens = maximumTokens,
                    purpose = FoldPurpose.OUTLINE
                )) {
                    is FoldBatchResult.Advanced -> {
                        // An outline batch returns the whole revised outline.
                        outline = result.summary
                        tokenBudget = result.tokenBudget
                        done = result.foldedCount
                        setOperationState(
                            OperationState.Running(OperationKind.OUTLINING, chatName, target, done)
                        )
                    }
                    FoldBatchResult.Failed -> return null
                }
            }
        } catch (cancelled: CancellationException) {
            setOperationState(OperationState.Cancelled(OperationKind.OUTLINING, chatName, 0))
            throw cancelled
        }
        if (outline.isBlank() || chatIdProvider() != chatId) return null

        // Read the saved outlines only now, so edits made while this ran stay.
        val current = ChatOutlines.load(appContext, prefs.getChatOutlines())
        val updated = when {
            mode == OutlineMode.REDO && redoIndex in current.indices ->
                ChatOutlines.afterRedo(current, redoIndex, outline, prompt.id, prompt.name)
            // A full set takes no new tab; nothing is saved.
            ChatOutlines.isFull(current) -> return null
            else -> ChatOutlines.afterGenerateNew(current, outline, prompt.id, prompt.name)
        }
        progressStage(Stage.SAVING_OUTLINE)
        prefs.setChatOutlines(ChatOutlines.toJson(updated), runToken(OperationKind.OUTLINING))
        notifyStateChanged()
        return outline
    }

    /** Fills an empty Tags line from [outline]; tags the user wrote are never replaced. */
    private suspend fun fillEmptyOutlineTags(outline: String) {
        val chatId = chatIdProvider()
        if (chatId.isBlank()) return
        val prefs = Preferences.getPreferences(appContext, chatId)
        if (prefs.getChatOutlineTags().isNotBlank()) return
        progressStage(Stage.GENERATING_TAGS)
        val tags = suggestOutlineTags(outline) ?: return
        if (chatIdProvider() == chatId && prefs.getChatOutlineTags().isBlank()) {
            progressStage(Stage.SAVING_OUTLINE)
            prefs.setChatOutlineTags(tags)
            notifyStateChanged()
        }
    }

    /** Suggested tags for the Tags line, or null when the request fails. A
     *  failure is silent on screen and recorded in exactly one log, like the
     *  image prompt summary. */
    private suspend fun suggestOutlineTags(outline: String): String? {
        val prefs = Preferences.getPreferences(appContext, "")
        val (endpoint, model, requestFavorite, routingResolution) =
            resolveOneShotTarget(prefs) ?: return null
        val body = SummarizerPrompts.outlineTagsRequestBody(outline)
        val evidence = SummarizerDiagnostics.RequestEvidence()
        val privateValues = listOf(body, outline, endpoint.apiKey)
        val report = requestProgress(model, tags = true)
        val text = try {
            withContext(Dispatchers.IO) {
                summarizerCompletion(
                    Preferences.getPreferences(appContext, chatIdProvider()),
                    endpoint, model, requestFavorite?.selectedProvider.orEmpty(),
                    routingResolution.providerJson, UsageFunction.OUTLINING, evidence,
                    listOf(ChatMessage(role = ChatRole.User, content = body)),
                    onProgress = report
                )
            }.trim()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Recorded like the image summary; the Tags line simply stays
            // empty for the user to fill in.
            val classified = GenerationErrorClassifier.classify(e, evidence.snapshot())
            recordOneShotFailure(
                prefs, SummarizerDiagnostics.owner(e, classified, evidence), e, evidence,
                endpoint, model, requestFavorite?.selectedProvider, privateValues,
                appContext.getString(R.string.chat_outline_tags_log_function)
            )
            return null
        }
        if (text.isBlank()) {
            recordOneShotFailure(
                prefs, SummarizerDiagnostics.Owner.EXTERNAL, null, evidence,
                endpoint, model, requestFavorite?.selectedProvider, privateValues,
                appContext.getString(R.string.chat_outline_tags_log_function)
            )
            return null
        }
        return ChatOutlineTags.clean(text)
    }

    /**
     * One-shot image-prompt summary (owner request, Aug 16 2026). Sends the
     * single [imagePrompt] to the configured Summary Model under the Image
     * Summary Prompt and returns the model's short version, or null when the
     * summarizer is not configured or the call fails. Silent in chat: an image
     * summary is a token-saving convenience, so a failure never writes a
     * Summarizer Error, never interrupts chat, and simply leaves the caller to
     * fall back to the full prompt and try again on a later turn. The failure
     * is still recorded in the Provider Failure Log or Error Log.
     */
    suspend fun summarizeImagePrompt(imagePrompt: String): String? {
        if (imagePrompt.isBlank()) return null
        val prefs = Preferences.getPreferences(appContext, "")

        val (endpoint, model, requestFavorite, routingResolution) =
            resolveOneShotTarget(prefs) ?: return null

        val instruction = SummarizerPromptSets.activeText(
            prefs,
            SummarizerPromptSets.Kind.IMAGE,
            chatIdProvider()
        )
        val body = SummarizerPrompts.imageSummaryRequestBody(instruction, imagePrompt)
        val evidence = SummarizerDiagnostics.RequestEvidence()
        val privateValues = listOf(body, imagePrompt, endpoint.apiKey)
        val text = try {
            withContext(Dispatchers.IO) {
                summarizerCompletion(
                    Preferences.getPreferences(appContext, chatIdProvider()),
                    endpoint, model, requestFavorite?.selectedProvider.orEmpty(),
                    routingResolution.providerJson, UsageFunction.IMAGE_DESCRIPTION, evidence,
                    listOf(ChatMessage(role = ChatRole.User, content = body)),
                    maxTokens = 200
                )
            }.trim()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val classified = GenerationErrorClassifier.classify(e, evidence.snapshot())
            recordOneShotFailure(
                prefs, SummarizerDiagnostics.owner(e, classified, evidence), e, evidence,
                endpoint, model, requestFavorite?.selectedProvider, privateValues
            )
            return null
        }
        if (text.isBlank()) {
            recordOneShotFailure(
                prefs, SummarizerDiagnostics.Owner.EXTERNAL, null, evidence,
                endpoint, model, requestFavorite?.selectedProvider, privateValues
            )
            return null
        }
        return text
    }

    /**
     * A failed image prompt summary is still silent in chat, but is recorded
     * in exactly one log (owner ruling, Oct 12 2026): a provider failure in the
     * Provider Failure Log as "Summarize Image Prompt", anything else in the
     * Error Log. Cancellation and missing setup are not recorded.
     */
    private fun recordOneShotFailure(
        prefs: Preferences,
        owner: SummarizerDiagnostics.Owner,
        error: Throwable?,
        evidence: SummarizerDiagnostics.RequestEvidence,
        endpoint: ApiEndpointObject,
        model: String,
        requestedProvider: String?,
        privateValues: List<String>,
        function: String = appContext.getString(R.string.provider_function_summarize_image_prompt)
    ) {
        val allPrivate = privateValues + evidence.privateResponseValues()
        val providerEvidence = evidence.snapshot()
        SummarizerDiagnostics.record(
            owner,
            logProviders = prefs.getLogChatFailures(),
            local = {
                org.teslasoft.assistant.preferences.Logger.logAsync(appContext, "crash", function, "error",
                    SummarizerDiagnostics.localDetail(
                        function, error ?: IllegalStateException("Local $function failure"), allPrivate
                    ))
            },
            external = {
                val message = buildString {
                    append(SummarizerDetailSanitizer.sanitize(
                        providerEvidence.errorMessages.joinToString("\n").ifBlank { null }
                            ?: error?.message, allPrivate
                    ) ?: "Provider returned no usable completion")
                    SummarizerDetailSanitizer.sanitize(evidence.body, allPrivate)?.let {
                        append("\nResponse evidence: ").append(it)
                    }
                }
                scope.launch(Dispatchers.IO) {
                    ProviderFailureLoggingPolicy.writeSafely {
                        org.teslasoft.assistant.preferences.Logger.logProviderFailure(
                            appContext, SummarizerDetailSanitizer.sanitize(endpoint.label, allPrivate) ?: "Not Reported",
                            SummarizerDetailSanitizer.sanitize(providerEvidence.actualServingProvider, allPrivate) ?: "Not Reported",
                            SummarizerDetailSanitizer.sanitize(model, allPrivate) ?: "Not Reported", function, message,
                            requestedRoutedProvider = SummarizerDetailSanitizer.sanitize(requestedProvider, allPrivate),
                            outerHttpStatus = providerEvidence.outerHttpStatus,
                            embeddedProviderStatus = providerEvidence.embeddedHttpStatus,
                            providerCode = SummarizerDetailSanitizer.sanitize(providerEvidence.providerCode, allPrivate),
                            providerType = SummarizerDetailSanitizer.sanitize(providerEvidence.providerType, allPrivate),
                            providerErrorType = SummarizerDetailSanitizer.sanitize(providerEvidence.providerErrorType, allPrivate),
                            contentFilterSide = providerEvidence.contentFilterSide?.wire,
                            attemptId = providerEvidence.attemptId
                        )
                    }
                }
            }
        )
    }

    /**
     * Backup chat title (owner ruling, Oct 12 2026): used only after the
     * chat's own model has used up its naming attempts. Runs whether or not
     * summarizing is on for this chat, since naming does not touch the
     * chat's summary. Sends [messages] (the conversation's text turns and the
     * naming instruction) to the configured Summary Model and returns its raw
     * reply, or null when no summarizer is set up or the call fails. Silent
     * like the image summary: a failure leaves the chat untitled and writes no
     * Summarizer Error.
     */
    suspend fun generateChatTitle(messages: List<ChatMessage>): String? {
        if (messages.isEmpty()) return null
        val prefs = Preferences.getPreferences(appContext, "")
        val (endpoint, model, requestFavorite, routingResolution) =
            resolveOneShotTarget(prefs) ?: return null

        val evidence = SummarizerDiagnostics.RequestEvidence()
        val privateValues = messages.mapNotNull { it.content } + endpoint.apiKey
        val text = try {
            withContext(Dispatchers.IO) {
                summarizerCompletion(
                    Preferences.getPreferences(appContext, chatIdProvider()),
                    endpoint, model, requestFavorite?.selectedProvider.orEmpty(),
                    routingResolution.providerJson, UsageFunction.SUMMARIZING, evidence,
                    messages
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val classified = GenerationErrorClassifier.classify(e, evidence.snapshot())
            recordOneShotFailure(
                prefs, SummarizerDiagnostics.owner(e, classified, evidence), e, evidence,
                endpoint, model, requestFavorite?.selectedProvider, privateValues, appContext.getString(R.string.provider_function_titling)
            )
            return null
        }
        if (text.isNullOrBlank()) {
            recordOneShotFailure(
                prefs, SummarizerDiagnostics.Owner.EXTERNAL, null, evidence,
                endpoint, model, requestFavorite?.selectedProvider, privateValues, appContext.getString(R.string.provider_function_titling)
            )
            return null
        }
        return text
    }

    private data class OneShotTarget(
        val endpoint: ApiEndpointObject,
        val model: String,
        val requestFavorite: org.teslasoft.assistant.preferences.dto.FavoriteModelObject?,
        val routingResolution: ProviderRoutingResolver.Resolution
    )

    /** The configured Summary Model for a one-shot call, or null when it is
     *  not set up or its routing is blocked. */
    private fun resolveOneShotTarget(prefs: Preferences): OneShotTarget? {
        val endpointId = prefs.getSummarizerEndpointId()
        if (endpointId.isBlank()) return null
        val endpoint = try {
            ApiEndpointPreferences.getApiEndpointPreferences(appContext)
                .getApiEndpoint(appContext, endpointId)
        } catch (_: Exception) {
            null
        } ?: return null
        val model = prefs.getSummarizerModel()
        if (endpoint.host.isBlank() || model.isBlank()) return null

        val requestFavorite = if (endpoint.isOpenRouterRouting()) {
            DedicatedModelRouting.SUMMARIZER.effective(appContext, endpointId, model)
        } else {
            null
        }
        val routingResolution = ProviderRoutingResolver.resolve(
            endpoint.isOpenRouterRouting(), requestFavorite
        )
        if (routingResolution.block != RoutingBlock.NONE) return null
        return OneShotTarget(endpoint, model, requestFavorite, routingResolution)
    }

    private suspend fun compactSnapshot(
        snapshot: Snapshot,
        chatName: String,
        stillCurrent: () -> Boolean,
        fromScratch: Boolean = false,
        redoNewest: Boolean = false
    ): Boolean {
        val chatId = chatIdProvider()
        if (chatId.isBlank() || snapshot.entries.isEmpty()) return false
        val prefs = Preferences.getPreferences(appContext, chatId)
        if (!prefs.ensureSummarizerProjectionCompatibility()) {
            val configuredModel = prefs.getSummarizerModel()
            recordFailure(
                prefs,
                SummarizerErrorCategory.SAVE_FAILED,
                appContext.getString(R.string.summarizer_unknown_profile),
                if (configuredModel.isBlank()) {
                    appContext.getString(R.string.summarizer_unknown_model)
                } else configuredModel,
                null,
                "The app could not establish a compatible persisted summary projection before compaction."
            )
            return false
        }

        val target = snapshot.entries.size
        // Cancel, during the run or after it finishes, puts this back.
        val checkpoint = prefs.compactionCheckpoint()
        val startingLock = prefs.getCompactionRegenerationLockBoundary()
        runStartLock = startingLock
        finishedCompactionCheckpoint = null
        val startingSummary = prefs.getSummarizerSummary()
        val startingFolded = prefs.getSummarizerFoldedCount()
        val startingVersion = prefs.getSummarizerProjectionVersion()
        val priorVersions = CompactionVersions.current(
            prefs.getCompactionVersions(), startingSummary, prefs.getManualCompactionBoundary()
        )
        // Redo applies only to the newest version while it is the one in use.
        val redone = if (redoNewest) {
            priorVersions.versions.lastOrNull()?.takeIf {
                CompactionVersions.canRedo(priorVersions, priorVersions.activeIndex) && it.count == target
            } ?: return false
        } else null
        val operationStartFolded = when {
            fromScratch -> 0
            redone != null -> redone.baseCount.coerceAtMost(target)
            else -> startingFolded.coerceAtMost(target)
        }

        setOperationState(
            OperationState.Running(
                OperationKind.COMPACTING,
                chatName,
                (target - operationStartFolded).coerceAtLeast(0),
                0
            )
        )

        // An ordinary compaction with no new messages adds nothing: no new
        // version, so older versions are not pushed out.
        if (!fromScratch && redone == null && operationStartFolded >= target) {
            prefs.setSummarizerEpisode("")
            notifyStateChanged()
            return true
        }

        // Compaction only adds (owner ruling, Nov 2 2026): the text it starts
        // from is kept exactly, and each reply is appended after it. Nothing
        // is saved until the whole run succeeds; a failure keeps nothing.
        val baseSummary = when {
            fromScratch -> ""
            redone != null -> redone.baseText
            else -> startingSummary
        }
        var summary = baseSummary
        var folded = operationStartFolded
        // Average is a soft target, with at most 2,000 extra tokens to finish
        // a prompt/reply pair. Only messages over the maximum split, and
        // sentences always stay whole.
        val configuredBatchTokens = prefs.getCompactionAverageTokens()
        val maximumTokens = prefs.getCompactionMaximumTokens()
        var tokenBudget = configuredBatchTokens

        try {
            if (folded < target) {
                val runtime = resolveFoldRuntime(prefs, SummarizerPromptSets.Kind.COMPACTION)
                    ?: return false
                while (folded < target) {
                    when (val result = foldBatch(
                        runtime = runtime,
                        entries = snapshot.entries,
                        folded = folded,
                        target = target,
                        summary = summary,
                        tokenBudget = tokenBudget,
                        configuredBatchTokens = configuredBatchTokens,
                        maximumTokens = maximumTokens
                    )) {
                        is FoldBatchResult.Advanced -> {
                            summary = SummarizerPrompts.appendCompaction(summary, result.summary)
                            tokenBudget = result.tokenBudget
                            folded = result.foldedCount
                            setOperationState(
                                OperationState.Running(
                                    OperationKind.COMPACTING,
                                    chatName,
                                    (target - operationStartFolded).coerceAtLeast(0),
                                    folded - operationStartFolded
                                )
                            )
                        }
                        FoldBatchResult.Failed -> return false
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            // Normal additive compaction saves any chunks already completed
            // when cancelled; Recompact from scratch and Redo keep the prior
            // compaction untouched so an incomplete replacement is never saved.
            var savedPartial = 0
            if (!fromScratch && redone == null && folded > operationStartFolded) {
                withContext(NonCancellable) {
                    val stillValid = chatIdProvider() == chatId &&
                        stillCurrent() &&
                        prefs.getSummarizerSummary() == startingSummary &&
                        prefs.getSummarizerFoldedCount() == startingFolded &&
                        prefs.getSummarizerProjectionVersion() == startingVersion
                    if (stillValid) {
                        val added = CompactionVersions.Version(folded, summary, operationStartFolded, baseSummary)
                        val versions = CompactionVersions.afterCompaction(priorVersions, added)
                        if (prefs.commitManualCompaction(
                                summary, folded, false, folded,
                                versionsJson = CompactionVersions.toJson(versions),
                                regenerationLock = CompactionVersions.furthestCount(versions),
                                runSaved = runToken(OperationKind.COMPACTING)
                            )
                        ) {
                            savedPartial = folded - operationStartFolded
                            notifyStateChanged()
                        } else {
                            restoreRunLock(prefs, startingLock)
                        }
                    } else {
                        restoreRunLock(prefs, startingLock)
                    }
                }
            } else {
                withContext(NonCancellable) { restoreRunLock(prefs, startingLock) }
            }
            manualCompactionRunning = false
            setOperationState(OperationState.Cancelled(OperationKind.COMPACTING, chatName, savedPartial))
            throw cancelled
        }

        // Do not overwrite a summary edit, automatic fold-in, or changed
        // canonical prefix that landed while the manual API calls were in
        // flight. Appended messages are intentionally outside this checkpoint.
        if (chatIdProvider() != chatId ||
            !stillCurrent() ||
            prefs.getSummarizerSummary() != startingSummary ||
            prefs.getSummarizerFoldedCount() != startingFolded ||
            prefs.getSummarizerProjectionVersion() != startingVersion
        ) {
            val configuredModel = prefs.getSummarizerModel()
            recordFailure(
                prefs,
                SummarizerErrorCategory.UNEXPECTED,
                appContext.getString(R.string.summarizer_unknown_profile),
                if (configuredModel.isBlank()) {
                    appContext.getString(R.string.summarizer_unknown_model)
                } else configuredModel,
                null,
                "Compaction finished generating, but its frozen conversation prefix or saved summary state changed before the atomic commit. Generated work was discarded."
            )
            return false
        }

        val added = CompactionVersions.Version(target, summary, operationStartFolded, baseSummary)
        val versions = when {
            fromScratch -> CompactionVersions.afterRecompactFromScratch(added)
            redone != null -> CompactionVersions.afterRedoNewest(priorVersions, added)
            else -> CompactionVersions.afterCompaction(priorVersions, added)
        }
        progressStage(Stage.SAVING_COMPACTION)
        if (!prefs.commitManualCompaction(
                summary, target, false, target,
                versionsJson = CompactionVersions.toJson(versions),
                regenerationLock = CompactionVersions.furthestCount(versions),
                runSaved = runToken(OperationKind.COMPACTING)
            )
        ) {
            val configuredModel = prefs.getSummarizerModel()
            recordFailure(
                prefs,
                SummarizerErrorCategory.SAVE_FAILED,
                appContext.getString(R.string.summarizer_unknown_profile),
                if (configuredModel.isBlank()) {
                    appContext.getString(R.string.summarizer_unknown_model)
                } else configuredModel,
                null,
                null
            )
            return false
        }
        finishedCompactionCheckpoint = CompactionUndoCheckpoint(
            before = checkpoint,
            after = prefs.compactionCheckpoint(),
            chatId = chatId
        )
        notifyStateChanged()
        return true
    }

    /**
     * Writes one summary section: first any unedited section whose messages
     * changed, otherwise the next new section past the Complete Messages
     * window. [snapshotProvider] is read live, before the request and again
     * when it returns; a result whose messages changed meanwhile is discarded.
     * The source-change handler decides whether to start another cycle.
     *
     * @return true to keep looping.
     */
    private suspend fun buildOneSection(
        force: Boolean,
        chatName: String,
        snapshotProvider: () -> Snapshot?
    ): Boolean {
        val snapshot = snapshotProvider() ?: run {
            // A run already going that can no longer read the chat: an actual failure when its
            // storage is unavailable, otherwise the chat closed or is changing and the run stops.
            if (operationState is OperationState.Running) {
                if (storageUnavailable()) recordChatUnreadable(chatName)
                else cycleResult = cycleResult.copy(stoppedEarly = true)
            }
            return false
        }
        val chatId = chatIdProvider()
        if (chatId.isBlank()) return false
        val prefs = Preferences.getPreferences(appContext, chatId)
        if (!prefs.getChatUseSummarizer()) return false
        // Summary state saved before the Include payload migration may hold
        // old inline payload material. A failed compatibility commit leaves
        // canonical history intact and simply postpones this cycle.
        if (!prefs.ensureSummarizerProjectionCompatibility()) {
            recordStorageFailure(prefs, chatName, "Could not migrate Summary Section storage.")
            return false
        }
        val current = snapshot.sources()
        if (current.any { it.id.isBlank() }) {
            // Messages still waiting for their permanent IDs: the run stops; nothing is claimed.
            if (operationState is OperationState.Running) cycleResult = cycleResult.copy(stoppedEarly = true)
            return false
        }
        val sections = SummarySectionStore.load(prefs, current) ?: run {
            recordStorageFailure(prefs, chatName, "Could not load Summary Sections.")
            return false
        }

        val replacing = sections.firstOrNull { it.awaitsRegeneration }
        val owned: List<SummarySections.SourceMessage> = if (replacing != null) {
            val byId = current.associateBy { it.id }
            replacing.messageIds.mapNotNull { byId[it] }
        } else {
            val covered = SummarySections.coveredCount(sections, current)
            val windowEdge = (current.size - snapshot.window.coerceAtLeast(1)).coerceAtLeast(0)
            val range = SummarySections.nextRange(current, covered, windowEdge, BATCH_SIZE, force)
                ?: return false
            current.subList(range.first, range.last + 1).toList()
        }
        if (owned.isEmpty()) {
            if (operationState is OperationState.Running) cycleResult = cycleResult.copy(stoppedEarly = true)
            return false
        }
        val start = current.indexOfFirst { it.id == owned.first().id }
        val context = SummarySections.contextBefore(current, start).toList()

        if (operationState !is OperationState.Running) {
            lastFailureCategory = null
            val totalRequested = run {
                val pendingRegen = sections.filter { it.awaitsRegeneration }
                    .sumOf { it.messageIds.size }
                val covered = SummarySections.coveredCount(sections, current)
                val windowEdge = (current.size - snapshot.window.coerceAtLeast(1)).coerceAtLeast(0)
                val remaining = (windowEdge - covered).coerceAtLeast(0)
                val plannedNew = if (force) remaining else (remaining / BATCH_SIZE) * BATCH_SIZE
                (pendingRegen + plannedNew).coerceAtLeast(owned.size)
            }
            setOperationState(
                OperationState.Running(OperationKind.SUMMARIZING, chatName, totalRequested, 0)
            )
        }

        val testRequest = sectionRequestForTest
        val runtime = if (testRequest != null) null
        else resolveFoldRuntime(prefs, SummarizerPromptSets.Kind.SUMMARY) ?: return false
        SummarizerRunRecords.sectionStarted(appContext, chatId, runToken(OperationKind.SUMMARIZING))
        val text = (if (runtime != null) requestSection(runtime, owned, context) else testRequest?.invoke(owned))
            ?: return false

        // Never save a summary written from messages that changed meanwhile.
        val latest = snapshotProvider()?.sources() ?: run {
            if (storageUnavailable()) recordChatUnreadable(chatName) else discardStale()
            return false
        }
        if (chatIdProvider() != chatId ||
            !SummarySections.sourceStillCurrent(owned, context, latest)
        ) {
            discardStale()
            return false
        }
        val fresh = SummarySectionStore.load(prefs, latest) ?: run {
            recordStorageFailure(prefs, chatName, "Could not load Summary Sections before saving.")
            return false
        }
        val updated = if (replacing != null) {
            val target = fresh.firstOrNull { it.id == replacing.id }
            if (!SummarySections.canCommitReplacement(replacing, target)) {
                discardStale()
                return false
            }
            fresh.map {
                if (it.id == replacing.id) SummarySections.newSection(owned, context, text, it.id) else it
            }
        } else {
            if (SummarySections.coveredCount(fresh, latest) != start) {
                // Another save covered these messages first: this section is not saved.
                discardStale()
                return true
            }
            fresh + SummarySections.newSection(owned, context, text)
        }
        val savedMark = runToken(OperationKind.SUMMARIZING)?.let { SummarizerRunRecords.summarySaved(it, cycleResult.saved + 1) }
        if (!SummarySectionStore.save(prefs, updated, savedMark)) {
            recordFailure(
                prefs, SummarizerErrorCategory.SAVE_FAILED, runtime?.endpoint?.label ?: "Not Reported",
                runtime?.model ?: prefs.getSummarizerModel(),
                httpStatus = null, detail = null
            )
            return false
        }
        if (!prefs.advanceSummaryRegenerationLockBoundary(SummarySections.coveredCount(updated, latest))) {
            recordFailure(prefs, SummarizerErrorCategory.SAVE_FAILED, runtime?.endpoint?.label ?: "Not Reported",
                runtime?.model ?: prefs.getSummarizerModel(), null, "Could not save the Summary Section regeneration boundary. Technical details were recorded in the error log.")
            return false
        }
        cycleResult = cycleResult.copy(saved = cycleResult.saved + 1)
        notifyStateChanged()
        val running = operationState as? OperationState.Running
        if (running?.kind == OperationKind.SUMMARIZING) {
            setOperationState(running.copy(successfulMessages = running.successfulMessages + owned.size))
        }
        return true
    }

    /**
     * One section summary call with no app-imposed response length ceiling.
     * @return the summary text, or null after recording the failure.
     */
    private suspend fun requestSection(
        runtime: FoldRuntime,
        owned: List<SummarySections.SourceMessage>,
        context: List<SummarySections.SourceMessage>
    ): String? {
        fun role(m: SummarySections.SourceMessage) = if (m.isBot) "Assistant" else "User"
        val body = SummarizerPrompts.sectionRequestBody(
            runtime.prompt,
            context.filter { it.text.isNotBlank() }.map { role(it) to it.text },
            owned.filter { it.text.isNotBlank() }.map { role(it) to it.text }
        )
        val requestSize = SummarizerRequestSize.capture(
            body, owned.filter { it.text.isNotBlank() }.map { it.text }
        )
        val evidence = SummarizerDiagnostics.RequestEvidence()
        val privateValues = (owned + context).map { it.text } + listOf(body, runtime.endpoint.apiKey)
        val onStage = requestProgress(runtime.model)
        val reply = try {
            withContext(Dispatchers.IO) {
                summarizerCompletion(
                    runtime.prefs, runtime.endpoint, runtime.model, runtime.requestedProvider,
                    runtime.providerJson, UsageFunction.SUMMARIZING, evidence,
                    listOf(ChatMessage(role = ChatRole.User, content = body)),
                    onProgress = onStage
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val classified = GenerationErrorClassifier.classify(e, evidence.snapshot())
            if (classified.code == org.teslasoft.assistant.util.GenErrorCode.C1) throw CancellationException("Request cancelled", e)
            val owner = SummarizerDiagnostics.owner(e, classified, evidence)
            recordFailure(
                runtime.prefs,
                if (owner == SummarizerDiagnostics.Owner.LOCAL) SummarizerErrorCategory.UNEXPECTED else SummarizerErrorClassifier.categorize(classified),
                runtime.endpoint.label,
                runtime.model,
                classified.httpStatus,
                SummarizerErrorDetail.readable(e),
                rawProviderError = e.message,
                rawResponseBody = evidence.body,
                failureOwner = owner,
                exception = e,
                providerEvidence = evidence.snapshot(),
                requestEndpoint = runtime.endpoint,
                requestedProvider = runtime.requestedProvider,
                requestSize = requestSize,
                privateValues = privateValues + evidence.privateResponseValues()
            )
            return null
        }
        val text = reply.trim()
        if (text.isBlank()) {
            recordFailure(
                runtime.prefs, SummarizerErrorCategory.RESPONSE_UNREADABLE,
                runtime.endpoint.label, runtime.model, null, null,
                failureOwner = SummarizerDiagnostics.Owner.EXTERNAL,
                providerEvidence = evidence.snapshot(),
                requestEndpoint = runtime.endpoint,
                requestedProvider = runtime.requestedProvider,
                requestSize = requestSize,
                privateValues = privateValues + evidence.privateResponseValues(),
                rawResponseBody = evidence.body
            )
            return null
        }
        return text
    }

    /** Only the selected version and instruction go to the summary model. */
    internal suspend fun refineSummary(prefs: Preferences, instruction: String, source: String): String? {
        if (source.isBlank() || instruction.isBlank()) return null
        val runtime = resolveFoldRuntime(prefs, SummarizerPromptSets.Kind.REFINING, instruction) ?: return null
        val evidence = SummarizerDiagnostics.RequestEvidence()
        val body = "$instruction\n\nSummary to refine:\n$source"
        val privateValues = listOf(body, instruction, source, runtime.endpoint.apiKey)
        fun logFailure(owner: SummarizerDiagnostics.Owner, error: Throwable?) {
            recordOneShotFailure(
                prefs, owner, error, evidence, runtime.endpoint, runtime.model,
                runtime.requestedProvider, privateValues, functionName(OperationKind.COMPACTING)
            )
        }
        val result = try {
            withContext(Dispatchers.IO) {
                summarizerCompletion(
                    prefs, runtime.endpoint, runtime.model, runtime.requestedProvider,
                    runtime.providerJson, UsageFunction.COMPACTING, evidence,
                    listOf(ChatMessage(role = ChatRole.User, content = body))
                ).trim()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val classified = GenerationErrorClassifier.classify(e, evidence.snapshot())
            val owner = SummarizerDiagnostics.owner(e, classified, evidence)
            logFailure(owner, e)
            recordFailure(
                prefs, SummarizerErrorClassifier.categorize(classified), runtime.endpoint.label,
                runtime.model, classified.httpStatus, SummarizerErrorDetail.readable(e),
                failureOwner = owner, providerEvidence = evidence.snapshot(),
                privateValues = privateValues + evidence.privateResponseValues(), diagnosticRecorded = true
            )
            return null
        }
        if (result.isBlank()) {
            logFailure(SummarizerDiagnostics.Owner.EXTERNAL, null)
            recordFailure(prefs, SummarizerErrorCategory.RESPONSE_UNREADABLE,
                runtime.endpoint.label, runtime.model, evidence.status, null,
                failureOwner = SummarizerDiagnostics.Owner.EXTERNAL, diagnosticRecorded = true)
            return null
        }
        return result
    }

    /** Resolve the configured Summary Model, routing, and the [promptKind]
     *  prompt once per cycle. */
    private fun resolveFoldRuntime(
        prefs: Preferences,
        promptKind: SummarizerPromptSets.Kind,
        /** The prompt's text when the caller already chose it. */
        promptText: String? = null
    ): FoldRuntime? {
        val endpointId = prefs.getSummarizerEndpointId()
        val endpoint = if (endpointId.isBlank()) null else try {
            ApiEndpointPreferences.getApiEndpointPreferences(appContext)
                .getApiEndpoint(appContext, endpointId)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            recordUnexpectedFailure(e, (operationState as? OperationState.Running)?.kind ?: OperationKind.SUMMARIZING,
                (operationState as? OperationState.Running)?.chatName.orEmpty())
            return null
        }
        // The Summary Model is an explicit selection. Endpoint changes clear
        // it to "Select"; never fall back to the profile's chat model behind
        // that UI.
        val model = prefs.getSummarizerModel()
        if (endpoint == null || endpoint.host.isBlank() || model.isBlank()) {
            recordFailure(
                prefs, SummarizerErrorCategory.MODEL_MISSING,
                endpoint?.label ?: appContext.getString(R.string.summarizer_unknown_profile),
                model.ifBlank { appContext.getString(R.string.summarizer_unknown_model) },
                httpStatus = null, detail = null
            )
            return null
        }

        val requestFavorite = if (endpoint.isOpenRouterRouting()) {
            DedicatedModelRouting.SUMMARIZER.effective(appContext, endpointId, model)
        } else {
            null
        }
        if (requestFavorite != null &&
            DedicatedModelRoutingPolicy.needsSetup(requestFavorite.routingType, requestFavorite)
        ) {
            recordFailure(
                prefs, SummarizerErrorCategory.MODEL_MISSING, endpoint.label, model,
                httpStatus = null,
                detail = appContext.getString(R.string.summarizer_routing_not_configured_detail)
            )
            return null
        }
        val routingResolution = ProviderRoutingResolver.resolve(
            endpoint.isOpenRouterRouting(), requestFavorite
        )
        if (routingResolution.block != RoutingBlock.NONE) {
            recordFailure(
                prefs, SummarizerErrorCategory.MODEL_MISSING, endpoint.label, model,
                httpStatus = null,
                detail = appContext.getString(R.string.summarizer_routing_not_configured_detail)
            )
            return null
        }

        return FoldRuntime(
            prefs = prefs,
            endpoint = endpoint,
            model = model,
            providerJson = routingResolution.providerJson,
            requestedProvider = when (requestFavorite?.routingType) {
                org.teslasoft.assistant.preferences.dto.FavoriteModelObject.ROUTING_ONLY -> requestFavorite.selectedProvider.ifBlank { "Not Reported" }
                org.teslasoft.assistant.preferences.dto.FavoriteModelObject.ROUTING_PREFERRED -> requestFavorite.providerOrder.joinToString(", ").ifBlank { "Automatic" }
                else -> "Automatic"
            },
            prompt = SummarizerPrompts.render(
                promptText ?: SummarizerPromptSets.activeText(prefs, promptKind, chatIdProvider())
            )
        )
    }

    /** A stored message is counted as folded only after all its pieces succeed. */
    private suspend fun foldBatch(
        runtime: FoldRuntime,
        entries: List<Entry>,
        folded: Int,
        target: Int,
        summary: String,
        tokenBudget: Int,
        configuredBatchTokens: Int,
        maximumTokens: Int,
        purpose: FoldPurpose = FoldPurpose.COMPACTION
    ): FoldBatchResult {
        val budgetAtStart = tokenBudget.coerceIn(1, maximumTokens)
        // A flat 2,000-token allowance finishes the last prompt/reply pair.
        // Never add it back after a provider has forced a smaller budget.
        val allowance = if (tokenBudget >= configuredBatchTokens) {
            minOf(CompactionBatches.EXCHANGE_ALLOWANCE_TOKENS, maximumTokens - budgetAtStart)
        } else 0
        val requestLimit = budgetAtStart + allowance
        val exchangeEnd = CompactionBatches.exchangeEnd(entries, folded, target)
        if (CompactionBatches.tokens(entries, folded, exchangeEnd) <= requestLimit) {
            return foldRequest(runtime, entries, folded, target, summary,
                budgetAtStart, configuredBatchTokens, allowance, purpose)
        }
        var addition = ""
        var context = summary
        var budget = budgetAtStart
        for (request in CompactionBatches.boundedRequests(
            entries.subList(folded, exchangeEnd), maximumTokens, requestLimit
        )) {
            var done = 0
            while (done < request.size) {
                val remainingAllowance = if (budget >= configuredBatchTokens) allowance else 0
                when (val result = foldRequest(runtime, request, done, request.size, context,
                    budget, configuredBatchTokens, remainingAllowance, purpose)) {
                    is FoldBatchResult.Advanced -> {
                        if (purpose == FoldPurpose.OUTLINE) {
                            // Each outline request returns the whole revised outline.
                            context = result.summary
                        } else {
                            addition = SummarizerPrompts.appendCompaction(addition, result.summary)
                            context = SummarizerPrompts.appendCompaction(context, result.summary)
                        }
                        done = result.foldedCount
                        budget = result.tokenBudget
                    }
                    FoldBatchResult.Failed -> return FoldBatchResult.Failed
                }
            }
        }
        return FoldBatchResult.Advanced(
            if (purpose == FoldPurpose.OUTLINE) context else addition,
            exchangeEnd,
            tokenBudget.coerceAtMost(budget)
        )
    }

    /** Fold one bounded batch without persisting it. */
    private suspend fun foldRequest(
        runtime: FoldRuntime,
        entries: List<Entry>,
        folded: Int,
        target: Int,
        summary: String,
        /** About how many tokens of messages one request carries: a request
         *  the service called too large is not tried again at that size in
         *  the same run. */
        tokenBudget: Int,
        configuredBatchTokens: Int,
        overrunTokens: Int = 0,
        purpose: FoldPurpose = FoldPurpose.COMPACTION
    ): FoldBatchResult {
        var report: (suspend (Stage) -> Unit)? = null
        var retrying = false
        var budget = tokenBudget.coerceAtLeast(1)
        var end = CompactionBatches.batchEnd(entries, folded, target, budget, overrunTokens)

        // On a too-large rejection, retry fewer whole exchanges. Oversized
        // exchanges have already been divided by foldBatch; a provider error
        // never permits skipping the rest of a message or cutting a sentence.
        while (true) {
            val departing = entries.subList(folded, end)
                .map { Pair(if (it.isBot) "Assistant" else "User", it.text) }
                .filter { it.second.isNotBlank() }

            if (departing.isEmpty()) {
                // Nothing to add: an outline stays as it is.
                return FoldBatchResult.Advanced(if (purpose == FoldPurpose.OUTLINE) summary else "", end, budget)
            }

            val body = when (purpose) {
                FoldPurpose.COMPACTION -> SummarizerPrompts.foldInRequestBody(
                    runtime.prompt,
                    summary,
                    departing
                )
                FoldPurpose.OUTLINE -> SummarizerPrompts.outlineRequestBody(
                    runtime.prompt,
                    summary,
                    departing
                )
            }
            val requestSize = SummarizerRequestSize.capture(
                body, departing.map { it.second }, summary, configuredBatchTokens, budget
            )
            val evidence = SummarizerDiagnostics.RequestEvidence()
            val privateValues = departing.map { it.second } + listOf(summary, body, runtime.endpoint.apiKey)
            if (report == null) report = requestProgress(runtime.model)
            val text: String
            try {
                text = withContext(Dispatchers.IO) {
                    summarizerCompletion(
                        runtime.prefs, runtime.endpoint, runtime.model, runtime.requestedProvider,
                        runtime.providerJson, UsageFunction.COMPACTING.takeIf { purpose == FoldPurpose.COMPACTION }
                            ?: UsageFunction.OUTLINING, evidence,
                        listOf(ChatMessage(role = ChatRole.User, content = body)),
                        onProgress = report, retrying = retrying
                    )
                }.trim()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val classified = GenerationErrorClassifier.classify(e, evidence.snapshot())
                if (classified.code == org.teslasoft.assistant.util.GenErrorCode.C1) throw CancellationException("Request cancelled", e)
                val owner = SummarizerDiagnostics.owner(e, classified, evidence)
                val category = if (owner == SummarizerDiagnostics.Owner.LOCAL) SummarizerErrorCategory.UNEXPECTED else SummarizerErrorClassifier.categorize(classified)
                if (category == SummarizerErrorCategory.REQUEST_TOO_LARGE &&
                    end > CompactionBatches.exchangeEnd(entries, folded, target)
                ) {
                    progressStage(Stage.REDUCING)
                    retrying = true
                    val (smallerEnd, smallerBudget) = CompactionBatches.shrink(entries, folded, end, target)
                    end = smallerEnd
                    budget = smallerBudget
                    continue
                }
                // Keep the real error beneath the entry's plain-language
                // message — the exception message and any distinct root cause,
                // as the chat's own error passage shows — but never the
                // multi-frame stack trace, which read like a crash dump (owner
                // ruling, Aug 31 2026). The full trace still lives in the app's
                // own error/crash logs, left untouched.
                val detail = SummarizerErrorDetail.readable(e)
                recordFailure(
                    runtime.prefs, category, runtime.endpoint.label, runtime.model,
                    classified.httpStatus, detail,
                    rawProviderError = e.message,
                    rawResponseBody = evidence.body,
                    failureOwner = owner,
                    exception = e,
                    providerEvidence = evidence.snapshot(),
                    requestEndpoint = runtime.endpoint,
                    requestedProvider = runtime.requestedProvider,
                    requestSize = requestSize,
                    privateValues = privateValues + evidence.privateResponseValues()
                )
                return FoldBatchResult.Failed
            }

            // An outline reply that cannot be applied fails the same way
            // as an empty one; nothing from it is applied.
            val outlineResult = if (purpose == FoldPurpose.OUTLINE && text.isNotBlank()) {
                OutlineSections.inspect(summary, text)
            } else null
            val revised = outlineResult?.outline ?: if (purpose == FoldPurpose.OUTLINE) null else text
            if (text.isBlank() || revised == null) {
                recordFailure(
                    runtime.prefs,
                    SummarizerErrorCategory.RESPONSE_UNREADABLE,
                    runtime.endpoint.label,
                    runtime.model,
                    null,
                    if (text.isBlank()) "Outline response: empty completion"
                    else "Outline response: ${outlineResult?.failure?.name ?: "unusable"}",
                    failureOwner = SummarizerDiagnostics.Owner.EXTERNAL,
                    providerEvidence = evidence.snapshot(),
                    requestEndpoint = runtime.endpoint,
                    requestedProvider = runtime.requestedProvider,
                    requestSize = requestSize,
                    privateValues = privateValues + evidence.privateResponseValues(),
                    rawResponseBody = evidence.body
                )
                return FoldBatchResult.Failed
            }

            return FoldBatchResult.Advanced(revised, end, budget)
        }
    }

    private fun recordFailure(
        prefs: Preferences,
        category: SummarizerErrorCategory,
        profile: String,
        model: String,
        httpStatus: Int?,
        detail: String?,
        rawProviderError: String? = null,
        rawResponseBody: String? = null,
        failureOwner: SummarizerDiagnostics.Owner = if (category == SummarizerErrorCategory.MODEL_MISSING)
            SummarizerDiagnostics.Owner.CONFIGURATION else SummarizerDiagnostics.Owner.LOCAL,
        exception: Throwable? = null,
        providerEvidence: org.teslasoft.assistant.providers.ProviderDiagnosticSnapshot? = null,
        requestEndpoint: ApiEndpointObject? = null,
        requestedProvider: String? = null,
        privateValues: List<String> = emptyList(),
        diagnosticRecorded: Boolean = false,
        requestSize: SummarizerRequestSize? = null
    ) {
        if (failureOwner == SummarizerDiagnostics.Owner.CANCELLED) return
        lastFailureCategory = category
        lastFailureModel = model
        lastFailureProviderError = if (failureOwner == SummarizerDiagnostics.Owner.EXTERNAL)
            SummarizerDetailSanitizer.sanitize(providerEvidence?.errorMessages?.joinToString("\n")
                ?.ifBlank { null } ?: rawProviderError, privateValues) else null
        val safeDetail = SummarizerDetailSanitizer.sanitize(lastFailureProviderError ?: detail, privateValues)
        val responseDetail = if (httpStatus != null) {
            "HTTP status: $httpStatus" + (safeDetail?.let { "\n$it" } ?: "")
        } else {
            safeDetail
        }
        val decorated = listOfNotNull(responseDetail, requestSize?.format()).joinToString("\n")
            .ifBlank { null }
        // Owner ruling (Oct 4 2026, replacing July 29): a failure the AI
        // service caused goes to the Provider Failure Log with what was being
        // done (Summarizing or Compacting); any other failure goes to the
        // Error Log.
        val running = operationState as? OperationState.Running
        if (running != null && !diagnosticRecorded) {
            recordAppLogEntry(
                prefs = prefs,
                state = running,
                category = category,
                model = model,
                failureOwner = failureOwner,
                exception = exception,
                providerEvidence = providerEvidence?.let {
                    it.copy(outerHttpStatus = it.outerHttpStatus ?: httpStatus)
                },
                requestEndpoint = requestEndpoint,
                requestedProvider = requestedProvider,
                privateValues = privateValues,
                rawProviderError = rawProviderError,
                technicalDetail = responseDetail,
                rawResponseBody = rawResponseBody,
                requestSize = requestSize
            )
        }

        // A Chat Outline failure goes to the Error Log or Provider Failure Log
        // above and to the outline's own error box, not to this chat's
        // Summarizer Errors, which describe the automatic summary.
        if (running?.kind == OperationKind.OUTLINING) {
            notifyStateChanged()
            return
        }

        var newEpisode = false
        try {
            val current = SummarizerErrorLog.fromJson(prefs.getSummarizerErrors())
            val result = SummarizerErrorLog.record(
                current, prefs.getSummarizerEpisode(), category,
                System.currentTimeMillis(), profile, model, decorated
            )
            newEpisode = result.newEpisode
            prefs.setSummarizerErrors(SummarizerErrorLog.toJson(result.entries))
            prefs.setSummarizerEpisode(category.name)
            prefs.setSummarizerErrorsUnseen(true)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            prefs.reportSummarizerStorageFailure("Summarizer/Compact: persist error status", e)
        }

        if (newEpisode) {
            listener?.onSummarizerErrorEpisode()
        }
        notifyStateChanged()
    }

    private fun recordAppLogEntry(
        prefs: Preferences,
        state: OperationState.Running,
        category: SummarizerErrorCategory,
        model: String,
        failureOwner: SummarizerDiagnostics.Owner,
        exception: Throwable?,
        providerEvidence: org.teslasoft.assistant.providers.ProviderDiagnosticSnapshot?,
        requestEndpoint: ApiEndpointObject?,
        requestedProvider: String?,
        privateValues: List<String>,
        rawProviderError: String?,
        technicalDetail: String?,
        rawResponseBody: String? = null,
        requestSize: SummarizerRequestSize? = null
    ) {
        val function = functionName(state.kind)
        SummarizerDiagnostics.record(
            failureOwner,
            logProviders = failureOwner != SummarizerDiagnostics.Owner.EXTERNAL || prefs.getLogChatFailures(),
            local = {
                // Storage APIs record the original exception at the failure site,
                // including when used outside this controller. Do not duplicate it.
                if (category != SummarizerErrorCategory.SAVE_FAILED || prefs.summarizerStorageFailure == null) {
                val error = exception ?: IllegalStateException(technicalDetail ?: "Local $function failure: $category")
                org.teslasoft.assistant.preferences.Logger.logAsync(appContext, "crash", function, "error",
                    listOfNotNull(SummarizerDiagnostics.localDetail(function, error, privateValues),
                        requestSize?.format()).joinToString("\n"))
                }
            },
            external = {
                val endpoint = requestEndpoint
                val requested = requestedProvider
                val message = buildString {
                    append(SummarizerDetailSanitizer.sanitize(providerEvidence?.errorMessages?.joinToString("\n")
                        ?.ifBlank { null } ?: rawProviderError ?: technicalDetail, privateValues) ?: "Provider returned no usable completion")
                    // Strip completion and request payload fields before keeping wire evidence.
                    SummarizerDetailSanitizer.sanitize(rawResponseBody, privateValues)?.let { append("\nResponse evidence (").append(rawResponseBody?.length ?: 0).append(" characters): ").append(it) }
                    requestSize?.let { append("\n").append(it.format()) }
                }
                scope.launch(Dispatchers.IO) {
                    ProviderFailureLoggingPolicy.writeSafely {
                        org.teslasoft.assistant.preferences.Logger.logProviderFailure(
                            appContext, SummarizerDetailSanitizer.sanitize(endpoint?.label, privateValues) ?: "Not Reported",
                            SummarizerDetailSanitizer.sanitize(providerEvidence?.actualServingProvider, privateValues) ?: "Not Reported",
                            SummarizerDetailSanitizer.sanitize(model, privateValues) ?: "Not Reported", function, message,
                            requestedRoutedProvider = SummarizerDetailSanitizer.sanitize(requested, privateValues),
                            outerHttpStatus = providerEvidence?.outerHttpStatus,
                            embeddedProviderStatus = providerEvidence?.embeddedHttpStatus,
                            providerCode = SummarizerDetailSanitizer.sanitize(providerEvidence?.providerCode, privateValues),
                            providerType = SummarizerDetailSanitizer.sanitize(providerEvidence?.providerType, privateValues),
                            providerErrorType = SummarizerDetailSanitizer.sanitize(providerEvidence?.providerErrorType, privateValues),
                            contentFilterSide = providerEvidence?.contentFilterSide?.wire,
                            attemptId = providerEvidence?.attemptId
                        )
                    }
                }
            }
        )
    }

    /**
     * Device tests only: answers each summary section's request in place of
     * the AI service, so the real saving and result tracking can be driven.
     */
    @androidx.annotation.VisibleForTesting
    internal var sectionRequestForTest: (suspend (List<SummarySections.SourceMessage>) -> String?)? = null

    /** What this automatic summary run saved and discarded (Owner, 2026-11-25). */
    private var cycleResult = SummaryCycleResult()
    private var storageUnavailable: () -> Boolean = { false }

    /** A section made from messages that changed meanwhile was thrown away: not an error. */
    private fun discardStale() {
        cycleResult = cycleResult.copy(discarded = cycleResult.discarded + 1)
    }

    /** The chat's stored messages could not be read when the summary returned: an actual failure. */
    private fun recordChatUnreadable(chatName: String) {
        val chatId = chatIdProvider()
        if (chatId.isBlank()) {
            lastFailureCategory = SummarizerErrorCategory.SAVE_FAILED
            return
        }
        val prefs = Preferences.getPreferences(appContext, chatId)
        if (operationState !is OperationState.Running)
            setOperationState(OperationState.Running(OperationKind.SUMMARIZING, chatName, 0, 0))
        recordFailure(prefs, SummarizerErrorCategory.SAVE_FAILED, "Not Reported",
            prefs.getSummarizerModel(), null, appContext.getString(R.string.summarizer_chat_unreadable_detail))
    }

    private fun recordStorageFailure(prefs: Preferences, chatName: String, detail: String) {
        if (operationState !is OperationState.Running)
            setOperationState(OperationState.Running(OperationKind.SUMMARIZING, chatName, 0, 0))
        recordFailure(prefs, SummarizerErrorCategory.SAVE_FAILED, "Not Reported",
            prefs.getSummarizerModel(), null, "$detail Technical details were recorded in the error log.")
    }

    private fun recordUnexpectedFailure(error: Exception, kind: OperationKind, chatName: String) {
        val function = functionName(kind)
        org.teslasoft.assistant.preferences.Logger.logAsync(appContext, "crash", function, "error",
            SummarizerDiagnostics.localDetail(function, error))
        lastFailureCategory = SummarizerErrorCategory.UNEXPECTED
        if (operationState !is OperationState.Running)
            setOperationState(OperationState.Running(kind, chatName, 0, 0))
        try {
            val prefs = Preferences.getPreferences(appContext, chatIdProvider())
            recordFailure(prefs, SummarizerErrorCategory.UNEXPECTED, "Not Reported",
                prefs.getSummarizerModel(), null, "Technical details were recorded in the error log.",
                exception = error, diagnosticRecorded = true)
        } catch (statusError: Exception) {
            if (statusError is CancellationException) throw statusError
            // A broken local store must not erase the original diagnostic or
            // leave the operation falsely reported as successful.
            org.teslasoft.assistant.preferences.Logger.logAsync(appContext, "crash", function, "error",
                SummarizerDiagnostics.localDetail("$function: record failure status", statusError))
        }
    }

    /** What the Error Log and Provider Failure Log call this work. */
    private fun functionName(kind: OperationKind): String = when (kind) {
        OperationKind.COMPACTING -> appContext.getString(R.string.provider_function_compaction)
        OperationKind.SUMMARIZING -> appContext.getString(R.string.provider_function_summarizing)
        OperationKind.OUTLINING -> appContext.getString(R.string.usage_function_outlining)
    }

    private fun notifyStateChanged() {
        listener?.onSummarizerStateChanged()
    }

    /**
     * Each operation kind's interruption record (SummarizerRunRecords): its
     * token and the chat it was started for. Kept per kind, because an
     * outline or compaction starts while a cancelled summary is still ending.
     */
    private val runTokens = java.util.EnumMap<OperationKind, Pair<String, String>>(OperationKind::class.java)

    /** The token the running operation of [kind] saves with its result. */
    private fun runToken(kind: OperationKind): String? = runTokens[kind]?.first

    /** Where the running summary cycle keeps the record it created (see [runCycle]). */
    private var summaryRecordHolder: Array<String?>? = null

    /**
     * A job's own clean-up: removes the record it created, whether or not its
     * ending was published (another operation's state can mask it). A record
     * a newer run of the same kind created is left alone.
     */
    private fun endRun(kind: OperationKind, token: String?) {
        token ?: return
        val held = runTokens[kind] ?: return
        if (held.first != token) return
        runTokens.remove(kind)
        SummarizerRunRecords.ended(appContext, held.second, kind, token)
        val current = chatIdProvider()
        if (current != held.second) SummarizerRunRecords.ended(appContext, current, kind, token)
    }

    private fun setOperationState(next: OperationState) {
        val previous = operationState
        if (previous is OperationState.Running && next !is OperationState.Running &&
            next != OperationState.Idle && kindOf(next) != previous.kind) return
        terminalClearJob?.cancel()
        val now = SystemClock.elapsedRealtime()
        val state = when {
            next is OperationState.Running -> {
                val prior = (previous as? OperationState.Running)?.takeIf { it.kind == next.kind }?.progress
                next.copy(progress = next.progress ?: prior ?: SummarizerProgress(++progressSequence, now))
            }
            next is OperationState.Succeeded -> next.copy(
                progress = (previous as? OperationState.Running)?.progress?.finish(now) ?: next.progress
            )
            else -> next
        }
        operationState = state
        val kind = kindOf(state)
        if (state is OperationState.Running) {
            // A new operation of this kind gets its record, whatever ran before it.
            if (!runTokens.containsKey(state.kind)) {
                val chatId = chatIdProvider()
                SummarizerRunRecords.started(appContext, chatId, state.kind)?.let { token ->
                    runTokens[state.kind] = token to chatId
                    if (state.kind == OperationKind.SUMMARIZING) summaryRecordHolder?.set(0, token)
                }
            }
        } else if (kind != null) {
            // Every ending of an operation (success, failure, cancellation, a superseded result) removes its record.
            runTokens.remove(kind)?.let { (token, chatId) ->
                SummarizerRunRecords.ended(appContext, chatId, kind, token)
                val current = chatIdProvider()
                if (current != chatId) SummarizerRunRecords.ended(appContext, current, kind, token)
            }
        }
        if (state is OperationState.Running) {
            if (previous !is OperationState.Running) {
                org.teslasoft.assistant.service.SummarizerForegroundService.begin(
                    appContext,
                    chatIdProvider(),
                    state.chatName,
                    state.kind
                )
            }
            if (previous !is OperationState.Running || previous.percent != state.percent) {
                org.teslasoft.assistant.service.SummarizerForegroundService.progress(
                    appContext,
                    chatIdProvider(),
                    state.percent
                )
            }
        } else if (previous is OperationState.Running) {
            org.teslasoft.assistant.service.SummarizerForegroundService.end(
                appContext,
                chatIdProvider()
            )
        }
        listener?.onSummarizerOperationChanged(state)
        if (state is OperationState.PartiallyUpdated || state is OperationState.Cancelled) {
            terminalClearJob = scope.launch {
                delay(if (state is OperationState.Cancelled) 250L else 3500L)
                if (operationState == state) setOperationState(OperationState.Idle)
            }
        }
    }

    private fun progressStage(stage: Stage) {
        val running = operationState as? OperationState.Running ?: return
        val progress = running.progress ?: return
        val updated = progress.advance(stage, SystemClock.elapsedRealtime())
        if (updated != progress) setOperationState(running.copy(progress = updated))
    }

    private fun requestProgress(model: String, tags: Boolean = false): (suspend (Stage) -> Unit)? {
        val running = operationState as? OperationState.Running ?: return null
        val progress = running.progress ?: return null
        val updated = if (tags) progress.copy(model = model, outlineTags = true)
            .advance(Stage.GENERATING_TAGS, SystemClock.elapsedRealtime()) else progress.nextChunk(model)
        setOperationState(running.copy(progress = updated))
        return { stage ->
            withContext(Dispatchers.Main.immediate) {
                currentCoroutineContext().ensureActive()
                val active = operationState as? OperationState.Running ?: return@withContext
                val current = active.progress ?: return@withContext
                if (current.operationId == updated.operationId &&
                    current.chunk == updated.chunk && current.outlineTags == tags) {
                    progressStage(stage)
                }
            }
        }
    }

    /**
     * Sends one Summarizer request with the Summarizer's parameters (those on
     * Summarizer Settings; never an API profile's) and returns the reply text,
     * empty when the reply had none.
     *
     * Parameters the service reports the model does not accept are left out.
     * When the provider explicitly refuses a parameter that was sent, the
     * request is sent once more without it; any other failure is thrown as
     * is. The saved values are never changed. A success is recorded on the
     * model's Summarizer Recent entry.
     */
    internal suspend fun summarizerCompletion(
        prefs: Preferences,
        endpoint: ApiEndpointObject,
        model: String,
        requestedProvider: String,
        providerJson: com.google.gson.JsonObject?,
        function: UsageFunction,
        evidence: SummarizerDiagnostics.RequestEvidence,
        messages: List<ChatMessage>,
        maxTokens: Int? = null,
        onProgress: (suspend (Stage) -> Unit)? = null,
        retrying: Boolean = false
    ): String {
        val values = FavoriteModelParameters.live(appContext, ModelPickerScope.SUMMARIZER)
        val supported = ModelSupportedParametersStore.get(appContext).supported(endpoint.id, model)
        val parameters = ModelRequestParameters.from(values, supported)
        return try {
            sendSummarizerRequest(
                prefs, endpoint, model, requestedProvider, providerJson, function, evidence,
                messages, maxTokens, parameters, onProgress, retrying
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val refused = ModelParameterRejection.rejected(
                evidence.status, evidence.body, e.message, parameters.sentNames()
            )
            if (refused.isEmpty()) throw e
            // The retry's evidence is its own.
            evidence.status = null
            evidence.body = null
            sendSummarizerRequest(
                prefs, endpoint, model, requestedProvider, providerJson, function, evidence,
                messages, maxTokens, parameters.without(refused), onProgress, retrying = true
            )
        }
    }

    private suspend fun sendSummarizerRequest(
        prefs: Preferences,
        endpoint: ApiEndpointObject,
        model: String,
        requestedProvider: String,
        providerJson: com.google.gson.JsonObject?,
        function: UsageFunction,
        evidence: SummarizerDiagnostics.RequestEvidence,
        messages: List<ChatMessage>,
        maxTokens: Int?,
        parameters: ModelRequestParameters,
        onProgress: (suspend (Stage) -> Unit)?,
        retrying: Boolean
    ): String {
        val serviceTier = if (org.teslasoft.assistant.providers.ServiceTierProvider.supportsServiceTier(endpoint)) {
            org.teslasoft.assistant.providers.ServiceTier.fromSerialized(
                DedicatedModelRouting.SUMMARIZER.effective(appContext, endpoint.id, model)?.serviceTier
            )
        } else {
            org.teslasoft.assistant.providers.ServiceTier.STANDARD
        }
        val text = withSummarizerUsage(prefs, endpoint, model, requestedProvider, function, serviceTier) { attempt ->
            val client = buildClient(endpoint, providerJson, evidence, attempt, onProgress, serviceTier)
            evidence.dispatched = true
            val request = ChatCompletionRequest(
                model = ModelId(model),
                messages = messages,
                maxTokens = maxTokens,
                temperature = parameters.temperature,
                topP = parameters.topP,
                frequencyPenalty = parameters.frequencyPenalty,
                presencePenalty = parameters.presencePenalty,
                // A streamed reply reports its usage only when asked.
                streamOptions = if (parameters.stream) StreamOptions(includeUsage = true) else null
            )
            onProgress?.invoke(if (retrying) Stage.RETRYING else Stage.SENDING)
            val response = if (parameters.stream) {
                val reply = StringBuilder()
                client.chatCompletions(request).collect { chunk ->
                    chunk.choices.firstOrNull()?.delta?.content
                        ?.takeIf { it.isNotEmpty() && it != "null" }?.let { content ->
                            if (reply.isEmpty()) onProgress?.invoke(Stage.RECEIVING)
                            reply.append(content)
                        }
                }
                reply.toString()
            } else {
                client.chatCompletion(request).choices.firstOrNull()?.message?.content?.toString().orEmpty()
            }
            onProgress?.invoke(Stage.PROCESSING)
            response
        }
        DedicatedModelRouting.SUMMARIZER.recordUse(appContext, endpoint.id, model)
        return text
    }

    /**
     * Runs one Summarizer or Compact request and logs what it cost to the
     * chat's usage log under summarization. Counts and charges come only from
     * the provider's response; a failed request is logged only when the
     * provider reported usage.
     */
    private suspend fun <T> withSummarizerUsage(
        prefs: Preferences,
        endpoint: ApiEndpointObject,
        model: String,
        requestedProvider: String,
        function: UsageFunction,
        serviceTier: org.teslasoft.assistant.providers.ServiceTier = org.teslasoft.assistant.providers.ServiceTier.STANDARD,
        block: suspend (ProviderUsageAttempt) -> T
    ): T = coroutineScope {
        val attempt = ProviderUsageAttempt(
            requestedModel = model,
            fallbackProvider = requestedProvider.trim()
                .ifBlank { TokenUsageAccounting.PROVIDER_NOT_REPORTED },
            apiEndpoint = endpoint.host
        )
        // The response observer runs beside the client; wait for it before
        // reading the attempt.
        attempt.beginObservation()
        val pricing = async(Dispatchers.IO) { TokenPricingCatalogClient.load(endpoint, model, serviceTier) }
        var succeeded = false
        try {
            val result = block(attempt)
            succeeded = true
            result
        } finally {
            withContext(NonCancellable) {
                val record = AuxiliaryUsage.record(attempt, pricing, succeeded) { reportedModel ->
                    TokenPricingCatalogClient.load(endpoint, reportedModel, serviceTier)
                }
                if (record != null) {
                    withContext(Dispatchers.IO) {
                        UsageLogStore.append(
                            prefs,
                            listOf(UsageLog.entry(UsageCategory.SUMMARIZING, null, record, function = function))
                        )
                    }
                }
            }
        }
    }

    /**
     * Same auth handling as the chat funnel and the Memory Assistant, but
     * with THIS endpoint's own Connection Timeout and Response Time — the
     * error wording tells the user to raise exactly those values (§2.3/2.4).
     * No client-level auto-retry: retry happens on the next eligible cycle,
     * never as a rapid background loop (§3).
     */
    @OptIn(io.ktor.util.InternalAPI::class)
    private fun buildClient(
        endpoint: ApiEndpointObject,
        providerRouting: com.google.gson.JsonObject?,
        // Diagnostic capture (owner-approved, Aug 31 2026): when present, the
        // exact raw response body the provider returned for this call is stored
        // here, so a failure can log what the AI service actually sent back —
        // e.g. an error notice returned in place of a completion.
        rawResponseSink: SummarizerDiagnostics.RequestEvidence? = null,
        // Usage capture: the provider's reported counts and charge for this
        // call, read from the same response body.
        usageAttempt: ProviderUsageAttempt? = null,
        onProgress: (suspend (Stage) -> Unit)? = null,
        serviceTier: org.teslasoft.assistant.providers.ServiceTier = org.teslasoft.assistant.providers.ServiceTier.STANDARD
    ): OpenAI {
        val isBearerAuth = endpoint.authType == ApiEndpointObject.AUTH_BEARER
        val extraHeaders: Map<String, String> = when (endpoint.authType) {
            ApiEndpointObject.AUTH_X_API_KEY -> mapOf("x-api-key" to endpoint.apiKey)
            ApiEndpointObject.AUTH_API_KEY -> mapOf("api-key" to endpoint.apiKey)
            else -> emptyMap()
        }
        val connectSeconds = ApiEndpointObject
            .coerceConnectTimeoutSeconds(endpoint.connectTimeoutSeconds)
        val responseSeconds = ApiEndpointObject
            .coerceResponseTimeoutSeconds(endpoint.responseTimeoutSeconds)
        return OpenAI(
            OpenAIConfig(
                token = if (isBearerAuth) endpoint.apiKey else "",
                logging = LoggingConfig(LogLevel.None, com.aallam.openai.api.logging.Logger.Simple),
                timeout = Timeout(
                    connect = connectSeconds.seconds,
                    socket = responseSeconds.seconds
                ),
                organization = null,
                headers = extraHeaders,
                host = OpenAIHost(composeChatHost(endpoint.host, endpoint.chatEndpoint)),
                proxy = null,
                retry = RetryStrategy(maxRetries = 0),
                httpClientConfig = {
                    if (onProgress != null) {
                        install(createClientPlugin("SummarizerProgress") {
                            on(Send) { request ->
                                onProgress(Stage.WAITING)
                                proceed(request)
                            }
                        })
                    }
                    if (rawResponseSink != null || usageAttempt != null) {
                        install(ResponseObserver) {
                            onResponse { response ->
                                try {
                                    // Read the observer's copy without completing the shared response
                                    // job before the streaming consumer attaches to its channel.
                                    val body = response.content.readRemaining().readText(
                                        charset = response.charset() ?: Charsets.UTF_8
                                    )
                                    rawResponseSink?.status = response.status.value
                                    rawResponseSink?.body = body
                                    if (usageAttempt != null) {
                                        if (response.status.value in 200..299) {
                                            // A streamed reply arrives as event lines.
                                            (ReportedProviderParser.observeCompletedBody(body)
                                                ?: ReportedProviderParser.observeStreamedBody(body))
                                                ?.let(usageAttempt::noteRawObservation)
                                        } else {
                                            usageAttempt.noteHttpResponse(response.status.value, body)
                                        }
                                    }
                                } finally {
                                    usageAttempt?.finishObservation()
                                }
                            }
                        }
                    }
                    val attachRouting = endpoint.isOpenRouterRouting() && providerRouting != null
                    val attachTier = org.teslasoft.assistant.providers.ServiceTierProvider.supportsServiceTier(endpoint) &&
                        serviceTier.requestValue() != null
                    if (attachRouting || attachTier) {
                        // Each fold-in call and size-split retry is built through
                        // this client, so the selected Summarizer routing or service
                        // tier is attached to every outgoing request.
                        install(createClientPlugin("SummarizerProviderRouting") {
                            on(Send) { request ->
                                val content = request.body as? TextContent
                                if (content?.contentType?.match(ContentType.Application.Json) == true) {
                                    var body = content.text
                                    if (attachRouting) {
                                        body = ProviderRoutingSerializer.augmentBody(body, providerRouting!!)
                                    }
                                    if (attachTier) {
                                        body = org.teslasoft.assistant.providers.ServiceTierRequestSerializer.augmentChatBody(body, serviceTier)
                                    }
                                    request.setBody(
                                        TextContent(
                                            body,
                                            content.contentType ?: ContentType.Application.Json
                                        )
                                    )
                                }
                                proceed(request)
                            }
                        })
                    }
                }
            )
        )
    }

    /** Mirrors ChatActivity.composeChatHost: honour a custom chat-completions
     *  path when the endpoint profile carries one. */
    private fun composeChatHost(rawBase: String?, rawEndpoint: String?): String {
        var base = (rawBase ?: "").trim()
        if (base.isBlank()) return base
        if (!base.endsWith("/")) base += "/"
        val endpoint = (rawEndpoint ?: ApiEndpointObject.DEFAULT_CHAT_ENDPOINT).trim().trimStart('/')
        val marker = "chat/completions"
        val full = base + endpoint
        return if (full.endsWith(marker)) full.removeSuffix(marker) else base
    }
}
