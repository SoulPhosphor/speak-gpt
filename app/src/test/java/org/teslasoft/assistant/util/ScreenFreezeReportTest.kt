/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.preferences.Logger

class ScreenFreezeReportTest {

    private fun tracker() = ScreenFreezeTracker(2_000L)

    @Test
    fun aMainThreadThatAnswersInTimeIsNeverAFreeze() {
        val t = tracker()
        t.posted(0)
        assertEquals(ScreenFreezeTracker.Step.None, t.check(1_999))
        t.answered(2_100)
        assertEquals(ScreenFreezeTracker.Step.None, t.check(2_200))
        assertTrue(t.mayPost())
    }

    @Test
    fun aFreezeBeginsOnceContinuesAndEndsWithItsWholeLength() {
        val t = tracker()
        t.posted(1_000)
        assertFalse(t.mayPost())
        assertEquals(ScreenFreezeTracker.Step.Began(2_000), t.check(3_000))
        assertEquals(ScreenFreezeTracker.Step.Still(2_500), t.check(3_500))
        t.answered(8_400)
        assertEquals(ScreenFreezeTracker.Step.Ended(7_400), t.check(8_500))
        assertEquals(ScreenFreezeTracker.Step.None, t.check(9_000))
    }

    @Test
    fun anEndedFreezeIsReportedBeforeTheNextOneBegins() {
        val t = tracker()
        t.posted(0)
        t.check(2_500)
        t.answered(3_000)
        t.posted(3_000)
        assertEquals(ScreenFreezeTracker.Step.Ended(3_000), t.check(6_000))
        assertEquals(ScreenFreezeTracker.Step.Began(3_100), t.check(6_100))
    }

    @Test
    fun aLateAnswerUnderTheThresholdThatWasNeverReportedEndsNothing() {
        val t = tracker()
        t.posted(0)
        t.answered(1_500)
        assertEquals(ScreenFreezeTracker.Step.None, t.check(1_600))
    }

    @Test
    fun identicalMainStacksAreCountedTogetherAndDifferentOnesKeptApart() {
        val s = FreezeMainSamples(maxDistinct = 2)
        s.add(2_000, "BLOCKED", listOf("a", "b"))
        s.add(2_500, "BLOCKED", listOf("a", "b"))
        s.add(3_000, "RUNNABLE", listOf("c"))
        s.add(3_500, "RUNNABLE", listOf("d"))
        val groups = s.groups()
        assertEquals(2, groups.size)
        assertEquals(2, groups[0].count)
        assertEquals(2_000L, groups[0].firstAtMs)
        assertEquals(2_500L, groups[0].lastAtMs)
        assertEquals(1, s.dropped)
    }

    @Test
    fun onlyWaitingThreadsWithoutAppCodeAreIdle() {
        assertTrue(ScreenFreezeReport.idle(FreezeThread("pool", "WAITING", 5, true, listOf("java.lang.Object.wait(Native Method)"))))
        assertFalse(ScreenFreezeReport.idle(FreezeThread("log", "WAITING", 5, false,
            listOf("java.lang.Object.wait(Native Method)", "org.teslasoft.assistant.X.y(X.kt:1)"))))
        assertFalse(ScreenFreezeReport.idle(FreezeThread("busy", "RUNNABLE", 5, false, listOf("java.io.FileDescriptor.sync(Native Method)"))))
        assertFalse(ScreenFreezeReport.idle(FreezeThread("held", "BLOCKED", 5, false, emptyList())))
    }

    private fun input(finished: Boolean = true) = FreezeReportInput(
        id = "123-4567",
        stuckMs = 7_400,
        finished = finished,
        startedAt = "2026-12-04 3:15:02.100 PM",
        reportedAt = "2026-12-04 3:15:09.600 PM",
        app = "app 1.0 (1)",
        visibleScreen = "ChatActivity",
        screensStarted = 1,
        lifecycle = listOf("-0.3s ChatActivity started"),
        memoryTrims = listOf("-60.0s UI_HIDDEN"),
        memory = "pss=300MB",
        resources = "work=replies:0",
        mainSamples = FreezeMainSamples().apply {
            add(2_000, "BLOCKED", listOf("org.teslasoft.assistant.preferences.logstore.EncryptedLogStore.append(EncryptedLogStore.kt:86)"))
        }.groups(),
        droppedSamples = 0,
        mainQueue = listOf("Looper (main, tid 2) {1}", "  Message 0: { when=-7s }"),
        threadDumps = listOf(
            2_000L to listOf(
                FreezeThread("encrypted-log-writer", "RUNNABLE", 5, false,
                    listOf("java.io.FileDescriptor.sync(Native Method)", "org.teslasoft.assistant.preferences.logstore.EncryptedLogStore.replace(EncryptedLogStore.kt:209)")),
                FreezeThread("OkHttp idle", "TIMED_WAITING", 5, true, listOf("java.lang.Object.wait(Native Method)"))
            )
        )
    )

    @Test
    fun theReportHoldsEveryReadingInOneEntry() {
        val text = ScreenFreezeReport.format(input())
        assertTrue(text.startsWith("Screen stopped responding for 7.4 seconds\n"))
        listOf(
            "Freeze id: 123-4567", "ChatActivity", "-0.3s ChatActivity started", "-60.0s UI_HIDDEN",
            "pss=300MB", "work=replies:0", "Stack 1: BLOCKED, seen 1 times",
            "at org.teslasoft.assistant.preferences.logstore.EncryptedLogStore.append", "Message 0",
            "\"encrypted-log-writer\" RUNNABLE", "at java.io.FileDescriptor.sync",
            "Idle, running none of the app's code (1): \"OkHttp idle\" TIMED_WAITING"
        ).forEach { assertTrue("missing: $it", text.contains(it)) }
    }

    @Test
    fun noLineOfTheBodyCanStartAnotherLogEntry() {
        val entry = "[2026-12-04 3:15 PM] [${ScreenFreezeReport.TAG}] [ERROR] " + ScreenFreezeReport.format(input())
        assertEquals(1, Logger.splitEntries(entry).size)
    }

    @Test
    fun theRecordWrittenDuringTheFreezeIsReplacedByTheCompleteOne() {
        val early = "[2026-12-04 3:15 PM] [${ScreenFreezeReport.TAG}] [ERROR] " + ScreenFreezeReport.format(input(finished = false))
        assertTrue(early.contains("still stuck after 7.4 seconds"))
        val other = "[2026-12-04 3:14 PM] [Other] [ERROR] Freeze id: 123-4567\n"
        val older = "[2026-12-04 3:10 PM] [${ScreenFreezeReport.TAG}] [ERROR] x\n  Freeze id: 9-1\n"
        val log = other + older + early
        val kept = Logger.withoutTaggedContaining(log, ScreenFreezeReport.TAG, "Freeze id: 123-4567\n")
        assertEquals(other + older, kept)
    }
}
