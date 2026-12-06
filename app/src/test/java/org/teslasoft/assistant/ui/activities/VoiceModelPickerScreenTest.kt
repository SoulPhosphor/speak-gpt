package org.teslasoft.assistant.ui.activities

import android.app.Activity
import android.app.Application
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ListView
import com.google.android.material.button.MaterialButton
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
@ConscryptMode(ConscryptMode.Mode.OFF)
class VoiceModelPickerScreenTest {
    private fun idle() = Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

    @Test fun thePickerOpensOnFavoritesAndSwitchesToViewAllAndBack() {
        val controller = Robolectric.buildActivity(VoiceModelPickerActivity::class.java).setup()
        idle()
        val activity = controller.get()
        val favorites = activity.findViewById<MaterialButton>(R.id.model_picker_favorites)
        val viewAll = activity.findViewById<MaterialButton>(R.id.btn_view_all)
        val list = activity.findViewById<ListView>(R.id.voices_list)
        assertTrue(favorites.isChecked)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.model_picker_recent).visibility)
        assertEquals(View.VISIBLE, activity.findViewById<View>(R.id.field_search).visibility)
        assertEquals(0, list.headerViewsCount)

        viewAll.performClick()
        idle()
        assertTrue(viewAll.isChecked)
        assertEquals(View.GONE, activity.findViewById<View>(R.id.field_search).visibility)
        // The API Provider controls sit above the View All cards.
        assertEquals(1, list.headerViewsCount)
        assertNotNull(list.findViewById<View>(R.id.model_browser_search_box))

        activity.onBackPressedDispatcher.onBackPressed()
        idle()
        assertTrue(favorites.isChecked)
        assertFalse(activity.isFinishing)
        activity.onBackPressedDispatcher.onBackPressed()
        assertTrue(activity.isFinishing)
    }

    @Test fun selectVoiceShowsTheGearAfterTheProviderDropdown() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.UI_Material)
        val page = LayoutInflater.from(activity).inflate(R.layout.activity_voice_browser, FrameLayout(activity), false)
        val line = page.findViewById<android.widget.LinearLayout>(R.id.provider_line)
        assertEquals(R.id.provider_dropdown, line.getChildAt(0).id)
        val gear = line.getChildAt(1) as ImageButton
        assertEquals(R.id.btn_voice_models, gear.id)
        assertEquals(activity.getString(R.string.model_picker_title), gear.contentDescription)
    }
}
