/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.util

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.StringBuilderPrinter
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import org.teslasoft.assistant.preferences.Logger

/**
 * Records a stuck screen (Owner, 2026-12-04): a background thread checks
 * that the main thread answers; once it has not answered for
 * [ScreenFreezeReport.THRESHOLD_MS], it samples what the main thread is doing
 * until it answers, takes the other threads, the main thread's waiting
 * messages and memory, and writes it all as one Error Log entry
 * ([ScreenFreezeReport]). A freeze still going after
 * [ScreenFreezeReport.EARLY_WRITE_MS] is written at once and replaced by the
 * complete record when it ends, so a freeze that ends with Android closing
 * the app is not lost. Holds no conversation content.
 */
object ScreenFreezeWatch : Application.ActivityLifecycleCallbacks, ComponentCallbacks2 {

    private const val VISIBLE_PERIOD_MS = 500L
    private const val HIDDEN_PERIOD_MS = 1_000L
    private const val LIFECYCLE_EVENTS = 24
    private const val MEMORY_TRIMS = 8
    /** The other threads are taken when the freeze is reported and again at this point if it goes on. */
    private const val SECOND_DUMP_MS = 8_000L

    private val main = Handler(Looper.getMainLooper())
    private val tracker = ScreenFreezeTracker(ScreenFreezeReport.THRESHOLD_MS)
    private val history = Any()
    private val events = ArrayDeque<Pair<Long, String>>()
    private val trims = ArrayDeque<Pair<Long, String>>()
    @Volatile private var front: String = "none"
    @Volatile private var started = 0
    @Volatile private var installed = false
    private lateinit var app: Context

    /**
     * Readings that may wait on the app's own locks run on their own threads,
     * never on the watch, which keeps sampling and writing meanwhile.
     */
    private val memoryReader = Executors.newSingleThreadExecutor { r ->
        Thread(r, "screen-freeze-memory").apply { isDaemon = true }
    }
    private val workReader = Executors.newSingleThreadExecutor { r ->
        Thread(r, "screen-freeze-work").apply { isDaemon = true }
    }

    private val heartbeat = Runnable {
        val now = SystemClock.uptimeMillis()
        synchronized(tracker) { tracker.answered(now) }
    }

    fun install(application: Application) {
        if (installed) return
        installed = true
        app = application.applicationContext
        application.registerActivityLifecycleCallbacks(this)
        application.registerComponentCallbacks(this)
        Thread({ watch() }, "screen-freeze-watch").apply { isDaemon = true; start() }
    }

    // --- The freeze in progress, touched only by the watch thread ---------------

    private var freezeStartUptime = 0L
    private var freezeStartWall = 0L
    private var samples = FreezeMainSamples()
    private var dumps = ArrayList<Pair<Long, List<FreezeThread>>>()
    private var memory: Future<String>? = null
    private var resources: Future<String>? = null
    private var queue = emptyList<String>()
    private var appLine = ""
    private var earlyWritten = false
    private var secondDumpTaken = false

    private fun watch() {
        while (true) {
            try {
                Thread.sleep(if (started > 0) VISIBLE_PERIOD_MS else HIDDEN_PERIOD_MS)
                val now = SystemClock.uptimeMillis()
                val step = synchronized(tracker) {
                    val step = tracker.check(now)
                    if (tracker.mayPost()) {
                        tracker.posted(now)
                        main.post(heartbeat)
                    }
                    step
                }
                when (step) {
                    is ScreenFreezeTracker.Step.Began -> began(now, step.stuckMs)
                    is ScreenFreezeTracker.Step.Still -> still(now, step.stuckMs)
                    is ScreenFreezeTracker.Step.Ended -> ended(step.stuckMs)
                    ScreenFreezeTracker.Step.None -> Unit
                }
            } catch (_: InterruptedException) {
                return
            } catch (_: Throwable) {
                // The record must never disturb the app; the next check carries on.
            }
        }
    }

    private fun began(now: Long, stuckMs: Long) {
        freezeStartUptime = now - stuckMs
        freezeStartWall = System.currentTimeMillis() - stuckMs
        samples = FreezeMainSamples()
        dumps = ArrayList()
        earlyWritten = false
        secondDumpTaken = false
        memory = submit(memoryReader) { MemoryDiagnostics.snapshotFull(app) }
        resources = submit(workReader) { ResourceDiagnostics.fields() }
        sampleMain(stuckMs)
        dumps += stuckMs to otherThreads()
        queue = mainQueue()
        if (appLine.isEmpty()) appLine = appDescription()
    }

    private fun still(now: Long, stuckMs: Long) {
        sampleMain(stuckMs)
        if (!secondDumpTaken && stuckMs >= SECOND_DUMP_MS) {
            secondDumpTaken = true
            dumps += stuckMs to otherThreads()
            queue = mainQueue()
        }
        if (!earlyWritten && stuckMs >= ScreenFreezeReport.EARLY_WRITE_MS) {
            earlyWritten = true
            write(stuckMs, finished = false)
        }
    }

    private fun ended(stuckMs: Long) = write(stuckMs, finished = true)

