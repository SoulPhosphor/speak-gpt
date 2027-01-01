package org.teslasoft.assistant.ui.activities.memory

import android.app.Application
import android.content.Intent
import android.view.View
import android.widget.EditText
import android.widget.ListView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class MemoryFilterPanelTest {
    private val state = MemoryBrowserFilterState

    @Before fun prepare() = state.reset()
    @After fun cleanUp() = state.reset()

    private fun intentFor(type: Class<*>) = Intent(RuntimeEnvironment.getApplication(), type)
        .putExtra(MemoryFilterPanelActivity.EXTRA_AVAILABLE_TAGS, arrayOf("Fishing", "Fox", "Fish"))

    @Test fun pendingDateAndTagsCommitOnlyOnAddAndResetTogether() {
        val type = MemoryFilterPanelActivity::class.java
        val controller = Robolectric.buildActivity(type, intentFor(type).putExtra("pendingFilter", true)).setup()
        try {
            val activity = controller.get()
            fun button(id: Int) = activity.findViewById<View>(id)
            val input = activity.findViewById<EditText>(R.id.tag_query)
            input.setText("fi")
            assertFalse(button(R.id.add_tag).isEnabled)
            input.setText("fish")
            assertTrue(state.tags.isEmpty())
            button(R.id.add_tag).performClick()
            assertEquals(setOf("Fish"), state.tags)
            button(R.id.date_important).performClick()
            assertTrue(button(R.id.date_important).isSelected)
            activity.findViewById<EditText>(R.id.start_date).setText("05/05/2024")
            activity.findViewById<EditText>(R.id.end_date).setText("06/07/2025")
            assertTrue(state.dates.isEmpty())
            button(R.id.add_date).performClick()
            assertEquals(DateKind.IMPORTANT, state.dates.single().kind)
            button(R.id.btn_reset_filters).performClick()
            assertTrue(state.tags.isEmpty())
            assertTrue(state.dates.isEmpty())
            assertFalse(activity.isFinishing)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun restoredChoicesStayIndependentAndUncommittedUntilAdded() {
        val type = MemoryFilterPanelActivity::class.java
        val intent = intentFor(type)
            .putExtra(MemoryFilterPanelActivity.EXTRA_AVAILABLE_SCOPES, arrayOf("global"))
            .putExtra(MemoryFilterPanelActivity.EXTRA_AVAILABLE_TYPES, arrayOf("fact"))
            .putExtra(MemoryFilterPanelActivity.EXTRA_TYPE_OPTION_IDS, arrayOf("fact"))
            .putExtra(MemoryFilterPanelActivity.EXTRA_TYPE_OPTION_NAMES, arrayOf("Fact"))
        val saved = android.os.Bundle().apply {
            putBundle("stagedChoices", android.os.Bundle().apply {
                putString("scope", "global")
                putString("type", "fact")
                putString("importance", "2")
            })
        }
        val controller = Robolectric.buildActivity(type, intent).create(saved).start().resume().visible()
        try {
            controller.recreate()
            val activity = controller.get()
            val root = activity.findViewById<android.widget.LinearLayout>(R.id.sections)
            val buttons = (0 until root.childCount).mapNotNull {
                root.getChildAt(it).findViewById<View>(R.id.add_filter_choice)
            }.filter { it.visibility == View.VISIBLE }
            assertEquals(3, buttons.size)
            assertTrue(buttons.all { it.isEnabled })
            assertTrue(state.scope.isEmpty() && state.type.isEmpty() && state.importance.isEmpty())
            buttons[1].performClick()
            assertEquals(setOf("fact"), state.type)
            assertTrue(state.scope.isEmpty() && state.importance.isEmpty())
            assertFalse(buttons[1].isEnabled)
            assertTrue(buttons[0].isEnabled && buttons[2].isEnabled)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun tagIndexIsReadOnlyAndMatchesPartialText() {
        val type = MemoryTagsActivity::class.java
        val controller = Robolectric.buildActivity(type, intentFor(type)).setup()
        try {
            val activity = controller.get()
            val list = activity.findViewById<ListView>(R.id.tag_index)
            assertEquals(3, list.count)
            activity.findViewById<EditText>(R.id.tag_query).setText("ISH")
            assertEquals(2, list.count)
            assertEquals("Fish", list.getItemAtPosition(0))
            assertEquals("Fishing", list.getItemAtPosition(1))
            assertFalse(list.adapter.isEnabled(0))
            assertTrue(state.tags.isEmpty())
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
