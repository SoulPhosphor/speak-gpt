package org.teslasoft.assistant.preferences.documents

import org.junit.Assert.*
import org.junit.Test

class DocumentPolicyTest {
    @Test fun blankTitlesPickAnUnusedNumberWithoutChangingOtherTitles() {
        assertEquals("Document 1", DocumentPolicy.nextTitle(emptyList(), ""))
        assertEquals("Document 2", DocumentPolicy.nextTitle(listOf("Document 1", "Document 3"), " "))
        assertEquals("Document 3", DocumentPolicy.nextTitle(listOf("Document 2", "Document 1"), ""))
    }

    @Test fun proposedDefaultNamesCannotDuplicateAnExistingNumber() {
        assertEquals("Document 2", DocumentPolicy.nextTitle(listOf("Document 1"), "Document 1"))
        assertEquals("Document 2", DocumentPolicy.nextTitle(listOf("Document 1"), "Document Two"))
        assertEquals("Document 3", DocumentPolicy.nextTitle(listOf("document 1", "Document 2"), "Document 1"))
    }

    @Test fun duplicateTitlesAreAllowedButStillConsumeSlots() {
        val titles = listOf("Draft", "Draft")
        assertEquals("Draft", DocumentPolicy.nextTitle(titles, "Draft"))
        assertNull(DocumentPolicy.nextTitle(titles + "Draft", "Fourth"))
        assertNull(DocumentPolicy.nextTitle(titles + titles, ""))
    }

    @Test fun editablePickerRejectsConflictingAndExcludedTypes() {
        assertTrue(EditableFormats.accepts("MD", "text/plain; charset=UTF-8"))
        assertTrue(EditableFormats.accepts("markdown", "text/x-markdown"))
        assertTrue(EditableFormats.accepts("txt", null))
        assertTrue(EditableFormats.accepts("docx", "application/octet-stream"))
        assertFalse(EditableFormats.accepts("docx", "application/msword"))
        assertFalse(EditableFormats.accepts("txt", "application/pdf"))
        assertFalse(EditableFormats.accepts("md", "text/html"))
        for (extension in listOf("pdf","odt","doc","rtf","xlsx")) {
            assertFalse(EditableFormats.accepts(extension, null))
        }
    }
}
