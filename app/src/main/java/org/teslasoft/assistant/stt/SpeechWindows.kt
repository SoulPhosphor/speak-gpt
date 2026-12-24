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

    data class Word(val key: String, val charStart: Int, val charEnd: Int, val sample: Int)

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
                    marks += Word(
                        word.value.lowercase().replace('’', '\''),
                        at,
                        word.range.last + 1,
                        start + positions[i + 1] * 160
                    )
                }
                val last = positions.indices.step(2).lastOrNull { positions[it] > 0 }
                if (marks.isEmpty() || last == null || positions[last] != bytes.size) return null
                return Piece(text, marks)
            }
        }
    }

    private var previous: Piece? = null
    private var previousMarkStart = 0
    private var capitalizeNext = false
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
        previousMarkStart = 0
        capitalizeNext = false
        missed = null
        committed.clear()
    }

    private var exact = 0
    private var adjusted = 0
    private var quietStarts = 0
    private var evidence = "none"
    fun joinFields() = "joins=$exact adjustedJoins=$adjusted quietStarts=$quietStarts joinEvidence=$evidence"

    private fun endsSentence(gap: String): Boolean =
        gap.any { it == '.' || it == '?' || it == '!' || it == '…' }

    private fun capitalizeOpening(text: String): String =
        if (text.isNotEmpty() && text[0].isLowerCase()) text[0].uppercaseChar() + text.substring(1) else text

    // Prefer an interior word boundary inside the verified overlap where both
    // windows agree on punctuation and casing, near the overlap midpoint. That
    // keeps the earlier window's in-context opening (avoiding cold-start mid-
    // sentence capitals or stray leading punctuation) while keeping the later
    // window's trailing punctuation.
    private fun chooseSpliceIndex(old: Piece, piece: Piece, first: Int, n: Int, minK: Int): Int {
        val a = old.marks
        val b = piece.marks
        val targetDouble = minK + n - 1
        var bestK = (minK + n) / 2
        var bestTier = Int.MAX_VALUE
        var bestDist = Int.MAX_VALUE
        for (k in minK until n) {
            val oldGap = old.text.substring(a[first + k - 1].charEnd, a[first + k].charStart)
            val newGap = piece.text.substring(b[k - 1].charEnd, b[k].charStart)
            val sameCase = old.text[a[first + k].charStart].isUpperCase() ==
                piece.text[b[k].charStart].isUpperCase()
            val tier = when {
                oldGap == newGap && sameCase -> 0
                endsSentence(oldGap) == endsSentence(newGap) && sameCase -> 1
                else -> 2
            }
            val dist = kotlin.math.abs(k * 2 - targetDouble)
            if (tier < bestTier || (tier == bestTier && dist < bestDist)) {
                bestTier = tier
                bestDist = dist
                bestK = k
            }
        }
        return bestK
    }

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
            val minK = maxOf(1, previousMarkStart - first)
            val k = chooseSpliceIndex(old, piece, first, n, minK)
            val oldEndIdx = first + k
            if (oldEndIdx > previousMarkStart) {
                val oldStart = if (previousMarkStart == 0) 0 else a[previousMarkStart].charStart
                var prefix = old.text.substring(oldStart, a[oldEndIdx - 1].charEnd)
                if (previousMarkStart == 0 && committed.isEmpty()) prefix = prefix.trimStart()
                val oldGap = old.text.substring(a[oldEndIdx - 1].charEnd, a[oldEndIdx].charStart)
                val newGap = piece.text.substring(b[k - 1].charEnd, b[k].charStart)
                val oldEnds = endsSentence(oldGap)
                val newEnds = endsSentence(newGap)
                val gap = when {
                    newEnds && !oldEnds -> newGap
                    oldGap.isNotEmpty() -> oldGap
                    newGap.isNotEmpty() -> newGap
                    else -> " "
                }
                committed.append(if (capitalizeNext) capitalizeOpening(prefix) else prefix)
                committed.append(gap)
                capitalizeNext = oldEnds && !newEnds && piece.text[b[k].charStart].isLowerCase()
            } else if (!capitalizeNext &&
                old.text[a[oldEndIdx].charStart].isUpperCase() &&
                piece.text[b[k].charStart].isLowerCase()
            ) {
                capitalizeNext = true
            }
            previousMarkStart = k
        } else {
            previousMarkStart = 0
            capitalizeNext = false
        }
        previousStart = start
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

    private var previousStart = 0
    private class Missed(val piece: Piece, val end: Int)
    private var missed: Missed? = null
    private var combining = false
    private var catchingUp = false

    // A single combined pass can cost two normal decodes. Allow one extra
    // window of time to catch up, still keeping just one live PCM range.
    fun behind(count: Int): Boolean {
        val progress = if (combining) checkNotNull(missed).end else nextStart
        val limit = if (combining || catchingUp) 3 * WINDOW else 2 * WINDOW
        return count - progress > limit
    }

    // The combined decode starts at the previous window's exact audio boundary.
    // Preserve its entire timed prefix (including the last verified join) and
    // require a matching suffix from the far side of the disputed overlap.
    // A clipped opening word may change. Never splice competing versions of
    // the rest of the phrase, or accept a truncated second half.
    private fun acceptPair(pair: Piece, right: Missed): Boolean {
        val left = previous?.marks ?: return false
        val tail = right.piece.marks
        val combined = pair.marks
        val offset = combined.size - tail.size
        if (left.size < 3 || tail.size < 4 || offset < 0 || offset > left.size ||
            combined.size <= left.size || tail.last().sample < through) return false
        fun aligned(a: Word, b: Word) = a.key == b.key &&
            kotlin.math.abs(a.sample - b.sample) <= SECOND * 3 / 2
        if (left.indices.any { !aligned(left[it], combined[it]) }) return false
        if (combined[offset].sample < nextStart - SECOND ||
            combined[left.size].sample < through - SECOND ||
            tail[left.size - offset].sample < through - SECOND) return false
        for (i in tail.indices) {
            val word = combined[offset + i]
            if (aligned(tail[i], word)) continue
            if (i != 0 || tail[i].sample > nextStart + SECOND ||
                word.sample > nextStart + SECOND || tail[i].key.length >= word.key.length ||
                !word.key.all { it.isLetter() } || tail[i].key.length < 3 ||
                tail[i].key == "not" || !word.key.endsWith(tail[i].key)) return false
        }
        previous = pair
        through = right.end
        windows++
        return true
    }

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
            val pending = missed
            val start = when {
                combining -> previousStart
                pending != null -> nextStart - OVERLAP
                else -> nextStart
            }
            val remaining = audio.count - start
            // A combined pass can take longer than one window. Check how much
            // will still be pending after it, without queuing any PCM copies.
            if (behind(audio.count)) {
                abandon("backlog")
                break
            }
            if (!final && !combining && remaining < WINDOW) break
            if (final && through == audio.count) break
            if (final && windows == 0) return null
            val end = if (combining) checkNotNull(pending).end else start + minOf(WINDOW, remaining)
            val pcm = audio.range(start, end)
            val length = if (combining) pcm.size else if (remaining > WINDOW || !final) boundary(pcm) else remaining
            deferred = false
            val piece = decode(if (length == pcm.size) pcm else pcm.copyOf(length), start)
            currentCoroutineContext().ensureActive()
            if (deferred && !final) return null
            if (piece == null) {
                abandon("no-alignment")
                break
            }
            val before = System.nanoTime()
            val accepted = if (combining) acceptPair(piece, checkNotNull(pending))
                else accept(piece, start, start + length)
            when {
                accepted -> {
                    nextStart = start + overlapStart(pcm, length)
                    catchingUp = (combining || catchingUp) && audio.count - nextStart > WINDOW * 2
                    missed = null
                    combining = false
                }
                failure != null -> break
                combining || evidence == "multiple" -> abandon("uncertain-join")
                pending == null && !final && !stopping() && nextStart >= OVERLAP -> {
                    missed = Missed(piece, start + length)
                }
                else -> {
                    val failed = pending ?: Missed(piece, start + length)
                    // Do not grow a previous pair into a third window, or
                    // duplicate the whole recovery when only two windows exist at Stop.
                    if (failed.end - previousStart > WINDOW * 2 ||
                        (previousStart == 0 && (final || stopping())) ||
                        failed.piece.marks.lastOrNull()?.sample?.let { it >= through } != true) {
                        abandon("uncertain-join")
                    } else {
                        missed = failed
                        combining = true
                    }
                }
            }
            assemblyNs += System.nanoTime() - before
            if (final && through == audio.count) break
        }
        currentCoroutineContext().ensureActive()
        return if (final && failure == null && through == audio.count) {
            previous?.let { piece ->
                val tail = if (previousMarkStart == 0) piece.text.trimStart()
                else piece.text.substring(piece.marks[previousMarkStart].charStart)
                committed.toString() + if (capitalizeNext) capitalizeOpening(tail) else tail
            }
        } else null
    }
}
