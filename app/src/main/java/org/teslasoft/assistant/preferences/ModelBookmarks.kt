package org.teslasoft.assistant.preferences

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.teslasoft.assistant.conversation.responsegroups.*

/** Per-model details live outside the response envelope, just like ordinary bookmarks.
 * The row mirrors the first bookmark for existing navigation, search and older readers. */
object ModelBookmarks {
    const val KEY = "modelBookmarks"
    private val gson = Gson()
    private val type = object : TypeToken<LinkedHashMap<String, HashMap<String, Any>>>() {}.type

    fun group(row: Map<String, Any>): ResponseGroup? =
        if (ResponseGroupCodec.KEY !in row) null else (ResponseGroupCodec.read(row) as? ResponseGroupRead.Valid)?.group

    fun read(row: Map<String, Any>, group: ResponseGroup): LinkedHashMap<String, HashMap<String, Any>> {
        if (!MessageBookmarks.isBookmarked(row)) return linkedMapOf()
        val encoded = row[KEY] as? String
        if (encoded != null) {
            val stored = runCatching { gson.fromJson<LinkedHashMap<String, HashMap<String, Any>>>(encoded, type) }.getOrNull()
            if (!stored.isNullOrEmpty()) return stored
        }
        // Older bookmarks predate model IDs. Keep the original title, notes and number.
        val legacy = hashMapOf<String, Any>()
        MessageBookmarks.copy(row, legacy)
        legacy.remove(KEY)
        return linkedMapOf(group.primarySlotId to legacy)
    }

    fun selected(row: Map<String, Any>): Boolean {
        if (!MessageBookmarks.isBookmarked(row)) return false
        val group = group(row) ?: return true
        return group.foregroundSlotId in read(row, group)
    }

    fun update(row: HashMap<String, Any>, slot: String?, details: Map<String, Any>?) {
        if (slot == null) {
            MessageBookmarks.set(row, false)
            if (details != null) MessageBookmarks.copy(details, row)
            return
        }
        val group = requireNotNull(group(row))
        require(group.slots.any { it.slotId == slot })
        val marks = read(row, group)
        if (details == null) marks.remove(slot) else marks[slot] = HashMap(details)
        MessageBookmarks.set(row, false)
        if (marks.isNotEmpty()) {
            MessageBookmarks.copy(marks.values.first(), row)
            row[KEY] = gson.toJson(marks)
        }
    }
}
