package org.teslasoft.assistant.conversation.parallel

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.teslasoft.assistant.conversation.responsegroups.*
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.usage.*
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** One transient owner per actual request. No credentials or current activity state are stored here. */
internal data class ParallelRequest(
    val target: ResponseGroupTarget,
    val slotId: String,
    val versionId: String,
    val requestId: String,
    val assignment: ResponseModelAssignment,
    val prompt: List<ResponseSnapshotPart>,
    val attachmentBytes: Map<String, ByteArray>,
    val usage: ProviderUsageAttempt,
    val continuationMessages: List<String> = emptyList(),
    val omitTools: Boolean = false
)

/** The transport must return only after its request-scoped usage/reasoning observers have drained.
 * No retries, continuations or extra calls are implicit in this interface.
 */
internal fun interface ParallelTransport {
    suspend fun execute(request: ParallelRequest, output: ParallelOutput)
}

internal interface ParallelOutput {
    suspend fun text(delta: String)
    suspend fun reasoning(delta: String)
    /** Sanitized provider evidence, separate from the generated answer; never written to a new log. */
    suspend fun warning(value: String)
    suspend fun tools(assistantMessage: String)
}

/** [category] is also the message, so a log entry names what failed even with no underlying exception. */
internal class ParallelTransportFailure(val category: String, cause: Throwable? = null) : Exception(category, cause) {
    init { require(category.matches(Regex("[a-z_]+"))) }
}

/** How each request ended, for the same logs a regular reply writes. */
internal fun interface ParallelEndingReport {
    /**
     * [error] is what failed the request, when it failed; [retrying] when a
     * retry without tools follows at once. Returns the cause shown under the
     * reply, as a regular reply shows it.
     */
    suspend fun ended(request: ParallelRequest, state: String, detail: String?, error: Throwable?, retrying: Boolean): String?
    /** One send or regeneration of [target] launched requests for [slotIds], in the group's order. */
    fun launchStarted(target: ResponseGroupTarget, slotIds: List<String>) {}
    /** Every request of that launch, continuations included, has ended. */
    fun launchEnded(target: ResponseGroupTarget) {}
}

/** Hidden request engine. It has no Send/Stop UI policy, tools policy, setup or voice callbacks.
 * An owner supplies one frozen prepared group and an independently owned transport for each request.
 */
