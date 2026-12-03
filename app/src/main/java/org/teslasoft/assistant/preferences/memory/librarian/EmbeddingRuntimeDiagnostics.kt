package org.teslasoft.assistant.preferences.memory.librarian

/** Cheap process-local numbers only. Reading diagnostics never creates a model, tokenizer, or database. */
class EmbeddingRuntimeDiagnostics(private val nanos: () -> Long = System::nanoTime) {
    private var model = "none"
    private var selectedModel = "none"
    private var state = "unloaded"
    private var stateSince = nanos()
    private var loadStarted = stateSince
    private var loadMillis = 0L
    private var sessions = 0
    private var closeFailures = 0
    private var activeReads = 0
    private var kind = "none"
    private var tokens = 0
    private var peakTokens = 0
    private var readSince = 0L
    private var lastReadMillis = 0L
    private var completed = 0L
    private var failed = 0L
    private var stopped = 0L
    private var recall = "unused"

    @Synchronized fun modelState(id: String, value: String) {
        if (value == "loading") loadStarted = nanos()
        if (value == "ready" || value.startsWith("failed")) loadMillis = (nanos() - loadStarted) / 1_000_000
        selectedModel = id; model = id; state = value; stateSince = nanos()
    }
    @Synchronized fun selectedModel(id: String) { selectedModel = id }
    @Synchronized fun sessionOpened() { sessions++ }
    @Synchronized fun sessionClosed(success: Boolean) {
        if (success) sessions = (sessions - 1).coerceAtLeast(0) else closeFailures++
    }
    @Synchronized fun readStarted(readKind: String, inputTokens: Int) {
        activeReads++; kind = readKind; tokens = inputTokens
        peakTokens = maxOf(peakTokens, inputTokens); readSince = nanos()
    }
    @Synchronized fun readFinished(success: Boolean, stoppedForQueue: Boolean = false) {
        lastReadMillis = (nanos() - readSince) / 1_000_000
        activeReads = (activeReads - 1).coerceAtLeast(0)
        if (success) completed++ else if (stoppedForQueue) stopped++ else failed++
    }
    @Synchronized fun recallMode(value: String) { recall = value }

    @Synchronized fun compactFields(): String =
        "embedding=$model/$state embeddingReads=$activeReads embeddingInput=$kind:$tokens"

    @Synchronized fun fields(): String =
        "embedding=$model embeddingSelected=$selectedModel embeddingState=$state embeddingStateMs=${(nanos() - stateSince) / 1_000_000} embeddingLoadMs=$loadMillis " +
            "embeddingSessions=$sessions embeddingCloseFailures=$closeFailures " +
            "embeddingReads=$activeReads embeddingInput=$kind:$tokens embeddingPeakTokens=$peakTokens " +
            "embeddingReadMs=${if (activeReads > 0) (nanos() - readSince) / 1_000_000 else lastReadMillis} " +
            "embeddingCompleted=$completed embeddingFailed=$failed embeddingStopped=$stopped recallMode=$recall"

    companion object { val shared = EmbeddingRuntimeDiagnostics() }
}
