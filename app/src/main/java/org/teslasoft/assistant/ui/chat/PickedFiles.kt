package org.teslasoft.assistant.ui.chat

import android.content.Intent
import android.net.Uri

/** The files a system picker returned: one, or several when it allowed choosing more than one. */
object PickedFiles {
    /** In the order picked, each once. */
    fun uris(data: Intent?): List<Uri> {
        val clip = data?.clipData
        val picked = if (clip != null && clip.itemCount > 0) {
            (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        } else {
            listOfNotNull(data?.data)
        }
        return picked.distinct()
    }
}
