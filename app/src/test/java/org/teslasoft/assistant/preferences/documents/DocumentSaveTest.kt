package org.teslasoft.assistant.preferences.documents

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.ui.activities.DocumentState

class DocumentSaveTest {
    @Test fun rotationDuringCommitKeepsTheNewRevisionAndLaterTyping() = runBlocking {
        val state = DocumentState().apply {
            item = DocumentSummary("id", "Draft", 1, DocumentAccess.AVAILABLE, 0, DocumentAuthor.USER)
            saved = "first"
            draft = DocumentDraft("second")
        }
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Boolean>()
        val retained = this
        val screen = launch {
            state.save(null, retained) { revision, source ->
                assertEquals(1L, revision)
                assertEquals("second", source)
                started.complete(Unit)
                finish.await()
            }
        }
        started.await()
        state.pending = PendingTyping().apply { change(0, 6, "third") }
        screen.cancelAndJoin()
        finish.complete(true)
        state.awaitSave()
        assertEquals(2L, state.item.revision)
        assertEquals("second", state.saved)
        assertEquals("third", state.pending?.visible("second"))
        assertFalse(state.save(null, retained) { revision, _ -> assertEquals(2L, revision); false })
        assertEquals(2L, state.item.revision)
    }
}
