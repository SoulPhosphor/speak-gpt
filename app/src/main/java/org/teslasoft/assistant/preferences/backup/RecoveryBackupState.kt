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
import androidx.core.content.edit

/**
 * The recovery-backup controller's state (Build Phase 1 item 3 / Build Phase 2
 * item 1). Lives OUTSIDE all three protected databases, in the raw,
 * UNENCRYPTED `storage_health` prefs file — the same plaintext journal Round 4
 * and [org.teslasoft.assistant.preferences.StartupHealth] use — precisely so a
 * damaged or key-locked database can never disable backup attempts or status
 * tracking for the others. This deliberately does NOT repeat the current
 * combined-export dependency, where the enabled flag and last-export timestamp
 * live inside `companion_memory.db` (META_AUTO_EXPORT_ENABLED /
 * META_LAST_AUTO_EXPORT_AT).
 *
 * Contents are metadata only: an enabled flag, the TWO user-chosen backup-folder
 * tree URIs (the manual Create Backup location and the Automatic Backups
 * location are kept SEPARATE — owner ruling, July 21 2026 — and never
 * combined), and per-type last-attempt / last-success / consecutive-failure /
 * last-failure-category. Never chat content, prompts, or keys. Keys are
 * namespaced with a `backup.` prefix so they cannot collide with
 * StartupHealth's `startup.`, ChatStorageHealth's `lock.`/`readfail.`/
 * `snapshot.`, or SnapshotRegistry's `registry.` entries in the shared file.
 *
 * All accessors are best-effort (exceptions swallowed) so the raw prefs file
 * being briefly unavailable never crashes a backup pass; the pure [isBackupDue]
 * decision is unit-tested.
 */
object RecoveryBackupState {

    private const val FILE = "storage_health"

    /** Default throttle: at most one successful backup per type per 24 h
     *  (Build Phase 2 item 2 — checked at app start / cheap foreground return,
     *  NOT guaranteed background scheduling). */
    const val THROTTLE_MILLIS: Long = 24L * 60L * 60L * 1000L

    private const val KEY_ENABLED = "backup.enabled"

    // Two separate destinations — never combined (owner ruling, July 21 2026).
    private const val KEY_MANUAL_FOLDER_URI = "backup.manual_folder_uri"
    private const val KEY_AUTO_FOLDER_URI = "backup.auto_folder_uri"

    // Human-readable folder labels, resolved and persisted at pick time (owner
    // correction, July 22 2026): the URI is for ACCESS, the label is for
    // DISPLAY, and the two are stored separately so the screen can never fall
    // back to showing a raw URI or tree document id after a restart.
    private const val KEY_MANUAL_FOLDER_LABEL = "backup.manual_folder_label"
    private const val KEY_AUTO_FOLDER_LABEL = "backup.auto_folder_label"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun lastSuccessKey(type: BackupType) = "backup.${type.key}.last_success"
    private fun lastAttemptKey(type: BackupType) = "backup.${type.key}.last_attempt"
    private fun consecFailuresKey(type: BackupType) = "backup.${type.key}.consec_failures"
    private fun lastCategoryKey(type: BackupType) = "backup.${type.key}.last_category"
    private fun nothingToBackUpKey(type: BackupType) = "backup.${type.key}.nothing"

    // ----- enabled -----------------------------------------------------------

    fun isEnabled(context: Context): Boolean =
        try { prefs(context).getBoolean(KEY_ENABLED, false) } catch (_: Exception) { false }

    fun setEnabled(context: Context, enabled: Boolean) {
        try { prefs(context).edit(commit = true) { putBoolean(KEY_ENABLED, enabled) } } catch (_: Exception) { }
    }

    // ----- destination folders (SAF tree URIs) -------------------------------
    // The manual "Create Backup" location and the "Automatic Backups" location
    // are kept SEPARATE and must never be combined (owner ruling, July 21 2026).

