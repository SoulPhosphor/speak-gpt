package org.teslasoft.assistant.logexport

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import com.google.android.material.checkbox.MaterialCheckBox
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 36])
@ConscryptMode(ConscryptMode.Mode.OFF)
class LogExportLayoutTest {
    @Test fun screenInflatesInBothThemesAtLargeTextAndOptionsNeverStrikeThrough() {
        for (night in listOf(Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES)) {
            val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
            val configuration = Configuration(activity.resources.configuration).apply { uiMode = night; fontScale = 1.6f }
            val context = android.view.ContextThemeWrapper(activity.createConfigurationContext(configuration), R.style.UI_Material)
            context.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
            val root = LayoutInflater.from(context).inflate(R.layout.activity_log_export, FrameLayout(context), false)
            root.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 320, 640)
            assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, root.findViewById<View>(R.id.action_bar).layoutParams.width)
            assertTrue(root.findViewById<View>(R.id.action_bar).measuredHeight > 0)
            val check = LayoutInflater.from(context).inflate(R.layout.view_log_export_choice, FrameLayout(context), false) as MaterialCheckBox
            check.text = "Voice Debug Log"; check.isChecked = true
            assertEquals(0, check.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG)
            assertTrue(root.findViewById<View>(R.id.export_action).measuredHeight > 0)
            assertEquals(2, root.findViewById<android.widget.RadioGroup>(R.id.export_range_choices).childCount)
            val dialog = LayoutInflater.from(context).inflate(R.layout.dialog_log_export_ready, FrameLayout(context), false)
            assertNotNull(dialog.findViewById<View>(R.id.export_ready_save))
            assertNotNull(dialog.findViewById<View>(R.id.export_ready_share))
            assertNotNull(dialog.findViewById<View>(R.id.export_ready_cancel))
        }
    }

    @Test fun theDurationBoxKeepsItsWholeOutlineInsideItsRowAtEveryFontSize() {
        for (scale in listOf(1f, 1.3f, 2f)) {
            val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
            val configuration = Configuration(activity.resources.configuration).apply { fontScale = scale }
            val context = android.view.ContextThemeWrapper(activity.createConfigurationContext(configuration), R.style.UI_Material)
            context.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
            val root = LayoutInflater.from(context).inflate(R.layout.activity_log_export, FrameLayout(context), false)
            root.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 360, 1600)
            val row = root.findViewById<android.widget.LinearLayout>(R.id.export_period)
            val box = root.findViewById<View>(R.id.export_duration)
            assertFalse("the row aligns baselines", row.isBaselineAligned)
            assertTrue("box top ${box.top} is inside the row at font scale $scale", box.top >= 0)
            assertTrue("box bottom ${box.bottom} is inside the row height ${row.height} at font scale $scale",
                box.bottom <= row.height)
        }
    }

    @Test fun eachEntryPointOffersExportAndSearchIsImmediatelyToItsRight() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.UI_Material)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        for (layout in listOf(R.layout.activity_log_cabin, R.layout.activity_logs, R.layout.activity_damaged_chat_log)) {
            val root = LayoutInflater.from(activity).inflate(layout, FrameLayout(activity), false)
            assertEquals("Export Logs", root.findViewById<View>(R.id.btn_export_logs).contentDescription)
            if (layout == R.layout.activity_logs) {
                val params = root.findViewById<View>(R.id.btn_export_logs).layoutParams as ConstraintLayout.LayoutParams
                assertEquals(R.id.btn_log_search, params.endToStart)
                assertNotNull(root.findViewById<View>(R.id.btn_copy_log))
                assertNotNull(root.findViewById<View>(R.id.btn_log_search))
            }
        }
    }
}
