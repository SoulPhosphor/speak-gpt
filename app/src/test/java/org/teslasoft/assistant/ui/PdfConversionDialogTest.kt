package org.teslasoft.assistant.ui

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.time.Duration
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowDialog
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.includes.PdfConversionProgress
import org.teslasoft.assistant.ui.util.PdfConversionDialog

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class PdfConversionDialogTest {
    @Test fun bothLayoutsHaveOneCancelAndTheClockAndCurrentFileUpdate() {
        val owner = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = owner.get()
        activity.setTheme(R.style.UI_Material)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        owner.setup()
        var cancels = 0
        val startedAt = SystemClock.elapsedRealtime()
        val renderer = PdfConversionDialog(activity, startedAt) { cancels++ }
        try {
            renderer.render(PdfConversionProgress(listOf(1)))
            val dialog = ShadowDialog.getLatestDialog()
            assertTrue(dialog.isShowing)
            assertEquals(View.VISIBLE, dialog.findViewById<View>(R.id.pdf_conversion_spinner).visibility)
            assertEquals(View.GONE, dialog.findViewById<View>(R.id.pdf_conversion_bar).visibility)
            assertEquals("Converting PDF...", dialog.findViewById<TextView>(R.id.pdf_conversion_status).text.toString())
            assertNull(dialog.findViewById<View>(R.id.btn_dialog_primary_action))
            assertNull(dialog.findViewById<View>(R.id.compaction_percent))
            assertEquals("Cancel", dialog.findViewById<TextView>(R.id.btn_dialog_action).text.toString())
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            assertTrue(dialog.findViewById<TextView>(R.id.pdf_conversion_total_time).text.toString().contains("2s"))

            renderer.render(PdfConversionProgress(listOf(1, 1, 1)).update(0, 1, 1).update(1, 0, 1))
            assertEquals(View.GONE, dialog.findViewById<View>(R.id.pdf_conversion_spinner).visibility)
            val bar = dialog.findViewById<LinearProgressIndicator>(R.id.pdf_conversion_bar)
            assertEquals(View.VISIBLE, bar.visibility)
            assertEquals(33, bar.progress)
            assertEquals("Processing PDF 2 of 3", dialog.findViewById<TextView>(R.id.pdf_conversion_status).text.toString())
            val before = dialog.findViewById<TextView>(R.id.pdf_conversion_dots).text.toString()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(450))
            assertNotEquals(before, dialog.findViewById<TextView>(R.id.pdf_conversion_dots).text.toString())
            dialog.findViewById<View>(R.id.btn_dialog_action).performClick()
            assertEquals(1, cancels)
            renderer.dismiss()
            assertFalse(dialog.isShowing)
            // Dismissed views stop updating; reopening uses the original job clock.
            val oldTime = dialog.findViewById<TextView>(R.id.pdf_conversion_total_time).text.toString()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
            assertEquals(oldTime, dialog.findViewById<TextView>(R.id.pdf_conversion_total_time).text.toString())
            val reopened = PdfConversionDialog(activity, startedAt) { cancels++ }
            try {
                val elapsedWhenReopened = SystemClock.elapsedRealtime() - startedAt
                assertTrue("Reopening must include time while the dialog was closed", elapsedWhenReopened >= 5_000L)
                reopened.render(PdfConversionProgress(listOf(8)))
                val nextDialog = ShadowDialog.getLatestDialog()
                assertEquals("Processing PDF", nextDialog.findViewById<TextView>(R.id.pdf_conversion_status).text.toString())
                assertEquals(
                    activity.getString(R.string.summarizer_progress_total_time,
                        org.teslasoft.assistant.util.summarizer.SummarizerProgress.duration(elapsedWhenReopened)),
                    nextDialog.findViewById<TextView>(R.id.pdf_conversion_total_time).text.toString()
                )
            } finally { reopened.dismiss() }
        } finally { renderer.dismiss(); owner.pause().stop().destroy() }
    }
}
