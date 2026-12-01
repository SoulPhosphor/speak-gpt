package org.teslasoft.assistant.ui.chat.parallel

import android.app.Application
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class ParallelImageApprovalUiTest {
    @Test fun theReminderNamesOneModelOrMultipleModelsAndUsesTheMatchingRequestWording() {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.UI_Material)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        controller.setup()
        try {
            val ui = ParallelImageApprovalUi(activity)
            for ((names, subject, phrase) in listOf(
                Triple(listOf("Model A"), "Model A", "model’s request"),
                Triple(listOf("Model A", "Model B"), "Multiple Models", "models’ requests")
            )) {
                ui.remind(names)
                val dialog = ShadowDialog.getLatestDialog()
                assertTrue(dialog.isShowing)
                assertEquals("$subject Requested to Make an Image",
                    dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle).text.toString())
                assertTrue(dialog.findViewById<TextView>(android.R.id.message).text.toString().contains(phrase))
                assertEquals("Okay", dialog.findViewById<TextView>(android.R.id.button1).text.toString())
                ui.close()
                assertFalse(dialog.isShowing)
            }
        } finally { controller.pause().stop().destroy() }
    }
}
