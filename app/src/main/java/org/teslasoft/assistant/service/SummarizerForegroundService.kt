/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.service

import org.teslasoft.assistant.util.summarizer.SummaryWorkQueue

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Logger
import org.teslasoft.assistant.ui.activities.ChatActivity
import org.teslasoft.assistant.util.summarizer.SummarizerController
import org.teslasoft.assistant.util.summarizer.SummarizerControllerRegistry
import java.util.concurrent.ConcurrentHashMap

/** Foreground lifetime and notification surface for active summary work. */
class SummarizerForegroundService : Service() {
    companion object {
        private const val TAG = "SummarizerService"
        private const val CHANNEL_ID = "summarizer_operations"
        private const val NOTIFICATION_ID = 9931
        private const val ACTION_UPDATE = "summarizer.update"
        private const val ACTION_CANCEL = "summarizer.cancel"
        private const val EXTRA_CHAT_ID = "chatId"
        private const val EXTRA_CHAT_NAME = "chatName"
        private const val EXTRA_KIND = "kind"
        private data class Notice(
            val name: String,
            val kind: SummarizerController.OperationKind,
            /** Compaction or Chat Outline progress, 0-100; null for the Summarizer. */
            val percent: Int? = null
        )
        private val active = ConcurrentHashMap<String, Notice>()
        /** The chat the notification currently shows. */
        @Volatile private var shownChatId: String? = null

        // Keep the same foreground service while the next chat validates its snapshot.
        private var handingOff = false

        internal fun finishHandoff(context: Context) {
            if (!handingOff || SummaryWorkQueue.busy) return
            handingOff = false
            stopIfIdle(context)
        }

        private fun stopIfIdle(context: Context) {
            synchronized(lifecycleLock) {
                if (pendingStarts != 0 || active.isNotEmpty() || handingOff) return
                shownChatId = null
                try { context.stopService(Intent(context, SummarizerForegroundService::class.java)) }
                catch (_: Exception) { /* already stopped */ }
            }
        }

        fun begin(context: Context, chatId: String, chatName: String, kind: SummarizerController.OperationKind) {
            val percent = active[chatId]?.percent ?: 0
            active[chatId] = Notice(chatName, kind, percent)
            val transfer = handingOff
            handingOff = false
            if (transfer && (shownChatId != null || pendingStarts > 0)) {
                // An accepted start still in flight will read the current chat in onStartCommand.
                if (shownChatId == null) return
                try {
                    context.getSystemService(NotificationManager::class.java)?.notify(
                        NOTIFICATION_ID, build(context, chatId, chatName, kind, percent)
                    )
                    shownChatId = chatId
                    return
                } catch (_: Exception) { /* fall through to the normal service update */ }
            }
            val intent = Intent(context, SummarizerForegroundService::class.java)
                .setAction(ACTION_UPDATE)
                .putExtra(EXTRA_CHAT_ID, chatId)
                .putExtra(EXTRA_CHAT_NAME, chatName)
                .putExtra(EXTRA_KIND, kind.name)
            try {
                synchronized(lifecycleLock) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
                    else context.startService(intent)
                    pendingStarts++
                }
            } catch (e: Exception) {
                // The operation continues without the notification; the refusal is recorded once.
                startFailed(context, chatId, kind, e)
            }
        }

        /**
         * Starts Android accepted that have not reached [onStartCommand] yet.
         * A service started with startForegroundService must reach
         * startForeground before it is stopped, or Android ends the app; an
         * operation that ends within moments of starting leaves the stop to
         * the arriving start.
         */
        private val lifecycleLock = Any()
        private var pendingStarts = 0

        /** Operations whose keep-alive start failure was already written: once per operation. */
        private val startFailureLogged = ConcurrentHashMap<String, SummarizerController.OperationKind>()

        /** Records a keep-alive that could not start (Owner, 2026-11-25), once per operation. */
        internal fun startFailed(
            context: Context,
            chatId: String,
            kind: SummarizerController.OperationKind,
            e: Exception
        ) {
            if (startFailureLogged.put(chatId, kind) == kind) return
            try {
                Logger.logAsync(
                    context.applicationContext, "crash", TAG, "error",
                    DataSyncTimeoutLog.summarizerStartFailed(
                        DataSyncTimeoutLog.SummarizerOperation(chatId, DataSyncTimeoutLog.summarizerKind(kind.name)),
                        "${e.javaClass.name}: ${e.message?.ifBlank { null } ?: "no message"}"
                    )
                )
            } catch (_: Throwable) { /* the operation matters more than the log */ }
        }

        /** Shows a compaction's progress in its notification. */
        fun progress(context: Context, chatId: String, percent: Int) {
            val notice = active[chatId] ?: return
            if (notice.percent == percent) return
            active[chatId] = notice.copy(percent = percent)
            if (shownChatId != chatId) return
            try {
                context.getSystemService(NotificationManager::class.java)?.notify(
                    NOTIFICATION_ID,
                    build(context, chatId, notice.name, notice.kind, percent)
                )
            } catch (_: Exception) { /* the operation continues without the update */ }
        }

