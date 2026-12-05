package org.teslasoft.assistant.ui.chat.search

import org.teslasoft.assistant.conversation.responsegroups.ResponseGroupCodec
import org.teslasoft.assistant.imagegen.GeneratedImageMetadata
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.ui.adapters.chat.ChatAdapter

/**
 * Which text of each chat row Chat Search reads (owner decisions): the
 * message text the row shows, in the version that is chosen and displayed.
 * Thinking text and the other, not-displayed versions of a regenerated reply
 * are not searched. A message hidden from the AI is searched like any other.
 * Rows without message text (an image on its own, attachments only, the
 * image confirmation and progress cards) have nothing to search.
 */
object ChatSearchSource {

    /** One searchable row: [markdown] when the row draws its text from Markdown. */
    data class Row(val position: Int, val messageId: String, val text: String, val markdown: Boolean)

    fun rows(messages: List<HashMap<String, Any>>): List<Row> =
        messages.mapIndexedNotNull { position, message -> row(position, message) }

    fun row(position: Int, message: HashMap<String, Any>): Row? {
        if (message[ChatAdapter.KEY_IMAGE_CONFIRMATION] == true) return null
        if (message[ChatAdapter.KEY_IMAGE_PROGRESS] == true) return null
        val display = ChatAdapter.displayedVersion(message)
        val text = display["message"]?.toString().orEmpty()
        if (text.isBlank()) return null
        // A generated image's row shows its text only when it is a Parallel
        // Responses image with text of its own.
        val parallelImage = message.containsKey(ResponseGroupCodec.KEY) &&
            GeneratedImageMetadata.fromJson(display[GeneratedImageMetadata.KEY]?.toString())?.fileHash != null
        if (!parallelImage && text.startsWith("~file:")) return null
        return Row(position, MessageIdentity.idOf(message), text, markdown = display["isBot"] == true)
    }
}
