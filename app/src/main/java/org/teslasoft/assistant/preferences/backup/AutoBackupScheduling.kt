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
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Enqueues / cancels the single periodic WorkManager job that drives Automatic
 * Backups (owner ruling, July 23 2026). Everything goes through ONE unique work
 * name so a duplicate job can never be scheduled — [WorkManager
 * .enqueueUniquePeriodicWork] with [ExistingPeriodicWorkPolicy.UPDATE] keeps a
 * single job whose period tracks the chosen frequency.
 *
 * The job period is the frequency's interval, floored at WorkManager's 15-minute
 * minimum (all four frequencies exceed it, so the floor is only a safety net).
 * The period is a MINIMUM spacing the OS may defer, not an exact-timing promise;
 * the worker's own due gate ([AutoBackupController]) makes an early or late fire
 * harmless, and startup queues overdue work for idle time.
 *
 * All calls are best-effort: if WorkManager is unavailable for any reason,
 * failing to schedule must never crash the app — the later launches reconcile the schedule.
 */
object AutoBackupScheduling {

    /** The one unique work name — the whole point is that only ONE job exists. */
    const val UNIQUE_WORK = "auto_recovery_backup"

    /**
     * Reconcile the scheduled job with the current settings: enqueue (or update)
     * the unique periodic job when Automatic Backups are enabled AND a
     * destination folder is chosen; cancel it otherwise. Idempotent — safe to
     * call from the UI on every relevant change and from startup.
     */
    fun sync(context: Context) {
        try {
            val enabled = RecoveryBackupState.isEnabled(context)
            val hasDestination = RecoveryBackupState.getAutoFolderUri(context) != null
            if (enabled && hasDestination) {
                enqueue(context, RecoveryBackupState.getAutoFrequency(context))
            } else {
                cancel(context)
            }
        } catch (_: Throwable) { /* scheduling is best-effort; later launches reconcile the schedule */ }
    }

    // WorkManager disallows explicit backoff on device-idle jobs. Leave
    // backoff to the scheduler and keep the worker's bounded retry policy.
    private fun idle() = Constraints.Builder().setRequiresDeviceIdle(true).build()

    fun queueOverdue(context: Context) {
        if (!RecoveryBackupState.isEnabled(context) || RecoveryBackupState.getAutoFolderUri(context) == null) return
        if (!AutoBackupScheduler.isDue(RecoveryBackupState.getAutoLastSuccess(context),
                System.currentTimeMillis(), RecoveryBackupState.getAutoFrequency(context))) return
        val request = androidx.work.OneTimeWorkRequestBuilder<AutoBackupWorker>()
            .setConstraints(idle())
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            "auto_recovery_idle_catchup", androidx.work.ExistingWorkPolicy.KEEP, request
        )
    }

    private fun enqueue(context: Context, frequency: BackupFrequency) {
        val floorMinutes = PERIODIC_MIN_MINUTES
        val requestedMinutes = AutoBackupScheduler.intervalMillis(frequency) / 60_000L
        val periodMinutes = maxOf(requestedMinutes, floorMinutes)
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(periodMinutes, TimeUnit.MINUTES)
            // Bounded backoff-retry for transient per-type failures
            // (AutoBackupController.Outcome.RETRYABLE_FAILURE — see
            // AutoBackupWorker/AutoBackupScheduler.isRetryableFailure). A lost
            // destination permission never reaches this path — the worker
            // returns Result.failure() for that outcome, which WorkManager does
            // not back off and retry.
            .setConstraints(idle())
            .build()
        // UPDATE (not KEEP) so a frequency change re-periods the SAME unique job
        // instead of leaving the old cadence in place; uniqueness still holds.
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(UNIQUE_WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** One-time follow-up for an automatic backup that came due while a
     *  memory scan was running: it runs the ordinary due check once the scan
     *  has ended. A no-op when nothing is due by then. */
    fun runAfterMemoryScan(context: Context) {
        try {
            if (!RecoveryBackupState.isEnabled(context) ||
                RecoveryBackupState.getAutoFolderUri(context) == null
            ) return
            val request = androidx.work.OneTimeWorkRequestBuilder<AutoBackupWorker>()
                .setConstraints(idle())
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                AFTER_MEMORY_SCAN_WORK, androidx.work.ExistingWorkPolicy.REPLACE, request
            )
        } catch (_: Throwable) { /* best-effort; the periodic job still runs */ }
    }

    /** Persist a single catch-up even if the user closes the app again.
     * The worker goes through the usual due, permission and scan checks. */
    internal fun resumeInterrupted(context: Context, unfinishedSince: Long, delayMillis: Long): Boolean = try {
        val request = androidx.work.OneTimeWorkRequestBuilder<AutoBackupWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setConstraints(idle())
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            AutoBackupScheduler.interruptedWorkName(unfinishedSince), androidx.work.ExistingWorkPolicy.KEEP, request
        ).result.get(10, TimeUnit.SECONDS)
        true
    } catch (_: Exception) {
        false // Scheduling failed. Allow the original background trigger to proceed.
    }

    internal fun afterVoice(context: Context) {
        val request = androidx.work.OneTimeWorkRequestBuilder<AutoBackupWorker>()
            .setConstraints(idle())
            .setInitialDelay(1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            "auto_recovery_after_voice", androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE, request
        )
    }

    private const val AFTER_MEMORY_SCAN_WORK = "auto_recovery_backup_after_memory_scan"

    private fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK)
    }

    /** WorkManager's floor for a periodic interval, in minutes. */
    private const val PERIODIC_MIN_MINUTES = 15L
}
