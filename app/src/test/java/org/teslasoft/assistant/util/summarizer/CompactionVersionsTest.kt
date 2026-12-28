/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.util.summarizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompactionVersionsTest {

    private fun v(count: Int, text: String, baseCount: Int = 0, baseText: String = "") =
        CompactionVersions.Version(count, text, baseCount, baseText)

    @Test
    fun aChatCompactedBeforeTabsGetsItsTextAsOneTab() {
        val state = CompactionVersions.current("", "Old text", 5)
        assertEquals(listOf(v(5, "Old text")), state.versions)
        assertEquals(0, state.activeIndex)
    }

    @Test
    fun nothingCompactedMeansNoTabs() {
        assertTrue(CompactionVersions.current("", "", 0).versions.isEmpty())
    }

    @Test
    fun theVersionInUseCarriesTheSavedEditedText() {
        val stored = CompactionVersions.toJson(CompactionVersions.State(listOf(v(5, "A"), v(15, "A\n\nB")), 1))
        val state = CompactionVersions.current(stored, "A\n\nB edited", 15)
        assertEquals("A\n\nB edited", state.versions[1].text)
        assertEquals("A", state.versions[0].text)
    }

    @Test
    fun eachCompactionAddsOneTabUpToFour() {
        var state = CompactionVersions.EMPTY
        for (n in 1..5) state = CompactionVersions.afterCompaction(state, v(n * 5, "t$n"))
        assertEquals(CompactionVersions.MAX_VERSIONS, state.versions.size)
        assertEquals(listOf(10, 15, 20, 25), state.versions.map { it.count })
        assertEquals(3, state.activeIndex)
    }

    @Test
    fun useThisSummaryMarksNewerTabsUnusedAndTheyCanBePutBack() {
        val three = CompactionVersions.State(listOf(v(5, "a"), v(15, "b"), v(20, "c")), 2)
        val back = CompactionVersions.use(three, 0)
        assertEquals(0, back.activeIndex)
        assertTrue(back.isUnused(1))
        assertTrue(back.isUnused(2))
        assertFalse(back.isUnused(0))
        val forward = CompactionVersions.use(back, 2)
        assertFalse(forward.isUnused(1))
        assertEquals(3, forward.versions.size)
    }

    @Test
    fun compactingAfterGoingBackDeletesTheUnusedTabs() {
        val back = CompactionVersions.State(listOf(v(5, "a"), v(15, "b"), v(20, "c")), 0)
        val next = CompactionVersions.afterCompaction(back, v(12, "a\n\nd", 5, "a"))
        assertEquals(listOf(5, 12), next.versions.map { it.count })
        assertEquals(1, next.activeIndex)
    }

    @Test
    fun recompactFromScratchLeavesExactlyOneTab() {
        val next = CompactionVersions.afterRecompactFromScratch(v(20, "fresh"))
        assertEquals(listOf(v(20, "fresh")), next.versions)
        assertEquals(0, next.activeIndex)
    }

    @Test
    fun redoReplacesOnlyTheNewestTabAndOnlyWhileItIsInUse() {
        val state = CompactionVersions.State(listOf(v(5, "a"), v(15, "a\n\nb", 5, "a")), 1)
        assertTrue(CompactionVersions.canRedo(state, 1))
        assertFalse(CompactionVersions.canRedo(state, 0))
        assertFalse(CompactionVersions.canRedo(CompactionVersions.use(state, 0), 1))
        val redone = CompactionVersions.afterRedoNewest(state, v(15, "a\n\nbetter b", 5, "a"))
        assertEquals(listOf("a", "a\n\nbetter b"), redone.versions.map { it.text })
        assertEquals(1, redone.activeIndex)
    }

    @Test
    fun deletingMessagesShiftsEveryTabLikeTheMarker() {
        val state = CompactionVersions.State(listOf(v(5, "a"), v(15, "b", 5, "a")), 1)
        val after = CompactionVersions.afterRangeRemoval(state, 2, 4)
        assertEquals(listOf(3, 13), after.versions.map { it.count })
        assertEquals(3, after.versions[1].baseCount)
    }

    @Test
    fun bulkDeletionShiftsEveryTabByEachRemovedMessage() {
        val state = CompactionVersions.State(listOf(v(5, "a"), v(15, "b", 5, "a")), 1)
        val after = CompactionVersions.afterPositionsRemoved(state, listOf(1, 3, 10))
        assertEquals(listOf(3, 12), after.versions.map { it.count })
        assertEquals(3, after.versions[1].baseCount)
    }

    @Test
    fun storageRoundTrips() {
        val state = CompactionVersions.State(listOf(v(5, "a"), v(15, "b", 5, "a")), 0)
        assertEquals(state, CompactionVersions.fromJson(CompactionVersions.toJson(state)))
        assertEquals(CompactionVersions.EMPTY, CompactionVersions.fromJson("not json"))
    }

    @Test fun twoRefinementsProtectHistoryAndKeepExactRedoInput() {
        var state = CompactionVersions.EMPTY
        repeat(4) { state = CompactionVersions.afterCompaction(state, v(it + 1, "core$it")) }
        state = CompactionVersions.refined(state, 3, false, "first")
        state = CompactionVersions.refined(state, 4, false, "second")
        assertEquals(5, state.activeIndex)
        assertFalse(CompactionVersions.canRefine(state, 5))
        assertFalse(CompactionVersions.canRedo(state, 5))
        assertEquals("core3", state.versions[3].text)
        assertEquals(state, CompactionVersions.fromJson(CompactionVersions.toJson(state)))
        state = CompactionVersions.deleteRefinement(state, 4)
        assertEquals("first", state.active?.baseText)
        state = CompactionVersions.refined(state, 4, true, "retry")
        assertEquals("retry", state.active?.text)
        state = CompactionVersions.deleteRefinement(state, 4)
        assertEquals("core3", state.active?.text)
        assertEquals(4, state.versions.size)
    }

    @Test fun siblingsAndCoreSurviveSwitchesUntilTheirGroupExpires() {
        var state = CompactionVersions.afterCompaction(CompactionVersions.EMPTY, v(5, "core"))
        state = CompactionVersions.refined(state, 0, false, "a")
        state = CompactionVersions.refined(state, 0, false, "b")
        assertEquals("core", state.active?.baseText)
        state = CompactionVersions.use(state, 1)
        repeat(3) { state = CompactionVersions.afterCompaction(state, v(6 + it, "new")) }
        assertEquals(6, state.versions.size)
        state = CompactionVersions.afterCompaction(state, v(9, "last"))
        assertEquals(listOf(6, 7, 8, 9), state.versions.map { it.count })
    }

    @Test fun retryCannotRewindHistoryAndEraseNewerCompactions() {
        var state = CompactionVersions.EMPTY
        for (count in 100..400 step 100) {
            state = CompactionVersions.afterCompaction(state, v(count, "core$count"))
            state = CompactionVersions.refined(state, state.activeIndex, false, "refined$count")
        }
        assertFalse(CompactionVersions.canRetry(state, 1))
        assertTrue(runCatching { CompactionVersions.refined(state, 1, true, "bad") }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(CompactionVersions.canRetry(state, 7))
        state = CompactionVersions.afterCompaction(state, v(500, "next"))
        assertEquals(listOf(200, 300, 400, 500), state.versions.filter { it.slot == 0 }.map { it.count })
    }

    @Test fun orphanRefinementFallsBackToSavedCore() {
        val orphan = v(40, "orphan").copy(slot = 1)
        val json = CompactionVersions.toJson(CompactionVersions.State(listOf(orphan), 0))
        val state = CompactionVersions.current(json, "saved", 40)
        assertEquals(0, state.active?.slot)
        assertEquals("saved", state.active?.text)
        assertFalse(CompactionVersions.canRetry(state, 0))
    }
}
