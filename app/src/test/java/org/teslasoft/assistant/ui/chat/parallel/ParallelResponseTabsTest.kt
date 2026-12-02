package org.teslasoft.assistant.ui.chat.parallel

import android.app.Activity
import android.app.Application
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.color.MaterialColors
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R
import org.teslasoft.assistant.conversation.parallel.*
import org.teslasoft.assistant.conversation.responsegroups.*
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class ParallelResponseTabsTest {
    @Test fun pendingTabsInvertIndependentlyAndTheUnderlineFollowsTheSelectedModel() {
        val activityController = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = activityController.get()
        activity.setTheme(R.style.UI_Material)
        activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet, true)
        val root = LayoutInflater.from(activity).inflate(R.layout.view_parallel_response_controls, null)
        activity.setContentView(root)
        val part = ParallelChatSnapshot.text("user", "input")
        val group = ParallelInput.freeze(java.util.UUID.randomUUID().toString(), java.util.UUID.randomUUID().toString(), "full_history", emptyList(), listOf(part),
            (0 until 3).map { index -> ParallelSlotInput(ResponseModelAssignment("model-$index", "Model $index", "endpoint-$index",
                "https://fixture.invalid/", "chat_completions", emptyMap(), emptyMap(), emptyMap(), emptyMap()), listOf(part)) }, 0, 100)
        val row = ResponseGroupEdits.install(mapOf("message_id" to group.assistantMessageId, "isBot" to true), group)
        try {
            ParallelResponseTabs.bind(root, row, true, { _, _ -> }, {}, imageRequests = setOf(group.slots[0].slotId, group.slots[2].slotId))
            val tabs = root.findViewById<LinearLayout>(R.id.parallel_response_tabs)
            assertTrue(tabs.getChildAt(0).background is ColorDrawable)
            assertFalse(tabs.getChildAt(1).background is ColorDrawable)
            assertTrue(tabs.getChildAt(2).background is ColorDrawable)
            assertEquals(MaterialColors.getColor(root, com.google.android.material.R.attr.colorOnPrimary),
                (tabs.getChildAt(2) as TextView).currentTextColor)
            val selected = group.slots[2]
            val changed = ResponseGroupEdits.install(row, ResponseGroupEdits.browse(group, selected.slotId, selected.foregroundVersionId))
            ParallelResponseTabs.bind(root, changed, true, { _, _ -> }, {})
            root.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            root.layout(0, 0, 320, root.measuredHeight)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
            val indicator = root.findViewById<View>(R.id.parallel_response_indicator)
            assertEquals(tabs.getChildAt(2).width, indicator.layoutParams.width)
            assertEquals(tabs.getChildAt(2).left.toFloat(), indicator.translationX, 0.5f)
            assertTrue(tabs.getChildAt(2).isSelected)
            assertFalse(tabs.getChildAt(0).isSelected)
            assertFalse(tabs.getChildAt(0).background is ColorDrawable)
            assertFalse(tabs.getChildAt(2).background is ColorDrawable)
        } finally { activityController.pause().stop().destroy() }
    }
}
