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

package org.teslasoft.assistant.preferences

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

class Logger {
    /** One saved memory reading: when, which process, and the MemSample fields. */
    internal data class MemorySample(val timeMs: Long, val pid: Int, val snapshot: String)

    companion object {
        /**
         * Persistent voice/process-exit diagnostics must never make the UI wait
         * on Android Keystore. A single worker also preserves their enqueue
         * order; using one new Thread per line would let encrypted read/modify/
         * write operations race and overwrite one another.
         *
         * CrashHandler continues to call [log] directly: its dedicated crash
         * screen needs the write to finish before the process can be closed.
         */
        private val backgroundLogWriter = Executors.newSingleThreadExecutor { task ->
            Thread(task, "encrypted-log-writer")
        }

        /**
         * Get crash log
         * */
        fun getCrashLog(context: Context) : String {
            return EncryptedPreferences.getEncryptedPreference(context, "logs", "crash")
        }

        /**
         * Set crash log
         * */
        private fun setCrashLog(context: Context, log: String) {
            EncryptedPreferences.setEncryptedPreference(context, "logs", "crash", log)
        }

        /**
         * Synchronously append one Error Log entry and confirm it reached
         * encrypted storage before returning. Use this only when the caller is
         * about to restart/terminate the process and an apply()-deferred write
         * could otherwise be lost.
         */
        fun logCrashDurable(
            context: Context,
            tag: String,
            level: String,
            message: String
        ): Boolean {
            val lvl = level.lowercase()
            if (lvl != "info" && lvl != "error" && lvl != "warning" &&
                lvl != "debug" && lvl != "verbose"
            ) return false

            return try {
                val timestamp = LocalDateTime.now().format(LOG_TIME_FORMAT)
                val logString = "[$timestamp] [$tag] [${lvl.uppercase()}] $message\n"
                val log = trimByEntries(
                    "${getCrashLog(context)}$logString",
                    ERROR_LOG_MAX_ENTRIES,
                    ERROR_LOG_MAX_AGE_DAYS
                )
                EncryptedPreferences.setEncryptedPreferenceCommit(
                    context, "logs", "crash", log
                )
            } catch (_: Exception) {
                false
            }
        }

        /**
         * Clear crash log
         * */
        fun clearCrashLog(context: Context) {
            setCrashLog(context, "")
        }

        /**
         * Get event log
         * */
        fun getEventLog(context: Context) : String {
            return EncryptedPreferences.getEncryptedPreference(context, "logs", "event")
        }

        /**
         * Set event log
         * */
        private fun setEventLog(context: Context, log: String) {
            EncryptedPreferences.setEncryptedPreference(context, "logs", "event", log)
        }

        /**
         * Clear event log
         * */
        fun clearEventLog(context: Context) {
            setEventLog(context, "")
        }

        /**
         * Memory Debug Log — the companion memory system's own diagnostics
         * channel, separate from the Voice Debug (event) log so the two never
         * mix. Written only when "Memory diagnostics logging" is enabled.
         * */
        fun getMemoryLog(context: Context) : String {
            return EncryptedPreferences.getEncryptedPreference(context, "logs", "memory")
        }

        private fun setMemoryLog(context: Context, log: String) {
            EncryptedPreferences.setEncryptedPreference(context, "logs", "memory", log)
        }

        fun clearMemoryLog(context: Context) {
            setMemoryLog(context, "")
        }

        /**
         * Performance Log — a dedicated channel for the two opt-in performance
         * diagnostics (both off by default, both in Alerts, Errors & Logs):
         * Whisper transcription timing and the app-wide memory-usage heartbeat.
         * Kept separate from the Error Log and the Voice Debug Log on purpose:
         * these are high-volume and only written while actively investigating a
         * slowdown or a suspected RAM leak, so they must not evict real crash
         * entries or bury the per-turn voice trail. Timing lines and memory
         * samples share this one channel so they can be read side by side (a
         * decode spike next to the memory state at that instant).
         * */
        fun getPerformanceLog(context: Context) : String {
            return EncryptedPreferences.getEncryptedPreference(context, "logs", "performance")
        }

        private fun setPerformanceLog(context: Context, log: String) {
            EncryptedPreferences.setEncryptedPreference(context, "logs", "performance", log)
        }

        fun clearPerformanceLog(context: Context) {
            setPerformanceLog(context, "")
        }

        /**
         * Whisper Performance Log — the per-transcription timing channel
         * (audio/model-load/decode ms + a memory snapshot), split out of the
         * old shared Performance Log (owner spec, July 23 2026) so it can be
         * viewed, copied and retained independently of the Memory Usage
         * heartbeat. Fed only while "Whisper performance logging" is on. The
         * old `"performance"` key and its mixed historical contents are left
         * untouched (no migration) — this is a fresh channel.
         * */
        fun getWhisperPerfLog(context: Context) : String {
            return EncryptedPreferences.getEncryptedPreference(context, "logs", "whisper_perf")
        }

        private fun setWhisperPerfLog(context: Context, log: String) {
            EncryptedPreferences.setEncryptedPreference(context, "logs", "whisper_perf", log)
        }

        fun clearWhisperPerfLog(context: Context) {
            setWhisperPerfLog(context, "")
        }

        /**
         * Memory Usage Log — the app-wide memory-footprint heartbeat and
         * trim/low-memory lines, split out of the old shared Performance Log
         * (owner spec, July 23 2026) into its own channel. Fed only while
         * "Memory usage logging" is on. Same no-migration note as the Whisper
         * channel above.
         * */
        fun getMemoryUsageLog(context: Context) : String {
            return EncryptedPreferences.getEncryptedPreference(context, "logs", "memory_usage")
        }

        private fun setMemoryUsageLog(context: Context, log: String) {
            EncryptedPreferences.setEncryptedPreference(context, "logs", "memory_usage", log)
        }

        fun clearMemoryUsageLog(context: Context) {
            setMemoryUsageLog(context, "")
        }

        /**
         * Provider Failure Log — the raw provider name and the server's own
         * error for a failed reply, written only while "Log Chat Failures" is
         * on. Deliberately carries NO app interpretation of the error (owner
         * ruling, July 31 2026): a consistently bad provider must be
         * identifiable without our reading of the failure muddying the record.
         * Written via [logProviderFailure] in the owner-specified shape, not
         * through [log].
         */
        fun getProviderFailLog(context: Context) : String {
            return EncryptedPreferences.getEncryptedPreference(context, "logs", "provider_fail")
        }

        private fun setProviderFailLog(context: Context, log: String) {
            EncryptedPreferences.setEncryptedPreference(context, "logs", "provider_fail", log)
        }

        fun clearProviderFailLog(context: Context) {
            setProviderFailLog(context, "")
        }

        /**
         * Response Lifecycle Log — the temporary, opt-in record of how each
         * user-visible AI reply ended (completion status, token usage, request
         * limits, and the termination that closed each stream). Written only
         * while Response Lifecycle logging is on, via [logResponseLifecycle] in
         * the owner-specified multi-line shape (not through [log]). Same
         * configurable retention as the other diagnostic logs; each lifecycle
         * block is trimmed as a whole entry.
         */
        fun getResponseLifecycleLog(context: Context) : String {
            return EncryptedPreferences.getEncryptedPreference(context, "logs", "response_lifecycle")
        }

        private fun setResponseLifecycleLog(context: Context, log: String) {
            EncryptedPreferences.setEncryptedPreference(context, "logs", "response_lifecycle", log)
        }

        fun clearResponseLifecycleLog(context: Context) {
            setResponseLifecycleLog(context, "")
        }

        /**
         * Image Generation Errors log (image-generation-rebuild-plan.md §13,
         * owner ruling 2026-07-29): silent fallbacks, conversation-model tool
         * mistakes, automatic tool-capability changes, and failure
         * diagnostics. Fed only while Image Generation Error Recording is on;
         * follows the page's existing fixed error-log retention (the
         * zero-means-unlimited rule of the success log never applies here).
         * */
        fun getImageGenErrorsLog(context: Context) : String {
            return EncryptedPreferences.getEncryptedPreference(context, "logs", "image_gen_errors")
        }

        private fun setImageGenErrorsLog(context: Context, log: String) {
            EncryptedPreferences.setEncryptedPreference(context, "logs", "image_gen_errors", log)
        }

        fun clearImageGenErrorsLog(context: Context) {
            setImageGenErrorsLog(context, "")
        }

        /**
         * Image Generation Log (§13): success diagnostics, fed only while
         * Successful Image Tracking is on. Its Maximum Image Information
         * Saved / Maximum Days Saved retention lives in Preferences, and ZERO
         * means unlimited — only for these two fields.
         * */
        fun getImageGenLog(context: Context) : String {
            return EncryptedPreferences.getEncryptedPreference(context, "logs", "image_gen")
        }

        private fun setImageGenLog(context: Context, log: String) {
            EncryptedPreferences.setEncryptedPreference(context, "logs", "image_gen", log)
        }

        fun clearImageGenLog(context: Context) {
            setImageGenLog(context, "")
        }

        /**
         * Text to Speech Lifecycle Log — one short line per TTS lifecycle
         * event (requested / onStart / onDone / onError / skipped) for every
         * assistant turn where readback is expected, written only while
         * "Text to Speech" logging is on. Diagnoses a completed reply that
         * was never read aloud: never reached pronounce(), requested but
         * never started, started then failed, or completed normally
         * (pointing at audio routing/output instead). Never contains the
         * text actually spoken.
         * */
        fun getTtsLifecycleLog(context: Context) : String {
            return EncryptedPreferences.getEncryptedPreference(context, "logs", "tts_lifecycle")
        }

        private fun setTtsLifecycleLog(context: Context, log: String) {
            EncryptedPreferences.setEncryptedPreference(context, "logs", "tts_lifecycle", log)
        }

        fun clearTtsLifecycleLog(context: Context) {
            setTtsLifecycleLog(context, "")
        }

        /**
         * System Logs — application-wide process lifecycle diagnostics, kept
         * apart from the Voice Debug Log so frequent voice events can never
         * evict them. Written only while "System Logs" is on in Alerts,
         * Errors & Logs (off by default), with its own retention. Currently
         * holds only the [ProcessExit] record; ProcessExit lines written to
         * the Voice Debug Log before this channel existed stay there as
         * historical records (no migration).
         * */
        fun getSystemLog(context: Context) : String {
            return EncryptedPreferences.getEncryptedPreference(context, "logs", "system")
        }

        private fun setSystemLog(context: Context, log: String) {
            EncryptedPreferences.setEncryptedPreference(context, "logs", "system", log)
        }

        fun clearSystemLog(context: Context) {
            setSystemLog(context, "")
        }

        /**
         * Indexing Log — conversation indexing's activity and detailed
         * diagnostics, written only while their Logging Preferences switches
         * are on (off by default), with its own retention (Owner, 2026-11-25).
         * Indexing failures go to the Error Log instead.
         * */
        fun getIndexingLog(context: Context) : String {
            return EncryptedPreferences.getEncryptedPreference(context, "logs", INDEXING_LOG_TYPE)
        }

        private fun setIndexingLog(context: Context, log: String) {
            EncryptedPreferences.setEncryptedPreference(context, "logs", INDEXING_LOG_TYPE, log)
        }

        fun clearIndexingLog(context: Context) {
            setIndexingLog(context, "")
        }

        /**
         * The persistent log channels [log] recognizes. A `type` outside this
         * set is silently dropped (see the unknown-channel `else` in [log]),
         * so a caller passing e.g. "error" instead of "crash" writes nowhere.
         * Exposed so callers/tests can verify a channel name is real before
         * relying on it reaching a durable log. Kept in sync with the `when`
         * in [log].
         */
        fun isPersistentType(type: String): Boolean =
            type == "crash" || type == "event" || type == "memory" || type == "performance" ||
                type == "whisper_perf" || type == "memory_usage" ||
                type == "image_gen_errors" || type == "image_gen" ||
                type == "response_lifecycle" || type == "tts_lifecycle" ||
                type == SYSTEM_LOG_TYPE || type == INDEXING_LOG_TYPE

        /**
         * @param type - type of log (crash/event/memory/performance)
         * @param tag - any tag to identify log message and source
         * @param level - log level (info/error/warning/debug/verbose)
         * @param message - log message
         * */
        fun log(context: Context, type: String, tag: String, level: String, message: String) {
            // These logs never leave the device in this fork (the upstream
            // TeslaSoft telemetry was removed); they exist solely so the user
            // can read them in Settings -> Event log. The old guard skipped
            // logging entirely when the installation id was zeroed (telemetry
            // consent revoked), which silently ate the user's own diagnostics
            // — the "I turned logging on and the event log stayed empty" bug.
            // A diagnostic logging call must NEVER crash the app. This used to
            // `error("Invalid log level")` / `error("Invalid log type")`, which
            // turned a mistyped level (e.g. "ERROR" instead of "error") into a
            // fatal IllegalStateException — a logging helper taking down the
            // process. Now the level is case-normalized and anything
            // unrecognized is dropped silently.
            val lvl = level.lowercase()
            if (lvl != "info" && lvl != "error" && lvl != "warning" && lvl != "debug" && lvl != "verbose") return

            // Local time, minute precision, 12-hour clock (owner-specified
            // format, July 20 2026: "4:15 PM"). The ISO/UTC instant this used
            // to print ("2026-06-12T19:03:31.903759Z") was unreadable on a
            // phone and in the wrong timezone, which made correlating a log
            // line with "the turn that just failed" impossible.
            val timestamp = LocalDateTime.now().format(LOG_TIME_FORMAT)
            val logString =
                "[$timestamp] [$tag] [${lvl.uppercase()}] $message\n"
            when (type) {
                // The "crash" channel is the user-facing Error Log (app crashes
                // plus all generation/handled GenError entries); the "event"
                // channel is the Voice Debug Log. Storage keys are kept as-is so
                // existing logs survive; only the labels and retention differ.
                "crash" -> {
                    val log = trimByEntries(
                        "${getCrashLog(context)}$logString", ERROR_LOG_MAX_ENTRIES, ERROR_LOG_MAX_AGE_DAYS
                    )
                    setCrashLog(context, log)
                }

                "event" -> {
                    val log = trimByEntries(
                        "${getEventLog(context)}$logString", VOICE_LOG_MAX_ENTRIES, VOICE_LOG_MAX_AGE_DAYS
                    )
                    setEventLog(context, log)
                }

                // The three user-configurable diagnostic logs read their own
                // per-channel "Maximum Logs Saved" / "Maximum Days Saved" from
                // Preferences (owner spec, July 23 2026). The getters clamp to
                // the owner's ceilings, so a bad value can never reach the
                // trimmer; a device with nothing set yet falls back to the
                // shared defaults. Reading the global "settings" prefs here is
                // a cheap, thread-safe SharedPreferences lookup.
                "memory" -> {
                    val p = Preferences.getPreferences(context, "")
                    val log = trimByEntries(
                        "${getMemoryLog(context)}$logString",
                        p.getMemoryLogMaxEntries(), p.getMemoryLogMaxDays().toLong()
                    )
                    setMemoryLog(context, log)
                }

                "whisper_perf" -> {
                    val p = Preferences.getPreferences(context, "")
                    val log = trimByEntries(
                        "${getWhisperPerfLog(context)}$logString",
                        p.getWhisperPerfLogMaxEntries(), p.getWhisperPerfLogMaxDays().toLong()
                    )
                    setWhisperPerfLog(context, log)
                }

                "memory_usage" -> {
                    val p = Preferences.getPreferences(context, "")
                    val log = trimByEntries(
                        "${getMemoryUsageLog(context)}$logString",
                        p.getMemoryUsageLogMaxEntries(), p.getMemoryUsageLogMaxDays().toLong()
                    )
                    setMemoryUsageLog(context, log)
                }

                "tts_lifecycle" -> {
                    val p = Preferences.getPreferences(context, "")
                    val log = trimByEntries(
                        "${getTtsLifecycleLog(context)}$logString",
                        p.getTtsLifecycleLogMaxEntries(), p.getTtsLifecycleLogMaxDays().toLong()
                    )
                    setTtsLifecycleLog(context, log)
                }

                INDEXING_LOG_TYPE -> {
                    val p = Preferences.getPreferences(context, "")
                    val log = trimByEntries(
                        "${getIndexingLog(context)}$logString",
                        p.getIndexingLogMaxEntries(), p.getIndexingLogMaxDays().toLong()
                    )
                    setIndexingLog(context, log)
                }

                SYSTEM_LOG_TYPE -> {
                    val p = Preferences.getPreferences(context, "")
                    val log = trimByEntries(
                        "${getSystemLog(context)}$logString",
                        p.getSystemLogMaxEntries(), p.getSystemLogMaxDays().toLong()
                    )
                    setSystemLog(context, log)
                }

                // Response Lifecycle: the structured entries are written by
                // [logResponseLifecycle], but the channel is honored here too so
                // a plain diagnostic line can share it; same configurable
                // retention as the other user-tunable logs.
                "response_lifecycle" -> {
                    val p = Preferences.getPreferences(context, "")
                    val log = trimByEntries(
                        "${getResponseLifecycleLog(context)}$logString",
                        p.getResponseLifecycleLogMaxEntries(), p.getResponseLifecycleLogMaxDays().toLong()
                    )
                    setResponseLifecycleLog(context, log)
                }

                // Image Generation Errors (§13): the page's existing fixed
                // error-log retention applies, exactly like the Error Log.
                "image_gen_errors" -> {
                    val log = trimByEntries(
                        "${getImageGenErrorsLog(context)}$logString",
                        ERROR_LOG_MAX_ENTRIES, ERROR_LOG_MAX_AGE_DAYS
                    )
                    setImageGenErrorsLog(context, log)
                }

                // Image Generation Log (§13): its own retention fields, and
                // ZERO means unlimited on that axis (a century of days stands
                // in for "no age limit" so the entry parser stays safe).
                "image_gen" -> {
                    val p = Preferences.getPreferences(context, "")
                    val maxEntries = p.getImageGenLogMaxEntries()
                    val maxDays = p.getImageGenLogMaxDays()
                    val log = trimByEntries(
                        "${getImageGenLog(context)}$logString",
                        if (maxEntries == 0) Int.MAX_VALUE else maxEntries,
                        if (maxDays == 0) 36500L else maxDays.toLong()
                    )
                    setImageGenLog(context, log)
                }

                // The old shared Performance Log. Nothing writes here anymore
                // after the July 23 2026 split (both producers moved to the two
                // channels above); the branch and its stored contents are left
                // in place, untouched, per the no-migration decision.
                "performance" -> {
                    val log = trimByEntries(
                        "${getPerformanceLog(context)}$logString", PERF_LOG_MAX_ENTRIES, PERF_LOG_MAX_AGE_DAYS
                    )
                    setPerformanceLog(context, log)
                }

                // Unknown channel: drop silently rather than crash.
                else -> return
            }
        }

        /**
         * Enqueue a persistent diagnostic without making the caller (often a
         * microphone callback on the main thread) wait for Keystore or disk.
         * Best-effort by design, matching [log]'s existing diagnostic contract.
         */
        fun logAsync(context: Context, type: String, tag: String, level: String, message: String) {
            val appContext = context.applicationContext
            backgroundLogWriter.execute {
                try {
                    log(appContext, type, tag, level, message)
                } catch (_: Throwable) { /* diagnostics must never disturb the caller */ }
            }
        }

        /**
         * Append one Error Log entry off the main thread, then drop all but the
         * newest [keep] entries written under the same [tag]. Entries from
         * every other tag are left exactly as they were.
         *
         * For a diagnostic that writes large entries often: without the cap
         * its entries fill the Error Log, and every later write has to
         * re-encrypt and rewrite all of them.
         */
        fun logErrorLogKeepingNewest(
            context: Context,
            tag: String,
            level: String,
            message: String,
            keep: Int
        ) {
            val lvl = level.lowercase()
            if (lvl != "info" && lvl != "error" && lvl != "warning" &&
                lvl != "debug" && lvl != "verbose"
            ) return
            val appContext = context.applicationContext
            backgroundLogWriter.execute {
                try {
                    val timestamp = LocalDateTime.now().format(LOG_TIME_FORMAT)
                    val logString = "[$timestamp] [$tag] [${lvl.uppercase()}] $message\n"
                    val log = keepNewestTagged(
                        trimByEntries(
                            "${getCrashLog(appContext)}$logString",
                            ERROR_LOG_MAX_ENTRIES,
                            ERROR_LOG_MAX_AGE_DAYS
                        ),
                        tag,
                        keep
                    )
                    setCrashLog(appContext, log)
                } catch (_: Throwable) { /* diagnostics must never disturb the caller */ }
            }
        }

        /**
         * Append one entry to the Provider Failure Log, in the owner-specified
         * shape (July 31 2026):
         *
         *     [2026-07-31 8:42 PM]
         *     Provider: <name>
         *     Provider Error: <verbatim server error>
         *
         * Two blank lines separate consecutive entries. No app interpretation
         * is written — only the raw provider name and the server's own error.
         * Trimmed by whole entries to the log's configurable retention. Called
         * off the main thread by the failure handler.
         */
        fun logProviderFailure(
            context: Context,
            apiProvider: String,
            modelServiceProvider: String,
            model: String,
            function: String,
            providerError: String,
            requestedRoutedProvider: String? = null,
            outerHttpStatus: Int? = null,
            embeddedProviderStatus: Int? = null,
            providerCode: String? = null,
            providerType: String? = null,
            providerErrorType: String? = null,
            contentFilterSide: String? = null,
            attemptId: String? = null
        ) {
            val timestamp = LocalDateTime.now().format(LOG_TIME_FORMAT)
            // Same richer detail the user sees under the failed reply (owner
            // ruling, Aug 1 2026), so the log and the on-screen block match.
            // Function sits directly under the date so the failing feature
            // is visible at a glance (owner ruling, Oct 12 2026).
            val entry = "[$timestamp]\n" +
                "Function: $function\n" +
                "Provider Error: $providerError\n" +
                "API Provider: $apiProvider\n" +
                "Requested/Routed Model Provider: ${requestedRoutedProvider ?: "Not Reported"}\n" +
                "Model Service Provider: $modelServiceProvider\n" +
                "Model: $model\n" +
                "Outer HTTP Status: ${outerHttpStatus ?: "Not Reported"}\n" +
                "Embedded Provider Status: ${embeddedProviderStatus ?: "Not Reported"}\n" +
                "Provider Code: ${providerCode ?: "Not Reported"}\n" +
                "Provider Type: ${providerType ?: "Not Reported"}\n" +
                "Provider Error Type: ${providerErrorType ?: "Not Reported"}\n" +
                "Content Filter Side: ${contentFilterSide ?: "Not Reported"}\n" +
                "Attempt ID: ${attemptId ?: "Not Reported"}\n\n\n"
            val p = Preferences.getPreferences(context, "")
            val log = trimByEntries(
                "${getProviderFailLog(context)}$entry",
                p.getProviderFailLogMaxEntries(), p.getProviderFailLogMaxDays().toLong()
            )
            setProviderFailLog(context, log)
        }

        /**
         * Append one Response Lifecycle entry. [body] is every line after the
         * "[timestamp]" header (built by [ResponseLifecycle.format]); this
         * prepends the header — matching the header-line shape [trimByEntries]
         * splits on — and separates consecutive blocks with two blank lines so
         * each multi-line lifecycle record reads and trims as one whole entry.
         * Trimmed to the log's configurable 50-entry / 7-day (clamped) retention.
         * Called off the main thread by the generation pipeline.
         */
        fun logResponseLifecycle(context: Context, body: String) {
            val timestamp = LocalDateTime.now().format(LOG_TIME_FORMAT)
            val entry = "[$timestamp]\n$body\n\n\n"
            val p = Preferences.getPreferences(context, "")
            val log = trimByEntries(
                "${getResponseLifecycleLog(context)}$entry",
                p.getResponseLifecycleLogMaxEntries(), p.getResponseLifecycleLogMaxDays().toLong()
            )
            setResponseLifecycleLog(context, log)
        }

        /**
         * Enqueue a Response Lifecycle write on the shared single-thread log
         * writer. Serializing through it preserves the order of a turn's
         * records (primary before its continuation) and keeps the encrypted
         * read/modify/write of this channel from racing another log write.
         * Best-effort, like every other diagnostic path.
         */
        fun logResponseLifecycleAsync(context: Context, body: String) {
            val appContext = context.applicationContext
            backgroundLogWriter.execute {
                try {
                    logResponseLifecycle(appContext, body)
                } catch (_: Throwable) { /* diagnostics must never disturb the caller */ }
            }
        }

        private val LOG_TIME_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd h:mm a")

        // Per-log retention (see ERROR_CODES.md section 4.2). The Error Log
        // ("crash") and Voice Debug Log ("event") are deliberately NOT
        // user-configurable and keep these fixed constants; voice diagnostics
        // are far higher volume, so the Voice Debug Log keeps more entries over
        // a shorter window. Each limit is independent; whichever is hit first
        // wins. The three configurable logs — Memory Diagnostics, Whisper
        // Performance, Memory Usage — no longer use constants here; their
        // limits live in Preferences (owner spec, July 23 2026).
        private const val ERROR_LOG_MAX_ENTRIES = 500
        private const val ERROR_LOG_MAX_AGE_DAYS = 30L
        private const val VOICE_LOG_MAX_ENTRIES = 1000
        private const val VOICE_LOG_MAX_AGE_DAYS = 7L
        // The legacy shared performance channel's original limits, kept only so
        // the untouched "performance" branch still trims its historical (now
        // frozen) contents if ever written. No producer targets it after the
        // July 23 2026 split.
        private const val PERF_LOG_MAX_ENTRIES = 2000
        private const val PERF_LOG_MAX_AGE_DAYS = 7L

        // Safety cap used only if a log somehow contains no recognizable entry
        // headers (it never should — every line we write starts with one).
        private const val FALLBACK_MAX_CHARS = 200_000

        // A new entry begins at a line starting with the "[yyyy-MM-dd h:mm a] "
        // header Logger writes; everything up to the next such line (e.g. a
        // multi-line stack trace) belongs to the same entry. The seconds field
        // and the AM/PM suffix are both optional in the regex (though not in
        // LOG_TIME_FORMAT) so entries already on a device from before the
        // July 20 2026 12-hour switch — either the original 24-hour format or
        // the brief seconds-included 12-hour format — still match as header
        // lines and split correctly; such an old-format timestamp still fails
        // to parse against LOG_TIME_FORMAT below and is handled by the
        // existing "unparseable timestamp is kept" rule.
        // The trailing lookahead accepts either a space (the "[ts] [tag] …"
        // shape the standard log() writes) or a newline (the Provider Failure
        // Log's "[ts]\nProvider: …" shape), so both split correctly by entry.
        private val ENTRY_HEADER =
            Regex("""(?m)^\[(\d{4}-\d{2}-\d{2} \d{1,2}:\d{2}(?::\d{2})?(?: [AP]M)?)\](?=[ \n])""")

        /**
         * Prepare a stored log for on-screen display. Splits the log into whole
         * entries by the exact same header rule [trimByEntries] uses (so a
         * multi-line stack trace or lifecycle block stays intact), optionally
         * reverses to newest-first, and re-joins the entries with exactly one
         * blank line between each.
         *
         * The single blank line is why every log reads clearly regardless of how
         * its producer wrote it: the standard [log] path separates entries with
         * only a line break (Memory Usage, Whisper, and the others ran together),
         * while Provider Failure and Response Lifecycle wrote two blank lines —
         * this normalizes both to one. Display-only: the stored bytes and their
         * retention are untouched, and any log already on the device is spaced
         * and ordered the same way when viewed.
         */
        fun formatForDisplay(log: String, newestFirst: Boolean): String {
            if (log.isEmpty()) return log
            // No recognizable entry headers: show the content unchanged rather
            // than risk mangling it.
            if (ENTRY_HEADER.find(log) == null) return log
            return entriesForDisplay(log, newestFirst).joinToString("\n\n")
        }

        /** The same entries [formatForDisplay] joins, one string per entry, so
         *  the log viewer can give each its own Copy button. Content without
         *  recognizable entry headers is one entry, unchanged. */
        fun entriesForDisplay(log: String, newestFirst: Boolean): List<String> {
            if (log.isEmpty()) return emptyList()
            val headers = ENTRY_HEADER.findAll(log).toList()
            if (headers.isEmpty()) return listOf(log)
            val entries = ArrayList<String>(headers.size)
            for (i in headers.indices) {
                val start = headers[i].range.first
                val end = if (i + 1 < headers.size) headers[i + 1].range.first else log.length
                // Trim each entry's own trailing whitespace so the join controls
                // the spacing between entries exactly (one blank line, no more).
                entries.add(log.substring(start, end).trimEnd())
            }
            return if (newestFirst) entries.asReversed() else entries
        }

        /**
         * The minute an entry was written, from its header, so entries from the
         * same minute can be copied together. Older entries that also carry
         * seconds share the key of their minute. Null when [entry] does not
         * start with an entry header (it is then copied on its own).
         */
        fun entryMinuteKey(entry: String): String? {
            val match = ENTRY_HEADER.find(entry) ?: return null
            if (match.range.first != 0) return null
            return match.groupValues[1].replace(SECONDS_FIELD, "$1")
        }

        /**
         * Groups displayed [entries] by the minute they were written, keeping
         * their order: for each entry, the text of every entry from the same
         * minute, joined the same way the log is displayed. An entry without a
         * header stands alone. Used by the log viewer's Copy buttons.
         */
        fun sameMinuteCopyText(entries: List<String>): List<String> {
            val keys = entries.map { entryMinuteKey(it) }
            val byMinute = HashMap<String, MutableList<String>>()
            entries.forEachIndexed { i, entry ->
                keys[i]?.let { byMinute.getOrPut(it) { ArrayList() }.add(entry) }
            }
            // One shared string per minute: joining again for each button
            // would retain N copies of the same N-entry text in a busy minute.
            val joinedByMinute = byMinute.mapValues { (_, group) -> group.joinToString("\n\n") }
            return entries.mapIndexed { i, entry ->
                keys[i]?.let { joinedByMinute.getValue(it) } ?: entry
            }
        }

        private val SECONDS_FIELD = Regex("""(\d{1,2}:\d{2}):\d{2}""")

        /**
         * Keeps only the newest [keep] entries whose header carries [tag];
         * entries with any other tag, and text before the first entry, are
         * kept unchanged and in order. `internal` for unit testing.
         */
        internal fun keepNewestTagged(log: String, tag: String, keep: Int): String {
            val headers = ENTRY_HEADER.findAll(log).toList()
            if (headers.isEmpty()) return log
            val marker = " [$tag] "
            val tagged = headers.indices.filter { i ->
                log.startsWith(marker, headers[i].range.last + 1)
            }
            if (tagged.size <= keep) return log
            val drop = tagged.subList(0, tagged.size - keep).toHashSet()
            val out = StringBuilder(log.substring(0, headers[0].range.first))
            for (i in headers.indices) {
                if (i in drop) continue
                val end = if (i + 1 < headers.size) headers[i + 1].range.first else log.length
                out.append(log, headers[i].range.first, end)
            }
            return out.toString()
        }

        /**
         * Trim a stored log by **whole entries** — never by physical lines — so a
         * multi-line stack trace or GenError block is kept or dropped as a unit and
         * is never cut in half (the bug the old character-count trim could cause).
         * Drops entries older than [maxAgeDays], then, if still over [maxEntries],
         * drops the oldest until the count fits. `internal` for unit testing.
         */
        internal fun trimByEntries(log: String, maxEntries: Int, maxAgeDays: Long): String {
            if (log.isEmpty()) return log
            val headers = ENTRY_HEADER.findAll(log).toList()
            if (headers.isEmpty()) {
                // Unrecognizable content: fall back to a char cap so it can't grow
                // without bound.
                return if (log.length > FALLBACK_MAX_CHARS) log.takeLast(FALLBACK_MAX_CHARS) else log
            }

            data class Entry(val timestamp: LocalDateTime?, val text: String)
            val entries = ArrayList<Entry>(headers.size)
            for (i in headers.indices) {
                val start = headers[i].range.first
                val end = if (i + 1 < headers.size) headers[i + 1].range.first else log.length
                val ts = try {
                    LocalDateTime.parse(headers[i].groupValues[1], LOG_TIME_FORMAT)
                } catch (_: Exception) {
                    null
                }
                entries.add(Entry(ts, log.substring(start, end)))
            }

            val cutoff = LocalDateTime.now().minusDays(maxAgeDays)
            // Keep entries newer than the cutoff; an unparseable timestamp is kept
            // rather than guessed away.
            var kept = entries.filter { it.timestamp == null || !it.timestamp.isBefore(cutoff) }
            if (kept.size > maxEntries) {
                kept = kept.subList(kept.size - maxEntries, kept.size)
            }
            return kept.joinToString("") { it.text }
        }

        /**
         * Surface *why the previous process died* into System Logs on the next
         * start. A hard kill — low memory, force-stop — is a
         * SIGKILL: no app code runs as the process dies, so it can never write a
         * tombstone on the way out the way a normal onDestroy can. The only way to
         * make that visible is to ask the system after the fact, which
         * ActivityManager.getHistoricalProcessExitReasons does (API 30+). This is
         * exactly the "the readback just stopped and nothing in the log says why"
         * case: now the next launch records the real cause.
         *
         * Deduped by the exit timestamp (stored in the logs prefs) so the same
         * death is logged once, not on every cold start. Best-effort and fully
         * guarded — diagnostics must never crash startup. The System Logs line
         * is written only while "System Logs" is on; the dedup marker and the
         * Error Log copy of an app-breaking exit do not depend on that toggle.
         */
        fun logLastExitReason(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
            val appContext = context.applicationContext
            backgroundLogWriter.execute {
                try {
                    collectAndLogLastExitReason(appContext)
                } catch (_: Throwable) { /* never let diagnostics crash startup */ }
            }
        }

        /**
         * Whether the PREVIOUS process death was abnormal — a crash, ANR, or
         * kill that could have interrupted a database write mid-flight — as
         * opposed to a clean or user-driven exit. Startup housekeeping uses this
         * to run the expensive whole-database integrity check only when it might
         * be needed (a clean launch skips it). Cheap: an in-memory
         * ActivityManager query, no Keystore and no disk, safe to call from any
         * thread and independent of [logLastExitReason]'s deduped log write.
         * Returns null when the platform cannot answer (API < 30) so the caller
         * can choose the safe direction (run the check).
         */
        fun wasPreviousExitAbnormal(context: Context): Boolean? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            return previousExitAbnormalApi30(context.applicationContext)
        }

