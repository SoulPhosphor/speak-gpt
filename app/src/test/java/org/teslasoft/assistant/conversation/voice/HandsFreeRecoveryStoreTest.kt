package org.teslasoft.assistant.conversation.voice
import android.app.Application
import org.junit.Assert.*
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class HandsFreeRecoveryStoreTest {
    private val app get() = RuntimeEnvironment.getApplication()
    @After fun clear() { HandsFreeRecoveryStore.clear(app) }
    private fun drain() {
        val done = CountDownLatch(1); HandsFreeRecoveryStore.later { done.countDown() }
        assertTrue(done.await(10, TimeUnit.SECONDS))
    }
    @Test fun queuedStartCannotRecreateRecoveryAfterItsSessionWasStopped() {
        val entered = CountDownLatch(1); val release = CountDownLatch(1)
        HandsFreeRecoveryStore.later { entered.countDown(); release.await(10, TimeUnit.SECONDS) }
        assertTrue(entered.await(10, TimeUnit.SECONDS))
        try {
            HandsFreeRecoveryStore.laterFor("chat", "stopped") { HandsFreeRecoveryStore.started(app, "chat", "Chat", "stopped") }
            HandsFreeRecoveryStore.clearFor(app, "chat", "stopped")
        } finally { release.countDown() }
        drain(); assertNull(HandsFreeRecoveryStore.read(app))
    }
    @Test fun stoppingAnOlderSessionAndDeletingAnotherChatLeaveTheNewSessionAlone() {
        HandsFreeRecoveryStore.started(app, "chat", "Chat", "new")
        HandsFreeRecoveryStore.clearFor(app, "chat", "old"); HandsFreeRecoveryStore.chatsRemoved(app, setOf("other"))
        assertEquals("new", HandsFreeRecoveryStore.read(app)!!.ownerSessionId)
    }
    @Test fun aDismissalOrReadbackUpdateFromAnOlderInterruptionCannotChangeANewerOne() {
        HandsFreeRecoveryStore.started(app, "chat", "Chat", "new"); HandsFreeRecoveryStore.dismissed(app, "old")
        HandsFreeRecoveryStore.reading(app, "chat", HandsFreeRecoveryState.Readback(HandsFreeRecoveryState.Voice.DEVICE, "reply", "text", 4), "old")
        val state = HandsFreeRecoveryStore.read(app)!!
        assertFalse(state.dismissed); assertNull(state.readback)
        HandsFreeRecoveryStore.dismissed(app, state.interruptionId); assertFalse(HandsFreeRecoveryStore.read(app)!!.recovers)
    }
    @Test fun aNewInterruptionInTheSameSessionIgnoresTheOldDismissalAndADismissedClaimCannotRecover() {
        HandsFreeRecoveryStore.started(app, "chat", "Chat", "same-session"); val old = HandsFreeRecoveryStore.read(app)!!
        HandsFreeRecoveryStore.clearFor(app, "chat", "same-session"); HandsFreeRecoveryStore.started(app, "chat", "Chat", "same-session")
        val fresh = HandsFreeRecoveryStore.read(app)!!; assertNotEquals(old.interruptionId, fresh.interruptionId)
        HandsFreeRecoveryStore.dismissed(app, old.interruptionId); assertTrue(HandsFreeRecoveryStore.read(app)!!.recovers)
        HandsFreeRecoveryStore.dismissed(app, fresh.interruptionId); assertFalse(HandsFreeRecoveryStore.consume(app, fresh.interruptionId))
        assertTrue(HandsFreeRecoveryStore.read(app)!!.dismissed)
    }
    @Test fun recoveryIsConsumedExactlyOnceAndAnOldClaimNeverConsumesANewSession() {
        HandsFreeRecoveryStore.started(app, "chat", "Chat", "first"); val first = HandsFreeRecoveryStore.read(app)!!.interruptionId
        assertTrue(HandsFreeRecoveryStore.consume(app, first)); assertFalse(HandsFreeRecoveryStore.consume(app, first))
        HandsFreeRecoveryStore.started(app, "chat", "Chat", "second"); assertFalse(HandsFreeRecoveryStore.consume(app, first))
        assertEquals("second", HandsFreeRecoveryStore.read(app)!!.ownerSessionId)
    }
}
