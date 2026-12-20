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

package org.teslasoft.assistant.preferences.backup

import android.content.Context
import android.net.Uri
import java.util.concurrent.atomic.AtomicBoolean
import org.teslasoft.assistant.preferences.memory.MemoryLog

/**
 * The Android-side orchestrator for Automatic Backups (owner ruling, July 23
 * 2026). Every trigger — the WorkManager job ([AutoBackupWorker]) and the
 * opportunistic app-open check ([org.teslasoft.assistant.app.MainApplication]) —
 * funnels through here, and every yes/no comes from the pure
 * [AutoBackupScheduler] so the reliability rules are the unit-tested ones.
 *
 * What it guarantees, per the requirements:
 *  - disabled by default, only runs when enabled;
 *  - a valid, still-writable destination is required (a lost SAF grant BLOCKS
 *    future runs and is recorded honestly — never a silent fallback anywhere);
 *  - the app decides when a backup is due, at most one per due window
 *    (duplicate-safe via the schedule anchor + an in-process running latch);
 *  - it produces the SAME verified recovery backup as the manual engine, into
 *    the AUTOMATIC folder, with rotation OFF — automatic backups never delete
 *    an older copy yet;
 *  - it records last attempt / last success / last failure / next due time;
 *  - it never restores, never touches the live databases, never weakens
 *    encryption or verification, and never surfaces a raw URI or exception text
 *    (only a failure class name to the local Memory log).
 *
 * Runs OFF the main thread by contract (its callers are a WorkManager worker
 * thread and the startup housekeeping thread) — it must never be called on the
 * UI thread, because it opens SQLCipher and does SAF IO.
 */
object AutoBackupController {

    /** Process-wide single-run latch: two triggers that fire before the first
     *  records success still cannot overlap (the second sees ALREADY_RUNNING). */
    private val running = AtomicBoolean(false)

    /** The result of a trigger, for logging/UI. Not persisted. */
    enum class Outcome {
        DISABLED,
        NO_DESTINATION,
        /** The destination's SAF grant is gone. Automatic backups are PAUSED —
         *  never retried automatically (retrying immediately would just hit the
         *  same wall) — until the user repairs the destination. */
        PERMISSION_LOST,
        NOT_DUE,
        ALREADY_RUNNING,
        /** Due, but a memory scan is running: a backup taken while the scan
         *  writes can never be consistent, so it waits (owner ruling, Nov 18
         *  2026). Not an attempt and not a failure; the analysis service
         *  starts it when the scan ends. */
        WAITING_FOR_MEMORY_SCAN,
        WAITING_AFTER_INTERRUPTION,
        WAITING_FOR_IDLE,
        /** Ran and the whole pass was genuinely clean: every type either backed
         *  up or had nothing to back up. The ONLY outcome that advances the
         *  schedule. */
        COMPLETED,
        /** Ran, but at least one type failed for a retryable reason (SOURCE,
         *  DESTINATION_WRITE, or VERIFY — see [AutoBackupScheduler
         *  .isRetryableFailure]), or the pass itself threw unexpectedly. The
         *  schedule does NOT advance — this was NOT treated as a success — and
         *  the caller (the Worker) should attempt a bounded WorkManager
         *  backoff-retry. */
        RETRYABLE_FAILURE
    }

    // The screen can be off and Whisper idle while a reply is generated or
    // spoken. The next recording still belongs to this hands-free session.
    internal fun deferAutomaticBackup(whisperActive: Boolean, handsFree: Boolean, interactive: Boolean) =
        whisperActive || handsFree || interactive

    private fun busy(context: Context) = deferAutomaticBackup(
        org.teslasoft.assistant.stt.WhisperActivity.shared.whisperActive,
        org.teslasoft.assistant.service.HandsFreeService.isRunning,
        context.getSystemService(android.os.PowerManager::class.java)?.isInteractive == true
    )

    private fun memoryScanRunning(): Boolean =
        org.teslasoft.assistant.service.MemoryAnalysisForegroundService.state.value is
            org.teslasoft.assistant.service.MemoryAnalysisState.Running

    /** Scheduled / app-open trigger: run only if actually due. */
    fun runIfDue(context: Context): Outcome = run(context, requireDue = true)

    /** Manual "Retry / Back up now" trigger from the failure dialog: run
     *  regardless of the due window, but still honour every other gate. */
    fun runNow(context: Context): Outcome = run(context, requireDue = false)

