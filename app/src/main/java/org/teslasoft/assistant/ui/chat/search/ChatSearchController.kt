package org.teslasoft.assistant.ui.chat.search

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import io.noties.markwon.Markwon
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.R
import org.teslasoft.assistant.ui.chat.ChatMarkdownRenderer
import org.teslasoft.assistant.ui.chat.ChatTranscriptRecyclerView
import org.teslasoft.assistant.ui.chat.PortraitAwareMessageTextView
import java.util.concurrent.ConcurrentHashMap

/**
 * The chat's Search bar (owner design): opened by Search in the chat menu,
 * two rows under the header. Typing finds every match in the messages' shown
 * text, highlights them, and moves to the oldest; Previous and Next step
 * through them and wrap at either end; Close or Back closes the bar, removes
 * the highlights and leaves the chat where it is.
 *
 * The chat screen only opens it, closes it on Back and disposes of it; the
 * search, the counter, the highlights and the scrolling all live here.
 */
class ChatSearchController(
    private val bar: View,
    private val list: ChatTranscriptRecyclerView,
    private val adapter: RecyclerView.Adapter<*>,
    private val scope: CoroutineScope,
    private val worker: CoroutineDispatcher = Dispatchers.Default,
    private val messages: () -> List<HashMap<String, Any>>
) {
    private val context: Context = bar.context
    private val input: EditText = bar.findViewById(R.id.chat_search_input)
    private val count: TextView = bar.findViewById(R.id.chat_search_count)
    private val previous: ImageButton = bar.findViewById(R.id.chat_search_previous)
    private val next: ImageButton = bar.findViewById(R.id.chat_search_next)
    private val close: ImageButton = bar.findViewById(R.id.chat_search_close)

    private val handler = Handler(Looper.getMainLooper())
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var matchColor = 0
    private var currentMatchColor = 0

    /** Assistant messages' displayed text, by their Markdown, while the bar is open. */
    private val rendered = ConcurrentHashMap<String, String>()
    private val markdown: Markwon by lazy { ChatMarkdownRenderer.builder(context, input.textSize).build() }

    private var query = ""
    private var results = ChatSearchResults.EMPTY
    private var job: Job? = null

    /** Each search gets a number; a search that finishes after a newer one started is thrown away. */
    private var generation = 0

    /** A newly typed search has not shown its results yet; a refresh meanwhile still moves to its first match. */
    private var jumpPending = false

    /** Each move gets a number, so a late alignment never pulls the chat after a newer move or the user's own scroll. */
    private var scrollToken = 0
    private var settingText = false

    /** Set once this controller is replaced; it then never acts on the bar again. */
    private var disposed = false

    val isOpen: Boolean get() = !disposed && bar.visibility == View.VISIBLE

    private val typed = Runnable { search(jump = true) }
    private val chatChanged = Runnable { search(jump = false) }

    private val dataObserver = object : RecyclerView.AdapterDataObserver() {
        override fun onChanged() = scheduleRefresh()
        override fun onItemRangeChanged(positionStart: Int, itemCount: Int) = scheduleRefresh()
        override fun onItemRangeChanged(positionStart: Int, itemCount: Int, payload: Any?) = scheduleRefresh()
        override fun onItemRangeInserted(positionStart: Int, itemCount: Int) = scheduleRefresh()
        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) = scheduleRefresh()
        override fun onItemRangeMoved(fromPosition: Int, toPosition: Int, itemCount: Int) = scheduleRefresh()
    }

    private val rowListener = object : RecyclerView.OnChildAttachStateChangeListener {
        override fun onChildViewAttachedToWindow(view: View) = attachPainter(view)
        override fun onChildViewDetachedFromWindow(view: View) {
            messageText(view)?.searchPainter = null
        }
    }

    private val userScroll = object : RecyclerView.OnScrollListener() {
        override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
            if (newState == RecyclerView.SCROLL_STATE_DRAGGING) scrollToken++
        }
    }

    private val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (settingText) return
                query = s?.toString().orEmpty()
                handler.removeCallbacks(typed)
                // The search running for the previous text is out of date
                // now, even before the new one starts.
                job?.cancel()
                generation++
                jumpPending = true
                if (ChatSearchText.isSearchable(query)) {
                    handler.postDelayed(typed, TYPING_DELAY_MS)
                } else {
                    search(jump = true)
                }
            }
        }

    init {
        input.addTextChangedListener(watcher)
        input.setOnEditorActionListener { _, actionId, event ->
            val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_SEARCH || enter) {
                hideKeyboard()
                true
            } else {
                false
            }
        }
        previous.setOnClickListener { move(results.previous()) }
        next.setOnClickListener { move(results.next()) }
        close.setOnClickListener { close() }
    }

    fun open() {
        if (disposed) return
        if (!isOpen) {
            matchColor = MaterialColors.getColor(bar, R.attr.appChatSearchMatchColor)
            currentMatchColor = MaterialColors.getColor(bar, R.attr.appChatSearchCurrentMatchColor)
            bar.visibility = View.VISIBLE
            adapter.registerAdapterDataObserver(dataObserver)
            list.addOnChildAttachStateChangeListener(rowListener)
            list.addOnScrollListener(userScroll)
            for (index in 0 until list.childCount) attachPainter(list.getChildAt(index))
            showStatus()
        }
        input.requestFocus()
        input.post {
            (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
                ?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    /** Back closes the bar when it is open; returns whether it did. */
    fun closeIfOpen(): Boolean {
        if (!isOpen) return false
        close()
        return true
    }

    fun close() {
        if (!isOpen) return
        job?.cancel()
        generation++
        scrollToken++
        jumpPending = false
        handler.removeCallbacksAndMessages(null)
        hideKeyboard()
        input.clearFocus()
        bar.visibility = View.GONE
        adapter.unregisterAdapterDataObserver(dataObserver)
        list.removeOnChildAttachStateChangeListener(rowListener)
        list.removeOnScrollListener(userScroll)
        for (index in 0 until list.childCount) {
            messageText(list.getChildAt(index))?.let {
                it.searchPainter = null
                it.invalidate()
            }
        }
        settingText = true
        input.setText("")
        settingText = false
        query = ""
        results = ChatSearchResults.EMPTY
        rendered.clear()
        showStatus()
    }

    /** Closes the bar and lets go of its views, so a controller made for the same bar alone handles it. */
    fun dispose() {
        close()
        job?.cancel()
        disposed = true
        input.removeTextChangedListener(watcher)
        input.setOnEditorActionListener(null)
        previous.setOnClickListener(null)
        next.setOnClickListener(null)
        close.setOnClickListener(null)
    }

    private fun scheduleRefresh() {
        if (!ChatSearchText.isSearchable(query)) return
        // A search still running read the chat before this change; its
        // result is out of date. A move to the first match it still owed
        // stays pending for the search that replaces it.
        if (job?.isActive == true) {
            job?.cancel()
            generation++
        }
        handler.removeCallbacks(chatChanged)
        handler.postDelayed(chatChanged, CHAT_CHANGE_DELAY_MS)
    }

    /**
     * Reads the chat as it is now and finds the matches away from the main
     * thread. [jump] (a new search) moves to the oldest match; otherwise the
     * counter stays on the match it pointed at.
     */
    private fun search(jump: Boolean) {
        job?.cancel()
        val token = ++generation
        val term = query
        val jumping = jump || jumpPending
        if (!isOpen || !ChatSearchText.isSearchable(term)) {
            jumpPending = false
            results = ChatSearchResults.EMPTY
            showStatus()
            return
        }
        jumpPending = jumping
        val rows = ChatSearchSource.rows(messages())
        // Build the Markdown renderer here on the main thread; rendering then runs in the background.
        if (rows.any { it.markdown }) markdown
        job = scope.launch {
            val found = withContext(worker) { matchesIn(rows, term) }
            if (token != generation || !isOpen) return@launch
            jumpPending = false
            results = if (jumping) ChatSearchResults.startingAtOldest(found) else results.reconciledWith(found)
            showStatus()
            if (jumping) results.current?.let(::scrollTo)
        }
    }

    private suspend fun matchesIn(rows: List<ChatSearchSource.Row>, term: String): List<ChatSearchMatch> {
        val matches = ArrayList<ChatSearchMatch>()
        for (row in rows) {
            kotlin.coroutines.coroutineContext.ensureActive()
            val found = ChatSearchText.find(displayedText(row), term)
            for (occurrence in found.indices) {
                matches += ChatSearchMatch(row.position, row.messageId, occurrence)
            }
        }
        // Keep only the rendered text of messages the chat still has.
        val current = rows.mapTo(HashSet()) { it.text }
        rendered.keys.retainAll(current)
        return matches
    }

    /** The text a row's message shows: assistant messages are drawn from Markdown. */
    private fun displayedText(row: ChatSearchSource.Row): String {
        if (!row.markdown) return row.text
        return rendered.getOrPut(row.text) {
            try {
                markdown.toMarkdown(ChatMarkdownRenderer.prepare(row.text)).toString()
            } catch (_: Exception) {
                row.text
            }
        }
    }

    private fun move(updated: ChatSearchResults) {
        results = updated
        showStatus()
        results.current?.let(::scrollTo)
    }

    private fun showStatus() {
        val status = ChatSearchStatus.of(query, results)
        count.text = when (status) {
            ChatSearchStatus.Idle -> ""
            ChatSearchStatus.NoMatches -> context.getString(R.string.search_no_results)
            is ChatSearchStatus.Counting -> context.getString(R.string.chat_search_count, status.ordinal, status.total)
        }
        previous.isEnabled = status.arrowsEnabled
        next.isEnabled = status.arrowsEnabled
        for (index in 0 until list.childCount) messageText(list.getChildAt(index))?.invalidate()
    }

    // ---- Highlights ----

    private fun messageText(row: View): PortraitAwareMessageTextView? =
        row.findViewById<View>(R.id.message) as? PortraitAwareMessageTextView

    private fun attachPainter(row: View) {
        val text = messageText(row) ?: return
        text.searchPainter = { canvas -> paintMatches(canvas, row, text) }
        text.invalidate()
    }

    /** Draws every match in this row's message behind its text; the counter's match is stronger. */
    private fun paintMatches(canvas: Canvas, row: View, text: TextView) {
        if (!isOpen || !ChatSearchText.isSearchable(query)) return
        val layout = text.layout ?: return
        val position = list.getChildAdapterPosition(row)
        if (position == RecyclerView.NO_POSITION) return
        val ranges = ChatSearchText.find(text.text, query)
        if (ranges.isEmpty()) return
        val currentOccurrence = results.current?.takeIf { it.position == position }?.occurrence
        val save = canvas.save()
        canvas.translate(text.totalPaddingLeft.toFloat(), text.totalPaddingTop.toFloat())
        ranges.forEachIndexed { occurrence, range ->
            path.reset()
            layout.getSelectionPath(range.start, range.end, path)
            paint.color = if (occurrence == currentOccurrence) currentMatchColor else matchColor
            canvas.drawPath(path, paint)
        }
        canvas.restoreToCount(save)
    }

    // ---- Scrolling ----

    /**
     * Brings the match into view: first its message, then, once the row is
     * laid out, the line inside the message that holds it, so a message taller
     * than the screen opens where the word is.
     */
    private fun scrollTo(match: ChatSearchMatch) {
        val manager = list.layoutManager as? LinearLayoutManager ?: return
        val token = ++scrollToken
        list.stopScroll()
        list.releaseResizeAnchor()
        manager.scrollToPositionWithOffset(match.position, scrollGap())
        list.post { alignLine(match, token) }
        // An assistant row draws its Markdown once more shortly after it is
        // bound; align again once that has settled.
        handler.postDelayed({ alignLine(match, token) }, SETTLE_DELAY_MS)
    }

    private fun alignLine(match: ChatSearchMatch, token: Int) {
        if (token != scrollToken || !isOpen || results.current != match) return
        val manager = list.layoutManager as? LinearLayoutManager ?: return
        val row = list.findViewHolderForAdapterPosition(match.position)?.itemView as? ViewGroup ?: return
        val text = messageText(row) ?: return
        val layout = text.layout ?: return
        val range = ChatSearchText.find(text.text, query).getOrNull(match.occurrence) ?: return
        val box = Rect()
        text.getDrawingRect(box)
        row.offsetDescendantRectToMyCoords(text, box)
        val lineTop = box.top + text.totalPaddingTop + layout.getLineTop(layout.getLineForOffset(range.start))
        manager.scrollToPositionWithOffset(match.position, scrollGap() - lineTop)
    }

    private fun scrollGap(): Int = context.resources.getDimensionPixelSize(R.dimen.chat_search_match_scroll_gap)

    private fun hideKeyboard() {
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(input.windowToken, 0)
    }

    private companion object {
        /** Typing pauses this long before the chat is searched. */
        const val TYPING_DELAY_MS = 150L

        /** A burst of chat changes (a streaming reply) is searched again once, this long after the last. */
        const val CHAT_CHANGE_DELAY_MS = 300L

        const val SETTLE_DELAY_MS = 150L
    }
}
