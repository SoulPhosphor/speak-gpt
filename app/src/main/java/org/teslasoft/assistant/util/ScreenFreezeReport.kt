/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.util

import java.util.Locale

/**
 * Follows whether the main thread answers the freeze watch's heartbeats
 * ([ScreenFreezeWatch]). Times are uptime milliseconds. Pure, so the
 * decisions are tested on the JVM; the caller serializes access.
 */
internal class ScreenFreezeTracker(private val thresholdMs: Long) {

    sealed class Step {
        object None : Step()
        /** Stuck past the threshold for the first time in this freeze. */
        data class Began(val stuckMs: Long) : Step()
        /** Still stuck after [Began]. */
        data class Still(val stuckMs: Long) : Step()
        /** A reported freeze ended after [stuckMs]. */
        data class Ended(val stuckMs: Long) : Step()
    }

    private var postedAt = NOT_POSTED
    private var reported = false
    private var endedAfter: Long? = null

    /** Whether a heartbeat may be posted now: none is waiting for the main thread. */
    fun mayPost(): Boolean = postedAt == NOT_POSTED

    fun posted(now: Long) { postedAt = now }

    /** The main thread ran the waiting heartbeat at [now]. */
    fun answered(now: Long) {
        if (postedAt == NOT_POSTED) return
        val stuck = now - postedAt
        postedAt = NOT_POSTED
        if (reported) {
            reported = false
            endedAfter = stuck
        }
    }

    /** What the watch does at [now]. An ended freeze is returned once, before anything newer. */
    fun check(now: Long): Step {
        endedAfter?.let { endedAfter = null; return Step.Ended(it) }
        if (postedAt == NOT_POSTED) return Step.None
        val stuck = now - postedAt
        if (stuck < thresholdMs) return Step.None
        if (!reported) { reported = true; return Step.Began(stuck) }
        return Step.Still(stuck)
    }

    private companion object { const val NOT_POSTED = -1L }
}

/** One thread as seen at one moment. [frames] are StackTraceElement texts, innermost first. */
internal data class FreezeThread(
    val name: String,
    val state: String,
    val priority: Int,
    val daemon: Boolean,
    val frames: List<String>
)

/** The main thread's stacks while stuck, grouped by identical stack. */
internal class FreezeMainSamples(private val maxDistinct: Int = 12) {

    data class Group(val state: String, val frames: List<String>, val firstAtMs: Long, var lastAtMs: Long, var count: Int)

    private val groups = ArrayList<Group>()
    var dropped = 0
        private set

    fun add(atMs: Long, state: String, frames: List<String>) {
        val same = groups.firstOrNull { it.frames == frames && it.state == state }
        if (same != null) { same.count++; same.lastAtMs = atMs; return }
        if (groups.size >= maxDistinct) { dropped++; return }
        groups += Group(state, frames, atMs, atMs, 1)
    }

    fun groups(): List<Group> = groups.toList()
}

/** Every reading one freeze report holds; all text, so the format is tested on the JVM. */
internal data class FreezeReportInput(
    val id: String,
    val stuckMs: Long,
    val finished: Boolean,
    val startedAt: String,
    val reportedAt: String,
    val app: String,
    val visibleScreen: String,
    val screensStarted: Int,
    val lifecycle: List<String>,
    val memoryTrims: List<String>,
    val memory: String,
    val resources: String,
    val mainSamples: List<FreezeMainSamples.Group>,
    val droppedSamples: Int,
    val mainQueue: List<String>,
    val threadDumps: List<Pair<Long, List<FreezeThread>>>
)

internal object ScreenFreezeReport {

    const val TAG = "ScreenFreeze"
    /** Freeze reports kept in the Error Log; older ones of this tag are dropped. */
    const val KEEP = 5
    const val THRESHOLD_MS = 2_000L
    /** A freeze this long is written while still going, so an app closed for not responding keeps it. */
    const val EARLY_WRITE_MS = 4_000L

    private const val MAIN_FRAMES = 200
    private const val THREAD_FRAMES = 60
    private const val QUEUE_LINES = 120
    private const val APP_PACKAGE = "org.teslasoft."
    private const val INDENT = "  "

    fun seconds(ms: Long): String = String.format(Locale.US, "%.1f", ms / 1000.0)

    /** The first line of the entry. */
    fun title(stuckMs: Long, finished: Boolean): String =
        if (finished) "Screen stopped responding for ${seconds(stuckMs)} seconds"
        else "Screen stopped responding: still stuck after ${seconds(stuckMs)} seconds"

