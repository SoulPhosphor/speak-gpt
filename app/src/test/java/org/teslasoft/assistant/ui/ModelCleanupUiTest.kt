package org.teslasoft.assistant.ui

import android.app.Application
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowDialog
import org.teslasoft.assistant.R
import org.teslasoft.assistant.ui.util.ModelCleanupRemovalDialog

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28, 36])
@ConscryptMode(ConscryptMode.Mode.OFF)
class ModelCleanupUiTest {
    @Test fun allCleanupLayoutsInflateAndProviderActionsFitWithoutOverlapping() {
        val owner = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = owner.get()
        activity.setTheme(R.style.UI_Material)
        owner.setup()
        try {
            val inflater = LayoutInflater.from(activity)
            val screen = inflater.inflate(R.layout.activity_model_cleanup, FrameLayout(activity), false)
            assertNotNull(screen.findViewById<View>(R.id.model_cleanup_hint))
            assertNotNull(screen.findViewById<View>(R.id.section_cleanup_providers))
            assertNotNull(screen.findViewById<View>(R.id.btn_delete_all_favorites))
            val model = inflater.inflate(R.layout.view_model_cleanup_model, FrameLayout(activity), false)
            model.findViewById<TextView>(R.id.cleanup_model_name).text = "vendor/model"
            val trash = model.findViewById<ImageButton>(R.id.cleanup_remove_model)
            assertNotNull(trash.drawable)
            val row = inflater.inflate(R.layout.view_model_cleanup_providers, FrameLayout(activity), false)
            row.findViewById<TextView>(R.id.cleanup_provider_model_name).text = "vendor/model"
            row.findViewById<TextView>(R.id.cleanup_unavailable_providers).text = "Unavailable Providers: One, Two"
            row.findViewById<View>(R.id.cleanup_available_providers).visibility = View.GONE
            val edit = row.findViewById<MaterialButton>(R.id.cleanup_edit_providers)
            val remove = row.findViewById<MaterialButton>(R.id.cleanup_remove_providers)
            edit.text = activity.getString(R.string.model_cleanup_edit_provider_preferences)
            remove.text = activity.resources.getQuantityString(R.plurals.model_cleanup_remove_providers, 2)
            val width = (320 * activity.resources.displayMetrics.density).toInt()
            row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            row.layout(0, 0, width, row.measuredHeight)
            assertTrue(edit.measuredWidth > 0)
            assertTrue(remove.measuredWidth > 0)
            assertTrue("Actions overlap", edit.bottom <= remove.top || edit.right <= remove.left)
            assertTrue(edit.left >= 0 && edit.right <= width)
            assertTrue(remove.left >= 0 && remove.right <= width)
        } finally { owner.pause().stop().destroy() }
    }

    @Test fun cancelDoesNotEnableSuppressionAndConfirmAppliesOnlyOnceBeforeSubsequentAutoRemoval() {
        val owner = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = owner.get()
        activity.setTheme(R.style.UI_Material)
        owner.setup()
        try {
            var removed = 0
            ModelCleanupRemovalDialog.show(activity, "First") { removed++ }
            var dialog = ShadowDialog.getLatestDialog()
            assertEquals("Remove First Model?", dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!.text.toString())
            assertFalse(dialog.findViewById<MaterialSwitch>(R.id.switch_hint_toggle)!!.isChecked)
            dialog.findViewById<MaterialSwitch>(R.id.switch_hint_toggle)!!.isChecked = true
            dialog.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action)!!.performClick()
            assertEquals(0, removed)

            ModelCleanupRemovalDialog.show(activity, "Second") { removed++ }
            dialog = ShadowDialog.getLatestDialog()
            assertTrue(dialog.isShowing)
            assertFalse(dialog.findViewById<MaterialSwitch>(R.id.switch_hint_toggle)!!.isChecked)
            dialog.findViewById<MaterialSwitch>(R.id.switch_hint_toggle)!!.isChecked = true
            dialog.findViewById<MaterialButton>(R.id.btn_dialog_primary_action)!!.performClick()
            assertEquals(1, removed)
            assertFalse(dialog.isShowing)
            ModelCleanupRemovalDialog.show(activity, "Last Provider Model") { removed++ }
            assertEquals(2, removed)
            assertSame(dialog, ShadowDialog.getLatestDialog())
            assertFalse(dialog.isShowing)
        } finally { owner.pause().stop().destroy() }
    }
}
