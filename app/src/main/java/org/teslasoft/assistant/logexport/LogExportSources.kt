package org.teslasoft.assistant.logexport

import android.content.Context
import org.json.JSONArray
import org.teslasoft.assistant.preferences.ModelEndpointStateGenerationStore
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.EncryptedPreferences
import org.teslasoft.assistant.preferences.Logger
import org.teslasoft.assistant.preferences.damaged.DamagedChatLog
import java.time.Instant
import java.time.ZoneId

/** Explicit allowlist of the existing user-facing logs, including the retained legacy log. */
object LogExportSources {
    data class Source(val id: String, val title: Int)
    val all = listOf(
        Source("crash", R.string.title_crash_log), Source("event", R.string.title_event_log),
        Source("memory", R.string.title_memory_log), Source("performance", R.string.title_performance_log),
        Source("whisper_perf", R.string.title_whisper_perf_log), Source("memory_usage", R.string.title_memory_usage_log),
        Source("provider_fail", R.string.title_provider_fail_log), Source("response_lifecycle", R.string.title_response_lifecycle_log),
        Source("image_gen_errors", R.string.title_image_gen_errors_log), Source("image_gen", R.string.title_image_gen_log),
        Source("indexing", R.string.title_indexing_log), Source("tts_lifecycle", R.string.title_tts_lifecycle_log),
        Source("damaged_chat", R.string.damaged_chat_logs_title), Source("system", R.string.system_logs_title)
    )
    val ids = all.map { it.id }.toSet()

    data class Capture(val records: List<ExportRecord>, val unavailable: Set<String>)

    /** Off-main-thread only. Each text log is read with the limits it is kept to; no log toggles apply.
     * A locked unselected source must not prevent exporting a readable selected source. */
    fun read(context: Context, zone: ZoneId, selected: Set<String> = ids): Capture = capture(zone, selected,
        { logs -> Logger.exportSnapshot(context, logs) }, { DamagedChatLog.exportSnapshot(context) })

    /** [textSnapshot] reads the given text logs; a log that cannot be read now is null, so only it is unavailable. */
    internal fun capture(zone: ZoneId, selected: Set<String>, textSnapshot: (Set<String>) -> Map<String, String?>,
        damagedSnapshot: () -> String): Capture {
        val records = mutableListOf<ExportRecord>()
        val unavailable = mutableSetOf<String>()
        val textSources = all.filter { it.id != "damaged_chat" && it.id in selected }
        if (textSources.isNotEmpty()) try {
            val stored = textSnapshot(textSources.map { it.id }.toSet())
            textSources.forEach { source ->
                if (stored.containsKey(source.id) && stored[source.id] == null) unavailable += source.id
                else records += LogExport.parse(source.id, stored[source.id].orEmpty(), zone)
            }
        } catch (_: Exception) { unavailable += textSources.map { it.id } }
        if ("damaged_chat" in selected) try {
            val damaged = damagedSnapshot()
            // Native JSON retains fields this app version may not yet understand.
            val array = try { JSONArray(damaged) } catch (_: Exception) {
                records += ExportRecord("damaged_chat", 0, null, damaged)
                null
            }
            if (array != null) for (i in 0 until array.length()) {
                val fields = array.optJSONObject(i)
                val time = (fields?.opt("detected_at") as? Number)?.toLong()
                    ?.takeIf { it > 0 }?.let(Instant::ofEpochMilli)
                records += ExportRecord("damaged_chat", i, time,
                    if (fields == null) array.get(i).toString() else null, fields = fields)
            }
        } catch (_: Exception) { unavailable += "damaged_chat" }
        return Capture(records, unavailable)
    }

    class CredentialUnavailable : Exception()

    /** Exact stored credentials supplement credential-shaped redaction, including nonstandard keys. */
    fun redactor(context: Context): LogExportRedactor {
        // EncryptedSharedPreferences.all tries to decrypt plaintext endpoint definitions too.
        val ids = ModelEndpointStateGenerationStore.get(context).credentialIdsForExport()
        return redactor(ids) { file, key ->
            EncryptedPreferences.getEncryptedPreferenceOrNull(context, file, key) ?: throw CredentialUnavailable()
        }
    }

    internal fun redactor(ids: Set<String>, read: (String, String) -> String): LogExportRedactor =
        LogExportRedactor(ids.map { read("api_endpoint", it + "_api_key") } + read("api", "api_key"))
}