    private fun write(stuckMs: Long, finished: Boolean) {
        val id = "${android.os.Process.myPid()}-$freezeStartUptime"
        val text = ScreenFreezeReport.format(
            FreezeReportInput(
                id = id,
                stuckMs = stuckMs,
                finished = finished,
                startedAt = wall(freezeStartWall),
                reportedAt = wall(System.currentTimeMillis()),
                app = appLine,
                visibleScreen = front,
                screensStarted = started,
                lifecycle = synchronized(history) { events.map { (at, what) -> "${relative(at)} $what" } },
                memoryTrims = synchronized(history) { trims.map { (at, what) -> "${relative(at)} $what" } },
                memory = result(memory),
                resources = result(resources),
                mainSamples = samples.groups(),
                droppedSamples = samples.dropped,
                mainQueue = queue,
                threadDumps = dumps.toList()
            )
        )
        Logger.logErrorLogReplacing(
            app, ScreenFreezeReport.TAG, "error", text, replaces = "Freeze id: $id\n", keep = ScreenFreezeReport.KEEP
        )
    }

    // --- Readings ----------------------------------------------------------------

    private fun frames(trace: Array<StackTraceElement>) = trace.map { it.toString() }

    private fun sampleMain(atMs: Long) {
        val thread = Looper.getMainLooper().thread
        samples.add(atMs, thread.state.name, frames(thread.stackTrace))
    }

    private fun otherThreads(): List<FreezeThread> = try {
        val mainThread = Looper.getMainLooper().thread
        Thread.getAllStackTraces().filterKeys { it !== mainThread }.map { (t, trace) ->
            FreezeThread(t.name, t.state.name, t.priority, t.isDaemon, frames(trace))
        }
    } catch (_: Throwable) {
        emptyList()
    }

    private fun mainQueue(): List<String> = try {
        val text = StringBuilder()
        Looper.getMainLooper().dump(StringBuilderPrinter(text), "")
        text.lines().filter { it.isNotBlank() }
    } catch (_: Throwable) {
        emptyList()
    }

    private fun submit(reader: java.util.concurrent.ExecutorService, read: () -> String): Future<String>? = try {
        reader.submit(Callable { read() })
    } catch (_: Throwable) {
        null
    }

    /** A reading taken when the freeze was reported, or why it is missing; never waits. */
    private fun result(reading: Future<String>?): String = when {
        reading == null -> "not readable (could not be started)"
        !reading.isDone -> "still being read when this was written (it waits on something the stuck work holds)"
        else -> try { reading.get() } catch (e: Throwable) { "not readable (${(e.cause ?: e).javaClass.simpleName})" }
    }

    private fun appDescription(): String = try {
        @Suppress("DEPRECATION")
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        @Suppress("DEPRECATION")
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()
        "${app.packageName} ${info.versionName} ($code); Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}); " +
            "${Build.MANUFACTURER} ${Build.MODEL}; process up ${MemoryDiagnostics.processUptimeMinutes()} min"
    } catch (_: Throwable) {
        "not readable"
    }

    private val wallFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd h:mm:ss.SSS a")

    private fun wall(millis: Long): String =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()).format(wallFormat)

    private fun relative(uptime: Long): String {
        val s = ScreenFreezeReport.seconds(uptime - freezeStartUptime)
        return if (uptime >= freezeStartUptime) "+${s}s" else "${s}s"
    }

    // --- What happened before (main thread; each a short locked step) ------------

    private fun event(what: String) {
        val now = SystemClock.uptimeMillis()
        synchronized(history) {
            events.addLast(now to what)
            while (events.size > LIFECYCLE_EVENTS) events.removeFirst()
        }
    }

    private fun name(activity: Activity) = activity.javaClass.simpleName

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) =
        event("${name(activity)} created${if (savedInstanceState != null) " (restored)" else ""}")

    override fun onActivityStarted(activity: Activity) {
        started++
        event("${name(activity)} started")
    }

    override fun onActivityResumed(activity: Activity) {
        front = name(activity)
        event("${name(activity)} resumed")
    }

    override fun onActivityPaused(activity: Activity) {
        if (front == name(activity)) front = "none (${name(activity)} paused)"
        event("${name(activity)} paused")
    }

    override fun onActivityStopped(activity: Activity) {
        if (started > 0) started--
        event("${name(activity)} stopped${if (activity.isChangingConfigurations) " (rotation)" else ""}")
    }

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = event("${name(activity)} saved its state")

    override fun onActivityDestroyed(activity: Activity) =
        event("${name(activity)} destroyed${if (activity.isFinishing) " (finishing)" else ""}")

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        val now = SystemClock.uptimeMillis()
        val what = when (level) {
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> "RUNNING_MODERATE"
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> "RUNNING_LOW"
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> "RUNNING_CRITICAL"
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> "UI_HIDDEN"
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> "BACKGROUND"
            ComponentCallbacks2.TRIM_MEMORY_MODERATE -> "MODERATE"
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> "COMPLETE"
            else -> "level=$level"
        }
        synchronized(history) {
            trims.addLast(now to what)
            while (trims.size > MEMORY_TRIMS) trims.removeFirst()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) = event("configuration changed")

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() {
        val now = SystemClock.uptimeMillis()
        synchronized(history) {
            trims.addLast(now to "onLowMemory")
            while (trims.size > MEMORY_TRIMS) trims.removeFirst()
        }
    }
}
