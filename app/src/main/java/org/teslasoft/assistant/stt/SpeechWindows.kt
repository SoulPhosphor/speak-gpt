package org.teslasoft.assistant.stt

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Single consumer. All positions refer to the original 16 kHz recording. */
internal class SpeechWindows(private val stopping: () -> Boolean = { false }) {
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
                if (positions.size % 2 != 0) return null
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
    var nextStart = 0
        private set

    fun abandon(reason: String) {
        if (failure == null) failure = reason
        previous = null
        committed.clear()
    }

    private var exact = 0
    private var adjusted = 0
    private var quietStarts = 0
    private var evidence = "none"
    fun joinFields() = "joins=$exact adjustedJoins=$adjusted quietStarts=$quietStarts joinEvidence=$evidence"

    // Token times are approximate. Require complete word agreement, with
    // at least three independently close timestamps even for a longer phrase.
    private fun accept(piece: Piece, start: Int, end: Int): Boolean {
        val old = previous
        if (old != null) {
            val a = old.marks
            val b = piece.marks
            val matches = mutableListOf<Pair<Int,Boolean>>()
            var shared = 0
            for (n in 3..minOf(a.size,b.size)) {
                val first = a.size - n
                if (a[first].sample < start - SECOND || b[n-1].sample >= through + SECOND) continue
                var anchors = 0
                var relaxed = false
                var valid = true
                for (j in 0 until n) {
                    val left = a[first+j]
                    val right = b[j]
                    val drift = kotlin.math.abs(left.sample - right.sample)
                    val same = left.key == right.key
                    if (!same || drift > SECOND * 3 / 2 ||
                        left.sample !in start-SECOND until through+SECOND ||
                        right.sample !in start until through+SECOND) {
                        valid = false
                        break
                    }
                    if (same && drift <= SECOND * 3/4 && left.sample in start until through &&
                        right.sample < through) anchors++ else relaxed = true
                }
                if (valid) {
                    shared = maxOf(shared,n)
                    if (anchors >= 3 && (!relaxed || (anchors * 2 >= n &&
                            b.take(n).map { it.key }.distinct().size >= 3))) matches.add(n to relaxed)
                }
            }
            if (matches.size != 1) {
                evidence = when {
                    matches.size > 1 -> "multiple"
                    shared > 0 -> "timing"
                    minOf(a.size,b.size) < 3 -> "too-few-words"
                    else -> "no-aligned-phrase"
                }
                return false
            }
            val (n,relaxed) = matches.single()
            val first = a.size - n
            // A repeated word just outside the proposed match inside the
            // overlap could represent a correction or a second utterance.
            if ((first > 0 && a[first - 1].sample >= start && a[first - 1].key == b.first().key) ||
                (b.size > n && b[n].sample < through && b[n].key == a.last().key)) {
                abandon("ambiguous-repeat")
                return false
            }
            // A short match at the end of a longer overlap cannot hide unmatched
            // words definitively inside the overlap on either side.
            if ((first > 0 && a[first - 1].sample >= start + SECOND) ||
                (b.size > n && b[n].sample < through - SECOND)) {
                evidence = "no-aligned-phrase"
                return false
            }
            if (relaxed) adjusted++ else exact++
            committed.append(old.text.substring(0, a[first].charStart).trimEnd()).append(' ')
        }
        previous = piece
        through = end
        windows++
        return true
    }

    // The first token of the next window used to be cut exactly four
    // seconds from the end, even mid-word. Prefer a nearby quiet gap
    // without adding a second decoder pass or waiting for silence.
    private fun overlapStart(pcm: ShortArray, length: Int): Int {
        val nominal = (length - OVERLAP).coerceAtLeast(0)
        val half = SECOND / 20
        for (center in nominal downTo maxOf(half, nominal - 2*SECOND) step half) {
            var energy = 0L
            for (i in center-half until center+half) energy += pcm[i].toLong()*pcm[i]
            if (energy < 100L * 100 * 2 * half) {
                if (center != nominal) quietStarts++
                return center
            }
        }
        return nominal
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

    private var repairing = false
    private var deferred = false

    fun deferWindow() {
        deferred = true
    }

    suspend fun process(audio: RecordingSamples, final: Boolean,
                        decode: suspend (ShortArray, Int) -> Piece?): String? {
        while (failure == null) {
            currentCoroutineContext().ensureActive()
            if (!final && stopping()) break
            // Move the left edge back one overlap to get fresh context for a
            // clipped first word. The original overlap must still agree in full.
            val start = if (repairing) nextStart - OVERLAP else nextStart
            val remaining = audio.count - start
            if (audio.count - nextStart > WINDOW * 2) {
                abandon("backlog")
                break
            }
            if (!final && remaining < WINDOW) break
            if (final && through == audio.count) break
            if (final && windows == 0) return null
            val pcm = audio.range(start, start + minOf(WINDOW, remaining))
            val length = if (remaining > WINDOW || !final) boundary(pcm) else remaining
            deferred = false
            val piece = decode(if (length == pcm.size) pcm else pcm.copyOf(length), start)
            currentCoroutineContext().ensureActive()
            if (deferred && !final) return null
            if (piece == null) {
                abandon("no-alignment")
                break
            }
            val before = System.nanoTime()
            if (accept(piece, start, start + length)) {
                nextStart = start + overlapStart(pcm, length)
                repairing = false
            } else if (failure == null) {
                // Never guess between competing alignments. Only retry once,
                // while recording, without committing any part of the failed join.
                if (!repairing && !final && !stopping() && evidence != "multiple" &&
                    nextStart >= OVERLAP && audio.count - nextStart <= WINDOW * 2) {
                    repairing = true
                } else {
                    abandon("uncertain-join")
                }
            }
            assemblyNs += System.nanoTime() - before
            if (final && through == audio.count) break
        }
        currentCoroutineContext().ensureActive()
        return if (final && failure == null && through == audio.count)
            previous?.let { committed.toString() + it.text.trimStart() } else null
    }
}
