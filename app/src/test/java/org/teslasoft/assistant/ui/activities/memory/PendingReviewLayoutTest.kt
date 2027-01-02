package org.teslasoft.assistant.ui.activities.memory

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.MemoryRecord
import org.teslasoft.assistant.preferences.memory.MemoryTypeRecord

@RunWith(RobolectricTestRunner::class)
@Config(manifest=Config.NONE,application=Application::class,sdk=[28,36])
@ConscryptMode(ConscryptMode.Mode.OFF)
class PendingReviewLayoutTest {
    private fun memory()=MemoryRecord("p","global","Full text\n".repeat(20),null,"[\"Example\"]",3,
        emptyList(),emptyList(),emptyList(),emptyList(),null,"[]","2026-01-01T00:00:00Z",null,"draft",null,
        emptyList(),emptyList(),emptyList(),typeId="custom",title="Title",vibe="Vibe")
    @Test fun completeFormActionsAndPillInflateInBothThemesAtLargeText() {
        for(night in listOf(Configuration.UI_MODE_NIGHT_NO,Configuration.UI_MODE_NIGHT_YES)) {
            val activity=Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java).setup().get()
            val config=Configuration(activity.resources.configuration).apply { uiMode=night;fontScale=1.6f }
            val context=android.view.ContextThemeWrapper(activity.createConfigurationContext(config),R.style.UI_Material)
            context.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet,true)
            val root=LayoutInflater.from(context).inflate(R.layout.view_pending_review_card,FrameLayout(context),false)
            val options=ReviewFormOptions(listOf(MemoryTypeRecord("custom","A Long Custom Type","")),emptyMap())
            var edited=memory()
            val form=PendingReviewForm(
                root.findViewById(R.id.review_fields),
                edited,
                options,
                true,
                activity.supportFragmentManager,
                "testDate",
                onExpandBody = {}
            ) { edited=it }
            root.measure(View.MeasureSpec.makeMeasureSpec(390,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED))
            root.layout(0,0,390,root.measuredHeight)
            assertEquals("A Long Custom Type",root.findViewById<TextView>(R.id.review_type).text.toString())
            assertTrue(root.findViewById<View>(R.id.review_scope).width>0)
            assertEquals(memory().content,root.findViewById<EditText>(R.id.review_body).text.toString())
            assertEquals(5,root.findViewById<EditText>(R.id.review_vibe).maxLines)
            assertEquals(1,root.findViewById<TextView>(R.id.pending_heading).maxLines)
            val fields=root.findViewById<ViewGroup>(R.id.review_fields)
            fun topIn(view: View): Int {
                val rect=android.graphics.Rect(0,0,view.width,view.height)
                fields.offsetDescendantRectToMyCoords(view,rect)
                return rect.top
            }
            assertTrue(topIn(root.findViewById(R.id.review_body)) < topIn(root.findViewById(R.id.review_title)))
            assertTrue(topIn(root.findViewById(R.id.review_title)) < topIn(root.findViewById(R.id.review_scope)))
            assertTrue(topIn(root.findViewById(R.id.review_scope)) < topIn(root.findViewById(R.id.review_importance_row)))
            assertTrue(topIn(root.findViewById(R.id.review_importance_row)) < topIn(root.findViewById(R.id.review_vibe)))
            assertTrue(topIn(root.findViewById(R.id.review_vibe)) < topIn(root.findViewById(R.id.md_root)))
            assertTrue(topIn(root.findViewById(R.id.md_root)) < topIn(root.findViewById(R.id.tag_entry_section)))
            assertEquals(View.VISIBLE,root.findViewById<View>(R.id.review_expand_body).visibility)
            val container=root as ViewGroup
            assertTrue(container.indexOfChild(root.findViewById(R.id.review_parent_actions)) < container.indexOfChild(root.findViewById(R.id.review_members)))
            root.findViewById<EditText>(R.id.review_title).setText("Inline edit")
            assertEquals("Inline edit",edited.title)
            form.setImportanceVisible(false)
            assertEquals(View.GONE,root.findViewById<View>(R.id.review_importance_row).visibility)
            assertEquals(3,edited.importance)
            val member=LayoutInflater.from(context).inflate(R.layout.view_pending_review_member,FrameLayout(context),false)
            val pill=member.findViewById<org.teslasoft.assistant.ui.widgets.SegmentedPill>(R.id.review_decisions)
            pill.select(member.findViewById(R.id.review_keep),false)
            assertTrue(member.findViewById<View>(R.id.review_keep).isSelected)
            pill.select(member.findViewById(R.id.review_delete),false)
            assertFalse(member.findViewById<View>(R.id.review_keep).isSelected)
            assertTrue(member.findViewById<View>(R.id.review_delete).isSelected)
        }
    }
    @Test fun pickerHeaderAndFooterAreOutsideTheScrollingList() {
        val activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.UI_Material);activity.theme.applyStyle(R.style.ThemeOverlay_Phosphor_Violet,true)
        val root=LayoutInflater.from(activity).inflate(R.layout.activity_pending_review_picker,FrameLayout(activity),false)
        val header=root.findViewById<View>(R.id.action_bar)
        val footer=root.findViewById<View>(R.id.review_picker_footer)
        val list=root.findViewById<View>(R.id.review_picker_list)
        assertSame(header.parent,list.parent);assertSame(footer.parent,list.parent)
        assertNotSame(list,footer.parent)
        root.measure(View.MeasureSpec.makeMeasureSpec(390,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(780,View.MeasureSpec.EXACTLY))
        root.layout(0,0,390,780)
        assertTrue(list.bottom<=footer.top);assertTrue(list.top>=header.bottom)
        assertTrue(root.findViewById<TextView>(R.id.activity_title).width>0)
    }
    @Test fun sourceLinkWaitsForEditsToBeSavedBeforeOpeningTheConversation() {
        val activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.UI_Material)
        val container=android.widget.LinearLayout(activity)
        var continueAfterSave:(()->Unit)?=null
        MemorySourceLines.render(activity,container,listOf(listOf(
            MemorySourceLines.Line.Open("source-chat","Conversation Title")
        )),beforeOpen={ open -> continueAfterSave=open })
        val group=container.getChildAt(1) as ViewGroup
        val link=group.getChildAt(0) as TextView
        assertEquals("Source and Origin",(container.getChildAt(0) as TextView).text.toString())
        assertEquals("Conversation: Conversation Title",link.text.toString())
        link.performClick()
        assertNotNull(continueAfterSave)
        assertNull(org.robolectric.Shadows.shadowOf(activity).nextStartedActivity)
        continueAfterSave!!.invoke()
        val opened=org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
        assertEquals("source-chat",opened.getStringExtra("chatId"))
        assertEquals("Conversation Title",opened.getStringExtra("name"))
    }

}