        private fun build(
            context: Context,
            chatId: String,
            chatName: String,
            kind: SummarizerController.OperationKind,
            percent: Int?
        ): Notification {
            val open = PendingIntent.getActivity(
                context,
                31,
                Intent(context, ChatActivity::class.java)
                    .putExtra("chatId", chatId)
                    .putExtra("name", chatName)
                    .setAction(Intent.ACTION_VIEW),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val cancel = PendingIntent.getService(
                context,
                32,
                Intent(context, SummarizerForegroundService::class.java)
                    .setAction(ACTION_CANCEL)
                    .putExtra(EXTRA_CHAT_ID, chatId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val text = context.getString(
                when (kind) {
                    SummarizerController.OperationKind.COMPACTING -> R.string.compaction_notification_text
                    SummarizerController.OperationKind.OUTLINING -> R.string.outline_notification_text
                    SummarizerController.OperationKind.SUMMARIZING -> R.string.summarizer_notification_text
                },
                chatName.ifBlank { context.getString(R.string.label_untitled_chat) }
            )
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_subject)
                .setContentTitle(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(open)
                .addAction(0, context.getString(R.string.btn_cancel), cancel)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            if (percent != null) {
                // Matches the compaction or outline pop-up: its title, its
                // status line, the percentage done and a bar filled to it.
                builder.setContentTitle(context.getString(
                    when (kind) {
                        SummarizerController.OperationKind.OUTLINING -> R.string.outline_dialog_title
                        SummarizerController.OperationKind.SUMMARIZING -> R.string.status_shade_summarizing_title
                        SummarizerController.OperationKind.COMPACTING -> R.string.compaction_dialog_title
                    }
                ))
                    .setContentText(context.getString(R.string.compaction_dialog_processing))
                    .setSubText(context.getString(R.string.compaction_dialog_percent, percent))
                    .setProgress(100, percent, false)
            }
            return builder.build()
        }

        fun end(context: Context, chatId: String) {
            active.remove(chatId)
            startFailureLogged.remove(chatId)
            val remaining = active.entries.firstOrNull()
            if (remaining == null) {
                handingOff = SummaryWorkQueue.queued.value > 0
                stopIfIdle(context)
            } else {
                begin(context, remaining.key, remaining.value.name, remaining.value.kind)
            }
        }
    }

    /** Android's time limit was reached for this run: logged once, and the keep-alive already released. */
    private var timedOut = false
    /** Whether an earlier start reached the foreground and still holds it. Main thread. */
    private var inForeground = false

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Android's background execution time limit for data-sync services
     * (Android 15 and later). The service must stop within seconds or Android
     * crashes the app. Only the keep-alive stops: the operations are not
     * cancelled, and their own paths still report how they end.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        if (timedOut) return
        timedOut = true
        // The notification goes with the keep-alive: later progress of an operation still running must not
        // post it again. The operations themselves stay listed, so a later start shows them again.
        shownChatId = null
        try {
            val operations = active.entries.map {
                DataSyncTimeoutLog.SummarizerOperation(it.key, DataSyncTimeoutLog.summarizerKind(it.value.kind.name))
            }
            Logger.logCrashDurable(applicationContext, TAG, "warning", DataSyncTimeoutLog.summarizer(operations))
        } catch (_: Throwable) { /* the stop below matters more than the log */ }
        stopForegroundCompat()
        stopSelf()
    }

    @Suppress("DEPRECATION")
    private fun stopForegroundCompat() {
        inForeground = false
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE)
            else stopForeground(true)
        } catch (_: Exception) { /* already stopped */ }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val chatId = intent?.getStringExtra(EXTRA_CHAT_ID).orEmpty()
        if (intent?.action == ACTION_CANCEL) {
            SummarizerControllerRegistry.cancel(chatId)
            return START_NOT_STICKY
        }
        createChannel()
        val chatName = intent?.getStringExtra(EXTRA_CHAT_NAME).orEmpty()
        val kind = runCatching {
            SummarizerController.OperationKind.valueOf(intent?.getStringExtra(EXTRA_KIND).orEmpty())
        }.getOrDefault(SummarizerController.OperationKind.COMPACTING)
        val next = if (chatId !in active.keys) active.entries.firstOrNull() else null
        val notification = if (next != null) notification(next.key, next.value.name, next.value.kind)
            else notification(chatId, chatName, kind)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else startForeground(NOTIFICATION_ID, notification)
            timedOut = false
            inForeground = true
        } catch (e: Exception) {
            if (chatId.isNotBlank()) startFailed(this, chatId, kind, e)
            // A keep-alive already in the foreground for another operation keeps protecting it.
            if (!inForeground) stopSelf()
        }
        synchronized(lifecycleLock) {
            pendingStarts = (pendingStarts - 1).coerceAtLeast(0)
            // Every operation ended while this start was on its way: stop now that it may be stopped.
            if (pendingStarts == 0 && active.isEmpty() && !handingOff) {
                shownChatId = null
                stopForegroundCompat()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.summarizer_notification_channel),
                    NotificationManager.IMPORTANCE_LOW
                ).apply { setShowBadge(false); setSound(null, null) }
            )
        }
    }

    private fun notification(
        chatId: String,
        chatName: String,
        kind: SummarizerController.OperationKind
    ): Notification {
        shownChatId = chatId
        return build(this, chatId, chatName, kind, active[chatId]?.percent)
    }
}
