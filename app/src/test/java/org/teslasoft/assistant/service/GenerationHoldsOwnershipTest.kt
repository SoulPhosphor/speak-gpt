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