    /** The persisted MANUAL (Create Backup) folder tree URI, or null when the
     *  user has not chosen one yet. */
    fun getManualFolderUri(context: Context): String? =
        try { prefs(context).getString(KEY_MANUAL_FOLDER_URI, null) } catch (_: Exception) { null }

    fun setManualFolderUri(context: Context, uri: String?) {
        try {
            prefs(context).edit(commit = true) {
                if (uri.isNullOrEmpty()) remove(KEY_MANUAL_FOLDER_URI) else putString(KEY_MANUAL_FOLDER_URI, uri)
            }
        } catch (_: Exception) { }
    }

    /** The persisted AUTOMATIC-backup folder tree URI, or null when the user has
     *  not chosen one yet. */
    fun getAutoFolderUri(context: Context): String? =
        try { prefs(context).getString(KEY_AUTO_FOLDER_URI, null) } catch (_: Exception) { null }

    fun setAutoFolderUri(context: Context, uri: String?) {
        try {
            prefs(context).edit(commit = true) {
                if (uri.isNullOrEmpty()) remove(KEY_AUTO_FOLDER_URI) else putString(KEY_AUTO_FOLDER_URI, uri)
            }
        } catch (_: Exception) { }
    }

    /** The persisted display label of the manual backup folder, or null when
     *  none could be resolved at pick time (the UI shows a generic phrase —
     *  never the URI). */
    fun getManualFolderLabel(context: Context): String? =
        try { prefs(context).getString(KEY_MANUAL_FOLDER_LABEL, null) } catch (_: Exception) { null }

    fun setManualFolderLabel(context: Context, label: String?) {
        try {
            prefs(context).edit(commit = true) {
                if (label.isNullOrBlank()) remove(KEY_MANUAL_FOLDER_LABEL) else putString(KEY_MANUAL_FOLDER_LABEL, label)
            }
        } catch (_: Exception) { }
    }

    /** The persisted display label of the automatic backup folder — same
     *  contract as [getManualFolderLabel]. */
    fun getAutoFolderLabel(context: Context): String? =
        try { prefs(context).getString(KEY_AUTO_FOLDER_LABEL, null) } catch (_: Exception) { null }

    fun setAutoFolderLabel(context: Context, label: String?) {
        try {
            prefs(context).edit(commit = true) {
                if (label.isNullOrBlank()) remove(KEY_AUTO_FOLDER_LABEL) else putString(KEY_AUTO_FOLDER_LABEL, label)
            }
        } catch (_: Exception) { }
    }

    // ----- last-selected dropdown options (owner ruling, July 22 2026) -------
    // Widget.App.Dropdown.* fields remember the last option the user picked,
    // the same way the destination folders remember their label - so the
    // Memory Backup & Restore screen never resets a choice back to a default
    // just because the user left and came back.

    private const val KEY_LAST_RECOVERY_PROTECTED = "backup.last_recovery_protected"

    /** The last-selected Recovery Type on the Recovery Backup dropdown: true =
     *  Protected Recovery, false = Recovery Without Encryption. Defaults to
     *  Protected (the encouraged, safer choice) until the user has picked at
     *  least once. */
    fun getLastRecoveryProtected(context: Context): Boolean =
        try { prefs(context).getBoolean(KEY_LAST_RECOVERY_PROTECTED, true) } catch (_: Exception) { true }

    fun setLastRecoveryProtected(context: Context, protected: Boolean) {
        try {
            prefs(context).edit(commit = true) { putBoolean(KEY_LAST_RECOVERY_PROTECTED, protected) }
        } catch (_: Exception) { }
    }

    private const val KEY_AUTO_FREQUENCY = "backup.auto_frequency"

    /** The last-selected Backup Frequency on the Automatic Backups dropdown.
     *  Defaults to [BackupFrequency.DAILY] (the first option) until the user
     *  has picked at least once, or when the stored value is unrecognized. */
    fun getAutoFrequency(context: Context): BackupFrequency =
        try {
            BackupFrequency.fromKey(prefs(context).getString(KEY_AUTO_FREQUENCY, null)) ?: BackupFrequency.DAILY
        } catch (_: Exception) {
            BackupFrequency.DAILY
        }

