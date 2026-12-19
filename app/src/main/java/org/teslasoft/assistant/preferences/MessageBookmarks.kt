package org.teslasoft.assistant.preferences

/**
 * User bookmarks belong to the message record, independently of reply versions.
 *
 * A bookmark may carry a title, notes and a number. They are stored on the
 * same message record as the bookmark itself, so they are saved, backed up
 * and restored with the chat. A blank title always shows as "Bookmark N",
 * where N is the bookmark's number.
 */
object MessageBookmarks {
    const val KEY = "bookmark"
    const val KEY_TITLE = "bookmarkTitle"
    const val KEY_NOTES = "bookmarkNotes"
    const val KEY_NUMBER = "bookmarkNumber"

    private val DETAIL_KEYS = listOf(KEY_TITLE, KEY_NOTES, KEY_NUMBER, ModelBookmarks.KEY)

    fun isBookmarked(message: Map<String, *>): Boolean =
        message[KEY] == true || message[KEY]?.toString() == "true"

    /** Removing a bookmark also removes its title, notes and number. */
    fun set(message: MutableMap<String, Any>, bookmarked: Boolean) {
        if (bookmarked) message[KEY] = true else {
            message.remove(KEY)
            DETAIL_KEYS.forEach(message::remove)
        }
    }

    fun title(message: Map<String, *>): String = message[KEY_TITLE]?.toString().orEmpty()

    fun notes(message: Map<String, *>): String = message[KEY_NOTES]?.toString().orEmpty()

    /** The stored number, or null for a bookmark that was never numbered. */
    fun number(message: Map<String, *>): Int? = when (val value = message[KEY_NUMBER]) {
        is Number -> value.toInt()
        null -> null
        else -> value.toString().toDoubleOrNull()?.toInt()
    }?.takeIf { it > 0 }

    /** A bookmark has something to show once it was numbered or given a title or notes. */
    fun hasDetails(message: Map<String, *>): Boolean =
        isBookmarked(message) && (number(message) != null || title(message).isNotBlank() || notes(message).isNotBlank())

    /** One more than the highest number in use, and never lower than the
     *  number of bookmarks the chat would then have. */
    fun nextNumber(messages: List<Map<String, *>>): Int {
        val bookmarks = messages.filter(::isBookmarked)
        val highest = bookmarks.mapNotNull(::number).maxOrNull() ?: 0
        return maxOf(highest, bookmarks.size) + 1
    }

    /**
     * The number each bookmark shows, by its index in [messages]. A stored
     * number is kept; a bookmark without one is numbered by its order among
     * the chat's bookmarks.
     */
    fun displayNumbers(messages: List<Map<String, *>>): Map<Int, Int> {
        val result = LinkedHashMap<Int, Int>()
        var order = 0
        messages.forEachIndexed { index, message ->
            if (isBookmarked(message)) {
                order++
                result[index] = number(message) ?: order
            }
        }
        return result
    }

    /** Writes a bookmark's title, notes and number; blank text is not stored. */
    fun setDetails(message: MutableMap<String, Any>, title: String, notes: String, number: Int) {
        message[KEY] = true
        if (title.isBlank()) message.remove(KEY_TITLE) else message[KEY_TITLE] = title.trim()
        if (notes.isBlank()) message.remove(KEY_NOTES) else message[KEY_NOTES] = notes
        message[KEY_NUMBER] = number
    }

    /** Carries a bookmark and its details to a new record of the same turn. */
    fun copy(from: Map<String, *>, to: MutableMap<String, Any>) {
        if (!isBookmarked(from)) return
        to[KEY] = true
        DETAIL_KEYS.forEach { key -> from[key]?.let { to[key] = it } }
    }

    /** Values that can be put back exactly after a failed save. */
    fun snapshot(message: Map<String, *>): Map<String, Any?> =
        (listOf(KEY) + DETAIL_KEYS).associateWith { message[it] }

    fun restore(message: MutableMap<String, Any>, snapshot: Map<String, Any?>) {
        snapshot.forEach { (key, value) -> if (value == null) message.remove(key) else message[key] = value }
    }

    /** The storage callback must roll back failed writes before returning false. */
    fun toggleAndSave(message: MutableMap<String, Any>, save: (bookmarkChanged: Boolean) -> Boolean): Boolean {
        val previous = snapshot(message)
        set(message, !isBookmarked(message))
        if (save(true)) return true
        restore(message, previous)
        return false
    }
}
