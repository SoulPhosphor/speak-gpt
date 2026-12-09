package org.teslasoft.assistant.providers

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import java.util.WeakHashMap

/** Last authoritative discovery, used for local warnings without probing every favorite. */
class ProviderAvailabilityStore internal constructor(private val prefs: SharedPreferences) {
    fun remember(endpointId: String, modelId: String, host: String, path: String, available: Set<String>?,
                 startedAtNanos: Long = System.nanoTime()) {
        if (available == null) return // A failed/partial check cannot erase a confirmed result.
        synchronized(observations) {
            val key = key(endpointId, modelId, host, path)
            val latest = observations.getOrPut(prefs) { HashMap() }
            if ((latest[key] ?: Long.MIN_VALUE) > startedAtNanos) return
            latest[key] = startedAtNanos
            prefs.edit().putString(key,
                JSONArray(available.map { it.lowercase() }.sorted()).toString()).apply()
        }
    }

    fun known(endpointId: String, modelId: String, host: String, path: String): Set<String>? {
        val raw = prefs.getString(key(endpointId, modelId, host, path), null) ?: return null
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapTo(HashSet()) { array.getString(it).lowercase() }
        }.getOrNull()
    }

    private fun key(endpointId: String, modelId: String, host: String, path: String): String =
        JSONArray(listOf(endpointId, modelId, host.trimEnd('/'),
            path.ifBlank { ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH })).toString()

    companion object {
        // Request ordering is process-local. Persisted discovery remains useful
        // after restart without carrying obsolete coroutine generations with it.
        private val observations = WeakHashMap<SharedPreferences, MutableMap<String, Long>>()
        fun get(context: Context) = ProviderAvailabilityStore(
            SecurePrefs.get(context.applicationContext, "provider_availability")
        )
    }
}
