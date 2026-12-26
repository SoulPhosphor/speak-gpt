package org.teslasoft.assistant.ui.activities.memory

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.checkbox.MaterialCheckBox
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class PendingReviewUiInstrumentedTest {
    private val context:Context get()=ApplicationProvider.getApplicationContext()
    private lateinit var store:MemoryStore
    private lateinit var pending:String
    private lateinit var active:String
    private lateinit var inactive:String
    private lateinit var marker:String
    private val ids=ArrayList<String>()
    private fun record(status:String):MemoryRecord {
        val id=MemoryId.generate(MemoryId.Type.ASSOCIATIVE);ids.add(id)
        return MemoryRecord(id,"global","$marker complete original $status text",null,"[\"$marker\"]",0,
            emptyList(),emptyList(),emptyList(),emptyList(),null,"[]",MemoryStore.nowIso(),null,status,null,
            emptyList(),emptyList(),emptyList(),title="UI $status")
    }
    @Before fun prepare() {
        System.loadLibrary("sqlcipher");marker="review-ui-${System.nanoTime()}"
        store=MemoryStore.getInstance(context)
        val p=record("draft");val a=record("active");val i=record("archived")
        listOf(p,a,i).forEach(store::insertMemory)
        pending=p.memoryId;active=a.memoryId;inactive=i.memoryId
        val repo=PendingReviewStorage(store);repo.open(pending)!!;repo.includeSuggestions(pending,listOf(a,i))
        MemoryBrowserFilterState.reset();MemoryBrowserFilterState.status.clear();MemoryBrowserFilterState.status.add("draft")
        MemoryBrowserFilterState.tags.add(marker)
    }
    @After fun cleanup() {
        flush();ids.forEach { runCatching { store.deleteMemory(it) } };MemoryBrowserFilterState.reset()
    }
    private fun flush() { val done=CountDownLatch(1);PendingReviewIo.run { done.countDown() };assertTrue(done.await(20,TimeUnit.SECONDS)) }
    private fun await(condition:()->Boolean) {
        val until=SystemClock.uptimeMillis()+20000
        while(SystemClock.uptimeMillis()<until) { if(condition())return;SystemClock.sleep(50) }
        assertTrue("Native review controls did not reach the expected state",condition())
    }
    @Test fun datesStayInsideDetailsAndSurviveRecreation() {
        val current = store.getMemory(active)!!
        store.updateMemory(current.copy(importantDate = MemoryDate(java.time.LocalDate.of(2027, 1, 31))), null)
        val intent = Intent(context, MemoryEditorActivity::class.java).putExtra("memoryId", active)
        ActivityScenario.launch<MemoryEditorActivity>(intent).use { scenario ->
            fun waitForDate() = await {
                var ready = false
                scenario.onActivity { ready = it.findViewById<View>(R.id.md_details).visibility == View.VISIBLE }
                ready
            }
            waitForDate()
            scenario.onActivity {
                assertEquals("Jan 31, 2027", it.findViewById<TextView>(R.id.md_pick).text.toString())
                it.findViewById<EditText>(R.id.md_before).setText("5")
                it.findViewById<View>(R.id.md_enabled).performClick()
            }
            scenario.recreate()
            waitForDate()
            scenario.onActivity {
                val before = it.findViewById<EditText>(R.id.md_before)
                assertEquals("5", before.text.toString())
                assertFalse(before.isEnabled)
                it.findViewById<View>(R.id.md_clear).performClick()
                assertEquals(View.GONE, it.findViewById<View>(R.id.md_details).visibility)
            }
        }
    }

    @Test fun inlineEditingIndependentDecisionsAndCollapseSurviveActivityRecreationWithoutChangingOriginals() {
        ActivityScenario.launch<MemoryBrowserActivity>(Intent(context,MemoryBrowserActivity::class.java)).use { scenario ->
            await { var found=false;scenario.onActivity { a -> found=a.findViewById<View>(R.id.root).findViewWithTag<View>(pending)?.findViewById<View>(R.id.review_save)?.isEnabled==true };found }
            scenario.onActivity { a ->
                val card=a.findViewById<View>(R.id.root).findViewWithTag<View>(pending)
                card.findViewById<EditText>(R.id.review_title).setText("Durable inline title")
                val activeCard=card.findViewWithTag<View>(active)
                val inactiveCard=card.findViewWithTag<View>(inactive)
                assertEquals("Retire",activeCard.findViewById<TextView>(R.id.review_middle).text.toString())
                assertEquals("Connect",inactiveCard.findViewById<TextView>(R.id.review_middle).text.toString())
                activeCard.findViewById<EditText>(R.id.review_member_body).setText("Staged older text")
                activeCard.findViewById<View>(R.id.review_middle).performClick()
                inactiveCard.findViewById<View>(R.id.review_middle).performClick()
                card.findViewById<View>(R.id.review_expand).performClick()
                assertEquals(View.GONE,card.findViewById<View>(R.id.review_members).visibility)
                assertTrue(card.findViewById<View>(R.id.review_parent_actions).top < card.findViewById<View>(R.id.review_members).top)
            }
            flush()
            assertTrue(store.getMemory(active)!!.content.contains("complete original"))
            scenario.recreate()
            await { var found=false;scenario.onActivity { a ->
                val card=a.findViewById<View>(R.id.root).findViewWithTag<View>(pending)
                found=card?.findViewById<EditText>(R.id.review_title)?.text.toString()=="Durable inline title"
            };found }
            val draft=PendingReviewStorage(store).read(pending)!!
            assertFalse(draft.expanded)
            assertEquals(ReviewDecision.RETIRE,draft.members.first { it.id==active }.decision)
            assertEquals(ReviewDecision.CONNECT,draft.members.first { it.id==inactive }.decision)
            assertEquals("Staged older text",draft.members.first { it.id==active }.edited.content)
            assertEquals("archived",store.getMemory(inactive)!!.status)
        }
    }
    @Test fun pickerCancelAndRecreationKeepTheReviewUnchangedWhileUpdateCanRemoveEverySuggestion() {
        val before=PendingReviewStorage(store).read(pending)!!
        val intent=Intent(context,PendingReviewPickerActivity::class.java).putExtra("pendingId",pending)
        fun loadAndRemove(scenario:ActivityScenario<PendingReviewPickerActivity>) {
            await { var ready=false;scenario.onActivity { a -> ready=a.findViewById<TextView>(R.id.review_picker_count)?.text?.contains("2 Selected")==true };ready }
            scenario.onActivity { a -> a.findViewById<EditText>(R.id.review_picker_search).setText(marker) }
            // The inactive scanner suggestion is an included row, even though
            // only Active library records can be newly added.
            for(position in 1..2) {
                scenario.onActivity { a -> a.findViewById<RecyclerView>(R.id.review_picker_list).scrollToPosition(position) }
                await { var clicked=false;scenario.onActivity { a ->
                    val holder=a.findViewById<RecyclerView>(R.id.review_picker_list).findViewHolderForAdapterPosition(position)
                    val check=holder?.itemView?.findViewById<MaterialCheckBox>(R.id.review_candidate_check)
                    if(check?.isChecked==true) { check.performClick();clicked=true }
                };clicked }
            }
            scenario.onActivity { a -> assertEquals("Update Review",a.findViewById<TextView>(R.id.review_picker_apply).text.toString()) }
        }
        ActivityScenario.launch<PendingReviewPickerActivity>(intent).use { scenario ->
            loadAndRemove(scenario);flush();scenario.recreate()
            await { var ready=false;scenario.onActivity { a -> ready=a.findViewById<TextView>(R.id.review_picker_apply).text.toString()=="Update Review" };ready }
            scenario.onActivity { a -> a.findViewById<View>(R.id.review_picker_cancel).performClick() }
        }
        flush();assertEquals(before,PendingReviewStorage(store).read(pending))
        ActivityScenario.launch<PendingReviewPickerActivity>(intent).use { scenario ->
            loadAndRemove(scenario)
            scenario.onActivity { a -> a.findViewById<View>(R.id.review_picker_apply).performClick() }
            flush()
        }
        val after=PendingReviewStorage(store).read(pending)!!
        assertTrue(after.members.isEmpty());assertEquals(setOf(active,inactive),after.excluded.keys)
        assertEquals("active",store.getMemory(active)!!.status);assertEquals("archived",store.getMemory(inactive)!!.status)
    }
    @Test fun pairEditorKeepsTheParentDraftAndDoesNotOfferPartialLegacyApprovals() {
        val other=record("draft").copy(content="A separate Pending target $marker");store.insertMemory(other)
        val reviews=PendingReviewStorage(store)
        reviews.mutate(pending) { review -> review.copy(edited=review.edited.copy(
            title="Keep this title",content=other.content,vibe="Keep this vibe",importance=2)) }
        val original=store.getMemory(pending)!!
        ActivityScenario.launch<MemoryPossibleMatchReviewActivity>(Intent(context,MemoryPossibleMatchReviewActivity::class.java)
            .putExtra("draftId",pending).putExtra(MemoryPossibleMatchReviewActivity.EXTRA_RELATED_ID,other.memoryId)).use { scenario ->
            await { var ready=false;scenario.onActivity { a ->
                ready=a.findViewById<View>(R.id.pair_edit)?.isEnabled==true
            };ready }
            scenario.onActivity { a ->
                assertEquals(View.GONE,a.findViewById<View>(R.id.review_resolution).visibility)
                a.findViewById<View>(R.id.pair_edit).performClick()
                assertEquals(other.content,a.findViewById<EditText>(R.id.pair_content).text.toString())
                a.findViewById<EditText>(R.id.pair_content).setText("Pair editor correction")
                a.findViewById<View>(R.id.pair_edit_save).performClick()
            }
            await { reviews.read(pending)?.edited?.content=="Pair editor correction" }
            val edited=reviews.read(pending)!!
            assertEquals("Keep this title",edited.edited.title);assertEquals("Keep this vibe",edited.edited.vibe)
            assertEquals(2,edited.edited.importance);assertEquals(original,store.getMemory(pending))
            assertTrue(reviews.sourcesHold(edited))
            assertEquals("active",store.getMemory(active)!!.status);assertEquals("archived",store.getMemory(inactive)!!.status)
        }
    }

}
