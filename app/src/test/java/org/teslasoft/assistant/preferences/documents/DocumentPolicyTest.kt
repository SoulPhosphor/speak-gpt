package org.teslasoft.assistant.preferences.documents

import org.junit.Assert.*
import org.junit.Test

class DocumentPolicyTest {
    @Test fun blankTitlesPickAnUnusedNumberWithoutChangingOtherTitles() {
        assertEquals("Document 1", DocumentPolicy.nextTitle(emptyList(), ""))
        assertEquals("Document 2", DocumentPolicy.nextTitle(listOf("Document 1", "Document 3"), " "))
        assertEquals("Document 3", DocumentPolicy.nextTitle(listOf("Document 2", "Document 1"), ""))
    }

    @Test fun duplicateTitlesAreAllowedButStillConsumeSlots() {
        val titles = listOf("Draft", "Draft")
        assertEquals("Draft", DocumentPolicy.nextTitle(titles, "Draft"))
        assertNull(DocumentPolicy.nextTitle(titles + "Draft", "Fourth"))
        assertNull(DocumentPolicy.nextTitle(titles + titles, ""))
    }
}
