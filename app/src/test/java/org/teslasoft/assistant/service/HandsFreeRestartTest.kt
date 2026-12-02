package org.teslasoft.assistant.service
import android.app.Application
import android.app.Service
import android.content.Intent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.ui.activities.ChatSession
import org.teslasoft.assistant.ui.activities.ChatSessionRegistry
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class HandsFreeRestartTest {
    @Test fun memorySamplingNamesCurrentWorkAndIgnoresACompletedRequestsDispatchFlag() {
        val controller = Robolectric.buildService(HandsFreeService::class.java).create()
        val session = ChatSession(controller.get())
        try {
            ChatSessionRegistry.register(session)
            session.providerRequestDispatched = true
            assertEquals("", ChatSessionRegistry.memorySamplingActivity())
            session.isRecording = true
            assertEquals("listening", ChatSessionRegistry.memorySamplingActivity())
            session.transcriptionInProgress = true
            assertEquals("transcribing", ChatSessionRegistry.memorySamplingActivity())
            session.transcriptionInProgress = false
            session.isRecording = false
            assertEquals("", ChatSessionRegistry.memorySamplingActivity())
            session.readbackKeepAliveActive = true
            assertEquals("reading reply aloud", ChatSessionRegistry.memorySamplingActivity())
            session.readbackKeepAliveActive = false
            assertEquals("", ChatSessionRegistry.memorySamplingActivity())
        } finally {
            session.close()
            controller.destroy()
        }
    }

    @Test fun aScreenlessTranscriptionChangesTheActualNotificationTitle() {
        val controller = Robolectric.buildService(HandsFreeService::class.java).create()
        val service = controller.get()
        val session = ChatSession(service).apply { chatId = "transcription-test"; setHandsFreeEngaged(true) }
        try {
            ChatSessionRegistry.microphoneWanted(session)
            HandsFreeService.start(service, session.owner, "Chat")
            service.onStartCommand(shadowOf(service.application).nextStartedService, 0, 1)
            session.isRecording = true
            session.transcriptionInProgress = true
            session.showHandsFreePhase()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            val manager = service.getSystemService(android.app.NotificationManager::class.java)
            val notification = shadowOf(manager).allNotifications.single()
            assertEquals("Transcribing", notification.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString())
        } finally {
            session.transcriptionInProgress = false
            session.isRecording = false
            HandsFreeService.stop(service, session.owner)
            session.close()
            controller.destroy()
        }
    }

    @Test fun aNewSessionForTheSameChatStartsListeningAndAnOldOwnerCannotStopIt() {
        val controller = Robolectric.buildService(HandsFreeService::class.java).create()
        val service = controller.get()
        val first = ChatSession(service).apply { chatId = "same-chat"; setHandsFreeEngaged(true) }
        val next = ChatSession(service).apply { chatId = "same-chat" }
        val oldOwner = first.owner
        try {
            ChatSessionRegistry.microphoneWanted(first)
            HandsFreeService.start(service, first.owner, "Chat")
            service.onStartCommand(shadowOf(service.application).nextStartedService, 0, 1)
            HandsFreeService.showPhase(service, first.owner, org.teslasoft.assistant.conversation.voice.HandsFreePhase.GENERATING)
            shadowOf(android.os.Looper.getMainLooper()).idle()
            next.setHandsFreeEngaged(true)
            ChatSessionRegistry.microphoneWanted(next)
            HandsFreeService.start(service, next.owner, "Chat")
            service.onStartCommand(shadowOf(service.application).nextStartedService, 0, 2)
            assertEquals("Listening", shadowOf(service).lastForegroundNotification!!.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString())
            HandsFreeService.stop(service, oldOwner)
            assertTrue(HandsFreeService.runningFor(next.owner))
            assertNull(HandsFreeService.sharedNotification(oldOwner))
            assertNotNull(HandsFreeService.sharedNotification(next.owner))
        } finally {
            HandsFreeService.stop(service, next.owner)
            first.close(); next.close(); controller.destroy()
        }
    }
    @Test fun nullAndPendingNonNullCommandsFromADeadProcessTakeNoForegroundOrLocks() {
        val controller = Robolectric.buildService(HandsFreeService::class.java).create(); val service = controller.get()
        try {
            val pending = Intent().putExtra("chatId", "old-chat").putExtra("sessionId", "dead-process-session")
            for (command in listOf(null, pending)) {
                assertEquals(Service.START_NOT_STICKY, service.onStartCommand(command, Service.START_FLAG_RETRY, 1))
                assertNull(shadowOf(service).lastForegroundNotification)
                val resources = HandsFreeService.connectionDiagnostics()
                assertFalse(resources.serviceRunning); assertFalse(resources.wakeLockHeld); assertFalse(resources.wifiLockHeld)
            }
        } finally { controller.destroy() }
    }
    @Test fun aFreshCancelledRequestDoesNotLeaveAForegroundStartupObligationForAndroid() {
        val controller = Robolectric.buildService(HandsFreeService::class.java).create()
        val service = controller.get()
        val live = ChatSession(service).apply { chatId = "fresh"; setHandsFreeEngaged(true) }
        var started: Intent? = null
        val caller = object : android.content.ContextWrapper(service) {
            override fun startForegroundService(intent: Intent): android.content.ComponentName? = throw AssertionError("a stale command must never inherit a foreground obligation")
            override fun startService(intent: Intent): android.content.ComponentName {
                started = intent
                return android.content.ComponentName(packageName, HandsFreeService::class.java.name)
            }
        }
        try {
            ChatSessionRegistry.microphoneWanted(live); HandsFreeService.start(caller, live.owner, "Fresh")
            assertNotNull(started); HandsFreeService.stop(caller, live.owner)
            assertEquals(Service.START_NOT_STICKY, service.onStartCommand(started, 0, 1))
            assertNull(shadowOf(service).lastForegroundNotification)
            assertFalse(HandsFreeService.connectionDiagnostics().wakeLockHeld)
            assertFalse(HandsFreeService.connectionDiagnostics().wifiLockHeld)
        } finally { HandsFreeService.stop(caller, live.owner); live.close(); controller.destroy() }
    }

    @Test fun aSameChatWithADifferentSessionCannotBorrowTheNewSessionsStartLease() {
        val controller = Robolectric.buildService(HandsFreeService::class.java).create(); val service = controller.get()
        val live = ChatSession(service).apply { chatId = "same-chat"; setHandsFreeEngaged(true) }
        try {
            ChatSessionRegistry.microphoneWanted(live); HandsFreeService.start(service, live.owner, "Chat")
            val old = Intent().putExtra("chatId", live.chatId).putExtra("sessionId", "previous-session")
            assertEquals(Service.START_NOT_STICKY, service.onStartCommand(old, 0, 1))
            assertNull(shadowOf(service).lastForegroundNotification); assertFalse(HandsFreeService.isRunning)
        } finally { HandsFreeService.stop(service, live.owner); live.close(); controller.destroy() }
    }

    /**
     * Android 16 keeps a promoted ongoing call notification open in the shade,
     * so the status, the chat and Hang Up show without expanding it. Each
     * condition Android checks before promoting it is asserted here.
     */
    @Config(sdk = [36])
    @Test fun theConversationNotificationQualifiesToStayOpenInTheShade() {
        val controller = Robolectric.buildService(HandsFreeService::class.java).create()
        val service = controller.get()
        val session = ChatSession(service).apply { chatId = "open-in-shade"; setHandsFreeEngaged(true) }
        try {
            ChatSessionRegistry.microphoneWanted(session)
            HandsFreeService.start(service, session.owner, "Trip plans")
            service.onStartCommand(shadowOf(service.application).nextStartedService, 0, 1)
            val notification = shadowOf(service).lastForegroundNotification!!
            val extras = notification.extras
            assertEquals("the status is its title", "Listening", extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString())
            assertEquals("Trip plans", extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString())
            assertTrue("promotion is requested", extras.getBoolean("android.requestPromotedOngoing"))
            assertEquals("an ongoing call", android.app.Notification.CallStyle::class.java.name, extras.getString(android.app.Notification.EXTRA_TEMPLATE))
            assertEquals(android.app.Notification.CallStyle.CALL_TYPE_ONGOING, extras.getInt(android.app.Notification.EXTRA_CALL_TYPE))
            assertTrue("ongoing", notification.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0)
            assertFalse("not colorized", extras.getBoolean(android.app.Notification.EXTRA_COLORIZED))
            @Suppress("DEPRECATION")
            assertTrue("no custom views", notification.contentView == null && notification.bigContentView == null)
            assertTrue("Hang Up", notification.actions.orEmpty().any { it.title.toString() == "Hang Up" })
            assertEquals("the permission Android requires for promotion is declared",
                android.content.pm.PackageManager.PERMISSION_GRANTED,
                service.packageManager.checkPermission("android.permission.POST_PROMOTED_NOTIFICATIONS", service.packageName))
            HandsFreeService.showPhase(service, session.owner, org.teslasoft.assistant.conversation.voice.HandsFreePhase.READING)
            shadowOf(android.os.Looper.getMainLooper()).idle()
            val reading = HandsFreeService.sharedNotification(session.owner)!!
            assertEquals("Reading Reply Aloud", reading.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString())
            assertTrue(reading.extras.getBoolean("android.requestPromotedOngoing"))
        } finally {
            HandsFreeService.stop(service, session.owner)
            session.close(); controller.destroy()
        }
    }
}
