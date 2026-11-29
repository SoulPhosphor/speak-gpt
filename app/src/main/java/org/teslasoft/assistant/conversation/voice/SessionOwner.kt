package org.teslasoft.assistant.conversation.voice

import android.content.Intent
import android.net.Uri

/** Explicit owner; data keeps another chat from replacing a PendingIntent. */
data class SessionOwner(val chatId: String, val sessionId: String) {
    fun putInto(intent: Intent): Intent = intent
        .putExtra("conversation_chat_id", chatId)
        .putExtra("conversation_session_id", sessionId)
        .setData(Uri.Builder().scheme("conversation").authority("hang-up")
            .appendPath(chatId).appendPath(sessionId).build())
    companion object {
        fun from(intent: Intent?): SessionOwner? {
            val chat = intent?.getStringExtra("conversation_chat_id")?.takeIf { it.isNotBlank() } ?: return null
            val session = intent.getStringExtra("conversation_session_id")?.takeIf { it.isNotBlank() } ?: return null
            return SessionOwner(chat, session)
        }
    }
}
