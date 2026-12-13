package org.teslasoft.assistant.stt

/** Read by RAM and freeze samplers without taking a capture/model lock. Native model
 * initialization and decoding are serialized, but the mic can overlap either. */
internal class WhisperMemoryWork {
    class Decode(val turn: Int, val audioMs: Long, val startedMs: Long, val nativeBeforeMb: Long) {
        val needsCheckpoint get() = audioMs >= 60_000L
    }

    @Volatile private var loading: String? = null
    @Volatile private var decode: Decode? = null

    fun loading(model: String?) { loading = model }
    fun decoding(work: Decode?) { decode = work }
    fun isCurrent(work: Decode) = decode === work

    fun fields(nowMs: Long, recording: Boolean, bufferedSamples: Int, heldForVoice: Boolean): String {
        val load = loading
        val active = decode
        return buildString {
            append("whisperRecording=").append(recording)
            append(" whisperBufferMs=").append(bufferedSamples * 1000L / LocalWhisperEngine.SAMPLE_RATE)
            append(" whisperLoading=").append(load ?: "none")
            append(" whisperDecoding=").append(active != null)
            if (active != null) {
                append(" whisperTurn=").append(active.turn)
                append(" whisperAudioMs=").append(active.audioMs)
                append(" whisperDecodeElapsedMs=").append((nowMs - active.startedMs).coerceAtLeast(0))
                append(" whisperNativeBeforeMB=").append(active.nativeBeforeMb)
            }
            append(" searchModelHold=").append(heldForVoice)
        }
    }
}
