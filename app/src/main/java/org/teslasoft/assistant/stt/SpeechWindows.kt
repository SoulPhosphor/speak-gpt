package org.teslasoft.assistant.stt

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Single consumer. All positions refer to the original 16 kHz recording. */
internal class SpeechWindows {
    companion object {
        const val SECOND = 16_000
        const val WINDOW = 29 * SECOND
        const val OVERLAP = 4 * SECOND
        private val words = Regex("""[\p{L}\p{N}]+(?:['’.-][\p{L}\p{N}]+)*""")
    }

    data class Word(val key: String, val charStart: Int, val sample: Int)

    class Piece(val text: String, val marks: List<Word>) {
        companion object {
            fun from(text: String, positions: IntArray, start: Int): Piece? {
                val bytes = text.toByteArray()
                var i = 0
                var offset = 0
                var chars = 0
                val marks = mutableListOf<Word>()
                for (word in words.findAll(text)) {
                    val at = word.range.first
                    offset += text.substring(chars, at).toByteArray().size
                    chars = at
                    while (i < positions.size && positions[i] in 1..offset) i += 2
                    if (i >= positions.size || positions[i] <= offset || positions[i + 1] < 0) return null
                    marks += Word(word.value.lowercase(), at, start + positions[i + 1] * 160)
                }
                val last = positions.indices.step(2).lastOrNull { positions[it] > 0 }
                if (marks.isEmpty() || last == null || positions[last] != bytes.size) return null
                return Piece(text, marks)
            }
        }
    }

    private var previous: Piece? = null
    private val committed = StringBuilder()
    var through = 0
        private set
    var windows = 0
        private set
    var failure: String? = null
        private set
    var assemblyNs = 0L
        private set
    val nextStart get() = (through - OVERLAP).coerceAtLeast(0)

    fun abandon(reason: String) {
        if (failure == null) failure = reason
        previous = null
        committed.clear()
    }

    // Accept only a unique, time-aligned suffix/prefix in the shared samples.
    // Keep the newer rendition of the overlap. Any disagreement, including
    // missing negation, repeats or a different number, needs the original PCM.
    private fun accept(piece: Piece, start: Int, end: Int) {
        val old = previous
        if (old != null) {
            val a = old.marks
            val b = piece.marks
            val matches = (3..minOf(a.size, b.size)).filter { n ->
                val first = a.size - n
                a[first].sample >= start && b[n - 1].sample < through &&
                    (0 until n).all { j ->
                        val left = a[first + j]
                        val right = b[j]
                        left.key == right.key && left.sample in start until through &&
                            right.sample in start until through &&
                            kotlin.math.abs(left.sample - right.sample) <= SECOND * 3 / 4
                    }
            }
            val n = matches.singleOrNull() ?: return abandon("uncertain-join")
            val first = a.size - n
            // A repeated word just outside the proposed match inside the
            // overlap could represent a correction or a second utterance.
            if ((first > 0 && a[first - 1].sample >= start && a[first - 1].key == b.first().key) ||
                (b.size > n && b[n].sample < through && b[n].key == a.last().key)) {
                return abandon("ambiguous-repeat")
            }
            committed.append(old.text.substring(0, a[first].charStart).trimEnd()).append(' ')
        }
        previous = piece
        through = end
        windows++
    }

    // Prefer a quiet 200 ms ending near 27 s. Never wait for a pause.
    private fun boundary(pcm: ShortArray): Int {
        val span = SECOND / 5
        var best = WINDOW
        var energy = 100L * 100 * span
        for (end in 26 * SECOND..WINDOW step SECOND / 20) {
            var sum = 0L
            for (i in end - span until end) sum += pcm[i].toLong() * pcm[i]
            if (sum < energy) {
                best = end
                energy = sum
            }
        }
        return best
    }

    suspend fun process(audio: RecordingSamples, final: Boolean,
                        decode: suspend (ShortArray, Int) -> Piece?): String? {
        while (failure == null) {
            currentCoroutineContext().ensureActive()
            val start = nextStart
            val remaining = audio.count - start
            if (remaining > WINDOW * 2) {
                abandon("backlog")
                break
            }
            if (!final && remaining < WINDOW) break
            if (final && through == audio.count) break
            if (final && windows == 0) return null
            val pcm = audio.range(start, start + minOf(WINDOW, remaining))
            val length = if (remaining > WINDOW || !final) boundary(pcm) else remaining
            val piece = decode(if (length == pcm.size) pcm else pcm.copyOf(length), start)
            currentCoroutineContext().ensureActive()
            if (piece == null) {
                abandon("no-alignment")
                break
            }
            val before = System.nanoTime()
            accept(piece, start, start + length)
            assemblyNs += System.nanoTime() - before
            if (final && through == audio.count) break
        }
        currentCoroutineContext().ensureActive()
        return if (final && failure == null && through == audio.count)
            previous?.let { committed.toString() + it.text.trimStart() } else null
    }
}
