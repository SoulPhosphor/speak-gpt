package org.teslasoft.assistant.ui.chat.search

import android.app.Activity
import android.app.Application
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.MessageVisibility
import org.teslasoft.assistant.ui.chat.ChatTranscriptRecyclerView
import org.teslasoft.assistant.ui.chat.PortraitAwareMessageTextView
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class ChatSearchControllerTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @After fun tearDown() = scope.cancel()

    private class Rows(val messages: List<HashMap<String, Any>>) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = messages.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val row = LinearLayout(parent.context)
            row.addView(PortraitAwareMessageTextView(parent.context).apply { id = R.id.message })
            return object : RecyclerView.ViewHolder(row) {}
        }
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            holder.itemView.findViewById<TextView>(R.id.message).text = messages[position]["message"].toString()
        }
    }

    private class Screen(activity: Activity, val messages: ArrayList<HashMap<String, Any>>) {
        val root = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val bar: View = LayoutInflater.from(activity).inflate(R.layout.view_chat_search_bar, root, false)
        val adapter = Rows(messages)
        val list = ChatTranscriptRecyclerView(activity).apply {
            layoutManager = LinearLayoutManager(activity)
            adapter = this@Screen.adapter
        }
        val input: EditText get() = bar.findViewById(R.id.chat_search_input)
        val count: TextView get() = bar.findViewById(R.id.chat_search_count)
        val previous: ImageButton get() = bar.findViewById(R.id.chat_search_previous)
        val next: ImageButton get() = bar.findViewById(R.id.chat_search_next)
        val close: ImageButton get() = bar.findViewById(R.id.chat_search_close)

        init {
            root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            activity.setContentView(root)
            root.measure(View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 720, 1280)
        }
    }

    private fun message(text: String, bot: Boolean = false, hidden: Boolean = false) = hashMapOf<String, Any>(
        "message" to text, "isBot" to bot, MessageIdentity.KEY to "id-${text.hashCode()}"
    ).apply { if (hidden) put(MessageVisibility.KEY, true) }

    private fun screen(
        vararg messages: HashMap<String, Any>,
        worker: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.Default
    ): Pair<Screen, ChatSearchController> {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.UI_Material)
        val screen = Screen(activity, arrayListOf(*messages))
        val controller = ChatSearchController(screen.bar, screen.list, screen.adapter, scope, worker) { screen.messages }
        return screen to controller
    }

    /** Background work that runs only when the test says so. */
    private class HeldWork : java.util.concurrent.Executor {
        val waiting = java.util.ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { waiting.add(command) }
        fun runAll() { while (waiting.isNotEmpty()) waiting.poll()!!.run() }
    }

    @Test fun aSearchStillRunningWhenTheChatChangesNeverShowsItsResultAndTheNewOneStillMovesToTheFirstMatch() {
        val held = HeldWork()
        val (screen, search) = screen(message("garden one"), message("tree"), message("garden two"), worker = held.asCoroutineDispatcher())
        search.open()
        screen.input.setText("garden")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        assertTrue(held.waiting.isNotEmpty())
        // The first message is deleted while the search is still being worked on.
        screen.messages.removeAt(0)
        screen.adapter.notifyItemRemoved(0)
        held.runAll()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        assertEquals("", screen.count.text.toString())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
        held.runAll()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        assertEquals("1 of 1", screen.count.text.toString())
        val first = (screen.list.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
        assertTrue(first <= 1)
    }

    @Test fun aReplacedControllerNoLongerHandlesTheBar() {
        val (screen, old) = screen(message("garden one"), message("garden two"))
        var oldReads = 0
        val replaced = ChatSearchController(screen.bar, screen.list, screen.adapter, scope) { oldReads++; screen.messages }
        old.dispose()
        replaced.dispose()
        val current = ChatSearchController(screen.bar, screen.list, screen.adapter, scope) { screen.messages }
        current.open()
        assertFalse(old.isOpen)
        assertFalse(replaced.isOpen)
        type(screen, "garden", "1 of 2")
        screen.messages.add(message("garden three"))
        screen.adapter.notifyItemInserted(2)
        settle(screen) { screen.count.text.toString() == "1 of 3" }
        assertEquals("1 of 3", screen.count.text.toString())
        assertEquals(0, oldReads)
        screen.close.performClick()
        assertFalse(current.isOpen)
    }

    @Test fun aSearchStillRunningWhenNewTextIsTypedNeverShowsItsResult() {
        val held = HeldWork()
        val (screen, search) = screen(message("garden one"), message("garden two"), message("tree"), worker = held.asCoroutineDispatcher())
        search.open()
        screen.input.setText("garden")
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        assertTrue(held.waiting.isNotEmpty())
        // New text arrives while the first search is still being worked on;
        // the first search then finishes before the new one starts.
        screen.input.setText("zzz")
        held.runAll()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        assertEquals("", screen.count.text.toString())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        held.runAll()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        assertEquals("No Matches", screen.count.text.toString())
    }

    /** Lets the background search finish and its result reach the main thread. */
    private fun settle(screen: Screen, until: () -> Boolean = { true }) {
        repeat(200) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
            if (until()) return
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400))
    }

    private fun type(screen: Screen, text: String, expected: String) {
        screen.input.setText(text)
        settle(screen) { screen.count.text.toString() == expected }
        assertEquals(expected, screen.count.text.toString())
    }

    @Test fun searchMenuOpensTheBarAndTypingCountsFromTheOldestMatch() {
        val (screen, search) = screen(
            message("My garden is small"),
            message("Gardens need **water** and a garden plan", bot = true),
            message("Nothing here", bot = true)
        )
        assertEquals(View.GONE, screen.bar.visibility)
        search.open()
        assertTrue(search.isOpen)
        assertEquals("", screen.count.text.toString())
        assertFalse(screen.previous.isEnabled)
        type(screen, "garden", "1 of 3")
        assertTrue(screen.previous.isEnabled)
        assertTrue(screen.next.isEnabled)
        // Markdown marks are not part of what an assistant message shows.
        type(screen, "water and", "1 of 1")
        type(screen, "**water**", "No Matches")
        assertFalse(screen.previous.isEnabled)
        assertFalse(screen.next.isEnabled)
    }

    @Test fun theArrowsWrapPreviousFromTheOldestToTheNewestAndNextBack() {
        val (screen, search) = screen(message("garden one"), message("garden two"), message("garden three"))
        search.open()
        type(screen, "garden", "1 of 3")
        screen.previous.performClick()
        assertEquals("3 of 3", screen.count.text.toString())
        screen.previous.performClick()
        assertEquals("2 of 3", screen.count.text.toString())
        screen.next.performClick()
        screen.next.performClick()
        assertEquals("1 of 3", screen.count.text.toString())
    }

    @Test fun messagesHiddenFromTheAiAreSearched() {
        val (screen, search) = screen(message("a hidden garden", hidden = true), message("a garden"))
        search.open()
        type(screen, "garden", "1 of 2")
    }

    @Test fun aChatChangeWhileOpenUpdatesTheCountAndKeepsTheSameMatch() {
        val (screen, search) = screen(message("garden one"), message("garden two"))
        search.open()
        type(screen, "garden", "1 of 2")
        screen.next.performClick()
        assertEquals("2 of 2", screen.count.text.toString())
        screen.messages.add(0, message("a new garden above"))
        screen.adapter.notifyItemInserted(0)
        settle(screen) { screen.count.text.toString() == "3 of 3" }
        assertEquals("3 of 3", screen.count.text.toString())
    }

    @Test fun aSearchThatFinishesAfterTheTextChangedIsThrownAway() {
        val (screen, search) = screen(message("garden"), message("garden"), message("tree"))
        search.open()
        screen.input.setText("garden")
        screen.input.setText("tree")
        settle(screen) { screen.count.text.toString() == "1 of 1" }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals("1 of 1", screen.count.text.toString())
    }

    @Test fun closeAndBackRemoveTheBarAndHighlightsAndForgetTheSearch() {
        val (screen, search) = screen(message("garden"))
        search.open()
        type(screen, "garden", "1 of 1")
        val row = screen.list.getChildAt(0)
        assertNotNull(row.findViewById<PortraitAwareMessageTextView>(R.id.message).searchPainter)
        screen.close.performClick()
        assertFalse(search.isOpen)
        assertEquals(View.GONE, screen.bar.visibility)
        assertEquals("", screen.input.text.toString())
        assertNull(row.findViewById<PortraitAwareMessageTextView>(R.id.message).searchPainter)
        assertFalse(search.closeIfOpen())
        search.open()
        assertEquals("", screen.count.text.toString())
        assertTrue(search.closeIfOpen())
        assertFalse(search.isOpen)
    }

    @Test fun pressingSearchOnTheKeyboardKeepsTheBarAndTheCount() {
        val (screen, search) = screen(message("garden"))
        search.open()
        type(screen, "garden", "1 of 1")
        screen.input.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH)
        assertTrue(search.isOpen)
        assertEquals("1 of 1", screen.count.text.toString())
    }
}
