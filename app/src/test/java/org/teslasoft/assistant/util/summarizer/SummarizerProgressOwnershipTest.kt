package org.teslasoft.assistant.util.summarizer

import android.app.Application
import android.os.Looper
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.util.summarizer.SummarizerController.OperationKind
import org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState
import org.teslasoft.assistant.util.summarizer.SummarizerProgress.Stage

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class SummarizerProgressOwnershipTest {
    // Exercise the controller's private state boundary without changing its public API or storage.
    private fun SummarizerController.state(next: OperationState) {
        javaClass.getDeclaredMethod("setOperationState", OperationState::class.java)
            .apply { isAccessible = true }.invoke(this, next)
    }

    @Suppress("UNCHECKED_CAST")
    private fun SummarizerController.reporter(): suspend (Stage) -> Unit =
        javaClass.getDeclaredMethod("requestProgress", String::class.java, Boolean::class.javaPrimitiveType)
            .apply { isAccessible = true }.invoke(this, "fixture", false) as (suspend (Stage) -> Unit)

    private fun SummarizerController.running() = currentOperationState() as OperationState.Running

    @Test fun lateEventsCannotReviveATerminalStateOrChangeAnotherOperation() = runBlocking {
        val controller = SummarizerController(RuntimeEnvironment.getApplication()) { "progress-ownership" }
        controller.listener = object : SummarizerController.Listener {
            override fun onSummarizerStateChanged() {}
            override fun onSummarizerErrorEpisode() {}
            override fun onSummarizerOperationChanged(state: OperationState) {
                assertSame(Looper.getMainLooper(), Looper.myLooper())
            }
        }
        controller.state(OperationState.Running(OperationKind.COMPACTING, "fixture", 10, 0))
        val first = controller.reporter()
        first(Stage.SENDING)
        first(Stage.WAITING)
        val old = controller.running().progress!!
        val cancelled = OperationState.Cancelled(OperationKind.COMPACTING, "fixture", 0)
        controller.state(cancelled)
        first(Stage.RECEIVING)
        assertSame(cancelled, controller.currentOperationState())

        controller.state(OperationState.Running(OperationKind.OUTLINING, "fixture", 10, 0))
        val outline = controller.running()
        assertNotEquals(old.operationId, outline.progress!!.operationId)
        assertEquals(0, outline.progress.chunk)
        first(Stage.PROCESSING)
        assertSame(outline, controller.currentOperationState())
        val outlineRequest = controller.reporter()
        outlineRequest(Stage.SENDING)
        assertEquals(1, controller.running().progress!!.chunk)
        controller.state(OperationState.Failed(OperationKind.OUTLINING, "fixture", SummarizerErrorCategory.UNEXPECTED))
        val failed = controller.currentOperationState()
        outlineRequest(Stage.WAITING)
        assertSame(failed, controller.currentOperationState())
    }

    @Test fun supersededAutomaticCleanupCannotEraseManualProgressAndCountUpdatesKeepTheClock() {
        val controller = SummarizerController(RuntimeEnvironment.getApplication()) { "progress-overlap" }
        controller.state(OperationState.Running(OperationKind.COMPACTING, "fixture", 10, 0))
        val progress = controller.running().progress!!
        controller.state(OperationState.Cancelled(OperationKind.SUMMARIZING, "fixture", 0))
        assertSame(progress, controller.running().progress)
        controller.state(OperationState.Running(OperationKind.COMPACTING, "fixture", 10, 5))
        assertSame(progress, controller.running().progress)
        assertEquals(50, controller.running().percent)
        controller.state(OperationState.Succeeded(OperationKind.COMPACTING, "fixture"))
        val done = (controller.currentOperationState() as OperationState.Succeeded).progress!!
        assertEquals(progress.startedAt, done.startedAt)
        assertNotNull(done.finishedAt)
        controller.dismissFinishedProgress()
        assertEquals(OperationState.Idle, controller.currentOperationState())
    }
}