    private fun run(context: Context, requireDue: Boolean): Outcome {
        val appContext = context.applicationContext
        val enabled = RecoveryBackupState.isEnabled(appContext)
        val uriStr = RecoveryBackupState.getAutoFolderUri(appContext)
        val hasDestination = uriStr != null
        // Older installations may still have a previously queued unconstrained
        // worker. Recheck before probing a potentially slow document provider.
        if (requireDue && enabled && hasDestination && busy(appContext)) {
            AutoBackupScheduling.afterVoice(appContext)
            return Outcome.WAITING_FOR_IDLE
        }
        val accessible = hasDestination && folderAccessible(appContext, uriStr!!)
        val frequency = RecoveryBackupState.getAutoFrequency(appContext)
        val lastSuccess = RecoveryBackupState.getAutoLastSuccess(appContext)
        val now = System.currentTimeMillis()

        val decision = AutoBackupScheduler.plan(
            enabled = enabled,
            hasDestination = hasDestination,
            destinationAccessible = accessible,
            alreadyRunning = running.get(),
            lastSuccessMillis = lastSuccess,
            nowMillis = now,
            frequency = frequency,
            requireDue = requireDue
        )

        when (decision) {
            AutoBackupScheduler.Decision.SKIP_DISABLED -> return Outcome.DISABLED
            AutoBackupScheduler.Decision.SKIP_NO_DESTINATION -> return Outcome.NO_DESTINATION
            AutoBackupScheduler.Decision.SKIP_PERMISSION_LOST -> {
                // The grant is already gone before we even try to write anything
                // — this IS a genuine attempt (the system found it due/forced and
                // enabled, and was blocked), so lastAttempt stamps like any other
                // attempt. lastSuccess is never touched: a lost destination is
                // never treated as a success, and the next natural trigger
                // re-checks rather than the worker looping a backoff-retry here
                // (see AutoBackupWorker — permission loss is not retried).
                RecoveryBackupState.recordAutoAttempt(appContext, now)
                RecoveryBackupState.recordAutoFailure(appContext, AutoBackupFailureReason.DESTINATION_PERMISSION)
                return Outcome.PERMISSION_LOST
            }
            AutoBackupScheduler.Decision.SKIP_ALREADY_RUNNING -> return Outcome.ALREADY_RUNNING
            AutoBackupScheduler.Decision.SKIP_NOT_DUE -> return Outcome.NOT_DUE
            AutoBackupScheduler.Decision.RUN -> { /* fall through */ }
        }

        // An automatic backup waits for a running memory scan; the user's own
        // Retry / Back up now is never held back.
        if (requireDue && memoryScanRunning()) return Outcome.WAITING_FOR_MEMORY_SCAN

        // Claim the single-run latch. A lost race here means another thread is
        // already running the pass — never start a second. This CAS is the real
        // duplicate-prevention gate: even if two threads both observed
        // `alreadyRunning == false` in plan() above, only one wins the CAS here
        // and actually calls the backup engine.
        if (!running.compareAndSet(false, true)) return Outcome.ALREADY_RUNNING
        try {
            if (requireDue) {
                // A different trigger could have completed between plan and the CAS.
                if (!AutoBackupScheduler.isDue(RecoveryBackupState.getAutoLastSuccess(appContext),
                        System.currentTimeMillis(), frequency)) return Outcome.NOT_DUE
                val unfinished = RecoveryBackupState.unfinishedSince(appContext)
                val delay = AutoBackupScheduler.restartDelayMillis(unfinished, System.currentTimeMillis())
                if (delay > 0 && AutoBackupScheduling.resumeInterrupted(appContext, unfinished, delay)) {
                    return Outcome.WAITING_AFTER_INTERRUPTION
                }
            }
            // Never preempt a recording or hold a database lock waiting for voice.
            // A delayed worker checks the ordinary due conditions again.
            if (requireDue && busy(appContext)) {
                AutoBackupScheduling.afterVoice(appContext)
                return Outcome.WAITING_FOR_IDLE
            }
            return performBackup(appContext, uriStr!!, System.currentTimeMillis())
        } finally {
            running.set(false)
        }
    }