    fun setAutoFrequency(context: Context, frequency: BackupFrequency) {
        try {
            prefs(context).edit(commit = true) { putString(KEY_AUTO_FREQUENCY, frequency.key) }
        } catch (_: Exception) { }
    }

    // ----- automatic-set run tracking (owner ruling, July 23 2026) -----------
    // The four artifacts each record their own last-attempt/success/failure
    // above; these track the AUTOMATIC PASS as a whole, so the scheduler has a
    // single anchor that manual per-type runs can't move and the screen can
    // show "last automatic backup" / "next due" honestly. Time is fixed epoch
    // millis; the failure category is the auto pass's own (chiefly
    // DESTINATION_PERMISSION, which BLOCKS future runs until the folder is
    // repaired). Everything is metadata — never chat content.

    private const val KEY_UNFINISHED = "backup.auto.unfinished_since"
    private const val KEY_AUTO_LAST_ATTEMPT = "backup.auto.last_attempt"
    private const val KEY_AUTO_LAST_SUCCESS = "backup.auto.last_success"
    // Stores an AutoBackupFailureReason.name (owner ruling, July 23 2026). The
    // key name is kept from when it stored a BackupFailureCategory — the four
    // shared value names are identical, so an older stored value still parses,
    // no migration needed.
    private const val KEY_AUTO_LAST_REASON = "backup.auto.last_category"
    private const val KEY_AUTO_LAST_SUCCESS_SIZE = "backup.auto.last_success_size"
    private const val KEY_AUTO_LAST_SUCCESS_MISSING_REFERENCES = "backup.auto.last_success_missing_references"

    /** When the last automatic pass was ATTEMPTED — every genuine attempt
     *  stamps this, success or failure alike — or 0 if never. There is
     *  deliberately no separate "next due" field: the due calculation
     *  ([AutoBackupScheduler.nextDueMillis]) is always derived fresh from
     *  [getAutoLastSuccess], never cached, so a failed attempt can never
     *  masquerade as having advanced the schedule. */
    fun getAutoLastAttempt(context: Context): Long =
        try { prefs(context).getLong(KEY_AUTO_LAST_ATTEMPT, 0L) } catch (_: Exception) { 0L }

    /** When the last automatic pass genuinely SUCCEEDED (every artifact backed
     *  up cleanly or had nothing to back up), or 0 if never — the scheduler's
     *  SOLE due anchor. A failed or partially-failed pass must never move this:
     *  the normal backup frequency is calculated from the last real success,
     *  not merely the last attempt. */
    /** The last successful automatic backup completed without some generated
     *  images that chats point to (they were already missing). */
    fun getAutoLastSuccessMissingReferences(context: Context): Boolean =
        try { prefs(context).getBoolean(KEY_AUTO_LAST_SUCCESS_MISSING_REFERENCES, false) } catch (_: Exception) { false }

    fun getAutoLastSuccess(context: Context): Long =
        try { prefs(context).getLong(KEY_AUTO_LAST_SUCCESS, 0L) } catch (_: Exception) { 0L }

    /** The DISPLAY reason the last automatic pass failed (the value the status
     *  line shows a message for), or null when the last pass succeeded
     *  (cleared on success) or was never run. */
    fun getAutoLastFailureReason(context: Context): AutoBackupFailureReason? =
        try { AutoBackupFailureReason.fromKey(prefs(context).getString(KEY_AUTO_LAST_REASON, null)) } catch (_: Exception) { null }

