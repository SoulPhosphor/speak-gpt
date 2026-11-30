package org.teslasoft.assistant.service
import kotlinx.coroutines.cancel
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.ComponentName
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.conversation.voice.SessionOwner
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class GenerationHoldsOwnershipTest {
    private val app: Context get() = RuntimeEnvironment.getApplication()
    @Test fun endingUnknownOrDuplicateWorkCannotReleaseAnotherChatsHold() {
        val a = SessionOwner("a", "a-session"); val b = SessionOwner("b", "b-session")
        try {
            assertTrue(GenerationForegroundService.begin(app, "a", "A", owner = a)); GenerationForegroundService.end(app, owner = b)
            assertEquals(1, GenerationForegroundService.diagnostics().activeGenerations)
            assertTrue(GenerationForegroundService.begin(app, "b", "B", reading = true, owner = b))
            GenerationForegroundService.end(app, reading = true, owner = b); GenerationForegroundService.end(app, reading = true, owner = b)
            assertEquals(1, GenerationForegroundService.diagnostics().activeGenerations)
        } finally { GenerationForegroundService.end(app, owner = a); GenerationForegroundService.end(app, reading = true, owner = b) }
        assertEquals(0, GenerationForegroundService.diagnostics().activeGenerations)
    }
    @org.junit.After fun acknowledgePendingStarts() {
        val controller = org.robolectric.Robolectric.buildService(GenerationForegroundService::class.java).create()
        try {
            var id = 100
            while (true) {
                val intent = org.robolectric.Shadows.shadowOf(app as Application).nextStartedService ?: break
                if (intent.component?.className == GenerationForegroundService::class.java.name)
                    controller.get().onStartCommand(intent, 0, id++)
            }
        } finally { controller.destroy() }
    }
    @Test fun workThatEndsBeforeItsStartCommandIsAcknowledgedTakesNoLocksAndStopsAfterForeground() {
        val owner = SessionOwner("a", "pending")
        val controller = org.robolectric.Robolectric.buildService(GenerationForegroundService::class.java).create()
        try {
            assertTrue(GenerationForegroundService.begin(app, "a", "A", owner = owner))
            GenerationForegroundService.end(app, owner = owner)
            assertNull("a pending foreground request is never stopped through Context.stopService", org.robolectric.Shadows.shadowOf(app as Application).nextStoppedService)
            val pending = org.robolectric.Shadows.shadowOf(app as Application).nextStartedService!!
            controller.get().onStartCommand(pending, 0, 1)
            assertNotNull(org.robolectric.Shadows.shadowOf(controller.get()).lastForegroundNotification)
            assertTrue(org.robolectric.Shadows.shadowOf(controller.get()).isStoppedBySelf)
            assertFalse(GenerationForegroundService.diagnostics().wakeLockHeld)
            assertFalse(GenerationForegroundService.diagnostics().wifiLockHeld)
        } finally { controller.destroy(); GenerationForegroundService.end(app, owner = owner) }
    }
    @Test fun anOldPendingStartCannotStopOrShowTheWrongChatForItsReplacement() {
        val a = SessionOwner("a", "old"); val b = SessionOwner("b", "new")
        val controller = org.robolectric.Robolectric.buildService(GenerationForegroundService::class.java).create()
        try {
            assertTrue(GenerationForegroundService.begin(app, "a", "A", owner = a))
            val old = org.robolectric.Shadows.shadowOf(app as Application).nextStartedService!!
            GenerationForegroundService.end(app, owner = a)
            assertTrue(GenerationForegroundService.begin(app, "b", "B", owner = b))
            val replacement = org.robolectric.Shadows.shadowOf(app as Application).nextStartedService!!
            controller.get().onStartCommand(old, 0, 1)
            assertFalse(org.robolectric.Shadows.shadowOf(controller.get()).isStoppedBySelf)
            val shown = org.robolectric.Shadows.shadowOf(controller.get()).lastForegroundNotification!!
            assertEquals("b", org.robolectric.Shadows.shadowOf(shown.contentIntent).savedIntent.getStringExtra("chatId"))
            GenerationForegroundService.end(app, owner = b)
            assertFalse("its replacement command still needs acknowledgement", org.robolectric.Shadows.shadowOf(controller.get()).isStoppedBySelf)
            controller.get().onStartCommand(replacement, 0, 2)
            assertTrue(org.robolectric.Shadows.shadowOf(controller.get()).isStoppedBySelf)
        } finally { GenerationForegroundService.end(app, owner = a); GenerationForegroundService.end(app, owner = b); controller.destroy() }
    }

    @Test fun aNewHoldForTheSameOwnerRefreshesItsChatName() {
        val owner = SessionOwner("a", "same-session")
        val controller = org.robolectric.Robolectric.buildService(GenerationForegroundService::class.java).create()
        try {
            assertTrue(GenerationForegroundService.begin(app, "a", "Old Name", owner = owner))
            assertTrue(GenerationForegroundService.begin(app, "a", "Current Name", reading = true, owner = owner))
            val old = org.robolectric.Shadows.shadowOf(app as Application).nextStartedService!!
            val latest = org.robolectric.Shadows.shadowOf(app as Application).nextStartedService!!
            controller.get().onStartCommand(old, 0, 1)
            controller.get().onStartCommand(latest, 0, 2)
            val shown = org.robolectric.Shadows.shadowOf(controller.get()).lastForegroundNotification!!
            assertEquals("Current Name", org.robolectric.Shadows.shadowOf(shown.contentIntent).savedIntent.getStringExtra("name"))
        } finally {
            GenerationForegroundService.end(app, owner = owner)
            GenerationForegroundService.end(app, reading = true, owner = owner)
            controller.destroy()
        }
    }

    @Test fun aRefusedStartAndItsLaterCleanupNeverDecrementAnotherChatsHold() {
        val a = SessionOwner("a", "a-session"); val b = SessionOwner("b", "b-session")
        val refused = object : ContextWrapper(app) {
            override fun startForegroundService(service: Intent): ComponentName? = throw SecurityException("fixture refusal")
        }
        try {
            assertTrue(GenerationForegroundService.begin(app, "a", "A", owner = a))
            assertFalse(GenerationForegroundService.begin(refused, "b", "B", owner = b)); GenerationForegroundService.end(app, owner = b)
            assertEquals(1, GenerationForegroundService.diagnostics().activeGenerations)
        } finally { GenerationForegroundService.end(app, owner = a) }
    }

    /** A parallel response's keep-alive names the chat's conversation, so its notification's Hang Up reaches it. */
    @Test fun aParallelResponsesKeepAliveBelongsToItsChatsConversation() {
        val conversation = SessionOwner("parallel-chat", "the-chats-session")
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob())
        try {
            val coordinator = org.teslasoft.assistant.conversation.parallel.ParallelRuntime.forChat(app, "parallel-chat", scope,
                canonicalSourcesChanged = {}, confirmImage = { _, _ -> false }, keepAliveOwner = { conversation })
            val field = coordinator.javaClass.getDeclaredField("keepAlive").apply { isAccessible = true }
            @Suppress("UNCHECKED_CAST")
            val lease = (field.get(coordinator) as (org.teslasoft.assistant.conversation.responsegroups.ResponseGroupTarget) -> AutoCloseable)
                .invoke(org.teslasoft.assistant.conversation.responsegroups.ResponseGroupTarget("parallel-chat", "reply", "group"))
            val started = org.robolectric.Shadows.shadowOf(app as Application).peekNextStartedService()!!
            assertEquals("the chat's own conversation", conversation.sessionId, started.getStringExtra("sessionId"))
            lease.close()
            assertEquals(0, GenerationForegroundService.diagnostics().activeGenerations)
        } finally { scope.cancel() }
    }
}
