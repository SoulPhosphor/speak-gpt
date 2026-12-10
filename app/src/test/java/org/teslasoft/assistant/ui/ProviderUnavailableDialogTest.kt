package org.teslasoft.assistant.ui

import android.app.Application
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R
import org.teslasoft.assistant.ui.util.ProviderUnavailableDialog
import org.teslasoft.assistant.ui.widgets.DialogActionRow

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class ProviderUnavailableDialogTest {
    @Test fun cancelIsBelowTheSharedActionsAndChangesNoRouting() {
        val owner = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = owner.get()
        activity.setTheme(R.style.UI_Material)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        owner.setup()
        var changes = 0
        val dialog = ProviderUnavailableDialog.show(activity, "model", "gone", { changes++ }, { changes++ })
        try {
            val title = dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!
            assertEquals("Provider Unavailable", title.text.toString())
            assertEquals(Gravity.CENTER_HORIZONTAL, title.gravity and Gravity.HORIZONTAL_GRAVITY_MASK)
            val cancel = dialog.findViewById<TextView>(R.id.btn_provider_cancel)!!
            val parent = cancel.parent as LinearLayout
            assertTrue(parent.getChildAt(0) is DialogActionRow)
            assertSame(cancel, parent.getChildAt(parent.childCount - 1))
            cancel.performClick()
            assertEquals(0, changes)
            assertFalse(dialog.isShowing)
        } finally { dialog.dismiss(); owner.pause().stop().destroy() }
    }

    @Test fun eachResolutionOnlyRunsItsOwnAction() {
        val owner = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = owner.get()
        activity.setTheme(R.style.UI_Material)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        owner.setup()
        try {
            for (action in listOf(R.id.btn_provider_change, R.id.btn_provider_automatic, R.id.btn_provider_change_model)) {
                var providerChanges = 0
                var automaticChanges = 0
                val dialog = ProviderUnavailableDialog.show(activity, "model", "gone",
                    { providerChanges++ }, { automaticChanges++ })
                dialog.findViewById<TextView>(action)!!.performClick()
                assertFalse(dialog.isShowing)
                assertEquals(if (action == R.id.btn_provider_change) 1 else 0, providerChanges)
                assertEquals(if (action == R.id.btn_provider_automatic) 1 else 0, automaticChanges)
            }
        } finally { owner.pause().stop().destroy() }
    }
}