    /** The total verified size, in bytes, of the last SUCCESSFUL automatic
     *  pass's destination files — summed across every artifact that pass
     *  actually wrote (see [AutoBackupController]) — or null when unavailable
     *  (never recorded, or that pass's size could not be reliably determined;
     *  never an estimate). Stamped ONLY alongside [getAutoLastSuccess] in
     *  [recordAutoSuccess], so it always describes the SAME pass as the
     *  success timestamp next to it, and is NEVER touched by
     *  [recordAutoFailure] — a failed backup must not replace the previous
     *  successful file size. Survives leaving and reopening the screen (plain
     *  persisted state, same as every other field here). */
    fun getAutoLastSuccessSizeBytes(context: Context): Long? =
        try {
            val stored = prefs(context).getLong(KEY_AUTO_LAST_SUCCESS_SIZE, -1L)
            if (stored < 0L) null else stored
        } catch (_: Exception) { null }

    /** Stamp the start of an automatic pass. Called for EVERY genuine attempt —
     *  including one blocked immediately by a lost destination permission —
     *  but never for a trigger that did nothing (disabled, no destination
     *  configured, not yet due, or a run already in flight). */
    fun recordAutoAttempt(context: Context, atMillis: Long) {
        try {
            prefs(context).edit(commit = true) {
                putLong(KEY_AUTO_LAST_ATTEMPT, atMillis)
                putLong(KEY_UNFINISHED, atMillis)
            }
        } catch (_: Exception) { }
    }

    // Cleared atomically with either outcome. Only process interruption leaves it set.
    internal fun unfinishedSince(context: Context): Long = try {
        prefs(context).getLong(KEY_UNFINISHED, 0L)
    } catch (_: Exception) {
        0L
    }

    /** Record a successful automatic pass: stamp success, stamp its total
     *  verified size (or clear it when [totalSizeBytes] is null/negative —
     *  unavailable for THIS pass, never left showing a stale size from an
     *  older one), and clear the failure category. Callers must only invoke
     *  this when the pass was genuinely fully successful — never on a partial
     *  or failed pass (a failed attempt must not be treated as though the
     *  scheduled backup succeeded). */
    fun recordAutoSuccess(
        context: Context,
        atMillis: Long,
        totalSizeBytes: Long?,
        missingReferences: Boolean = false
    ) {
        try {
            prefs(context).edit(commit = true) {
                remove(KEY_UNFINISHED)
                putLong(KEY_AUTO_LAST_SUCCESS, atMillis)
                putBoolean(KEY_AUTO_LAST_SUCCESS_MISSING_REFERENCES, missingReferences)
                if (totalSizeBytes != null && totalSizeBytes >= 0L) {
                    putLong(KEY_AUTO_LAST_SUCCESS_SIZE, totalSizeBytes)
                } else {
                    remove(KEY_AUTO_LAST_SUCCESS_SIZE)
                }
                remove(KEY_AUTO_LAST_REASON)
            }
        } catch (_: Exception) { }
    }

    /** Record a failed (or permission-blocked) automatic pass: store the
     *  display REASON (never a bare "failed"). The last-success stamp AND its
     *  paired file size are deliberately left untouched, so [getAutoLastSuccess]
     *  / [getAutoLastSuccessSizeBytes] — and therefore the next-due
     *  calculation and the displayed file size — keep describing the last
     *  time a backup genuinely completed; a failed backup must never replace
     *  the previous successful file size. */
    fun recordAutoFailure(context: Context, reason: AutoBackupFailureReason) {
        try {
            prefs(context).edit(commit = true) {
                remove(KEY_UNFINISHED)
                putString(KEY_AUTO_LAST_REASON, reason.name)
            }
        } catch (_: Exception) { }
    }

    /** Clear only the last-failure reason (not the success stamp/size) — used
     *  when the user picks a NEW destination folder, so a stale "folder lost"
     *  reason from the old folder doesn't linger over the freshly-granted one
     *  until the next run overwrites it. */
    fun clearAutoFailureReason(context: Context) {
        try { prefs(context).edit(commit = true) { remove(KEY_AUTO_LAST_REASON) } } catch (_: Exception) { }
    }

