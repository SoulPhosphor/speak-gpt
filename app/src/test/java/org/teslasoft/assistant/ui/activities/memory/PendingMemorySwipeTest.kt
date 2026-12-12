package org.teslasoft.assistant.ui.activities.memory

import android.app.Activity
import android.app.Application
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.Config
import org.teslasoft.assistant.ui.widgets.PendingReviewSwipeLayout

@RunWith(RobolectricTestRunner::class)
@Config(manifest=Config.NONE, application=Application::class, sdk=[28,36])
@ConscryptMode(ConscryptMode.Mode.OFF)
class PendingMemorySwipeTest {
    private fun layout(): PendingReviewSwipeLayout {
        val activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        val card=PendingReviewSwipeLayout(activity)
        activity.setContentView(FrameLayout(activity).apply { addView(card) })
        return card.apply {
            measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY))
            layout(0,0,400,600)
        }
    }
    private fun event(view: View, action: Int, x: Float, y: Float) {
        val time=SystemClock.uptimeMillis()
        MotionEvent.obtain(time,time,action,x,y,0).also { view.dispatchTouchEvent(it);it.recycle() }
    }
    private fun gesture(view: View, x: Float, y: Float, endX: Float, endY: Float, cancelled:Boolean=false) {
        event(view,MotionEvent.ACTION_DOWN,x,y)
        event(view,MotionEvent.ACTION_MOVE,(x+endX)/2,(y+endY)/2)
        event(view,if(cancelled)MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP,endX,endY)
    }
    @Test fun horizontalSwipesDispatchEachDirectionOnceAndRestoreTheCard() {
        val view=layout();val actions=ArrayList<Boolean>();view.onSwipe={ actions.add(it) }
        gesture(view,50f,30f,350f,30f)
        gesture(view,350f,30f,50f,30f)
        assertEquals(listOf(true,false),actions)
        assertEquals(0f,view.translationX,0f)
    }
    @Test fun scrollsShortDragsCancelledAndDisabledGesturesNeverResolveAMemory() {
        val view=layout();val actions=ArrayList<Boolean>();view.onSwipe={ actions.add(it) }
        gesture(view,150f,30f,160f,330f)
        gesture(view,150f,30f,160f,30f)
        gesture(view,50f,30f,350f,30f,cancelled=true)
        view.isEnabled=false
        gesture(view,50f,30f,350f,30f)
        assertTrue(actions.isEmpty());assertEquals(0f,view.translationX,0f)
    }
    @Test fun draggingInsideTheEditableTextDoesNotAcceptOrDeleteTheMemory() {
        val view=layout();val actions=ArrayList<Boolean>();view.onSwipe={ actions.add(it) }
        val text=EditText(view.context).apply { setText("Editable memory text") }
        view.addView(text,android.widget.LinearLayout.LayoutParams(400,180))
        view.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY))
        view.layout(0,0,400,600)
        gesture(view,50f,60f,350f,60f)
        assertTrue(actions.isEmpty())
    }
    @Test fun roleplayPendingRowsKeepTheirButtonsAndSwipeTheCurrentlyBoundMemoryAfterRecycling() {
        val activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(org.teslasoft.assistant.R.style.UI_Material)
        val parent=FrameLayout(activity)
        val rows=listOf("first","second").map { org.teslasoft.assistant.ui.adapters.memory.MemoryRow(
            id=it,title=it,pendingActions=true,browserCard=true) }
        val actions=ArrayList<Pair<String,String>>()
        val adapter=org.teslasoft.assistant.ui.adapters.memory.MemoryRowAdapter(rows,activity)
        adapter.setOnRowListener(object:org.teslasoft.assistant.ui.adapters.memory.MemoryRowAdapter.OnRowListener {
            override fun onClick(row:org.teslasoft.assistant.ui.adapters.memory.MemoryRow) {}
            override fun onAction(row:org.teslasoft.assistant.ui.adapters.memory.MemoryRow,anchor:View) {}
            override fun onPendingAction(row:org.teslasoft.assistant.ui.adapters.memory.MemoryRow,action:String) { actions.add(row.id to action) }
        })
        val first=adapter.getView(0,null,parent)
        first.findViewById<View>(org.teslasoft.assistant.R.id.action_accept).performClick()
        first.findViewById<View>(org.teslasoft.assistant.R.id.action_delete).performClick()
        val recycled=adapter.getView(1,first,parent)
        assertSame(first,recycled)
        recycled.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY))
        recycled.layout(0,0,400,600)
        gesture(recycled,50f,30f,350f,30f)
        gesture(recycled,350f,30f,50f,30f)
        assertEquals(listOf("first" to "accept","first" to "delete","second" to "accept","second" to "delete"),actions)
    }

}
