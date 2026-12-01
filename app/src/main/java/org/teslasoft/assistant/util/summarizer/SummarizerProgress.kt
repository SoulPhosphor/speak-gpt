package org.teslasoft.assistant.util.summarizer

import org.teslasoft.assistant.R

/** Immutable, operation-owned timing. All times come from elapsedRealtime, never wall time. */
data class SummarizerProgress(
    val operationId: Long,
    val startedAt: Long,
    val stageStartedAt: Long = startedAt,
    val stage: Stage = Stage.PREPARING,
    val chunk: Int = 0,
    val attempt: Int = 0,
    val outlineTags: Boolean = false,
    val model: String = "",
    val finishedAt: Long? = null
) {
    enum class Stage(val label: Int) {
        PREPARING(R.string.summarizer_progress_preparing),
        SENDING(R.string.summarizer_progress_sending),
        WAITING(R.string.summarizer_progress_waiting),
        RECEIVING(R.string.summarizer_progress_receiving),
        RETRYING(R.string.summarizer_progress_retrying),
        REDUCING(R.string.summarizer_progress_reducing),
        PROCESSING(R.string.summarizer_progress_processing),
        SAVING_COMPACTION(R.string.summarizer_progress_saving_compaction),
        SAVING_OUTLINE(R.string.summarizer_progress_saving_outline),
        GENERATING_TAGS(R.string.summarizer_progress_generating_tags)
    }

    fun nextChunk(model: String): SummarizerProgress =
        if (finishedAt != null) this else copy(chunk = chunk + 1, model = model, outlineTags = false)

    fun advance(next: Stage, now: Long): SummarizerProgress {
        if (finishedAt != null) return this
        val request = next == Stage.SENDING || next == Stage.RETRYING
        if (next == stage && !request) return this
        return copy(stage = next, stageStartedAt = now, attempt = attempt + if (request) 1 else 0)
    }

    fun finish(now: Long): SummarizerProgress =
        if (finishedAt == null) copy(finishedAt = now) else this

    fun stepElapsed(now: Long): Long = ((finishedAt ?: now) - stageStartedAt).coerceAtLeast(0)
    fun totalElapsed(now: Long): Long = ((finishedAt ?: now) - startedAt).coerceAtLeast(0)

    /** Chunk labels apply to conversation requests; tag requests keep their own context. */
    fun label(): Int = if (outlineTags && (stage == Stage.SENDING || stage == Stage.RETRYING ||
            stage == Stage.PROCESSING)) Stage.GENERATING_TAGS.label else stage.label

    companion object {
        fun duration(milliseconds: Long): String {
            val seconds = milliseconds.coerceAtLeast(0) / 1000
            val hours = seconds / 3600
            val minutes = seconds / 60 % 60
            return when {
                hours > 0 -> "${hours}h ${minutes}m ${seconds % 60}s"
                minutes > 0 -> "${minutes}m ${seconds % 60}s"
                else -> "${seconds}s"
            }
        }
    }
}
