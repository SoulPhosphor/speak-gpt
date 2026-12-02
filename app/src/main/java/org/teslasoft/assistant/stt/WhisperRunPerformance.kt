package org.teslasoft.assistant.stt

/** Numeric diagnostics only. Missing measurements stay unknown, never zero. */
internal data class WhisperRunPerformance(
    val melMs: Long? = null,
    val encodeMs: Long? = null,
    val tokenDecodeMs: Long? = null,
    val batchDecodeMs: Long? = null,
    val promptDecodeMs: Long? = null,
    val searchMs: Long? = null,
    val fallbackRetries: Long? = null,
    /** CPU time across this app's threads during inference, including concurrent app work. */
    val processCpuMs: Long? = null
) {
    fun asLogFields(): String =
        "mel=${duration(melMs)} encode=${duration(encodeMs)} " +
            "tokenDecode=${duration(tokenDecodeMs)} batchDecode=${duration(batchDecodeMs)} " +
            "promptDecode=${duration(promptDecodeMs)} search=${duration(searchMs)} " +
            "fallbackRetries=${fallbackRetries ?: "?"} processCpu=${duration(processCpuMs)}"

    private fun duration(ms: Long?): String = ms?.let { "${it}ms" } ?: "?"

    companion object {
        /** Slots 0–3 retain the existing status, failure code and total timings. */
        fun read(out: LongArray): WhisperRunPerformance {
            fun value(index: Int) = out.getOrNull(index)?.takeIf { it >= 0 }
            return WhisperRunPerformance(
                value(4), value(5), value(6), value(7), value(8), value(9), value(10), value(11)
            )
        }
    }
}
