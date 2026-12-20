package org.teslasoft.assistant.conversation

import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test

class BlankChatHandoffTest {
    private val storage = Any()
    private val handoff = BlankChatHandoff<String>(storage)

    @Test fun captureFailureStillCompletesAcceptedBlanksUnderTheStorageLock() {
        val caller = Executors.newSingleThreadExecutor()
        lateinit var pending: FutureTask<String>
        try {
            try {
                handoff.capture<Unit> {
                    pending = caller.submit<FutureTask<String>> {
                        handoff.submit {
                            assertTrue(Thread.holdsLock(storage))
                            "ready"
                        }
                    }.get(5, TimeUnit.SECONDS)
                    assertFalse(pending.isDone)
                    throw IOException("capture failed")
                }
                fail("Capture failure swallowed")
            } catch (expected: IOException) {
                assertEquals("capture failed", expected.message)
            }
            assertEquals("ready", pending.get(5, TimeUnit.SECONDS))
            assertEquals("idle", handoff.submit { "idle" }.get(5, TimeUnit.SECONDS))
        } finally {
            caller.shutdownNow()
        }
    }

    @Test fun blankFailureDoesNotAbortCaptureOrSkipTheNextRequest() {
        val caller = Executors.newSingleThreadExecutor()
        try {
            val result = handoff.capture {
                val (bad, good) = caller.submit<Pair<FutureTask<String>, FutureTask<String>>> {
                    handoff.submit { error("blank failed") } to handoff.submit { "next" }
                }.get(5, TimeUnit.SECONDS)
                handoff.checkpoint()
                assertTrue(bad.isDone)
                assertFalse(good.isDone)
                handoff.checkpoint()
                assertEquals("next", good.get(5, TimeUnit.SECONDS))
                try {
                    bad.get()
                    fail("Blank failure swallowed")
                } catch (expected: ExecutionException) {
                    assertEquals("blank failed", expected.cause?.message)
                }
                "captured"
            }
            assertEquals("captured", result)
        } finally {
            caller.shutdownNow()
        }
    }
}