        @RequiresApi(Build.VERSION_CODES.R)
        private fun previousExitAbnormalApi30(context: Context): Boolean? {
            return try {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return null
                val reasons = am.getHistoricalProcessExitReasons(context.packageName, 0, 1)
                // No recorded death yet (first launches since install) is not an
                // abnormal exit — there was nothing to interrupt a write.
                if (reasons.isEmpty()) false else isAbnormalExitReason(reasons[0].reason)
            } catch (_: Throwable) {
                null
            }
        }

        /**
         * The abnormal exit reasons for the integrity-check gate: a crash, ANR,
         * or kill that could have left a database mid-write. Deliberately
         * DISTINCT from [isAppBreakingExit] (which drives Error-Log copying and
         * omits REASON_CRASH because CrashHandler already logs it there) —
         * corruption risk does not care whether CrashHandler ran, so an ordinary
         * JVM crash counts here. Matches the "warning"-level set used when the
         * previous exit is described in System Logs below.
         */
        @RequiresApi(Build.VERSION_CODES.R)
        private fun isAbnormalExitReason(reason: Int): Boolean = when (reason) {
            ApplicationExitInfo.REASON_LOW_MEMORY,
            ApplicationExitInfo.REASON_SIGNALED,
            ApplicationExitInfo.REASON_CRASH,
            ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_ANR,
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> true
            else -> false
        }

