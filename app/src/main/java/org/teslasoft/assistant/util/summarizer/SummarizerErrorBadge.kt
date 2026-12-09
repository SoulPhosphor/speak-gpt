package org.teslasoft.assistant.util.summarizer

/** The error history survives recovery; a compaction's badge does not. */
object SummarizerErrorBadge {
    enum class State { HIDDEN, NEUTRAL, ALERT }

    fun state(
        usesSummarizer: Boolean,
        errorCount: Int,
        activeEpisode: String,
        unseen: Boolean
    ): State = when {
        errorCount <= 0 -> State.HIDDEN
        !usesSummarizer && activeEpisode.isBlank() -> State.HIDDEN
        unseen -> State.ALERT
        else -> State.NEUTRAL
    }
}
