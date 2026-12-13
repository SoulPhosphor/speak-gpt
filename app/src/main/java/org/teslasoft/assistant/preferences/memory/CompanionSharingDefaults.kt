package org.teslasoft.assistant.preferences.memory

import android.content.Context

/** A template copied once when a new card is created. Never consulted during retrieval. */
object CompanionSharingDefaults {
    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences("companion_memory_defaults", Context.MODE_PRIVATE)

    fun read(context: Context): CompanionSharing = prefs(context).let {
        CompanionSharing(audience = it.getString("audience", null).orEmpty(),
            readers = it.getStringSet("readers", emptySet()).orEmpty().toList()).normalized()
    }

    fun save(context: Context, template: CompanionSharing) {
        val value = template.normalized()
        prefs(context).edit().putString("audience", value.audience)
            .putStringSet("readers", value.readers.toSet()).apply()
    }
}