        private const val LAST_EXIT_TS_KEY = "last_exit_ts"

        /** The System Logs channel's storage key and [log] type. */
        /** The encrypted preferences file that holds every diagnostic log. */
        const val LOG_PREFERENCES_FILE = "logs"

        const val SYSTEM_LOG_TYPE = "system"

        /** The Indexing Log channel's storage key and [log] type. */
        const val INDEXING_LOG_TYPE = "indexing"

        /**
         * The persistent channels one ProcessExit report is written to, in
         * order. The lifecycle record goes to System Logs only while that log
         * is on — never to the Voice Debug Log any more. An app-breaking exit
         * ALSO goes to the Error Log regardless of the toggle, exactly as
         * before. Pure so the routing is unit-tested.
         */
        internal fun processExitChannels(systemLogging: Boolean, appBreaking: Boolean): List<String> {
            val channels = ArrayList<String>(2)
            if (systemLogging) channels.add(SYSTEM_LOG_TYPE)
            if (appBreaking) channels.add("crash")
            return channels
        }

        /**
         * One grouped System Logs record for a process exit: the exit and the
         * app start that followed it, written as a single entry so they are
         * displayed, copied and trimmed together. [exitMessage] is the same
         * "previous app session ended at ..." text the Error Log copy uses.
         * Pure so the shape is unit-tested.
         */
        internal fun systemProcessExitEntry(exitMessage: String, nextStart: String): String =
            "Exit: $exitMessage\nNext: app session started at $nextStart"

