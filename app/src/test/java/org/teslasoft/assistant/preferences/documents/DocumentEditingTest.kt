package org.teslasoft.assistant.preferences.documents

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.coroutines.EmptyCoroutineContext

class DocumentEditingTest {
    @Test fun documentStatusesNeverReplaceAssistantWordsOrRepeatThemInToolHistory() {
        val phases = DocumentReply()
        val first = "Here is the plan.\n"
        assertEquals(first, phases.current(first))
        phases.nextPhase(first)
        assertNull(phases.current(first))
        assertEquals(first, phases.whole(first, null))
        val whole = phases.whole(first, "Next step.")
        assertEquals(first + "Next step.", whole)
        assertEquals("Next step.", phases.current(whole))
        phases.nextPhase(whole)
        val streamed = whole + " Look" + " here."
        assertEquals(" Look here.", phases.current(streamed))
        assertEquals(streamed, phases.whole(streamed, ""))
        assertTrue(phases.completed(" STOP ", false))
        assertTrue(phases.completed("TOOL_CALLS", false))
        assertTrue(phases.completed("tool_use", false))
        assertTrue(phases.completed(null, true))
        assertFalse(phases.completed(null, false))
        assertFalse(phases.completed("length", true))
        assertFalse(phases.completed("content_filter", false))
        phases.reset()
        assertEquals("new", phases.whole(streamed, "new"))
    }

    @Test fun creationDecisionSurvivesDisplayChangeAndOnlyAcceptsOneAnswer() = runBlocking {
        val work = DocumentWork()
        val decision = DocumentApproval(listOf("Draft"))
        val owner = this
        var saves = 0
        val waiting = CompletableDeferred<Unit>()
        val first = launch {
            work.await(owner, EmptyCoroutineContext) {
                waiting.complete(Unit)
                if (decision.await()) saves++
            }
        }
        waiting.await()
        first.cancelAndJoin()
        assertEquals(0, saves)
        assertTrue(decision.answer(true))
        assertFalse(decision.answer(false))
        work.await(owner, EmptyCoroutineContext) { error("replayed") }
        assertEquals(1, saves)
    }

    @Test fun closingScreenDuringReadDoesNotRestartOrCancelEdit() = runBlocking {
        val work = DocumentWork()
        val received = CompletableDeferred<Unit>()
        val allowSave = CompletableDeferred<Unit>()
        var reads = 0
        var saves = 0
        val owner = this
        val screen = launch {
            work.await(owner, EmptyCoroutineContext) {
                reads++
                received.complete(Unit)
                allowSave.await()
                saves++
            }
        }
        received.await()
        screen.cancelAndJoin()
        allowSave.complete(Unit)
        work.await(owner, EmptyCoroutineContext) { error("repeated after handoff") }
        work.await(owner, EmptyCoroutineContext) { error("repeated after reopening") }
        assertEquals(1, reads)
        assertEquals(1, saves)
    }

    @Test fun stopEndsWaitingEditAndReleasesOnlyItsOwnDocument() = runBlocking {
        val a = DocumentEditing.Key("chat", "a")
        val b = a.copy(id = "b")
        val first = Any()
        val second = Any()
        val owner = this
        val work = DocumentWork()
        val started = CompletableDeferred<Unit>()
        try {
            assertTrue(DocumentEditing.acquire(b, second))
            val waiting = launch {
                work.await(owner, EmptyCoroutineContext) {
                    try {
                        assertTrue(DocumentEditing.acquire(a, first))
                        started.complete(Unit)
                        awaitCancellation()
                    } finally { DocumentEditing.release(first) }
                }
            }
            started.await()
            assertFalse(DocumentEditing.acquire(a, second))
            work.cancel()
            waiting.join()
            assertFalse(a in DocumentEditing.busy.value)
            assertTrue(DocumentEditing.canWrite(b, second))
        } finally { DocumentEditing.release(second) }
    }

    @Test fun unsavedDraftSurvivesRotationAndBlocksOnlyMatchingWrite() {
        val key = DocumentEditing.Key("a", "document")
        val other = key.copy(chat = "b")
        val editor = Any()
        val turn = Any()
        try {
            DocumentEditing.draft(key, editor, true)
            assertTrue(DocumentEditing.acquire(key, turn))
            assertTrue(DocumentEditing.acquire(other, turn))
            assertFalse(DocumentEditing.canWrite(key, turn))
            assertTrue(DocumentEditing.canWrite(other, turn))
            DocumentEditing.draft(key, editor, false)
            assertTrue(DocumentEditing.canWrite(key, turn))
            DocumentEditing.release(turn)
            assertFalse(DocumentEditing.canWrite(key, turn))
        } finally {
            DocumentEditing.draft(key, editor, false)
            DocumentEditing.release(turn)
        }
    }
}