    /**
     * A waiting thread that runs none of the app's code: an idle looper or pool
     * worker. It holds no lock of the app, so it is listed by name only.
     */
    fun idle(thread: FreezeThread): Boolean =
        (thread.state == "WAITING" || thread.state == "TIMED_WAITING") &&
            thread.frames.none { it.startsWith(APP_PACKAGE) }

    /** Threads that can matter first: blocked, then running, then waiting; by name within each. */
    private fun ordered(threads: List<FreezeThread>): List<FreezeThread> {
        val rank = mapOf("BLOCKED" to 0, "RUNNABLE" to 1, "WAITING" to 2, "TIMED_WAITING" to 3)
        return threads.sortedWith(compareBy<FreezeThread>({ rank[it.state] ?: 4 }, { it.name }))
    }

    private fun frames(out: StringBuilder, frames: List<String>, limit: Int, indent: String) {
        frames.take(limit).forEach { out.append(indent).append("at ").append(it).append('\n') }
        if (frames.size > limit) out.append(indent).append("… ").append(frames.size - limit).append(" more frames\n")
    }

    fun format(input: FreezeReportInput): String {
        val out = StringBuilder()
        out.append(title(input.stuckMs, input.finished)).append('\n')
        val body = StringBuilder()
        body.append("Freeze id: ").append(input.id).append('\n')
        body.append("Status: ").append(
            if (input.finished) "the screen responded again; this is the complete record"
            else "still stuck when written; replaced by the complete record if the screen responds again. " +
                "If the app was closed for not responding, this is the last record of the freeze"
        ).append('\n')
        body.append("Stuck from: ").append(input.startedAt).append(" (first unanswered check)\n")
        body.append("Written at: ").append(input.reportedAt).append('\n')
        body.append("App: ").append(input.app).append('\n')
        body.append("Screen in front: ").append(input.visibleScreen).append('\n')
        body.append("Screens started: ").append(input.screensStarted).append('\n')
        body.append('\n').append("Screen events before and during the freeze (seconds relative to its start):\n")
        if (input.lifecycle.isEmpty()) body.append("none recorded\n") else input.lifecycle.forEach { body.append(INDENT).append(it).append('\n') }
        body.append('\n').append("Android memory requests (most recent last):\n")
        if (input.memoryTrims.isEmpty()) body.append("none since the app started\n") else input.memoryTrims.forEach { body.append(INDENT).append(it).append('\n') }
        body.append('\n').append("Memory when stuck: ").append(input.memory).append('\n')
        body.append("App work when stuck: ").append(input.resources).append('\n')

        body.append('\n').append("Main thread while stuck (").append(input.mainSamples.sumOf { it.count })
            .append(" samples, ").append(input.mainSamples.size).append(" different):\n")
        input.mainSamples.forEachIndexed { i, group ->
            body.append(INDENT).append("Stack ").append(i + 1).append(": ").append(group.state)
                .append(", seen ").append(group.count).append(" times from ")
                .append(seconds(group.firstAtMs)).append("s to ").append(seconds(group.lastAtMs)).append("s\n")
            frames(body, group.frames, MAIN_FRAMES, INDENT + INDENT)
        }
        if (input.droppedSamples > 0) body.append(INDENT).append(input.droppedSamples).append(" further samples with other stacks not kept\n")

        body.append('\n').append("Main thread's waiting messages:\n")
        if (input.mainQueue.isEmpty()) body.append(INDENT).append("not readable\n")
        input.mainQueue.take(QUEUE_LINES).forEach { body.append(INDENT).append(it.trimEnd()).append('\n') }
        if (input.mainQueue.size > QUEUE_LINES) body.append(INDENT).append("… ").append(input.mainQueue.size - QUEUE_LINES).append(" more lines\n")

        input.threadDumps.forEach { (atMs, threads) ->
            body.append('\n').append("Other threads at ").append(seconds(atMs)).append("s (").append(threads.size).append("):\n")
            val (quiet, busy) = ordered(threads).partition(::idle)
            busy.forEach { t ->
                body.append(INDENT).append('"').append(t.name).append("\" ").append(t.state)
                    .append(" prio=").append(t.priority).append(if (t.daemon) " daemon" else "").append('\n')
                frames(body, t.frames, THREAD_FRAMES, INDENT + INDENT)
            }
            if (quiet.isNotEmpty()) {
                body.append(INDENT).append("Idle, running none of the app's code (").append(quiet.size).append("): ")
                    .append(quiet.joinToString(", ") { "\"${it.name}\" ${it.state}" }).append('\n')
            }
        }
        // Indented, so no line of the body can be taken for the header of another entry.
        body.lineSequence().forEach { line -> if (line.isEmpty()) out.append('\n') else out.append(INDENT).append(line).append('\n') }
        return out.toString().trimEnd() + "\n"
    }
}
