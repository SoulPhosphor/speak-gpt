package org.teslasoft.assistant.conversation.voice

import android.content.Intent
import android.content.IntentFilter
import android.net.Uri

/** Explicit owner; data keeps another chat from replacing a PendingIntent. */
data class SessionOwner(val chatId: String, val sessionId: String) {
    fun putInto(intent: Intent): Intent = intent
        .putExtra("conversation_chat_id", chatId)
        .putExtra("conversation_session_id", sessionId)
        .setData(Uri.Builder().scheme(SCHEME).authority(AUTHORITY)
            .appendPath(chatId).appendPath(sessionId).build())
    companion object {
        private const val SCHEME = "conversation"
        private const val AUTHORITY = "hang-up"

        /**
         * A receiver's filter for [action] sent with [putInto]. The owner's data
         * is part of every such intent, and a filter without a data scheme never
         * matches an intent that has data.
         */
        fun filterFor(action: String): IntentFilter = IntentFilter(action).apply {
            addDataScheme(SCHEME)
            addDataAuthority(AUTHORITY, null)
        }

        fun from(intent: Intent?): SessionOwner? {
            val chat = intent?.getStringExtra("conversation_chat_id")?.takeIf { it.isNotBlank() } ?: return null
            val session = intent.getStringExtra("conversation_session_id")?.takeIf { it.isNotBlank() } ?: return null
            return SessionOwner(chat, session)
        }
    }
}
