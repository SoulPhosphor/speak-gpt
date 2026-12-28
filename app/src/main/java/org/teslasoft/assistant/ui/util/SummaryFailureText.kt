package org.teslasoft.assistant.ui.util

import android.content.Context
import org.teslasoft.assistant.R
import org.teslasoft.assistant.util.summarizer.SummarizerController
import org.teslasoft.assistant.util.summarizer.SummarizerErrorCategory

internal data class SummaryFailureText(val title: Int, val reason: Int, val message: String)

internal fun summaryFailureText(
    context: Context,
    state: SummarizerController.OperationState.Failed
): SummaryFailureText {
    val compact = state.kind == SummarizerController.OperationKind.COMPACTING
    val (title, reason) = when (state.category) {
        SummarizerErrorCategory.MODEL_MISSING ->
            if (compact) R.string.compaction_err_model_missing_title to R.string.compaction_err_model_missing
            else R.string.summarizer_err_model_missing_title to R.string.summarizer_err_model_missing
        SummarizerErrorCategory.SERVICE_UNREACHABLE ->
            if (compact) R.string.compaction_err_unreachable_title to R.string.compaction_err_unreachable
            else R.string.summarizer_err_unreachable_title to R.string.summarizer_err_unreachable
        SummarizerErrorCategory.CONNECT_TIMEOUT ->
            if (compact) R.string.compaction_err_connect_timeout_title to R.string.compaction_err_connect_timeout
            else R.string.summarizer_err_connect_timeout_title to R.string.summarizer_err_connect_timeout
        SummarizerErrorCategory.RESPONSE_TIMEOUT ->
            if (compact) R.string.compaction_err_response_timeout_title to R.string.compaction_err_response_timeout
            else R.string.summarizer_err_response_timeout_title to R.string.summarizer_err_response_timeout
        SummarizerErrorCategory.ACCESS_REJECTED ->
            if (compact) R.string.compaction_err_access_rejected_title to R.string.compaction_err_access_rejected
            else R.string.summarizer_err_access_rejected_title to R.string.summarizer_err_access_rejected
        SummarizerErrorCategory.MODEL_UNAVAILABLE ->
            if (compact) R.string.compaction_err_model_unavailable_title to R.string.compaction_err_model_unavailable
            else R.string.summarizer_err_model_unavailable_title to R.string.summarizer_err_model_unavailable
        SummarizerErrorCategory.RATE_LIMIT ->
            if (compact) R.string.compaction_err_rate_limit_title to R.string.compaction_err_rate_limit
            else R.string.summarizer_err_rate_limit_title to R.string.summarizer_err_rate_limit
        SummarizerErrorCategory.QUOTA ->
            if (compact) R.string.compaction_err_quota_title to R.string.compaction_err_quota
            else R.string.summarizer_err_quota_title to R.string.summarizer_err_quota
        SummarizerErrorCategory.REQUEST_TOO_LARGE ->
            if (compact) R.string.compaction_err_too_large_title to R.string.compaction_err_too_large
            else R.string.summarizer_err_too_large_title to R.string.summarizer_err_too_large
        SummarizerErrorCategory.CONTENT_REJECTED ->
            if (compact) R.string.compaction_err_rejected_title to R.string.compaction_err_rejected
            else R.string.summarizer_err_rejected_title to R.string.summarizer_err_rejected
        SummarizerErrorCategory.SERVICE_ERROR ->
            if (compact) R.string.compaction_err_service_title to R.string.compaction_err_service
            else R.string.summarizer_err_service_title to R.string.summarizer_err_service
        SummarizerErrorCategory.RESPONSE_UNREADABLE ->
            if (compact) R.string.compaction_err_unreadable_title to R.string.compaction_err_unreadable
            else R.string.summarizer_err_unreadable_title to R.string.summarizer_err_unreadable
        SummarizerErrorCategory.SAVE_FAILED ->
            if (compact) R.string.compaction_err_save_title to R.string.compaction_err_save
            else R.string.summarizer_err_save_title to R.string.summarizer_err_save
        // An interruption is only reported at the next start, never as a running compaction's failure.
        SummarizerErrorCategory.UNEXPECTED,
        SummarizerErrorCategory.INTERRUPTED ->
            if (compact) R.string.compaction_err_unexpected_title to R.string.compaction_err_unexpected
            else R.string.summarizer_err_unexpected_title to R.string.summarizer_err_unexpected
    }
    val message = buildString {
        append(context.getString(reason))
        state.providerError?.let {
            append("\n")
            append(context.getString(R.string.compaction_err_provider, it))
        }
    }
    return SummaryFailureText(title, reason, message)
}