        private const val LAST_MEMORY_SAMPLE_KEY = "last_memory_sample"

        /**
         * Keeps the newest memory reading (numbers and resource states only,
         * the same fields as a MemSample line), replacing the previous one,
         * whether or not Memory usage logging is on. Read on the next start
         * when Android killed the app to free memory. Call off the main thread.
         */
        fun saveLastMemorySample(context: Context, snapshot: String) {
            persistMemorySample(context, encodeMemorySample(System.currentTimeMillis(), android.os.Process.myPid(), snapshot))
        }

        private fun persistMemorySample(context: Context, encoded: String) {
            try {
                EncryptedPreferences.setEncryptedPreference(
                    context.applicationContext, "logs", LAST_MEMORY_SAMPLE_KEY, encoded
                )
            } catch (_: Throwable) { /* diagnostics must never disturb the app */ }
        }

        /** Uses the same writer as startup exit reporting, so a new model load cannot
         * overwrite the previous process's final sample before its exit is recorded. */
        fun saveMemoryCheckpointAsync(context: Context, snapshot: String, tag: String = "MemSample", level: String = "info", logLine: Boolean = true) {
            val app = context.applicationContext
            // Preserve capture time if the encrypted writer has queued work.
            val encoded = encodeMemorySample(System.currentTimeMillis(), android.os.Process.myPid(), snapshot)
            backgroundLogWriter.execute {
                persistMemorySample(app, encoded)
                try {
                    if (logLine && Preferences.getPreferences(app, "").getMemoryUsageLogging())
                        log(app, "memory_usage", tag, level, snapshot)
                } catch (_: Throwable) { }
            }
        }

