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

package org.teslasoft.assistant.stt

/**
 * What one native transcription run reported (transcribeNative's outResult).
 * Status codes are shared with loaded_whisper_model.h; keep them in step.
 */
internal class WhisperNativeResult(
    val status: Status,
    /** whisper_full's return value; 0 when it did not run or succeeded. */
    val whisperCode: Int,
    val stateBuildMs: Long,
    val inferenceMs: Long,
    /** The joined segment text; non-null only for [Status.SUCCESS]. */
    val text: String?,
    val performance: WhisperRunPerformance = WhisperRunPerformance()
) {
    enum class Status(val code: Long) {
        SUCCESS(0),
        ABORTED(1),
        STATE_BUILD_FAILED(2),
        MEMORY_ALLOCATION_FAILED(3),
        DECODE_FAILED(4);

        companion object {
            fun fromCode(code: Long): Status? = entries.firstOrNull { it.code == code }
        }
    }

    companion object {
        /** Index layout of transcribeNative's outResult. */
        const val RESULT_SIZE = 12
        private const val STATUS = 0
        private const val WHISPER_CODE = 1
        private const val STATE_BUILD_MS = 2
        private const val INFERENCE_MS = 3

        fun newOutArray(): LongArray = LongArray(RESULT_SIZE) { -1L }

        /**
         * Reads what the native call wrote. An unknown status, or text
         * missing from a success, is a decode failure: a result that cannot
         * be read is never taken for an empty transcript.
         */
        fun read(out: LongArray, text: String?): WhisperNativeResult {
            val status = Status.fromCode(out[STATUS])
            val readable = status != null && (status != Status.SUCCESS || text != null)
            return WhisperNativeResult(
                status = if (readable) status!! else Status.DECODE_FAILED,
                whisperCode = out[WHISPER_CODE].toInt(),
                stateBuildMs = out[STATE_BUILD_MS],
                inferenceMs = out[INFERENCE_MS],
                text = if (readable && status == Status.SUCCESS) text else null,
                performance = WhisperRunPerformance.read(out)
            )
        }
    }
}

/** The result [LocalWhisperEngine.stopAndTranscribe] hands its caller. */
sealed class LocalWhisperTranscription {
    /** Whisper produced usable speech. */
    data class Text(val text: String) : LocalWhisperTranscription()

    /**
     * No transcript, and nothing failed in Whisper itself: Whisper ran and
     * produced no usable speech or there was no audio. [outcome] is the diagnostic outcome label.
     */
    data class NoTranscript(val outcome: String) : LocalWhisperTranscription()

    /** Whisper could not produce a result for this recording. */
    data class Failed(val failure: LocalWhisperFailure) : LocalWhisperTranscription() {
        // Keep audio out of failure diagnostics, value equality and generated toString.
        internal var recording: StoppedRecording? = null
    }
}

/**
 * A transcription that did not finish. Carries technical facts only, never
 * the audio or any text.
 */
data class LocalWhisperFailure(
    val kind: Kind,
    /** whisper_full's return value, when it ran and failed. */
    val whisperCode: Int?,
    /** The exception's class name, for [Kind.NATIVE_ERROR]. */
    val errorClass: String? = null,
    val modelId: String,
    val audioMs: Long,
    val decoder: String,
    val stateBuildMs: Long,
    val turn: Int,
    val preparationFailure: String? = null
) {
    enum class Kind {
        /** The working memory for the run could not be created. */
        STATE_BUILD_FAILED,
        /** The run's attention cache could not be allocated (whisper_full -7). */
        MEMORY_ALLOCATION_FAILED,
        /** The run was stopped before it produced a result. */
        ABORTED,
        /** whisper_full failed for another reason. */
        DECODE_FAILED,
        /** The native call itself threw. */
        NATIVE_ERROR
    }

    /** The outcome label used in the diagnostic logs. */
    val outcome: String
        get() = preparationFailure ?: when (kind) {
            Kind.STATE_BUILD_FAILED -> "state-build-failed"
            Kind.MEMORY_ALLOCATION_FAILED -> "memory-allocation-failed"
            Kind.ABORTED -> "aborted"
            Kind.DECODE_FAILED -> "decode-failed"
            Kind.NATIVE_ERROR -> "native-error-${errorClass ?: "unknown"}"
        }

    /** Technical description for Whisper Performance. */
    val detail: String
        get() = preparationFailure?.let { "pre-decode check failed: $it" } ?: when (kind) {
            Kind.STATE_BUILD_FAILED -> "whisper_init_state returned null; transcription did not start"
            Kind.MEMORY_ALLOCATION_FAILED ->
                "whisper_full returned ${whisperCode ?: "?"}: the attention cache could not be allocated"
            Kind.ABORTED -> if (whisperCode != null && whisperCode != 0) {
                "whisper_full returned $whisperCode after the transcription was asked to stop"
            } else {
                "the transcription was asked to stop"
            }
            Kind.DECODE_FAILED -> whisperCode?.let { "whisper_full returned $it" }
                ?: "the native transcription returned no result"
            Kind.NATIVE_ERROR -> "the native transcription call threw ${errorClass ?: "an error"}"
        }

    companion object {
        /** Maps a native run that did not succeed to its failure. */
        internal fun fromNative(
            result: WhisperNativeResult,
            modelId: String,
            audioMs: Long,
            decoder: String,
            turn: Int
        ): LocalWhisperFailure? {
            val kind = when (result.status) {
                WhisperNativeResult.Status.SUCCESS -> return null
                WhisperNativeResult.Status.ABORTED -> Kind.ABORTED
                WhisperNativeResult.Status.STATE_BUILD_FAILED -> Kind.STATE_BUILD_FAILED
                WhisperNativeResult.Status.MEMORY_ALLOCATION_FAILED -> Kind.MEMORY_ALLOCATION_FAILED
                WhisperNativeResult.Status.DECODE_FAILED -> Kind.DECODE_FAILED
            }
            return LocalWhisperFailure(
                kind = kind,
                whisperCode = result.whisperCode.takeIf { it != 0 },
                modelId = modelId,
                audioMs = audioMs,
                decoder = decoder,
                stateBuildMs = result.stateBuildMs,
                turn = turn
            )
        }
    }
}
