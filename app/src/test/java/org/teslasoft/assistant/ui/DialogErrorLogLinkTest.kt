package org.teslasoft.assistant.ui

import android.app.Application
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R
import org.teslasoft.assistant.ui.activities.LogsActivity
import org.teslasoft.assistant.ui.util.DialogErrorLogLink

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class DialogErrorLogLinkTest {
    @Test fun onlyTheLogWordsAreLinkedAndTappingOpensTheErrorLog() {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.UI_Material)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        controller.setup()
        val body = activity.getString(R.string.compaction_err_unexpected)
        val dialog = MaterialAlertDialogBuilder(activity, R.style.App_MaterialAlertDialog)
            .setMessage(body).create()
        try {
            dialog.show()
            DialogErrorLogLink.attach(dialog, "error log", "fixture-chat")
            val message = dialog.findViewById<TextView>(android.R.id.message)!!
            assertEquals(body, message.text.toString())
            val text = message.text as Spanned
            val link = text.getSpans(0, text.length, ClickableSpan::class.java).single()
            assertEquals("error log", text.subSequence(text.getSpanStart(link), text.getSpanEnd(link)).toString())
            assertTrue(message.movementMethod is LinkMovementMethod)
            val paint = TextPaint().apply { linkColor = message.linkTextColors.defaultColor }
            link.updateDrawState(paint)
            assertEquals(message.linkTextColors.defaultColor, paint.color)
            assertTrue(paint.isUnderlineText)

            link.onClick(message)
            val intent = shadowOf(activity).nextStartedActivity
            assertEquals(LogsActivity::class.java.name, intent.component!!.className)
            assertEquals("crash", intent.getStringExtra("type"))
            assertEquals("fixture-chat", intent.getStringExtra("chatId"))
            assertFalse(dialog.isShowing)
        } finally {
            dialog.dismiss()
            controller.pause().stop().destroy()
        }
    }

    @Test fun aProviderMessageWithoutTheLabelStaysPlain() {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.UI_Material)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        controller.setup()
        val body = "The AI account reached a credit limit."
        val dialog = MaterialAlertDialogBuilder(activity, R.style.App_MaterialAlertDialog)
            .setMessage(body).create()
        try {
            dialog.show()
            val message = dialog.findViewById<TextView>(android.R.id.message)!!
            val before = message.text
            DialogErrorLogLink.attach(dialog, "error log", "fixture-chat")
            assertSame(before, message.text)
            assertNull(shadowOf(activity).nextStartedActivity)
        } finally {
            dialog.dismiss()
            controller.pause().stop().destroy()
        }
    }
}
