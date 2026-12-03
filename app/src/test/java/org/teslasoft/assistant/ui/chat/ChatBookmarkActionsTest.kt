package org.teslasoft.assistant.ui.chat

import android.app.Application
import android.app.Dialog
import android.widget.EditText
import androidx.fragment.app.FragmentActivity
import com.google.android.material.button.MaterialButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowDialog
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.MessageBookmarks

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
@ConscryptMode(ConscryptMode.Mode.OFF)
class ChatBookmarkActionsTest {
    private class FakeHost(var details: Boolean, var saves: Boolean = true) : ChatBookmarkActions.Host {
        override val messages = arrayListOf<HashMap<String, Any>>()
        var saveCount = 0
        override fun canChangeBookmarks() = true
        override fun saveBookmarks(): Boolean { saveCount++; return saves }
        override fun onBookmarksChanged(message: Map<String, Any>?) {}
        override fun showMessage(message: HashMap<String, Any>) {}
        override fun asksForDetails() = details
    }

    private fun setUp(details: Boolean): Triple<FragmentActivity, FakeHost, ChatBookmarkActions> {
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_Transparent)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        val host = FakeHost(details)
        return Triple(activity, host, ChatBookmarkActions(activity, host))
    }

    private fun dialog(): Dialog = ShadowDialog.getLatestDialog()

    private fun click(id: Int) {
        dialog().findViewById<MaterialButton>(id).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test fun withTheSettingOffBookmarkingWorksExactlyAsBeforeWithNoPopUp() {
        val (_, host, actions) = setUp(details = false)
        val message = hashMapOf<String, Any>("message" to "a").also(host.messages::add)
        actions.onBookmarkMenu(message)
        assertTrue(MessageBookmarks.isBookmarked(message))
        assertNull(MessageBookmarks.number(message))
        MessageBookmarks.setDetails(message, "Trip", "Notes", 1)
        actions.onBookmarkMenu(message)
        // Removing with the setting off asks nothing and removes the details too.
        assertEquals(mapOf("message" to "a"), message)
        assertEquals(2, host.saveCount)
    }

    @Test fun okayAddsTheBookmarkWithItsTitleNotesAndNumberAndCancelAddsNothing() {
        val (_, host, actions) = setUp(details = true)
        val message = hashMapOf<String, Any>("message" to "a").also(host.messages::add)
        actions.onBookmarkMenu(message)
        click(R.id.btn_dialog_destructive_action)
        assertFalse(MessageBookmarks.isBookmarked(message))
        assertEquals(0, host.saveCount)

        actions.onBookmarkMenu(message)
        val title = dialog().findViewById<EditText>(R.id.bookmark_details_title)
        assertEquals("Bookmark 1", title.hint.toString())
        dialog().findViewById<EditText>(R.id.bookmark_details_notes).setText("Remember this")
        click(R.id.btn_dialog_primary_action)
        assertTrue(MessageBookmarks.isBookmarked(message))
        assertEquals("", MessageBookmarks.title(message))
        assertEquals("Remember this", MessageBookmarks.notes(message))
        assertEquals(1, MessageBookmarks.number(message))
    }

    @Test fun aFailedSaveLeavesTheMessageUnbookmarked() {
        val (_, host, actions) = setUp(details = true)
        host.saves = false
        val message = hashMapOf<String, Any>("message" to "a").also(host.messages::add)
        actions.onBookmarkMenu(message)
        click(R.id.btn_dialog_primary_action)
        assertEquals(mapOf("message" to "a"), message)
    }

    @Test fun aMessageDeletedWhileAPopUpIsOpenIsNotChanged() {
        val (_, host, actions) = setUp(details = true)
        val adding = hashMapOf<String, Any>("message" to "a").also(host.messages::add)
        actions.onBookmarkMenu(adding)
        host.messages.remove(adding)
        click(R.id.btn_dialog_primary_action)
        assertFalse(MessageBookmarks.isBookmarked(adding))

        val removing = hashMapOf<String, Any>("message" to "b").also(host.messages::add)
        MessageBookmarks.setDetails(removing, "Keep", "", 1)
        actions.onBookmarkMenu(removing)
        assertEquals("Remove Bookmark?", dialog().findViewById<android.widget.TextView>(androidx.appcompat.R.id.alertTitle).text.toString())
        host.messages.remove(removing)
        click(R.id.btn_dialog_primary_action)
        assertEquals("Keep", MessageBookmarks.title(removing))
        assertEquals(0, host.saveCount)
    }

    @Test fun removingWithTheSettingOnAsksFirstAndOkayRemovesTitleAndNotes() {
        val (_, host, actions) = setUp(details = true)
        val message = hashMapOf<String, Any>("message" to "a").also(host.messages::add)
        MessageBookmarks.setDetails(message, "Trip", "Notes", 3)
        actions.onBookmarkMenu(message)
        click(R.id.btn_dialog_destructive_action)
        assertTrue(MessageBookmarks.isBookmarked(message))
        actions.onBookmarkMenu(message)
        click(R.id.btn_dialog_primary_action)
        assertEquals(mapOf("message" to "a"), message)
    }

    @Test fun tappingTheStarShowsDetailsOnlyWhenThereAreAny() {
        val (_, host, actions) = setUp(details = false)
        val old = hashMapOf<String, Any>("message" to "a", MessageBookmarks.KEY to true).also(host.messages::add)
        val before = ShadowDialog.getLatestDialog()
        actions.onBookmarkTapped(old)
        assertTrue(before === ShadowDialog.getLatestDialog())
        val titled = hashMapOf<String, Any>("message" to "b").also(host.messages::add)
        MessageBookmarks.setDetails(titled, "", "Notes here", 7)
        actions.onBookmarkTapped(titled)
        assertEquals("Bookmark 7", dialog().findViewById<android.widget.TextView>(androidx.appcompat.R.id.alertTitle).text.toString())
    }
}
