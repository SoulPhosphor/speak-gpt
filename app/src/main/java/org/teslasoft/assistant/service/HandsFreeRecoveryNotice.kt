/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import org.teslasoft.assistant.R
import org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryRules
import org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryStore
import org.teslasoft.assistant.ui.activities.ChatActivity

/**
 * The Conversation Interrupted notification: Android ended the app while a
 * hands-free conversation was running. Tapping it opens that chat, which
 * recovers the conversation; dismissing it withdraws the recovery (the chat
 * itself is not touched).
 */
object HandsFreeRecoveryNotice {
    private const val NOTIFICATION_ID = 9924
    private const val CHANNEL_ID = "hands_free_channel"

    /** Posts the notification when a recovery is due and not yet announced. */
    fun postIfDue(context: Context, conversationRunning: Boolean) {
        val app = context.applicationContext
        val state = HandsFreeRecoveryStore.read(app)
        if (!HandsFreeRecoveryRules.notifiesAfterRestart(state, conversationRunning) || state == null) return
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) return
        val open = PendingIntent.getActivity(
            app, 2,
            Intent(app, ChatActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("chatId", state.chatId)
                .putExtra("name", state.chatName)
                .setData(android.net.Uri.Builder().scheme("conversation").authority("interrupted-open")
                    .appendPath(state.chatId).appendPath(state.interruptionId).build()),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val interruptedOwner = org.teslasoft.assistant.conversation.voice.SessionOwner(state.chatId, state.interruptionId)
        val dismissed = PendingIntent.getBroadcast(
            app, 3,
            interruptedOwner.putInto(Intent(app, Dismissed::class.java)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_microphone)
            .setContentTitle(app.getString(R.string.hands_free_interrupted_title))
            .setContentText(app.getString(R.string.hands_free_interrupted_text))
            .setContentIntent(open)
            .setDeleteIntent(dismissed)
            .setAutoCancel(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        try {
            HandsFreeRecoveryStore.announce(app, state.interruptionId) { nm.notify(NOTIFICATION_ID, notification) }
        } catch (_: Throwable) { /* without notification permission the next opening still recovers */ }
    }

    /** The recovery began or was withdrawn: the notification goes. */
    fun cancel(context: Context) {
        try {
            context.applicationContext.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        } catch (_: Throwable) { }
    }

    /** The user dismissed the notification: no automatic recovery. */
    class Dismissed : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent?) {
            val owner = org.teslasoft.assistant.conversation.voice.SessionOwner.from(intent) ?: return
            // The next opening must observe dismissal before this receiver returns.
            HandsFreeRecoveryStore.dismissed(context.applicationContext, owner.sessionId)
        }
    }
}