        internal fun encodeMemorySample(timeMs: Long, pid: Int, snapshot: String): String =
            "$timeMs|$pid|$snapshot"

        internal fun decodeMemorySample(raw: String): MemorySample? {
            val parts = raw.split('|', limit = 3)
            if (parts.size != 3) return null
            val time = parts[0].toLongOrNull() ?: return null
            val pid = parts[1].toIntOrNull() ?: return null
            if (parts[2].isBlank()) return null
            return MemorySample(time, pid, parts[2])
        }

        /**
         * The memory lines added to a "killed by the system to free memory"
         * entry: Android's own figures at the kill (kilobytes; 0 = not
         * reported, left out) and the last reading the killed session saved.
         * A reading from another process, or taken after the kill, is never
         * shown. Empty when there is nothing to show. Pure so it is unit-tested.
         */
        internal fun lowMemoryExitLines(
            pssKb: Long,
            rssKb: Long,
            sample: MemorySample?,
            exitPid: Int,
            exitTimeMs: Long,
            zone: ZoneId
        ): String {
            val lines = ArrayList<String>(2)
            val figures = listOfNotNull(
                pssKb.takeIf { it > 0 }?.let { "pss=${kbToMb(it)}MB" },
                rssKb.takeIf { it > 0 }?.let { "rss=${kbToMb(it)}MB" }
            )
            if (figures.isNotEmpty()) lines.add("Memory at exit: " + figures.joinToString(" "))
            if (sample != null && sample.pid == exitPid && sample.timeMs <= exitTimeMs) {
                val sampleTime = LocalDateTime
                    .ofInstant(Instant.ofEpochMilli(sample.timeMs), zone)
                    .format(LOG_TIME_FORMAT)
                lines.add("Last sample ($sampleTime): ${sample.snapshot}")
            }
            return lines.joinToString("\n")
        }

