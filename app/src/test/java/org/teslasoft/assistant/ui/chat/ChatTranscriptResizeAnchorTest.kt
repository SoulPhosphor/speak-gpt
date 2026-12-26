/*
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 */

package org.teslasoft.assistant.ui.chat

import android.app.Activity
import android.app.Application
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.LooperMode

/**
 * The keyboard or composer shrinking the chat viewport must keep the content
 * touching the composer in place (chat-keyboard-behavior.md, rule 4). At the
 * real end of a chat that content is the last row's bottom edge.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28, 36])
@LooperMode(LooperMode.Mode.PAUSED)
@ConscryptMode(ConscryptMode.Mode.OFF)
class ChatTranscriptResizeAnchorTest {

    @Test
    fun firstLayoutBindsOnlyTheEndEvenWithAnOversizedLastRow() {
        for (height in listOf(ROW, 2600)) {
            withTranscript(lastRowHeight = height) { t ->
                t.transcript.scrollToTranscriptEnd()
                t.layout(TALL)
                assertEquals(TALL - PADDING, t.lastBottom())
                assertFalse(0 in t.rows.bound)
                t.manager.scrollToPositionWithOffset(0, 0)
                t.layout(TALL)
                assertEquals(0, t.manager.findFirstVisibleItemPosition())
            }
        }
    }

    @Test
    fun firstLayoutPreservesShortChatTopAndExplicitTargetOffset() {
        withTranscript(count = 2) { t ->
            t.transcript.scrollToTranscriptEnd()
            t.layout(TALL)
            assertEquals(0, t.manager.findViewByPosition(0)!!.top)
        }
        withTranscript { t ->
            t.transcript.positionInitialTarget(14)
            t.layout(TALL)
            assertEquals(TALL / 4, t.manager.findViewByPosition(14)!!.top)
            assertFalse(0 in t.rows.bound)
            assertFalse(t.last in t.rows.bound)
        }
    }

    @Test
    fun shrinkingAtTheEndKeepsTheLastRowAgainstTheComposer() = withTranscript { t ->
        t.showEnd(TALL)

        t.resize(SHORT)

        assertEquals(SHORT - PADDING, t.lastBottom())
    }

    @Test
    fun growingAtTheEndKeepsTheLastRowAgainstTheComposer() = withTranscript { t ->
        t.showEnd(SHORT)

        t.resize(TALL)

        assertEquals(TALL - PADDING, t.lastBottom())
    }

    @Test
    fun aKeyboardArrivingOverSeveralFramesHoldsTheEndOnEveryFrame() = withTranscript { t ->
        t.showEnd(TALL)

        for (height in listOf(1500, 1320, 1110, 960, SHORT)) {
            t.resize(height)
            assertEquals(height - PADDING, t.lastBottom())
        }
        for (height in listOf(960, 1250, TALL)) {
            t.resize(height)
            assertEquals(height - PADDING, t.lastBottom())
        }
    }

    @Test
    fun aFinalReplyTallerThanTheScreenKeepsItsEndAgainstTheComposer() =
        withTranscript(lastRowHeight = 2600) { t ->
            t.showEnd(TALL)

            t.resize(SHORT)

            assertEquals(SHORT - PADDING, t.lastBottom())
        }

    @Test
    fun aFreshMeasurementReplacesAnAnchorThatWentStaleBeforeTheResize() = withTranscript { t ->
        t.showEnd(TALL)
        t.transcript.captureResizeAnchor()
        // The conversation moves after that note was taken, with no resize in
        // between, so the note no longer describes what touches the composer.
        t.manager.scrollToPositionWithOffset(10, 0)
        t.layout(TALL)
        val watched = t.manager.findLastVisibleItemPosition()
        val distance = t.manager.findViewByPosition(watched)!!.top - TALL

        t.layout(SHORT)

        assertEquals(SHORT + distance, t.manager.findViewByPosition(watched)!!.top)
    }

    @Test
    fun shrinkingMidChatKeepsTheSameRowTheSameDistanceFromTheComposer() = withTranscript { t ->
        t.layout(TALL)
        t.manager.scrollToPositionWithOffset(10, 0)
        t.layout(TALL)
        val anchorPosition = t.manager.findLastVisibleItemPosition()
        val distanceFromBottom = t.manager.findViewByPosition(anchorPosition)!!.top - TALL

        t.resize(SHORT)

        assertEquals(
            SHORT + distanceFromBottom,
            t.manager.findViewByPosition(anchorPosition)!!.top
        )
    }

    @Test
    fun aShortChatThatStillFitsStaysAtTheTop() = withTranscript(count = 2) { t ->
        t.layout(TALL)
        assertEquals(0, t.manager.findViewByPosition(0)!!.top)

        t.resize(SHORT)

        assertEquals(0, t.manager.findViewByPosition(0)!!.top)
    }

    @Test
    fun aShortChatThatStopsFittingMovesOnlyEnoughToStayAboveTheComposer() =
        withTranscript(count = 5) { t ->
            // 5 rows of 250: fits the tall viewport (1564 usable), not the short one (864).
            t.layout(TALL)
            assertEquals(0, t.manager.findViewByPosition(0)!!.top)

            t.resize(SHORT)

            // Sticky to the composer: the last row's bottom sits on it, so the
            // chat moved up by exactly the 386 it no longer fits by. (Row 0 is
            // now fully off screen and may be recycled, so row 1 is measured.)
            assertEquals(SHORT - PADDING, t.lastBottom())
            assertEquals(ROW - 386, t.manager.findViewByPosition(1)!!.top)

            t.resize(TALL)

            // Coming back down with the composer returns it to where it began.
            assertEquals(0, t.manager.findViewByPosition(0)!!.top)
            assertEquals(5 * ROW, t.lastBottom())
        }

    @Test
    fun aFingerOnTheChatKeepsTheKeyboardFromMovingIt() = withTranscript { t ->
        t.showEnd(TALL)
        // A row near the top stays on screen when nothing moves; rows near
        // the bottom are correctly left under the composer and recycled.
        val watched = t.manager.findFirstCompletelyVisibleItemPosition()
        val rowTop = t.manager.findViewByPosition(watched)!!.top

        t.touch(MotionEvent.ACTION_DOWN)
        t.resize(SHORT)

        // Rule 1: nothing automatic moves the conversation under a finger.
        assertEquals(rowTop, t.manager.findViewByPosition(watched)!!.top)

        t.touch(MotionEvent.ACTION_UP)
        t.showEnd(TALL)
        t.resize(SHORT)

        // Once the finger is lifted the hold works again.
        assertEquals(SHORT - PADDING, t.lastBottom())
    }

    @Test
    fun aFingerOnTheChatAlsoWinsWhileTheViewportGrows() = withTranscript { t ->
        t.showEnd(SHORT)
        val watched = t.manager.findFirstCompletelyVisibleItemPosition()
        val rowTop = t.manager.findViewByPosition(watched)!!.top

        t.touch(MotionEvent.ACTION_DOWN)
        t.resize(TALL)

        assertEquals(rowTop, t.manager.findViewByPosition(watched)!!.top)
        t.touch(MotionEvent.ACTION_UP)
    }

    @Test
    fun aManualScrollAfterCaptureTakesPrecedenceOverTheOldAnchor() = withTranscript { t ->
        t.showEnd(TALL)
        t.transcript.captureResizeAnchor()
        t.touch(MotionEvent.ACTION_DOWN)
        t.transcript.scrollBy(0, -ROW)
        t.touch(MotionEvent.ACTION_UP)
        val watched = t.manager.findLastVisibleItemPosition()
        val distance = t.manager.findViewByPosition(watched)!!.top - TALL

        t.layout(SHORT)

        assertEquals(SHORT + distance, t.manager.findViewByPosition(watched)!!.top)
    }

    @Test
    fun aReplyRelayoutCannotMoveTheConversationUnderAHeldFinger() = withTranscript { t ->
        t.showEnd(SHORT)
        val watched = t.manager.findFirstCompletelyVisibleItemPosition()
        val rowTop = t.manager.findViewByPosition(watched)!!.top
        t.touch(MotionEvent.ACTION_DOWN)
        t.resize(TALL)

        t.rows.lastRowHeight += 100
        t.rows.notifyItemChanged(LAST)
        t.layout(TALL)

        assertEquals(rowTop, t.manager.findViewByPosition(watched)!!.top)
        t.touch(MotionEvent.ACTION_UP)
    }

    @Test
    fun aGrowingDraftHoldsPositionWithoutAnExplicitComposerModeChange() = withTranscript { t ->
        t.showEnd(TALL)

        // Typing another line changes the editor's measured height without
        // calling applyMode or changing the keyboard's inset.
        t.layout(TALL - 100)

        assertEquals(TALL - 100 - PADDING, t.lastBottom())
    }

    @Test
    fun liftingAFingerDoesNotLetTheNextReplyUpdateMoveTheConversation() = withTranscript { t ->
        t.showEnd(SHORT)
        val watched = t.manager.findFirstCompletelyVisibleItemPosition()
        val rowTop = t.manager.findViewByPosition(watched)!!.top
        t.touch(MotionEvent.ACTION_DOWN)
        t.resize(TALL)
        t.touch(MotionEvent.ACTION_UP)

        t.rows.lastRowHeight += 100
        t.rows.notifyItemChanged(LAST)
        t.layout(TALL)

        assertEquals(rowTop, t.manager.findViewByPosition(watched)!!.top)
    }

    @Test
    fun theRemainingKeyboardFramesHoldThePlaceLeftByTheFinger() = withTranscript { t ->
        t.showEnd(SHORT)
        val watched = t.manager.findFirstCompletelyVisibleItemPosition()
        val top = t.manager.findViewByPosition(watched)!!.top
        t.touch(MotionEvent.ACTION_DOWN)
        t.resize(1250)
        t.touch(MotionEvent.ACTION_UP)
        val distance = top - 1250

        t.resize(TALL)

        assertEquals(TALL + distance, t.manager.findViewByPosition(watched)!!.top)
    }

    @Test
    fun anExplicitJumpReleasesThePlaceRetainedAfterTouch() = withTranscript { t ->
        t.showEnd(SHORT)
        t.touch(MotionEvent.ACTION_DOWN)
        t.resize(TALL)
        t.touch(MotionEvent.ACTION_UP)

        t.transcript.releaseResizeAnchor()
        t.manager.scrollToPositionWithOffset(10, 0)
        t.layout(TALL)

        assertEquals(0, t.manager.findViewByPosition(10)!!.top)
    }

    @Test
    fun aFreshSendReleasesTheOldHoldAndAllowsTheNewReplyToMove() = withTranscript { t ->
        val gate = ChatAutoScrollGate()
        val queue = ArrayList<Runnable>()
        t.transcript.onUserInteraction = { gate.disabled = true }
        t.showEnd(SHORT)
        val watched = t.manager.findFirstCompletelyVisibleItemPosition()
        val top = t.manager.findViewByPosition(watched)!!.top
        t.touch(MotionEvent.ACTION_DOWN)
        t.resize(TALL)
        t.touch(MotionEvent.ACTION_UP)
        t.rows.appendReply(1200)
        t.layout(TALL)
        assertEquals(top, t.manager.findViewByPosition(watched)!!.top)

        // This is the same turn-start operation used by typed Send, voice
        // sends and regeneration in ChatActivity.
        gate.beginTurn(t.transcript::releaseResizeAnchor)
        gate.post({ queue.add(it) }, { false }) { t.transcript.scrollToPosition(t.last) }
        queue.single().run()
        t.layout(TALL)

        assertEquals(TALL - PADDING, t.lastBottom())
    }

    @Test
    fun touchingAMessageChildAlsoStopsAutomaticFollow() = withTranscript { t ->
        t.showEnd(TALL)
        var stopped = false
        var childTouched = false
        t.transcript.onUserInteraction = { stopped = true }
        val child = t.manager.findViewByPosition(t.manager.findFirstCompletelyVisibleItemPosition())!!
        child.setOnTouchListener { _, _ -> childTouched = true; true }

        t.touch(MotionEvent.ACTION_DOWN, child.top + 50f)

        assertEquals(true, stopped)
        assertEquals(true, childTouched)
        t.touch(MotionEvent.ACTION_UP, child.top + 50f)
    }

    @Test
    fun aSendReleasesAnAlreadyCapturedResizeHold() = withTranscript { t ->
        t.layout(SHORT)
        t.manager.scrollToPositionWithOffset(10, 0)
        t.layout(SHORT)
        t.transcript.captureResizeAnchor()
        t.transcript.releaseResizeAnchor()
        t.transcript.shouldHoldPositionOnResize = { false }
        val row = t.manager.findFirstCompletelyVisibleItemPosition()
        val top = t.manager.findViewByPosition(row)!!.top

        t.layout(TALL)

        assertEquals(top, t.manager.findViewByPosition(row)!!.top)
    }

    private class Harness(
        val transcript: ChatTranscriptRecyclerView,
        val manager: LinearLayoutManager,
        val rows: Rows
    ) {
        val last get() = rows.itemCount - 1

        fun layout(height: Int) {
            transcript.measure(
                View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            )
            transcript.layout(0, 0, WIDTH, height)
            transcript.viewTreeObserver.dispatchOnPreDraw()
        }

        /** Same order as the app: note the anchor at the old size, then resize. */
        fun resize(height: Int) {
            transcript.captureResizeAnchor()
            layout(height)
        }

        fun showEnd(height: Int) {
            layout(height)
            manager.scrollToPositionWithOffset(last, height - PADDING - rows.heightOf(last))
            layout(height)
            assertEquals(height - PADDING, lastBottom())
        }

        fun lastBottom(): Int = manager.findViewByPosition(last)!!.bottom

        fun touch(action: Int, y: Float = 100f) {
            val event = MotionEvent.obtain(0L, 0L, action, WIDTH / 2f, y, 0)
            transcript.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    private fun withTranscript(
        count: Int = COUNT,
        lastRowHeight: Int = ROW,
        test: (Harness) -> Unit
    ) {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = controller.get()
            val manager = LinearLayoutManager(activity)
            val rows = Rows(count, lastRowHeight)
            val transcript = ChatTranscriptRecyclerView(activity).apply {
                clipToPadding = false
                setPadding(0, 0, 0, PADDING)
                layoutManager = manager
                itemAnimator = null
                adapter = rows
            }
            activity.setContentView(FrameLayout(activity).apply { addView(transcript) })
            test(Harness(transcript, manager, rows))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private class Rows(
        private var count: Int,
        var lastRowHeight: Int
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        val bound = mutableSetOf<Int>()

        fun heightOf(position: Int): Int = if (position == count - 1) lastRowHeight else ROW

        fun appendReply(height: Int) {
            count++
            lastRowHeight = height
            notifyItemInserted(count - 1)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
            object : RecyclerView.ViewHolder(View(parent.context)) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            bound += position
            holder.itemView.layoutParams =
                RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, heightOf(position))
        }

        override fun getItemCount(): Int = count
    }

    private companion object {
        const val WIDTH = 1080
        const val TALL = 1600
        const val SHORT = 900
        const val PADDING = 36
        const val ROW = 250
        const val COUNT = 30
        const val LAST = COUNT - 1
    }
}
