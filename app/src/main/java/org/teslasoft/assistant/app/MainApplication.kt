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

package org.teslasoft.assistant.app

import android.app.Application
import org.teslasoft.assistant.stt.WhisperMemoryWork
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import cat.ereza.customactivityoncrash.config.CaocConfig
import org.conscrypt.Conscrypt
import org.teslasoft.assistant.preferences.username.DefaultUsernameFill
import org.teslasoft.assistant.R
import org.teslasoft.assistant.imagegen.ImageGenerationMigration
import org.teslasoft.assistant.preferences.generatedimages.GeneratedImageCatalogMaintenance
import org.teslasoft.assistant.preferences.chatdeletion.ChatDeletionCoordinator
import org.teslasoft.assistant.preferences.chatsearch.ChatSearchIndexManager
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationRepository
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationResult
import org.teslasoft.assistant.conversation.NewConversationCoordinator
import org.teslasoft.assistant.preferences.GlobalPreferences
import org.teslasoft.assistant.preferences.Logger
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.RenameJournal
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.StartupHealth
import org.teslasoft.assistant.preferences.backup.AutoBackupScheduling
import org.teslasoft.assistant.preferences.backup.BackupType
import org.teslasoft.assistant.preferences.backup.DatabaseHealthState
import org.teslasoft.assistant.preferences.backup.DirectDatabaseRestoreCoordinator
import org.teslasoft.assistant.preferences.backup.DirectProfileImageRestoreRecovery
import org.teslasoft.assistant.preferences.backup.StartupDatabaseCheck
import org.teslasoft.assistant.preferences.backup.portable.GeneratedImagePortableRestoreManager
import org.teslasoft.assistant.preferences.backup.portable.PortableRestoreProcessGate
import org.teslasoft.assistant.preferences.backup.portable.UnifiedPortableRestore
import org.teslasoft.assistant.preferences.backup.portable.UnifiedPortableRestoreCoordinator
import org.teslasoft.assistant.preferences.memory.MemoryLog
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.util.MemoryDiagnostics
import java.security.Security

/**
 * Called when the application is starting up. This method is responsible for setting up
 * the app and any necessary components.
 *
 * This implementation calls the [onCreate] method of the superclass [Application] and
 * initializes the shared app services. Appearance comes from the app palette.
 *
 * @see [Application.onCreate]
 */