        private fun kbToMb(kb: Long): Long = (kb + 512L) / 1024L

        @RequiresApi(Build.VERSION_CODES.R)
        private fun collectAndLogLastExitReason(context: Context) {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
            val reasons = am.getHistoricalProcessExitReasons(context.packageName, 0, 1)
            if (reasons.isEmpty()) return
            val info = reasons[0]

            // Log each death once. The most recent exit stays the same across cold
            // starts until a new one happens, so dedup on its timestamp.
            val ts = info.timestamp.toString()
            val lastSeen = EncryptedPreferences.getEncryptedPreference(context, "logs", LAST_EXIT_TS_KEY)
            if (lastSeen == ts) return
            EncryptedPreferences.setEncryptedPreference(context, "logs", LAST_EXIT_TS_KEY, ts)

            val whenStr = LocalDateTime
                .ofInstant(Instant.ofEpochMilli(info.timestamp), ZoneId.systemDefault())
                .format(LOG_TIME_FORMAT)
            val detail = info.description?.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
            val exitLine = "previous app session ended at $whenStr: ${describeExitReason(info.reason)}$detail"
            // Keep the same evidence for native crashes, signals and ANRs too:
            // an interrupted embedding read is not always classified as LOW_MEMORY.
            val memoryLines = if (isAbnormalExitReason(info.reason)) {
                lowMemoryExitLines(
                    info.pss, info.rss,
                    decodeMemorySample(EncryptedPreferences.getEncryptedPreference(context, "logs", LAST_MEMORY_SAMPLE_KEY)),
                    info.pid, info.timestamp, ZoneId.systemDefault()
                )
            } else ""
            val message = if (memoryLines.isEmpty()) exitLine else "$exitLine\n$memoryLines"

            // Low-memory / signaled / crash deaths are the ones that silently cut
            // off a readback; flag them as warnings so they stand out from a clean
            // exit in the log. Same set the integrity-check gate treats as
            // abnormal (see [isAbnormalExitReason]).
            val level = if (isAbnormalExitReason(info.reason)) "warning" else "info"
            val appBreaking = isAppBreakingExit(info.reason)
            val channels = processExitChannels(
                Preferences.getPreferences(context, "").getSystemLogging(), appBreaking
            )
            if (SYSTEM_LOG_TYPE in channels) {
                // This runs on the launch after the exit, so "now" is the
                // next app start that pairs with it.
                val nextStart = LocalDateTime.now().format(LOG_TIME_FORMAT)
                log(context, SYSTEM_LOG_TYPE, "ProcessExit", level,
                    systemProcessExitEntry(message, nextStart))
            }

            // A crash or serious freeze that makes the app unusable must ALSO
            // leave a record in the Error Log (the "crash" channel) — where a
            // user looks after "the app just died" — whether or not System
            // Logs is on. A hard kill (an ANR = frozen main thread, a
            // native crash, an out-of-memory kill) runs no app code on the way
            // out and throws no JVM exception, so CrashHandler never fires and
            // nothing reaches the Error Log at the time. This after-the-fact
            // report, read on the next launch, is the only place that can put
            // it there. Ordinary JVM-exception crashes (REASON_CRASH) are
            // deliberately NOT copied here — CrashHandler already writes those
            // with a full stack trace, so duplicating them would only bury the
            // Error Log.
            if ("crash" in channels) {
                val errorLevel = when (info.reason) {
                    // Memory / resource kills are environmental, not code
                    // faults, so they are warnings; a freeze or native crash
                    // is an error.
                    ApplicationExitInfo.REASON_LOW_MEMORY,
                    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "warning"
                    else -> "error"
                }
                val trace = readMainThreadTrace(info)
                val errorMessage = if (trace != null) "$message\nMain thread at termination:\n$trace" else message
                log(context, "crash", "ProcessExit", errorLevel, errorMessage)
            }
        }