    private fun performBackup(appContext: Context, uriStr: String, now: Long): Outcome {
        AutoBackupNotification.show(appContext)
        try {
            // lastAttempt stamps for EVERY genuine attempt, before the outcome is
            // known — never conditioned on success.
            RecoveryBackupState.recordAutoAttempt(appContext, now)

            // One complete portable package, using the same Protected /
            // Unencrypted choice as the manual Recovery flow. The retired raw
            // per-database writer is intentionally unreachable from automatic
            // backup: every new automatic file must survive a new device or
            // reinstall. Existing files are left untouched and rotation stays
            // disabled.
            when (val result = AutomaticPortableBackupWriter.create(
                appContext,
                Uri.parse(uriStr),
                RecoveryBackupState.getLastRecoveryProtected(appContext)
            )) {
                is AutomaticPortableBackupWriter.Result.Success -> {
                    for (type in BackupType.displayOrder) {
                        if (type in result.includedTypes) {
                            RecoveryBackupState.recordSuccess(appContext, type, now)
                        } else {
                            RecoveryBackupState.recordNothingToBackUp(appContext, type, now)
                        }
                    }
                    RecoveryBackupState.recordAutoSuccess(
                        appContext, now, result.sizeBytes, result.missingReferences
                    )
                    return Outcome.COMPLETED
                }
                AutomaticPortableBackupWriter.Result.NothingToBackUp -> {
                    for (type in BackupType.displayOrder) {
                        RecoveryBackupState.recordNothingToBackUp(appContext, type, now)
                    }
                    RecoveryBackupState.recordAutoSuccess(appContext, now, 0L)
                    return Outcome.COMPLETED
                }
                is AutomaticPortableBackupWriter.Result.Failed -> {
                    for (type in BackupType.displayOrder) {
                        RecoveryBackupState.recordFailure(appContext, type, now, result.category)
                    }
                    val results = BackupType.displayOrder.map { type ->
                        RecoveryBackupManager.TypeResult(
                            type = type,
                            success = false,
                            category = result.category,
                            insufficientStorage = result.insufficientStorage
                        )
                    }
                    val permissionFailed =
                        result.category == BackupFailureCategory.DESTINATION_PERMISSION
                // NEVER recorded as success: a failed (or permission-blocked)
                // attempt must not be treated as though the scheduled backup
                // succeeded. lastSuccess is left untouched, so the next-due
                // calculation keeps anchoring on the last real success. The
                // DISPLAY reason (permission / write / out-of-space / source /
                // verify) is derived by the pure AutoBackupScheduler
                // .autoFailureReason and drives the status line's message.
                val reason = AutoBackupScheduler.autoFailureReason(results)
                    ?: AutoBackupFailureReason.UNEXPECTED
                RecoveryBackupState.recordAutoFailure(appContext, reason)
                    return if (permissionFailed) {
                        MemoryLog.log(appContext, "AutoBackup", "warning",
                            "Automatic backup could not reach its folder; blocked until the destination is repaired.")
                        Outcome.PERMISSION_LOST
                    } else {
                        MemoryLog.log(appContext, "AutoBackup", "warning",
                            "Automatic backup completed with one or more per-type failures (recorded per type): ${reason.name}.")
                        Outcome.RETRYABLE_FAILURE
                    }
                }
            }
        } catch (e: Exception) {
            // The manager never throws, but stay defensive: never silently
            // record success on an unexpected exception. This is the ONLY path
            // that records UNEXPECTED (an unclassified internal error) — the
            // user sees "an unexpected internal error occurred", and the local
            // diagnostic log records the operation stage, exception CLASS and
            // exception MESSAGE (owner ruling, July 23 2026 — richer than the
            // usual class-name-only line specifically so a rare unexpected
            // failure is diagnosable; local Memory log only, never a raw stack
            // trace to the user and never telemetry). Treated as retryable.
            RecoveryBackupState.recordAutoFailure(appContext, AutoBackupFailureReason.UNEXPECTED)
            try {
                MemoryLog.log(appContext, "AutoBackup", "error",
                    "Automatic backup pass failed unexpectedly (stage=pass, ${e.javaClass.name}): ${e.message}")
            } catch (_: Exception) { }
            return Outcome.RETRYABLE_FAILURE
        } finally {
            AutoBackupNotification.hide(appContext)
        }
    }

    /**
     * True while an automatic pass is actively running (the single-run latch
     * is held). The Memory Backup & Restore screen reads this to show the
     * "Creating automatic backup…" spinner state in place of the normal
     * status lines instead of a stale success/failure display.
     */
    fun isRunning(): Boolean = running.get()

    /**
     * True while the persisted SAF grant for [uriStr] is still held with BOTH
     * read and write. When it is gone the folder moved / was deleted / the grant
     * was revoked, and the automatic system must block rather than fall back.
     * Best-effort: any error reading the permission list reads as "not
     * accessible" (the safe, honest direction).
     */
    fun folderAccessible(context: Context, uriStr: String): Boolean = try {
        val uri = Uri.parse(uriStr)
        context.applicationContext.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission && it.isWritePermission
        }
    } catch (_: Exception) {
        false
    }
}
