package org.teslasoft.assistant.service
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
@Config(manifest = Config.NONE, sdk = [28], application = Application::class)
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
    @Test fun releasingTheLastHoldCannotStopAReplacementAcquiredOnAnotherThread() {
        val a = SessionOwner("a", "old"); val b = SessionOwner("b", "new")
        val reachedStop = java.util.concurrent.CountDownLatch(1)
        val allowStop = java.util.concurrent.CountDownLatch(1)
        val beganReplacement = java.util.concurrent.CountDownLatch(1)
        val failures = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
        val events = java.util.Collections.synchronizedList(mutableListOf<String>())
        val context = object : ContextWrapper(app) {
            override fun startForegroundService(service: Intent): ComponentName {
                if (service.getStringExtra("chatId") == "b") { events.add("start B"); beganReplacement.countDown() }
                return ComponentName(packageName, GenerationForegroundService::class.java.name)
            }
            override fun stopService(service: Intent): Boolean {
                reachedStop.countDown()
                check(allowStop.await(10, java.util.concurrent.TimeUnit.SECONDS))
                events.add("stop finished")
                return true
            }
        }
        assertTrue(GenerationForegroundService.begin(context, "a", "A", owner = a))
        val ending = Thread { try { GenerationForegroundService.end(context, owner = a) } catch (e: Throwable) { failures.add(e) } }
        val starting = Thread { try { GenerationForegroundService.begin(context, "b", "B", owner = b) } catch (e: Throwable) { failures.add(e) } }
        try {
            ending.start(); assertTrue(reachedStop.await(10, java.util.concurrent.TimeUnit.SECONDS)); starting.start()
            val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10)
            while (starting.state != Thread.State.BLOCKED && beganReplacement.count > 0 && System.nanoTime() < deadline) Thread.yield()
            assertEquals("the replacement must wait until the previous stop is dispatched", Thread.State.BLOCKED, starting.state)
        } finally {
            allowStop.countDown(); ending.join(10000); starting.join(10000)
            GenerationForegroundService.end(context, owner = b)
        }
        assertTrue(failures.toString(), failures.isEmpty()); assertFalse(ending.isAlive); assertFalse(starting.isAlive)
        assertTrue(events.toString(), events.indexOf("stop finished") < events.indexOf("start B"))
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
}