        /**
         * The abnormal, app-breaking exit reasons that must also reach the Error
         * Log. A hard system kill runs no app code and throws no exception, so
         * these would otherwise leave the Error Log empty. REASON_CRASH (an
         * ordinary JVM exception) is excluded on purpose — CrashHandler already
         * records it there with a full stack trace, so copying it would only
         * duplicate. Normal or user-initiated exits (clean exit, force-stop,
         * user stop, dependency died, freezer) never reach the Error Log.
         */
        @RequiresApi(Build.VERSION_CODES.R)
        private fun isAppBreakingExit(reason: Int): Boolean = when (reason) {
            ApplicationExitInfo.REASON_ANR,
            ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_LOW_MEMORY,
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> true
            else -> false
        }

        // Trace excerpt limits. The frozen main thread's stack is the single
        // most useful piece of an ANR report; we keep ONLY that thread's
        // section (approved scope: main thread, never a full all-thread dump)
        // and cap it so a large report can neither flood the Error Log nor slow
        // the one-time read on the launch after a death.
        private const val TRACE_MAX_LINES = 60
        private const val TRACE_MAX_CHARS = 6000
        // The main thread is first in an ANR dump, so this scan bound is ample
        // while keeping the startup read cheap and finite.
        private const val TRACE_SCAN_MAX_LINES = 400