class MainApplication : Application() {
    // App-wide memory heartbeat. A dedicated background thread so the sample —
    // which reads /proc and PSS — never touches the main thread. Each minute it
    // keeps the newest reading for a memory-kill report on the next start, and
    // writes it to the Memory Usage Log while its switch is on and a chat is
    // active or was used in the last five minutes. Reading logs does not renew it.
    private var memSampleThread: HandlerThread? = null
    private var memSampleHandler: Handler? = null
    private val memActivityHandler = Handler(Looper.getMainLooper())
    private lateinit var chatMemorySampling: org.teslasoft.assistant.util.ChatMemorySampling
    private val memSampleRunnable = object : Runnable {
        override fun run() {
            // Session flags belong to the main thread; PSS, encryption and disk
            // work stay on the sampler thread. Neither thread waits for the other.
            memActivityHandler.post {
                val activity = try { chatMemorySampling.state() } catch (_: Throwable) { null }
                memSampleHandler?.post {
                    try {
                        val sample = "activity=${activity?.activity ?: "unavailable"} | " +
                            MemoryDiagnostics.snapshotFull(this@MainApplication) + " | " +
                            org.teslasoft.assistant.util.ResourceDiagnostics.fields()
                        // Keep only the newest reading for a memory-kill report.
                        Logger.saveLastMemorySample(this@MainApplication, sample)
                        if (activity?.shouldLog == true &&
                            Preferences.getPreferences(this@MainApplication, "").getMemoryUsageLogging()) {
                            Logger.log(this@MainApplication, "memory_usage", "MemSample", "info", sample)
                        }
                    } catch (_: Throwable) { /* diagnostics must never crash the app */ }
                    memSampleHandler?.postDelayed(this, MEM_SAMPLE_INTERVAL_MS)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        // A stuck screen is recorded in the Error Log with what it was waiting on.
        org.teslasoft.assistant.util.ScreenFreezeWatch.install(this)
        chatMemorySampling = org.teslasoft.assistant.util.ChatMemorySampling(this)
        // Anchor the process-uptime clock to app start so every memory sample's
        // "sessionMin/uptime" field measures from here (touches the lazy init).
        MemoryDiagnostics.processUptimeMinutes()

        // Whisper's idle unload and the search model making room for it (Part A).
        org.teslasoft.assistant.conversation.voice.VoiceMemoryRelief.install(this)

        // Conversation index notices appear on the screen in front (Step 11).
        org.teslasoft.assistant.ui.conversationindex.ConversationIndexNotices.register(this)
        // App-wide collapsible status shade for Compaction, Summarizing, and Memory Scanner.
        org.teslasoft.assistant.ui.util.BackgroundStatusShade.register(this)
        // Conversation indexing continues after the app is closed (Step 13).
        org.teslasoft.assistant.service.AppBackgroundIndexing.register(this)
        // Whether one of the app's screens is in front (a hands-free Hang Up shows its chat then).
        ThemeManager.getThemeManager().applyTheme(this, isDarkThemeEnabled() && GlobalPreferences.getPreferences(this).getAmoledPitchBlack())

        if (android.os.Build.VERSION.SDK_INT <= android.os.Build.VERSION_CODES.P) {
            Security.insertProviderAt(Conscrypt.newProvider(), 1)
        }

        // Do NOT clear the event log on startup. Application.onCreate runs every
        // time Android recreates the process (leaving the app, screen off, memory
        // pressure), so clearing here silently erased the Voice Debug Log between
        // sessions — the "VAD logging is on but the log is empty" bug. The log
        // self-limits via Logger.trimByEntries (~1000 entries / 7 days for the
        // voice channel); clearing stays user-driven via the button in LogsActivity.

        // Record *why the previous process died* (low memory, force-stop, crash)
        // into System Logs (only while its own toggle is on; no voice setting
        // affects it). A hard kill runs no code on the way out, so
        // this after-the-fact query is the only way a screen-off readback that
        // was killed mid-sentence leaves any trace. Deduped + best-effort inside.
        Logger.logLastExitReason(this)

        // Companion memory store housekeeping (only once the store exists —
        // nothing here may create the encrypted database as a side effect):
        // integrity_check surfaced loudly per the spec, then the rotating
        // automatic backup if one is due. Off the main thread; app start must
        // not wait on SQLCipher.
        ChatMigrationStartup.begin(this)
        PortableRestoreProcessGate.beginStartupRecoveryIfNeeded(this)
        Thread {
            try {
                // A direct database replacement owns a per-store key/file
                // journal. Settle it before the outer portable transaction or
                // any ordinary startup reader can open an affected store.
                if (!DirectDatabaseRestoreCoordinator.recoverAll(this)) {
                    PortableRestoreProcessGate.finishStartupRecovery(false)
                    ChatMigrationStartup.finish()
                    return@Thread
                }
                if (!DirectProfileImageRestoreRecovery.recoverPending(this)) {
                    PortableRestoreProcessGate.finishStartupRecovery(false)
                    ChatMigrationStartup.finish()
                    return@Thread
                }
                // A failed portable restore can leave an outer rollback journal
                // alongside the provisional conversation that was open in the
                // previous process. Recovery must not deadlock on that stale
                // session. Durable turns are committed and only authoritatively
                // empty provisional stores are discarded before rollback. This
                // is limited to process startup with an existing recovery journal,
                // so an ordinary live draft still blocks a new replacement.
                if (UnifiedPortableRestore.journalRoot(this).exists()) {
                    try {
                        NewConversationCoordinator(this)
                            .settleProvisionalSessionsAfterProcessRestart()
                    } catch (_: Exception) { }
                }
                // The outer selected-category restore may span several stores.
                // Settle its exact rollback snapshots before any startup task
                // observes or mutates a possibly mixed category set.
                if (!UnifiedPortableRestoreCoordinator.recoverPending(this)) {
                    PortableRestoreProcessGate.finishStartupRecovery(false)
                    ChatMigrationStartup.finish()
                    return@Thread
                }
                if (!PortableRestoreProcessGate.clearRecoveredPreviousProcess(this) &&
                    PortableRestoreProcessGate.blocksCurrentProcess(this)
                ) {
                    PortableRestoreProcessGate.finishStartupRecovery(false)
                    ChatMigrationStartup.finish()
                    return@Thread
                }
                PortableRestoreProcessGate.finishStartupRecovery(true)
            } catch (_: Exception) {
                PortableRestoreProcessGate.finishStartupRecovery(false)
                ChatMigrationStartup.finish()
                return@Thread
            }
            try {
                // Seed the app-wide image-generation settings from the default
                // settings profile, once (image-generation-rebuild-plan.md §14).
                // Idempotent; the marker is stamped only after a complete seed,
                // so a failure here retries on the next start.
                ImageGenerationMigration.runIfNeeded(this)
            } catch (e: Exception) {
                MemoryLog.log(this, "ImageGeneration", "error", "Image-generation settings seeding at startup failed: ${e.message}")
            }
            try {
                // Finish (or discard) a chat recovery restore interrupted by
                // process death (Build Phase 3 item 5) — BEFORE generated-image
                // catalog maintenance and BEFORE the outage reconcile and rename
                // recovery (Phase 9.3 startup ordering). All of those read or
                // rebase the chat files this may still be replacing from verified
                // staging, so the swap and its dependent-store rebase must settle
                // before any of them run against a possibly mixed old/new set.
                org.teslasoft.assistant.preferences.backup.ChatRestoreManager.resumeIfPending(this)
            } catch (e: Exception) {
                MemoryLog.log(this, "ChatRestore", "error", "Chat-restore recovery at startup failed: ${e.message}")
            }
            try {
                // Durable generated-image catalog maintenance is resumable and
                // deliberately stays on this worker: backfill authoritative
                // histories before reconciling only journal-proven interrupted
                // registrations. Runs AFTER the restore resume above so a chat
                // set replaced by a restore is rescanned from its new histories.
                // A Phase 10 generated-image replacement may have been
                // interrupted after file or catalog mutation. Roll it back
                // before backfill/reconciliation observes a mixed set. If the
                // rollback cannot finish, leave the journal intact and do not
                // mutate the catalog further; the next startup retries.
                if (GeneratedImagePortableRestoreManager.recoverPending(this)) {
                    GeneratedImageCatalogMaintenance.run(this)
                }
            } catch (e: Exception) {
                MemoryLog.log(
                    this,
                    "GeneratedImageCatalog",
                    "error",
                    "Generated-image catalog maintenance at startup failed: ${e.message}"
                )
            }
            try {
                // Settle a Companion & Roleplay restore interrupted by process
                // death or power loss (companion-roleplay-backup-plan.md §6.3
                // crash protection): roll it forward when its database
                // transaction committed, roll it back otherwise — BEFORE the
                // memory housekeeping below touches the store.
                org.teslasoft.assistant.preferences.backup.companion
                    .CompanionRoleplayRestoreManager.resumeIfPending(this)
            } catch (e: Exception) {
                MemoryLog.log(this, "CompanionRestore", "error", "Companion/roleplay restore recovery at startup failed: ${e.message}")
            }
            try {
                // Recover anything the FIRST Round-4 build wrote to legacy
                // outage.* files during a storage lock (that plaintext
                // redirection was rejected and removed July 12 2026 — LOCKED
                // now blocks — but data already in those files must still be
                // merged back). MUST run before RenameJournal.reconcile —
                // rename recovery derives authority from the live chat list,
                // and this pass may be the thing restoring chats (and
                // outage-era journal entries) into it. Idempotent, per-file;
                // anything still locked stays untouched for a later start.
                SecurePrefs.reconcileOutageAtStartup(this)
            } catch (e: Exception) {
                MemoryLog.log(this, "SecurePrefs", "error", "Storage-outage reconciliation at startup failed: ${e.message}")
            }
            try {
                // Phase 3: the outage pass above must restore authoritative
                // chat storage before a committed deletion journal is resumed.
                // Fail-safe retries retain bytes and keep the journal pending.
                ChatDeletionCoordinator.get(this).recover()
            } catch (_: Exception) {
                // No mutation follows a failed recovery attempt; the durable
                // journal is retried at the next startup/deletion request.
            }
            try {
                // Finish any chat rename whose memory re-point didn't complete
                // last session (process death or a SQLCipher failure between the
                // prefs pointer flip and MemoryStore.repointChat). Runs after
                // the outage merge above, and before the auto-export below and
                // before any future orphan pruning — so a renamed chat's
                // transcripts are re-pointed, not treated as abandoned. Guards
                // provisioning + the chat list internally; off the main thread
                // here.
                RenameJournal.reconcile(this)
            } catch (e: Exception) {
                MemoryLog.log(this, "RenameJournal", "error", "Rename reconciliation at startup failed: ${e.message}")
            }
            try {
                NewConversationCoordinator(this).recoverPendingCommits()
            } catch (_: Exception) {
                // The encrypted journal remains authoritative and retries later.
            }
            try {
                // Every step that can restore or add chats has now settled
                // (portable and chat recovery, the outage merge, and new chats'
                // first saves just above): resume a username fill left pending
                // by a restore, a lock or a full store. Not while a chat
                // recovery is still unfinished, or it would fill histories
                // about to be replaced.
                if (!org.teslasoft.assistant.preferences.backup.ChatRestoreManager.hasPendingRecovery(this)) {
                    DefaultUsernameFill.onStartupSettled(this)
                }
            } catch (_: Exception) { }
            val foldersReady = try {
                ChatNavigationRepository.get(this).migrateSchema() is ChatNavigationResult.Success<*>
            } catch (_: Exception) {
                // Folder metadata remains untouched and unavailable on failure.
                false
            }
            if (!ChatMigrationStartup.afterFolders(this, foldersReady)) return@Thread
            // Search is derived and disposable. This idempotent call resumes a
            // first-use or policy/locale rebuild after source restore/recovery.
            ChatSearchIndexManager.get(this).ensureReady()
            // The conversation index catches up in the background while Index Conversations is on.
            org.teslasoft.assistant.conversation.index.ConversationIndexHooks.appStarted(this)
            try {
                // Summarizer operations the previous session left unfinished are reported once.
                org.teslasoft.assistant.util.summarizer.SummarizerInterruptionReport.reportAtStartup(this)
            } catch (_: Exception) { }
            try {
                // Crash-triggered integrity checking (Build Phase 1 gate,
                // Build Phase 3 response). The whole-database PRAGMA
                // integrity_check reads every page and grows with the store,
                // so it runs ONLY after an abnormal previous exit (a write
                // could have been interrupted) or when a check/repair is
                // explicitly pending. When it fires it now covers ALL THREE
                // databases, and a CONFIRMED-damaged store is handled by the
                // Build Phase 3 flow — degraded flag, quarantine, automatic
                // staged repair attempt, and a queued dialog the next
                // foreground screen delivers (A1 problem / Database Repaired).
                // The old vanishing Toast (design doc F3) is gone.
                val shouldCheck = StartupHealth.shouldRunIntegrityCheck(
                    Logger.wasPreviousExitAbnormal(this),
                    StartupHealth.isIntegrityCheckPending(this)
                )
                if (shouldCheck) StartupDatabaseCheck.run(this)
            } catch (e: Exception) {
                MemoryLog.log(this, "MemoryStore", "error", "Startup database check failed: ${e.message}")
            }
            try {
                // Ordinary memory housekeeping — only for a provisioned store
                // that is not disabled pending repair (a degraded store's
                // getInstance would refuse anyway; checking first keeps the
                // log clean and the intent obvious).
                if (MemoryStore.isProvisioned(this) &&
                    !DatabaseHealthState.isDegraded(this, BackupType.MEMORY)) {
                    MemoryStore.getInstance(this)
                    // Stage 6A: the transcript-store migration runs first
                    // (it moves earlier scan progress onto message UUIDs),
                    // then analysis-run recovery: a scan the process died in
                    // keeps its progress and resumes after the next chat
                    // reply (Archivist.reconcileAtStartup logs what it found).
                    org.teslasoft.assistant.preferences.memory.archivist.Archivist
                        .reconcileAtStartup(this)
                    // A paused scan's notification comes back when the app
                    // opens again, after a restart too (owner decision,
                    // Stage 6A question 4).
                    org.teslasoft.assistant.service.MemoryAnalysisForegroundService
                        .restoreSuspendedNotification(this)
                    // The legacy automatic memory export no longer runs here:
                    // automatic backups (memories included) are made only by
                    // Automatic Recovery Backups, below, which never hold the
                    // whole backup in memory.
                }
            } catch (e: Exception) {
                MemoryLog.log(this, "MemoryStore", "error", "Memory store startup housekeeping failed: ${e.message}")
            }
            try {
                // Schedule only. Opening the app must never start a snapshot
                // or acquire the chat-list lock to catch up an overdue backup.
                AutoBackupScheduling.sync(this)
                AutoBackupScheduling.queueOverdue(this)
            } catch (e: Exception) {
                MemoryLog.log(this, "AutoBackup", "error", "Automatic backup startup pass failed: ${e.message}")
            }
        }.start()

        CaocConfig.Builder.create()
            .backgroundMode(CaocConfig.BACKGROUND_MODE_SHOW_CUSTOM)
            .enabled(true)
            .showErrorDetails(true)
            .showRestartButton(false)
            .logErrorOnRestart(true)
            .trackActivities(true)
            .minTimeBetweenCrashesMs(3000)
            .errorDrawable(R.mipmap.ic_launcher_round)
            .restartActivity(null)
            .errorActivity(org.teslasoft.core.CrashHandlerActivity::class.java)
            .eventListener(null)
            .customCrashDataCollector(null)
            .apply()

        // Keep one newest reading for a memory-kill report. Visible heartbeat
        // entries stop five minutes after chat use, even if the process survives.
        try {
            val t = HandlerThread("mem-sampler").apply { start() }
            memSampleThread = t
            memSampleHandler = Handler(t.looper).also {
                it.postDelayed(memSampleRunnable, MEM_SAMPLE_INTERVAL_MS)
            }
        } catch (_: Throwable) { /* never let diagnostics setup crash startup */ }
    }

    /**
     * Android asking the app to release memory is a strong leak/pressure signal,
     * so record it (with a full footprint) to the Performance Log when Memory
     * usage logging is on. A [TRIM_MEMORY_COMPLETE] while foregrounded, or trims
     * arriving ever more frequently, is exactly the kind of thing a RAM problem
     * shows up as. Best-effort and gated; silent when the toggle is off.
     */
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        recordMemoryPressure("onTrimMemory ${trimLevelName(level)}")
        org.teslasoft.assistant.conversation.voice.VoiceMemoryRelief.trimmed(level, trimLevelName(level))
    }

    @Suppress("DEPRECATION")
    override fun onLowMemory() {
        super.onLowMemory()
        recordMemoryPressure("onLowMemory")
    }

    /** A long decode can end in a process kill before its performance line is written.
     * Sample once after native allocation, without holding audio or blocking inference. */
    internal fun scheduleWhisperSample(tracker: WhisperMemoryWork, work: WhisperMemoryWork.Decode) {
        try {
            memSampleHandler?.postDelayed({
                try {
                    if (!tracker.isCurrent(work)) return@postDelayed
                    val sample = "activity=whisper:decode | ${MemoryDiagnostics.snapshotFull(this)} | " +
                        org.teslasoft.assistant.util.ResourceDiagnostics.fields()
                    if (tracker.isCurrent(work)) Logger.saveMemoryCheckpointAsync(this, sample)
                } catch (_: Throwable) { /* best effort, like the regular sampler */ }
            }, 2_000L)
        } catch (_: Throwable) { /* a stopped sampler must not affect transcription */ }
    }

    private fun recordMemoryPressure(event: String) {
        // Reuse the existing sampler thread. A memory-pressure callback must
        // not add expensive footprint reads or encrypted writes to the UI thread.
        memSampleHandler?.post {
            try {
                val sample = "$event | ${MemoryDiagnostics.snapshotFull(this)} | " +
                    org.teslasoft.assistant.util.ResourceDiagnostics.fields()
                Logger.saveMemoryCheckpointAsync(this, sample, "MemTrim", "warning")
            } catch (_: Throwable) { }
        }
    }

    @Suppress("DEPRECATION")
    private fun trimLevelName(level: Int): String = when (level) {
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> "RUNNING_MODERATE"
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> "RUNNING_LOW"
        ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> "RUNNING_CRITICAL"
        ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> "UI_HIDDEN"
        ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> "BACKGROUND"
        ComponentCallbacks2.TRIM_MEMORY_MODERATE -> "MODERATE"
        ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> "COMPLETE"
        else -> "level=$level"
    }

    private fun isDarkThemeEnabled(): Boolean {
        return when (resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) {
            Configuration.UI_MODE_NIGHT_YES -> true
            Configuration.UI_MODE_NIGHT_NO -> false
            Configuration.UI_MODE_NIGHT_UNDEFINED -> false
            else -> false
        }
    }

    private companion object {
        // Memory heartbeat cadence. 60s is frequent enough to draw a growth
        // curve over a long session without flooding the Performance Log.
        private const val MEM_SAMPLE_INTERVAL_MS = 60_000L
    }
}