internal class ParallelRequestCoordinator(
    private val scope: CoroutineScope,
    private val persistence: ParallelGroupPersistence,
    private val readAttachment: (ResponseGroupTarget, ResponseAttachment) -> ByteArray?,
    private val transport: (ParallelRequest) -> ParallelTransport,
    private val pricing: suspend (ParallelRequest) -> TokenPricingCatalog,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val elapsedMs: () -> Long = { System.nanoTime() / 1_000_000 },
    private val worker: CoroutineDispatcher = Dispatchers.IO,
    private val tools: ParallelToolExecutor? = null,
    private val keepAlive: (ResponseGroupTarget) -> AutoCloseable = { AutoCloseable {} },
    private val report: ParallelEndingReport? = null
) {
    /** Told when no request is running or being dispatched any more. */
    @Volatile var onIdle: () -> Unit = {}
    private val activeJobs = java.util.concurrent.atomic.AtomicInteger()
    // Groups between their durable reservation and their requests' launch.
    private val reserving = ConcurrentHashMap<ResponseGroupTarget, Int>()
    private val requests = ConcurrentHashMap<String, Running>()
    // Advanced by signalCancelAll; a dispatch or regeneration that began before
    // it launches its requests already stopped, so none reaches a provider.
    @Volatile private var stopAllGeneration = 0L
    private val pendingStops = ConcurrentHashMap.newKeySet<String>()
    private val checkpointLock = Mutex()
    private val checkpointTimes = ConcurrentHashMap<ResponseGroupTarget, Long>()
    private data class Checkpoint(val running: Running, val change: (ResponseGroup?) -> ResponseGroup)

    internal class Run internal constructor(
        val requestIds: List<String>,
        private val jobs: List<Job>
    ) {
        suspend fun await() { jobs.joinAll() }
    }

    private class Running(
        var request: ParallelRequest,
        val initialFields: Map<String, String>,
        val startedAtMs: Long,
        var lastCheckpoint: Long
    ) {
        val lock = Mutex()
        val text = StringBuilder()
        val reasoning = StringBuilder()
        var warning: String? = null
        var toolMessage: String? = null
        var imageJobId: String? = null
        var imageResult: String? = null
        var catalog: TokenPricingCatalog? = null
        var state = MessageCompletionState.STREAMING
        var detail: String? = null
        /** The cause shown under an ended reply. */
        var errorText: String? = null
        var endedAtMs: Long? = null
        @Volatile var job: Job? = null
        val registered = CompletableDeferred<Job>()
        @Volatile var unsaved = false
        @Volatile var retiredForDeletion = false
        var receiptRevision = 0L
    }

    /** The entire group (all IDs/assignments/input) commits before any pricing/client/network work.
     * Calling this twice is rejected; a loaded pending group is never permission to resend it.
     */
    suspend fun dispatch(chatId: String, input: ResponseGroup, commitTurnContext: () -> Unit): Run {
        val generation = stopAllGeneration
        return withContext(worker) { dispatchFrom(generation, chatId, input, commitTurnContext) }
    }

    private suspend fun dispatchFrom(generation: Long, chatId: String, input: ResponseGroup, commitTurnContext: () -> Unit): Run {
        val group = detach(input)
        val target = ResponseGroupTarget(chatId, group.assistantMessageId, group.groupId)
        val prepared = prepare(target, group, group.slots)
        return reserved(target) {
            persistence.update(target) { old ->
                require(old == null) { "group_already_dispatched" }
                group
            }
            persistence.awaitSaved(target)
            commitTurnContext()
            launch(prepared, generation)
        }
    }

    /** [target] counts as running from before its durable reservation until its requests are launched. */
    private suspend fun <T> reserved(target: ResponseGroupTarget, block: suspend () -> T): T {
        reserving.merge(target, 1, Int::plus)
        try { return block() }
        finally {
            reserving.computeIfPresent(target) { _, n -> if (n > 1) n - 1 else null }
            if (reserving.isEmpty() && activeJobs.get() == 0) onIdle()
        }
    }

    /** Groups with a request running or being dispatched. */
    fun runningTargets(): Set<ResponseGroupTarget> =
        requests.values.filter { it.job?.isCompleted == false }.mapTo(HashSet()) { it.request.target } + reserving.keys

    /** Waits until every request of [targets] has ended, including tool continuations. */
    suspend fun awaitTargets(targets: Set<ResponseGroupTarget>) {
        while (true) {
            val jobs = requests.values.filter { it.request.target in targets }.mapNotNull { it.job }.filter { !it.isCompleted }
            if (jobs.isEmpty() && reserving.keys.none { it in targets }) return
            if (jobs.isEmpty()) delay(50) else jobs.joinAll()
        }
    }

    /** Appends only the selected slot's version, keeping the original prompt/settings and all receipts.
     * The guarded store refuses canonical branch changes with descendants. No network runs on refusal.
     */
    suspend fun regenerate(target: ResponseGroupTarget, slotId: String): Run {
        val generation = stopAllGeneration
        return withContext(worker) { regenerateFrom(generation, target, slotId) }
    }

    /** Validate the frozen attachment bytes before committing a replacement. */
    suspend fun replaceOne(target: ResponseGroupTarget, after: ResponseGroup, commit: suspend () -> Unit): Run {
        val generation = stopAllGeneration
        return withContext(worker) {
            val slot = after.slots.single { it.slotId == after.foregroundSlotId }
            val prepared = prepare(target, after, listOf(slot))
            reserved(target) {
                withContext(Dispatchers.Main.immediate) { commit() }
                persistence.awaitSaved(target)
                launch(prepared, generation)
            }
        }
    }

    private suspend fun regenerateFrom(generation: Long, target: ResponseGroupTarget, slotId: String): Run {
        val before = persistence.read(target)
        val oldSlot = before.slots.single { it.slotId == slotId }
        require(oldSlot.versions.none { v -> v.attempts.any { it.state == MessageCompletionState.STREAMING } }) {
            "slot_still_running"
        }
        val versionId = UUID.randomUUID().toString()
        val fields = oldSlot.versions.single { it.versionId == oldSlot.canonicalVersionId }.fields
            .filterKeys { it in setOf("activeMemoryAttribution", "reasoningLevel", org.teslasoft.assistant.preferences.memory.scan.ScanMessageScope.KEY) } +
            mapOf("message" to "", "state" to MessageCompletionState.STREAMING)
        val newSlot = oldSlot.copy(versions = oldSlot.versions + ResponseVersion(versionId, fields,
            listOf(ResponseAttempt.pending(nowMs()))), canonicalVersionId = versionId, foregroundVersionId = versionId)
        val after = before.copy(slots = before.slots.map { if (it.slotId == slotId) newSlot else it })
        val prepared = prepare(target, after, listOf(newSlot))
        return reserved(target) {
            persistence.update(target) { current ->
                require(current == before) { "stale_regeneration" }
                after
            }
            persistence.awaitSaved(target)
            launch(prepared, generation)
        }
    }

    /** Nonblocking signal, also retained across the durable-reservation/registration interval. */
    fun signalCancel(requestId: String) {
        pendingStops.add(requestId)
        requests[requestId]?.job?.cancel(ParallelUserStop())
    }

    /** Nonblocking Stop of [target]'s requests, as the user's Stop. */
    fun signalCancel(target: ResponseGroupTarget) {
        requests.values.filter { it.request.target == target }.map { it.request.requestId }.forEach(::signalCancel)
    }

    /** Nonblocking stop of every owned request, for a caller that cannot wait. */
    fun signalCancelAll() {
        stopAllGeneration += 1
        requests.values.forEach { it.retiredForDeletion = true }
        requests.keys.toList().forEach(::signalCancel)
    }

    /** Single-request callers may also wait until the complete owned chain has drained. */
    suspend fun cancel(requestId: String) {
        signalCancel(requestId)
        val running = requests[requestId] ?: return
        val job = running.registered.await()
        job.cancel(ParallelUserStop())
        pendingStops.remove(requestId)
        job.join()
    }

    /** Join the whole owned chain, including tool continuations and late usage observers, before mutation. */
    suspend fun cancelOwned(target: ResponseGroupTarget? = null, slotId: String? = null, versionId: String? = null) {
        val jobs = requests.values.filter { running ->
            (target == null || running.request.target == target) &&
                (slotId == null || running.request.slotId == slotId) &&
                (versionId == null || running.request.versionId == versionId)
        }.map { it.registered.await() }.distinct()
        jobs.forEach { it.cancel(ParallelUserStop()) }
        jobs.joinAll()
    }

    /** Save retry only. Never executes a transport, reloads prices, or mints another request ID. */
    suspend fun flush(): Set<String> = withContext(worker) {
        requests.values.forEach { running -> running.lock.withLock {
            if (running.unsaved) save(running)
            if (!running.unsaved && running.job?.isCompleted == true) requests.remove(running.request.requestId, running)
        } }
        unsavedRequestIds()
    }

    fun unsavedRequestIds(): Set<String> = requests.values.filter { it.unsaved }.mapTo(HashSet()) { it.request.requestId }

    fun unsavedTargets(includeRetired: Boolean = true): Set<ResponseGroupTarget> =
        requests.values.filter { it.unsaved && (includeRetired || !it.retiredForDeletion) }.mapTo(HashSet()) { it.request.target }

    /** Explicit reopen reconciliation, with no launch/resume path. */
    suspend fun reconcileInterrupted(target: ResponseGroupTarget): ResponseGroup = withContext(worker) {
        persistence.update(target) { current -> ResponseGroupEdits.interrupted(requireNotNull(current)) }
    }

    private fun prepare(target: ResponseGroupTarget, group: ResponseGroup, slots: List<ResponseSlot>): List<Running> {
        ResponseGroupCodec.encode(group) // Validate before any side effect.
        val parts = group.input.parts.associateBy { it.partId }
        val requiredParts = slots.flatMap { it.promptPartIds }.toSet()
        val bytes = group.input.parts.filter { it.partId in requiredParts }.mapNotNull { part -> part.attachment?.let { attachment ->
            val content = readAttachment(target, attachment)?.copyOf()
            require(content != null && attachment.matches(content)) { "snapshot_attachment_unavailable" }
            part.partId to content
        } }.toMap()
        return slots.map { slot ->
            val version = slot.versions.single { it.versionId == slot.canonicalVersionId }
            val attempt = version.attempts.last()
            require(attempt.state == MessageCompletionState.STREAMING && attempt.partialFields.isEmpty()) {
                "new_attempt_required"
            }
            val assignment = slot.assignment.copy(routing = slot.assignment.routing.toMap(),
                parameters = slot.assignment.parameters.toMap(), modelRules = slot.assignment.modelRules.toMap(),
                capabilities = slot.assignment.capabilities.toMap())
            val request = ParallelRequest(target, slot.slotId, version.versionId, attempt.requestId,
                assignment, slot.promptPartIds.map { parts.getValue(it) },
                // Separate byte arrays stop even an ill-behaved encoder from changing a sibling's input.
                bytes.filterKeys { it in slot.promptPartIds }.mapValues { it.value.copyOf() },
                ProviderUsageAttempt(assignment.modelId, TokenUsageAccounting.PROVIDER_NOT_REPORTED,
                    assignment.endpoint, attempt.requestId))
            Running(request, version.fields.toMap(), attempt.startedAtMs, elapsedMs())
        }
    }

    private fun launch(prepared: List<Running>, generation: Long): Run {
        // One supervisor prevents either a transport failure or save failure from cancelling siblings.
        val parent = SupervisorJob(scope.coroutineContext[Job])
        val lease = keepAlive(prepared.first().request.target)
        val launched = prepared.first().request.target
        try { report?.launchStarted(launched, prepared.map { it.request.slotId }) } catch (_: Throwable) { }
        parent.invokeOnCompletion {
            try { report?.launchEnded(launched) } catch (_: Throwable) { }
            lease.close()
            prepared.map { it.request.target }.distinct().forEach { target ->
                if (requests.values.none { it.request.target == target && it.state == MessageCompletionState.STREAMING })
                    checkpointTimes.remove(target)
            }
        }
        val ownedScope = CoroutineScope(scope.coroutineContext + parent + worker)
        prepared.forEach { require(requests.putIfAbsent(it.request.requestId, it) == null) }
        // Stopped while being prepared: registered as stopped, never sent.
        // Checked after registering, so a stop-all either sees these requests
        // or advanced the generation before this check.
        if (generation != stopAllGeneration) prepared.forEach {
            it.retiredForDeletion = true
            pendingStops.add(it.request.requestId)
        }
        val jobs = prepared.map { first ->
            val owned = java.util.concurrent.ConcurrentLinkedQueue<Running>().also { it.add(first) }
            ownedScope.launch(start = CoroutineStart.UNDISPATCHED) {
                var running = first
                try {
                    yield()
                    first.registered.await()
                    if (pendingStops.remove(first.request.requestId)) throw ParallelUserStop()
                    coroutineScope {
                        while (true) {
                            val attempt = running
                            launch {
                                val catalog = try { pricing(attempt.request) }
                                catch (e: CancellationException) { throw e }
                                catch (_: Exception) { null }
                                attempt.lock.withLock {
                                    attempt.catalog = catalog
                                    if (attempt.state != MessageCompletionState.STREAMING) save(attempt)
                                }
                            }
                            var retryWithoutTools = false
                            try {
                                transport(attempt.request).execute(attempt.request, output(attempt))
                                if (attempt.toolMessage != null && (tools == null || attempt.request.omitTools))
                                    throw ParallelTransportFailure("unexpected_tool_call")
                                reportEnding(attempt, MessageCompletionState.DONE, null, null)
                                attempt.lock.withLock { settle(attempt, MessageCompletionState.DONE) }
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) {
                                retryWithoutTools = (e as? ParallelTransportFailure)?.category == "tools_not_supported" &&
                                    !attempt.request.omitTools
                                val category = (e as? ParallelTransportFailure)?.category ?: "transport_failure"
                                val streaming = attempt.lock.withLock { attempt.state == MessageCompletionState.STREAMING }
                                // A retry without tools follows at once, as a regular reply's does.
                                val shown = if (streaming)
                                    reportEnding(attempt, MessageCompletionState.FAILED, category, e, retryWithoutTools) else null
                                attempt.lock.withLock {
                                    attempt.errorText = shown
                                    settle(attempt, MessageCompletionState.FAILED, category)
                                }
                            }
                            if (attempt.unsaved || (!retryWithoutTools &&
                                    (attempt.state != MessageCompletionState.DONE || attempt.toolMessage == null))) break
                            val continuation = ParallelContinuations(persistence)
                            val (version, reserved) = continuation.begin(attempt.request, nowMs(), retryWithoutTools)
                            val request = attempt.request.copy(requestId = reserved.requestId,
                                usage = ProviderUsageAttempt(attempt.request.assignment.modelId,
                                    TokenUsageAccounting.PROVIDER_NOT_REPORTED, attempt.request.assignment.endpoint, reserved.requestId),
                                omitTools = true)
                            val next = Running(request, version.fields, reserved.startedAtMs, elapsedMs())
                            next.retiredForDeletion = first.retiredForDeletion || generation != stopAllGeneration
                            next.job = first.registered.await()
                            next.registered.complete(next.job!!)
                            require(requests.putIfAbsent(request.requestId, next) == null)
                            owned.add(next)
                            running = next
                            if (pendingStops.remove(request.requestId)) next.job!!.cancel(ParallelUserStop())
                            currentCoroutineContext().ensureActive()
                            // Own the reserved continuation before suspending,
                            // so Stop can settle its exact row during the wait.
                            persistence.awaitSaved(request.target)
                            if (!retryWithoutTools) {
                                val extra = tools!!.execute(request, attempt.toolMessage!!,
                                    reserveImage = {
                                        continuation.reserveImage(request).also { next.imageJobId = it }
                                    }, recordImage = { imageId, result ->
                                        next.lock.withLock {
                                            next.imageJobId = imageId; next.imageResult = result
                                            try { continuation.recordImage(request, imageId, result) }
                                            catch (_: Exception) {
                                                next.unsaved = true
                                                requests.putIfAbsent(request.requestId, next)
                                            }
                                        }
                                    })
                                val frames = listOf(attempt.toolMessage!!) + extra
                                continuation.freezeMessages(request, frames)
                                persistence.awaitSaved(request.target)
                                next.request = request.copy(continuationMessages = frames)
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    withContext(NonCancellable) {
                        val streaming = running.lock.withLock { running.state == MessageCompletionState.STREAMING }
                        val shown = if (!streaming) null
                            else if (e is ParallelUserStop) reportEnding(running, MessageCompletionState.STOPPED, MessageCompletionState.DETAIL_USER_STOP, null)
                            else reportEnding(running, MessageCompletionState.INTERRUPTED, MessageCompletionState.DETAIL_SCREEN_CLOSED, null)
                        running.lock.withLock {
                            if (running.state == MessageCompletionState.STREAMING) {
                                running.errorText = shown
                                settle(running,
                                    if (e is ParallelUserStop) MessageCompletionState.STOPPED else MessageCompletionState.INTERRUPTED,
                                    if (e is ParallelUserStop) MessageCompletionState.DETAIL_USER_STOP else MessageCompletionState.DETAIL_SCREEN_CLOSED)
                            }
                        }
                    }
                } catch (e: Exception) {
                    val streaming = running.lock.withLock { running.state == MessageCompletionState.STREAMING }
                    val shown = if (streaming) reportEnding(running, MessageCompletionState.FAILED, "continuation_failed", e) else null
                    running.lock.withLock {
                        if (running.state == MessageCompletionState.STREAMING) {
                            running.errorText = shown
                            settle(running, MessageCompletionState.FAILED, "continuation_failed")
                        }
                    }
                } finally {
                    withContext(NonCancellable) {
                        val streaming = running.lock.withLock { running.state == MessageCompletionState.STREAMING }
                        val shown = if (streaming) reportEnding(running, MessageCompletionState.INTERRUPTED,
                            MessageCompletionState.DETAIL_SCREEN_CLOSED, null) else null
                        running.lock.withLock {
                            if (running.state == MessageCompletionState.STREAMING) {
                                running.errorText = shown
                                settle(running, MessageCompletionState.INTERRUPTED, MessageCompletionState.DETAIL_SCREEN_CLOSED)
                            }
                        }
                    }
                }
            }.also { job ->
                first.job = job
                first.registered.complete(job)
                activeJobs.incrementAndGet()
                if (pendingStops.contains(first.request.requestId)) job.cancel(ParallelUserStop())
                job.invokeOnCompletion {
                    owned.forEach { running ->
                        pendingStops.remove(running.request.requestId)
                        if (!running.unsaved) requests.remove(running.request.requestId, running)
                        else {
                            running.request = running.request.copy(prompt = emptyList(), attachmentBytes = emptyMap())
                            if (running.retiredForDeletion) retryRetired(running)
                        }
                    }
                    if (activeJobs.decrementAndGet() == 0 && reserving.isEmpty()) onIdle()
                }
            }
        }
        parent.complete()
        return Run(prepared.map { it.request.requestId }, jobs)
    }

    /** A failure of the log never changes how the request ended. */
    private suspend fun reportEnding(running: Running, state: String, detail: String?, error: Throwable?, retrying: Boolean = false): String? {
        val sink = report ?: return null
        return try { withContext(NonCancellable) { sink.ended(running.request, state, detail, error, retrying) } }
        catch (_: Throwable) { null }
    }

    private fun output(running: Running) = object : ParallelOutput {
        override suspend fun text(delta: String) = update { running.text.append(delta); Unit }
        override suspend fun reasoning(delta: String) = update { running.reasoning.append(delta); Unit }
        override suspend fun warning(value: String) = update { running.warning = value }
        override suspend fun tools(assistantMessage: String) = update {
            check(running.toolMessage == null); running.toolMessage = assistantMessage
        }
        private suspend fun update(change: () -> Unit) {
            val changed = running.lock.withLock {
                if (running.state != MessageCompletionState.STREAMING) false else {
                    currentCoroutineContext().ensureActive()
                    change()
                    true
                }
            }
            if (changed) checkpointGroup(running)
        }
    }

    /** Abandoned evidence must keep retrying without owning the next turn's
     * controls or the lifetime of its old screen. Never resends a request. */
    private fun retryRetired(running: Running) {
        CoroutineScope(NonCancellable + worker).launch {
            var waitMs = 250L
            while (true) {
                delay(waitMs)
                val saved = running.lock.withLock {
                    if (running.unsaved) save(running)
                    !running.unsaved
                }
                if (saved) {
                    requests.remove(running.request.requestId, running)
                    return@launch
                }
                waitMs = (waitMs * 2).coerceAtMost(30_000L)
            }
        }
    }

    /** Whole-history encryption is shared across a group's streams, never repeated per chunk/slot. */
    private suspend fun checkpointGroup(owner: Running) = checkpointLock.withLock {
        val target = owner.request.target
        val now = elapsedMs()
        val last = checkpointTimes.putIfAbsent(target, owner.lastCheckpoint) ?: owner.lastCheckpoint
        if (now - last < 2_000) return@withLock
        checkpointTimes[target] = now
        val changes = ArrayList<Checkpoint>()
        requests.values.filter { it.request.target == target }.forEach { running ->
            running.lock.withLock {
                if (running.state == MessageCompletionState.STREAMING) save(running, changes)
            }
        }
        if (changes.isEmpty()) return@withLock
        try {
            persistence.update(target) { group -> changes.fold(requireNotNull(group)) { current, entry -> entry.change(current) } }
            changes.forEach { entry -> entry.running.lock.withLock {
                if (entry.running.state == MessageCompletionState.STREAMING) entry.running.unsaved = false
            } }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            changes.forEach { entry -> entry.running.lock.withLock {
                if (entry.running.state == MessageCompletionState.STREAMING) entry.running.unsaved = true
            } }
        }
    }

    private suspend fun settle(running: Running, state: String, detail: String? = null) {
        running.state = state
        running.detail = detail
        running.endedAtMs = maxOf(nowMs(), running.startedAtMs)
        save(running)
    }

    private suspend fun save(running: Running, batch: MutableList<Checkpoint>? = null) {
        val request = running.request
        try {
            val usage = if (running.state == MessageCompletionState.STREAMING) request.usage.checkpointSnapshot()
                else request.usage.snapshot()
            val record = TokenUsageAccounting.createRecord(usage.model, usage.provider, usage.apiEndpoint,
                usage.counts.withDerivedTotal(), if (usage.counts.hasAnyValue()) TokenCountSource.PROVIDER_REPORTED else TokenCountSource.ESTIMATED_CL100K,
                running.catalog?.takeIf { it.model.equals(usage.model, ignoreCase = true) }?.pricingFor(usage.provider) ?: TokenPricingSnapshot(), usage.providerCost)
                .copy(requestId = request.requestId, requestedModel = request.assignment.modelId,
                    requestStartedAtMs = running.startedAtMs, receiptRevision = ++running.receiptRevision)
            val fields = running.initialFields + mapOf("message" to joinOutput(running.initialFields["message"], running.text.toString()), "state" to running.state,
                "responseModel" to usage.model, "responseProvider" to usage.provider,
                "messageTime" to (running.endedAtMs ?: running.startedAtMs).toString()) +
                (if (running.reasoning.isEmpty()) emptyMap() else mapOf("reasoningText" to joinOutput(running.initialFields["reasoningText"], running.reasoning.toString()))) +
                (running.detail?.let { mapOf("stateDetail" to it) } ?: emptyMap()) +
                (running.errorText?.let { mapOf(MessageCompletionState.KEY_ERROR_TEXT to it) } ?: emptyMap()) +
                (running.warning?.let { mapOf("providerWarningText" to it) } ?: emptyMap())
            val encodedReceipt = TokenUsageAccounting.encodeRecords(listOf(record))
            val attempt = ResponseAttempt(request.requestId, running.startedAtMs, running.state, running.endedAtMs,
                fields + (TokenUsageAccounting.KEY_USAGE_RECORDS to encodedReceipt), encodedReceipt,
                running.detail.takeIf { running.state == MessageCompletionState.FAILED }, running.warning,
                toolAssistantMessage = running.toolMessage)
            val change: (ResponseGroup?) -> ResponseGroup = { group ->
                val current = requireNotNull(group)
                val ownedSlot = current.slots.single { it.slotId == request.slotId }
                val ownedVersion = ownedSlot.versions.single { it.versionId == request.versionId }
                require(ownedVersion.attempts.single { it.requestId == request.requestId }.startedAtMs == running.startedAtMs)
                current.copy(slots = current.slots.map { slot ->
                    if (slot.slotId != request.slotId) slot else slot.copy(versions = slot.versions.map { version ->
                        if (version.versionId != request.versionId) version else {
                            val old = version.attempts.single { it.requestId == request.requestId }
                            // A reopened/recovered terminal request owns its checkpoint. A late callback
                            // may enrich accounting but cannot turn it into a success or overwrite text.
                            val saved = if (batch != null && old.state != MessageCompletionState.STREAMING) old
                            else if (old.state == MessageCompletionState.STREAMING) attempt.copy(
                                parentRequestId = old.parentRequestId, withoutTools = old.withoutTools,
                                continuationMessages = old.continuationMessages, imageJobId = old.imageJobId ?: running.imageJobId,
                                imageResult = old.imageResult ?: running.imageResult) else old.copy(
                                usageRecord = mergeReceipt(old.usageRecord, attempt.usageRecord!!),
                                imageResult = old.imageResult ?: running.imageResult)
                            version.copy(fields = if (old.state == MessageCompletionState.STREAMING) fields else version.fields,
                                attempts = version.attempts.map { if (it.requestId == request.requestId) saved else it })
                        }
                    })
                })
            }
            if (batch != null) {
                batch.add(Checkpoint(running, change))
                return
            }
            persistence.update(request.target, change)
            running.unsaved = false
        } catch (e: CancellationException) {
            running.unsaved = true
            throw e
        } catch (_: Exception) {
            // Keep the exact transient evidence for an explicit save-only flush. Siblings still settle.
            running.unsaved = true
        }
    }

    private fun joinOutput(prefix: String?, response: String): String =
        if (prefix.isNullOrEmpty()) response else if (response.isEmpty()) prefix else prefix + "\n" + response

    private fun detach(group: ResponseGroup): ResponseGroup {
        val row = ResponseGroupEdits.install(mapOf("message_id" to group.assistantMessageId, "isBot" to true), group)
        return (ResponseGroupCodec.read(row) as ResponseGroupRead.Valid).group
    }

    private fun mergeReceipt(old: String?, new: String): String {
        if (old == null) return new
        val gson = com.google.gson.Gson()
        val previous = gson.toJsonTree(TokenUsageAccounting.decodeRecords(old).single()).asJsonObject
        val incoming = gson.toJsonTree(TokenUsageAccounting.decodeRecords(new).single()).asJsonObject
        // The old checkpoint receipt remains in immutable partialFields. A later reported receipt
        // supersedes partial counts without losing the evidence recovery actually preserved.
        previous.entrySet().forEach { (key, value) ->
            if (!incoming.has(key) || incoming[key].isJsonNull ||
                (key == "provider" && incoming[key].asString == TokenUsageAccounting.PROVIDER_NOT_REPORTED) ||
                (key == "source" && incoming[key].asString != TokenCountSource.PROVIDER_REPORTED.storedValue) ||
                (key == "costSource" && incoming[key].asString == CostSource.UNKNOWN.storedValue)) incoming.add(key, value)
        }
        return TokenUsageAccounting.encodeRecords(listOf(gson.fromJson(incoming, TurnUsageRecord::class.java)))
    }
}