        /**
         * The main thread's stack from the system's saved report for this exit,
         * if one exists. Android keeps an ANR thread dump (and a native-crash
         * tombstone) reachable via [ApplicationExitInfo.getTraceInputStream];
         * for most other reasons it is null, so the Error Log entry then carries
         * just the reason and description. Best-effort — any failure omits the
         * trace and never disturbs startup. Only ever called after a deduped
         * abnormal exit, so the read happens at most once per death, not on a
         * normal launch.
         */
        @RequiresApi(Build.VERSION_CODES.R)
        private fun readMainThreadTrace(info: ApplicationExitInfo): String? {
            return try {
                val lines = ArrayList<String>(TRACE_SCAN_MAX_LINES)
                info.traceInputStream?.bufferedReader()?.use { reader ->
                    var line = reader.readLine()
                    var scanned = 0
                    while (line != null && scanned < TRACE_SCAN_MAX_LINES) {
                        lines.add(line)
                        line = reader.readLine()
                        scanned++
                    }
                } ?: return null
                extractMainThread(lines)
            } catch (_: Throwable) {
                null
            }
        }

        /**
         * Pull just the main thread's block out of a thread dump: the line that
         * names the "main" thread through to the blank line or the next thread
         * header. Falls back to a capped head of the dump if the main thread
         * cannot be located (still bounded, never the whole all-thread dump).
         * Every kept line is indented two spaces so none can accidentally match
         * the "[yyyy-MM-dd h:mm a] " entry header and split this record when
         * the log is later trimmed by [trimByEntries].
         */
        private fun extractMainThread(lines: List<String>): String? {
            if (lines.isEmpty()) return null
            val startIdx = lines.indexOfFirst { it.trimStart().startsWith("\"main\"") }
            val section: List<String> = if (startIdx >= 0) {
                val out = ArrayList<String>()
                out.add(lines[startIdx])
                var i = startIdx + 1
                while (i < lines.size) {
                    val l = lines[i]
                    if (l.isBlank()) break
                    // The next thread header (e.g. "Signal Catcher" prio=5 ...).
                    if (l.trimStart().startsWith("\"") && l.contains("prio=")) break
                    out.add(l)
                    i++
                }
                out
            } else {
                lines
            }
            var text = section.take(TRACE_MAX_LINES).joinToString("\n") { "  $it" }.trimEnd()
            if (text.length > TRACE_MAX_CHARS) text = text.take(TRACE_MAX_CHARS) + "\n  … (truncated)"
            return text.ifBlank { null }
        }

        @RequiresApi(Build.VERSION_CODES.R)
        private fun describeExitReason(reason: Int): String = when (reason) {
            ApplicationExitInfo.REASON_EXIT_SELF -> "exited normally"
            ApplicationExitInfo.REASON_SIGNALED -> "force-stopped or killed by signal"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "killed by the system to free memory"
            ApplicationExitInfo.REASON_CRASH -> "crashed (app exception)"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "crashed (native code)"
            ApplicationExitInfo.REASON_ANR -> "stopped: app not responding (ANR)"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "failed to initialize"
            ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "killed after a permission change"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "killed for excessive resource use"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "stopped at the user's request"
            ApplicationExitInfo.REASON_USER_STOPPED -> "stopped by the user"
            ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "killed because a dependency died"
            ApplicationExitInfo.REASON_OTHER -> "killed by the system (other)"
            ApplicationExitInfo.REASON_FREEZER -> "frozen by the system"
            else -> "ended for an unknown reason (code $reason)"
        }
    }
}
