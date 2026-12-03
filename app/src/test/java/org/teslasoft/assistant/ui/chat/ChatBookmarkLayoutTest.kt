package org.teslasoft.assistant.ui.chat

import android.app.Application
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 36])
// Layout-only test: it does not use TLS and must not initialize the device-only
// security provider.
@ConscryptMode(ConscryptMode.Mode.OFF)
class ChatBookmarkLayoutTest {
    /** The chat screen is a plain FragmentActivity: app:srcCompat is ignored there. */
    private fun chatContext(): FragmentActivity =
        Robolectric.buildActivity(FragmentActivity::class.java).get().apply {
            setTheme(R.style.Theme_Transparent)
            theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        }

    private fun inflate(activity: FragmentActivity, layout: Int): View =
        LayoutInflater.from(activity).inflate(layout, FrameLayout(activity), false)

    private fun icons(view: View): List<ImageView> = when (view) {
        is ImageView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { icons(view.getChildAt(it)) }
        else -> emptyList()
    }

    @Test fun everyBookmarkBarIconHasAPictureInTheChatScreen() {
        val bar = inflate(chatContext(), R.layout.view_bookmark_navigation)
        val buttons = icons(bar)
        assertEquals(6, buttons.size)
        buttons.forEach { assertNotNull(bar.resources.getResourceEntryName(it.id), it.drawable) }
        assertNotNull(bar.findViewById<ImageButton>(R.id.bookmark_next).imageTintList)
    }

    @Test fun theChatBookmarksPageAndEntryHaveTheirPicturesAndFields() {
        val activity = chatContext()
        val page = inflate(activity, R.layout.view_chat_bookmarks)
        assertNotNull(page.findViewById<ImageButton>(R.id.btn_back).drawable)
        assertNotNull(page.findViewById<ImageButton>(R.id.btn_save).drawable)
        assertEquals(activity.getString(R.string.chat_bookmarks_title),
            page.findViewById<TextView>(R.id.chat_bookmarks_title).text.toString())
        val entry = inflate(activity, R.layout.view_chat_bookmark_entry)
        icons(entry).forEach { assertNotNull(it.drawable) }
        assertEquals(activity.getString(R.string.chat_bookmarks_go_to),
            entry.findViewById<View>(R.id.chat_bookmark_go).contentDescription)
        assertEquals(4, entry.findViewById<EditText>(R.id.chat_bookmark_notes).minLines)
    }

    @Test fun theNewBookmarkPopUpHasAOneLineTitleAndATenLineNotesBox() {
        val activity = chatContext()
        val view = inflate(activity, R.layout.dialog_bookmark_details)
        val title = view.findViewById<EditText>(R.id.bookmark_details_title)
        val notes = view.findViewById<EditText>(R.id.bookmark_details_notes)
        assertEquals(1, title.maxLines)
        assertEquals(10, notes.minLines)
        assertEquals(10, notes.maxLines)
        title.hint = ChatBookmarkDialogs.defaultTitle(activity, 3)
        assertEquals("Bookmark 3", title.hint.toString())
        // The default is a hint, dimmer than typed text, never the field's text.
        assertEquals("", title.text.toString())
        assertTrue(title.currentHintTextColor != title.currentTextColor)
    }

    @Test fun aTypedTitleIsShownAndABlankOneIsAlwaysTheNumber() {
        val activity = chatContext()
        assertEquals("Trip", ChatBookmarkDialogs.displayTitle(activity, "Trip", 2))
        assertEquals("Bookmark 2", ChatBookmarkDialogs.displayTitle(activity, "  ", 2))
    }

    @Test fun onlyATapOnTheStarCountsAsATapOnTheBookmark() {
        val activity = chatContext()
        val name = TextView(activity).apply {
            text = "Name"
            val star = activity.getDrawable(R.drawable.ic_bookmark_star)!!
            setCompoundDrawablesWithIntrinsicBounds(star, null, null, null)
        }
        val width = name.compoundDrawables[0]!!.bounds.width()
        assertTrue(LeadingMarkerTap.onMarker(name, width / 2f))
        assertFalse(LeadingMarkerTap.onMarker(name, (width + name.compoundDrawablePadding + 40).toFloat()))
        name.setCompoundDrawablesWithIntrinsicBounds(null, null, null, null)
        assertFalse(LeadingMarkerTap.onMarker(name, 1f))
    }
}
