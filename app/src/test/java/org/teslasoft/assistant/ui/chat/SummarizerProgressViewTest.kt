package org.teslasoft.assistant.ui.chat

import android.app.Activity
import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.LooperMode
import org.teslasoft.assistant.R
import org.teslasoft.assistant.ui.util.SummarizerProgressView
import org.teslasoft.assistant.util.summarizer.SummarizerController.OperationKind
import org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState
import org.teslasoft.assistant.util.summarizer.SummarizerProgress
import org.teslasoft.assistant.util.summarizer.SummarizerProgress.Stage
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
@ConscryptMode(ConscryptMode.Mode.OFF)
class SummarizerProgressViewTest {
    private fun view(): View {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.UI_Material)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        return activity.layoutInflater.inflate(R.layout.dialog_compaction_progress, FrameLayout(activity), false)
    }

    private fun View.text(id: Int) = findViewById<TextView>(id).text.toString()
    private fun state(p: SummarizerProgress) = OperationState.Running(OperationKind.COMPACTING, "fixture", 10, 4, p)

    @Test fun reopeningDuringALongWaitKeepsBothClocksAndTheRealPercentage() {
        val start = SystemClock.elapsedRealtime()
        val p = SummarizerProgress(1, start, model = "Fixture Model").nextChunk("Fixture Model")
            .advance(Stage.SENDING, start).advance(Stage.WAITING, start)
        val first = view()
        val renderer = SummarizerProgressView(first, "progress-fixture")
        renderer.running(state(p))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(84))
        assertEquals("1m 24s", first.text(R.id.progress_dialog_step_time))
        assertEquals("Total Elapsed Time: 1m 24s", first.text(R.id.progress_dialog_total_time))
        assertEquals("40%", first.text(R.id.compaction_percent))
        renderer.stop()

        val reopened = view()
        val next = SummarizerProgressView(reopened, "progress-fixture")
        next.running(state(p))
        assertEquals(first.text(R.id.progress_dialog_step_time), reopened.text(R.id.progress_dialog_step_time))
        assertEquals(first.text(R.id.progress_dialog_total_time), reopened.text(R.id.progress_dialog_total_time))
        val receiving = p.advance(Stage.RECEIVING, SystemClock.elapsedRealtime())
        next.running(state(receiving))
        assertEquals("0s", reopened.text(R.id.progress_dialog_step_time))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        next.running(state(receiving.advance(Stage.RECEIVING, SystemClock.elapsedRealtime())))
        assertEquals("2s", reopened.text(R.id.progress_dialog_step_time))
        assertEquals("Processing Conversation History", reopened.text(R.id.compaction_status))
        next.stop()
    }

    @Test fun finishedAndDismissedViewsStopUpdatingAndCompletionKeepsTheFinalTime() {
        val shown = view()
        val renderer = SummarizerProgressView(shown, "progress-fixture")
        val p = SummarizerProgress(2, SystemClock.elapsedRealtime(), model = "Fixture Model")
        renderer.running(state(p))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        renderer.complete(OperationState.Succeeded(OperationKind.COMPACTING, "fixture", p.finish(SystemClock.elapsedRealtime())),
            R.string.compaction_dialog_complete)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10))
        assertEquals("Total Elapsed Time: 3s", shown.text(R.id.progress_dialog_total_time))
        assertEquals(View.GONE, shown.findViewById<View>(R.id.progress_dialog_step_row).visibility)
        assertEquals(View.GONE, shown.findViewById<View>(R.id.compaction_dots).visibility)
        assertEquals("Compaction complete!", shown.text(R.id.compaction_status))

        val stopped = view()
        val active = SummarizerProgressView(stopped, "progress-fixture")
        active.running(state(SummarizerProgress(3, SystemClock.elapsedRealtime())))
        val time = stopped.text(R.id.progress_dialog_total_time)
        val dots = stopped.text(R.id.compaction_dots)
        active.stop() // Used on dismissal, failure, cancellation and Activity destruction.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10))
        assertEquals(time, stopped.text(R.id.progress_dialog_total_time))
        assertEquals(dots, stopped.text(R.id.compaction_dots))
    }

    @Test fun outlineTagsShowTheirContextWhileWaitingAndReceiving() {
        val shown = view()
        val renderer = SummarizerProgressView(shown, "progress-fixture")
        val p = SummarizerProgress(4, SystemClock.elapsedRealtime(), outlineTags = true)
        renderer.running(OperationState.Running(OperationKind.OUTLINING, "fixture", 10, 10, p.advance(Stage.WAITING, 0)))
        assertEquals("Waiting on Model Response", shown.text(R.id.progress_dialog_stage))
        assertEquals("Generating Outline Tags", shown.text(R.id.progress_dialog_context))
        assertEquals(View.VISIBLE, shown.findViewById<View>(R.id.progress_dialog_context).visibility)
        renderer.running(OperationState.Running(OperationKind.OUTLINING, "fixture", 10, 10, p.advance(Stage.RECEIVING, 0)))
        assertEquals("Receiving Model Response", shown.text(R.id.progress_dialog_stage))
        assertEquals(View.VISIBLE, shown.findViewById<View>(R.id.compaction_dots).visibility)
        renderer.stop()
    }
}
