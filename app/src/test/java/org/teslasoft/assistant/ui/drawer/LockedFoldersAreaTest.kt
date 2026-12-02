package org.teslasoft.assistant.ui.drawer

import android.app.Activity
import android.app.Application
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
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
 * With Lock Folder Location on, the locked folders area in the real drawer
 * layout grows to show every chat of the expanded folders; it scrolls only
 * when that is taller than the whole list area.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [36])
@ConscryptMode(ConscryptMode.Mode.OFF)
class LockedFoldersAreaTest {
    private val rowHeight = 50
    private val headingHeight = 80

    private class Rows(private val count: Int, private val rowPixels: Int) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = count
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = object : RecyclerView.ViewHolder(
            View(parent.context).apply { layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, rowPixels) }
        ) {}
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
    }

    private fun drawerWith(rows: Int): Pair<View, LinearLayout> {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.UI_Material)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        val panel = LayoutInflater.from(activity).inflate(R.layout.activity_chat_drawer, FrameLayout(activity), false)
        val area = panel.findViewById<LinearLayout>(R.id.drawer_folders_pinned)
        area.visibility = View.VISIBLE
        panel.findViewById<FrameLayout>(R.id.drawer_folders_heading)
            .addView(View(activity), FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, headingHeight))
        panel.findViewById<RecyclerView>(R.id.drawer_folder_contents).apply {
            layoutManager = LinearLayoutManager(activity)
            adapter = Rows(rows, rowHeight)
        }
        activity.setContentView(panel, ViewGroup.LayoutParams(600, 2000))
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        panel.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY))
        panel.layout(0, 0, 600, 2000)
        return panel to area
    }

    @Test fun anExpandedFolderShowsEveryChatWithoutScrollingWhenTheyFit() {
        val (_, area) = drawerWith(rows = 20)
        val contents = area.findViewById<RecyclerView>(R.id.drawer_folder_contents)
        assertEquals(headingHeight + 20 * rowHeight, area.height)
        assertEquals(20, contents.childCount)
        assertTrue("nothing left to scroll to", !contents.canScrollVertically(1))
    }

    @Test fun onlyChatsTallerThanTheWholeListAreaScrollAndTheHeadingStays() {
        val (panel, area) = drawerWith(rows = 200)
        val listArea = (area.parent as View).height
        assertEquals(listArea, area.height)
        assertEquals(headingHeight, panel.findViewById<View>(R.id.drawer_folders_heading).height)
        assertTrue(area.findViewById<RecyclerView>(R.id.drawer_folder_contents).canScrollVertically(1))
    }
}
