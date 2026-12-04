package org.teslasoft.assistant.preferences.memory.librarian

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class ModelReadLifecycleTest {
    @Test fun retirementNeverClosesARunningNativeReadOrBlocksTheCaller() {
        val released = AtomicInteger()
        val lifecycle = ModelReadLifecycle { released.incrementAndGet() }
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val failure = AtomicReference<Throwable?>()
        val reader = Thread {
            try { lifecycle.read { started.countDown(); assertTrue(finish.await(5, TimeUnit.SECONDS)) } }
            catch (t: Throwable) { failure.set(t) }
        }.apply { isDaemon = true; start() }
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
            lifecycle.close()
            assertEquals(0, released.get())
            assertThrows(IllegalStateException::class.java) { lifecycle.read { fail("retired native model was accessed") } }
        } finally { finish.countDown(); reader.join(5000) }
        assertNull(failure.get())
        assertEquals(1, released.get())
        lifecycle.close()
        assertEquals(1, released.get())
    }

    @Test fun aFailedReadStillReleasesItsRetiredModelExactlyOnce() {
        var released = 0
        val lifecycle = ModelReadLifecycle { released++ }
        assertThrows(IllegalArgumentException::class.java) {
            lifecycle.read { lifecycle.close(); throw IllegalArgumentException("model failed") }
        }
        assertEquals(1, released)
        lifecycle.close()
        assertEquals(1, released)
    }

    @Test fun waitingForTheReleaseEndsOnlyWhenARunningReadHasLetGoOfTheMemory() {
        val released = AtomicInteger()
        val lifecycle = ModelReadLifecycle { released.incrementAndGet() }
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val reader = Thread { lifecycle.read { started.countDown(); finish.await(5, TimeUnit.SECONDS) } }
            .apply { isDaemon = true; start() }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        lifecycle.close()
        assertFalse("the read still holds the native session", lifecycle.awaitReleased(50))
        val waited = AtomicReference<Boolean?>()
        val waiter = Thread { waited.set(lifecycle.awaitReleased(5000)) }.apply { isDaemon = true; start() }
        finish.countDown()
        waiter.join(5000); reader.join(5000)
        assertEquals(true, waited.get())
        assertEquals(1, released.get())
    }

    @Test fun withNoReadRunningTheReleaseIsImmediate() {
        val lifecycle = ModelReadLifecycle { }
        lifecycle.close()
        assertTrue(lifecycle.awaitReleased(0))
    }
}