    // ----- per-type result tracking ------------------------------------------

    fun getLastSuccess(context: Context, type: BackupType): Long =
        try { prefs(context).getLong(lastSuccessKey(type), 0L) } catch (_: Exception) { 0L }

    fun getLastAttempt(context: Context, type: BackupType): Long =
        try { prefs(context).getLong(lastAttemptKey(type), 0L) } catch (_: Exception) { 0L }

    fun getConsecutiveFailures(context: Context, type: BackupType): Int =
        try { prefs(context).getInt(consecFailuresKey(type), 0) } catch (_: Exception) { 0 }

    /** The recorded category of the most recent failure for [type], or null
     *  when the last attempt succeeded (the category is cleared on success). */
    fun getLastFailureCategory(context: Context, type: BackupType): BackupFailureCategory? =
        try { BackupFailureCategory.fromKey(prefs(context).getString(lastCategoryKey(type), null)) } catch (_: Exception) { null }

    /** True when the last run found the store did not exist because the feature
     *  has never been used — a NEUTRAL state, not a failure (owner ruling). */
    fun isNothingToBackUp(context: Context, type: BackupType): Boolean =
        try { prefs(context).getBoolean(nothingToBackUpKey(type), false) } catch (_: Exception) { false }

    /** Record a successful backup: stamp success + attempt, clear the failure
     *  streak, the last-failure category, and the nothing-to-back-up flag. */
    fun recordSuccess(context: Context, type: BackupType, atMillis: Long) {
        try {
            prefs(context).edit(commit = true) {
                putLong(lastSuccessKey(type), atMillis)
                putLong(lastAttemptKey(type), atMillis)
                putInt(consecFailuresKey(type), 0)
                remove(lastCategoryKey(type))
                remove(nothingToBackUpKey(type))
            }
        } catch (_: Exception) { }
    }

    /** Record a failed backup: stamp the attempt, bump the streak, and store the
     *  CATEGORY (never a bare "backup failed" — Build Phase 1 item 3). The
     *  last-success stamp is left untouched so the status row can still show the
     *  last good backup. */
    fun recordFailure(context: Context, type: BackupType, atMillis: Long, category: BackupFailureCategory) {
        try {
            val p = prefs(context)
            val streak = try { p.getInt(consecFailuresKey(type), 0) } catch (_: Exception) { 0 }
            p.edit(commit = true) {
                putLong(lastAttemptKey(type), atMillis)
                putInt(consecFailuresKey(type), streak + 1)
                putString(lastCategoryKey(type), category.name)
                remove(nothingToBackUpKey(type))
            }
        } catch (_: Exception) { }
    }

    /** Record that there was nothing to back up for [type] this run (the store
     *  does not exist because the feature has never been used). Neutral: not a
     *  success and not a failure — clears the failure streak/category and leaves
     *  the last-success stamp untouched, so the row shows the neutral state for
     *  the current run instead of a stale value. */
    fun recordNothingToBackUp(context: Context, type: BackupType, atMillis: Long) {
        try {
            prefs(context).edit(commit = true) {
                putLong(lastAttemptKey(type), atMillis)
                putInt(consecFailuresKey(type), 0)
                remove(lastCategoryKey(type))
                putBoolean(nothingToBackUpKey(type), true)
            }
        } catch (_: Exception) { }
    }

    // ----- pure decision (unit-tested) ---------------------------------------

    /**
     * Whether a type is due for a backup: never backed up, or the last success
     * is at least [throttleMillis] old. A non-positive [lastSuccessMillis] means
     * "never" and is always due.
     */
    fun isBackupDue(
        lastSuccessMillis: Long,
        nowMillis: Long,
        throttleMillis: Long = THROTTLE_MILLIS
    ): Boolean =
        lastSuccessMillis <= 0L || nowMillis - lastSuccessMillis >= throttleMillis
}
