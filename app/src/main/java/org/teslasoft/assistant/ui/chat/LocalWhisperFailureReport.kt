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

package org.teslasoft.assistant.ui.chat

import android.content.Context
import androidx.annotation.StringRes
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Logger
import org.teslasoft.assistant.stt.LocalWhisperFailure

/**
 * What the chat records and shows when on-device Whisper could not finish a
 * transcription. Plain functions, so the choice of wording and log content is
 * checked by JVM tests.
 */
object LocalWhisperFailureReport {

    /** The Whisper Performance Log tag for these entries. */
    const val ERROR_LOG_TAG = "LocalWhisper"

    /** How the recording was made, which decides what happens next. */
    enum class Mode(val label: String, val action: String) {
        PUSH_TO_TALK("push-to-talk", "the failure pop-up was shown"),
        HANDS_FREE("hands-free", "the hands-free conversation was stopped")
    }

    @StringRes
    fun retryMessageRes(failure: LocalWhisperFailure): Int =
        if (messageRes(failure) == R.string.local_whisper_transcription_failed_memory ||
            failure.errorClass == "OutOfMemoryError") R.string.local_whisper_retry_memory
        else R.string.local_whisper_retry_other

    /** The push-to-talk pop-up's message for [kind]. */
    @StringRes
    fun messageRes(failure: LocalWhisperFailure): Int =
        if (failure.preparationFailure?.startsWith("low-memory") == true)
            R.string.local_whisper_transcription_failed_memory else messageRes(failure.kind)

    @StringRes
    fun messageRes(kind: LocalWhisperFailure.Kind): Int = when (kind) {
        LocalWhisperFailure.Kind.STATE_BUILD_FAILED,
        LocalWhisperFailure.Kind.MEMORY_ALLOCATION_FAILED -> R.string.local_whisper_transcription_failed_memory
        LocalWhisperFailure.Kind.ABORTED,
        LocalWhisperFailure.Kind.DECODE_FAILED,
        LocalWhisperFailure.Kind.NATIVE_ERROR -> R.string.local_whisper_transcription_failed_other
    }

    /**
     * The one Whisper Performance Log entry for [failure]: the outcome, its technical
     * cause and result code, the run's facts and what the chat did, together.
     * Never the audio or any transcript text.
     */
    fun errorLogEntry(failure: LocalWhisperFailure, mode: Mode): String =
        "On-device transcription failed: outcome=${failure.outcome} " +
            "whisperCode=${failure.whisperCode ?: "none"} detail=\"${failure.detail}\" " +
            "model=${failure.modelId} decoder=${failure.decoder} audio=${failure.audioMs}ms " +
            "stateBuild=${failure.stateBuildMs}ms turn=${failure.turn} mode=${mode.label}; " +
            "${mode.action}"

    /** Writes [errorLogEntry] to the Whisper Performance Log (always kept, no setting needed). */
    fun record(context: Context, failure: LocalWhisperFailure, mode: Mode) {
        try {
            Logger.logAsync(context, "whisper_perf", ERROR_LOG_TAG, "error", errorLogEntry(failure, mode))
        } catch (_: Throwable) { /* diagnostics must never disturb the chat */ }
    }

    /** The reason recorded in the voice log when hands-free stops for [failure]. */
    fun handsFreeStopReason(failure: LocalWhisperFailure): String =
        "on-device transcription failed: ${failure.outcome}"
}
