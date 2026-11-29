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
}
