package org.teslasoft.assistant.conversation.voice
import org.junit.Assert.*
import org.junit.Test
class PendingScreenDialogTest {
    @Test fun closingAndReopeningPreservesTheActionWithoutSendingOrCancelling() {
        val held = PendingScreenDialog<Any>(); val first = Any(); val reopened = Any()
        var displays = 0; var approve: (() -> Unit)? = null
        val words = "The entire spoken turn"
        held.hold(keepsSession = true) { _, done -> displays++; approve = done; assertEquals("The entire spoken turn", words) }
        assertTrue(held.waiting); assertEquals(0, displays)
        held.show(first); held.show(first); assertEquals(1, displays)
        held.detached(first); assertTrue(held.keepsSession)
        held.show(reopened); assertEquals(2, displays); assertTrue(held.waiting)
        approve!!.invoke(); assertFalse(held.waiting)
    }
    @Test fun anOldDialogsAnswerCannotConsumeAReplacementTurn() {
        val held = PendingScreenDialog<Any>(); var oldAnswer: (() -> Unit)? = null
        held.hold { _, done -> oldAnswer = done }; held.show(Any())
        held.hold { _, _ -> }; oldAnswer!!.invoke(); assertTrue(held.waiting)
    }
    @Test fun aDismissalFromTheOldScreenCannotConsumeTheDialogOnItsReplacement() {
        val held = PendingScreenDialog<Any>(); val first = Any(); val replacement = Any()
        val answers = ArrayList<() -> Unit>()
        held.hold { _, done -> answers.add(done) }
        held.show(first); held.detached(first); held.show(replacement)
        answers[0].invoke(); assertTrue(held.waiting)
        answers[1].invoke(); assertFalse(held.waiting)
    }
}
