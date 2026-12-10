package org.teslasoft.assistant.util.summarizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.preferences.includes.ChatInclude
import org.teslasoft.assistant.preferences.includes.IncludeForm
import org.teslasoft.assistant.preferences.includes.IncludeKind
import org.teslasoft.assistant.preferences.includes.IncludeTextPolicy
import org.teslasoft.assistant.preferences.includes.CanonicalConversationMessage
import org.teslasoft.assistant.preferences.includes.SummarizerSafeIncludeProjectionBuilder

class ManualCompactionStorageGuardTest {
    private val document = ChatInclude(
        id = "document-1", fileName = "notes.docx", kind = IncludeKind.DOCX,
        form = IncludeForm.FULL, fullText = "Original document contents"
    )

    private fun messages(includes: List<ChatInclude>, text: String = "Read these notes") = listOf(
        hashMapOf<String, Any>("isBot" to false, "message" to text,
            "includes" to ChatInclude.listToJson(includes))
    )

    private fun rows(includes: List<ChatInclude>, text: String = "Read these notes") =
        ManualCompactionStorageGuard.rows(messages(includes, text))

    @Test fun appendedMessagesDoNotInvalidateFrozenPrefix() {
        val frozen = listOf(ManualCompactionStorageGuard.Row(false, "one", "", ""))
        assertTrue(
            ManualCompactionStorageGuard.prefixStillCurrent(
                frozen,
                frozen + ManualCompactionStorageGuard.Row(true, "two", "", "")
            )
        )
    }

    @Test fun editsAndIncludeChangesInvalidateFrozenPrefix() {
        val frozen = rows(listOf(document))
        assertFalse(
            ManualCompactionStorageGuard.prefixStillCurrent(
                frozen,
                rows(listOf(document), "changed")
            )
        )
        assertFalse(
            ManualCompactionStorageGuard.prefixStillCurrent(
                frozen,
                rows(listOf(document.copy(id = "different-document")))
            )
        )
    }

    @Test fun removalReminderFinishingAfterCompactionStartsDoesNotDiscardTheRun() {
        // Remove first saves a local reminder; its model request may finish
        // after compaction starts, including while the app is backgrounded.
        val removed = document.copy(form = IncludeForm.ARTIFACT,
            artifactLine = IncludeTextPolicy.fallbackArtifactLine(document.fileName))
        val frozen = rows(listOf(removed))
        val finished = removed.copy(artifactLine = "Notes about a fictional garden")

        assertTrue(ManualCompactionStorageGuard.prefixStillCurrent(frozen, rows(listOf(finished))))
        // Verify the comparison against the actual compaction projection.
        fun projected(include: ChatInclude) = SummarizerSafeIncludeProjectionBuilder.summarizerConversation(
            listOf(CanonicalConversationMessage(false, "Read these notes", listOf(include)))
        )
        assertEquals(projected(removed), projected(finished))
    }

    @Test fun attachmentFormChangesKeepTheSameCompactionReference() {
        val frozen = rows(listOf(document))
        val condensed = document.copy(form = IncludeForm.CONDENSED, condensedText = "Shorter notes")
        val removed = document.copy(form = IncludeForm.ARTIFACT, artifactLine = "Removed notes")
        for (current in listOf(condensed, removed)) {
            assertTrue(ManualCompactionStorageGuard.prefixStillCurrent(frozen, rows(listOf(current))))
        }
    }

    @Test fun referenceChangesStillRejectStaleWork() {
        val frozen = rows(listOf(document))
        for (changed in listOf(
            document.copy(id = "replacement"),
            document.copy(fileName = "different.docx"),
            document.copy(kind = IncludeKind.TXT)
        )) {
            assertFalse(ManualCompactionStorageGuard.prefixStillCurrent(frozen, rows(listOf(changed))))
        }
        assertFalse(ManualCompactionStorageGuard.prefixStillCurrent(frozen, rows(emptyList())))
        assertFalse(ManualCompactionStorageGuard.prefixStillCurrent(frozen, emptyList()))
    }

    @Test fun attachmentAdditionAndReorderingStillRejectStaleWork() {
        val other = document.copy(id = "document-2", fileName = "other.docx")
        assertFalse(ManualCompactionStorageGuard.prefixStillCurrent(
            rows(listOf(document)), rows(listOf(document, other))))
        assertFalse(ManualCompactionStorageGuard.prefixStillCurrent(
            rows(listOf(document, other)), rows(listOf(other, document))))
    }

    @Test fun realMessageEditStillRejectsWorkWhileTheRemovalReminderFinishes() {
        val removed = document.copy(form = IncludeForm.ARTIFACT, artifactLine = "Local reminder")
        val finished = removed.copy(artifactLine = "Model reminder")
        assertFalse(ManualCompactionStorageGuard.prefixStillCurrent(
            rows(listOf(removed)), rows(listOf(finished), "Edited message")))
    }
}
