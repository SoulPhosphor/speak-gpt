package org.teslasoft.assistant.ui.chat

import android.app.Activity
import android.app.Application
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R

/**
 * In the real chat layout, the expanded message box's text starts below the
 * Collapse Content icon in its upper-right corner, never under it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [36])
@ConscryptMode(ConscryptMode.Mode.OFF)
class ChatComposerExpandedTextTest {

    private fun topIn(ancestor: View, view: View): Int {
        var top = 0
        var current: View = view
        while (current !== ancestor) {
            top += current.top
            current = current.parent as View
        }
        return top
    }

    @Test fun expandedTextStartsBelowTheCollapseIcon() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.UI_Material)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        val root = LayoutInflater.from(activity).inflate(R.layout.activity_chat, FrameLayout(activity), false)
        activity.setContentView(root, ViewGroup.LayoutParams(1080, 2000))
        val composer = root.findViewById<ChatComposerLayout>(R.id.composer_surface)
        val editor = root.findViewById<EditText>(R.id.message_input)
        val collapse = root.findViewById<View>(R.id.btn_collapse_content)
        editor.setText("A draft long enough to expand")
        editor.requestFocus()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        root.findViewById<View>(R.id.btn_expand_content).performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 2000)
        assertTrue(composer.isExpanded())
        assertEquals(View.VISIBLE, collapse.visibility)
        val textTop = topIn(composer, editor) + editor.paddingTop
        val iconBottom = topIn(composer, collapse) + collapse.height
        assertTrue("text starts at $textTop, above the icon's bottom $iconBottom", textTop >= iconBottom)
    }
}
