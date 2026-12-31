package org.teslasoft.assistant.preferences

import android.content.Context
import org.teslasoft.assistant.preferences.models.ModelIdentity

/** Independent of Recent capacity and of the profile's addition date.
 * A touch updates just one rank and the counter, never the full profile store. */
internal class FavoriteModelUsage(context: Context, scope: ModelPickerScope) {
    private val store = context.applicationContext.getSharedPreferences(
        scope.filePrefix + "favorite_model_usage", Context.MODE_PRIVATE
    )

    private fun key(id: ModelIdentity) = id.endpointId + "\u0000" + id.modelId

    fun touch(id: ModelIdentity) = synchronized(lock) {
        val last = store.getLong(COUNTER, 0L)
        if (store.getLong(key(id), -1L) != last) {
            store.edit().putLong(COUNTER, last + 1L).putLong(key(id), last + 1L).apply()
        }
    }

    fun forget(targets: Set<ModelIdentity>) = synchronized(lock) {
        val editor = store.edit()
        targets.forEach { editor.remove(key(it)) }
        editor.apply()
    }

    fun ordered(): List<ModelIdentity> = synchronized(lock) {
        store.all.entries.filter { it.key != COUNTER && it.value is Long }
            .sortedByDescending { it.value as Long }
            .mapNotNull { (key, _) ->
                val separator = key.indexOf('\u0000')
                if (separator <= 0) null else ModelIdentity(key.substring(0, separator), key.substring(separator + 1))
            }
    }

    fun restore(order: List<ModelIdentity>) = synchronized(lock) {
        val editor = store.edit().clear()
        val ids = order.distinct()
        ids.forEachIndexed { index, id -> editor.putLong(key(id), (ids.size - index).toLong()) }
        editor.putLong(COUNTER, ids.size.toLong()).apply()
    }

    private companion object {
        const val COUNTER = "sequence"
        val lock = Any()
    }
}
