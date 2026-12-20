package org.teslasoft.assistant.ui.activities.memory

import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.preferences.memory.MemorySourceRules
import java.time.ZoneOffset

class MemorySourceLinesTest {
    private val day: (String?) -> String? = { MemoryDateFormatter.formatNumericDay(it, ZoneOffset.UTC) }
    private val source = MemorySourceRules.conversationOnly(
        "s1", "m1", "chat-1", "2026-12-06T12:00:00Z",
        scannerModel = "scanner-model", scannedAt = "2026-12-05T12:00:00Z",
        conversationName = "Original Title", conversationStartedAt = "2026-11-10T15:00:00Z",
        conversationEndedAt = "2026-12-04T09:00:00Z"
    )
    private fun lines(conversation: MemorySourceLines.Conversation) =
        MemorySourceLines.groups(listOf(source), { conversation }, day).single()

    @Test fun scannerShowsTheFiveRequestedRowsWithFrozenDatesAndACurrentTitleLink() {
        assertEquals(listOf(
            MemorySourceLines.Line.Labeled(MemorySourceLines.Label.SCANNER, "scanner-model"),
            MemorySourceLines.Line.Labeled(MemorySourceLines.Label.SCANNED, "12/5/26"),
            MemorySourceLines.Line.Open("chat-1", "Renamed Conversation"),
            MemorySourceLines.Line.Labeled(MemorySourceLines.Label.CONVERSATION_START, "11/10/26"),
            MemorySourceLines.Line.Labeled(MemorySourceLines.Label.CONVERSATION_END, "12/4/26")
        ), lines(MemorySourceLines.Conversation.Present("chat-1", "Renamed Conversation")))
    }
    @Test fun deletingTheConversationPreservesItsRecordedScanDetailsWithoutALink() {
        val shown = lines(MemorySourceLines.Conversation.Deleted)
        assertTrue(shown[2] == MemorySourceLines.Line.MissingConversation("Original Title", true))
        assertEquals("scanner-model", (shown[0] as MemorySourceLines.Line.Labeled).value)
        assertEquals("12/4/26", (shown[4] as MemorySourceLines.Line.Labeled).value)
        assertTrue(shown.none { it is MemorySourceLines.Line.Open })
    }
    @Test fun temporaryStorageFailureDoesNotPretendTheConversationWasDeleted() {
        assertEquals(MemorySourceLines.Line.MissingConversation("Original Title", false),
            lines(MemorySourceLines.Conversation.Unavailable)[2])
    }
    @Test fun sameDayBoundsAreBothShownAndMissingHistoricalDatesAreNotInvented() {
        val same = source.copy(conversationStartedAt = source.conversationEndedAt)
        val shown = MemorySourceLines.groups(listOf(same), { null }, day).single()
        assertEquals((shown[3] as MemorySourceLines.Line.Labeled).value, (shown[4] as MemorySourceLines.Line.Labeled).value)
        val old = MemorySourceRules.conversationOnly("old", "m", "c", "2026-11-16T12:00:00Z")
        val oldLines = MemorySourceLines.groups(listOf(old), { null }, day).single()
        assertNull((oldLines[0] as MemorySourceLines.Line.Labeled).value)
        assertNull((oldLines[3] as MemorySourceLines.Line.Labeled).value)
        assertNull((oldLines[4] as MemorySourceLines.Line.Labeled).value)
        assertEquals("11/16/26", (oldLines[1] as MemorySourceLines.Line.Labeled).value)
    }
    @Test fun aHandEnteredMemoryShowsItsOriginAndOriginalEntryDateWithoutLookingUpAConversation() {
        val entry = MemorySourceRules.userEntry("s2", "m1", "2026-11-16T09:00:00Z")
        val shown = MemorySourceLines.groups(listOf(entry), { error("Hand entry has no chat") }, day).single()
        assertEquals(listOf(MemorySourceLines.Line.HandEntered,
            MemorySourceLines.Line.Labeled(MemorySourceLines.Label.DATE, "11/16/26")), shown)
    }
    @Test fun noSourcesNoLines() {
        assertTrue(MemorySourceLines.groups(emptyList(), { null }, day).isEmpty())
    }

    @Test fun importedSourceKeepsItsImportDateWithoutChatLookup() {
        val source = org.teslasoft.assistant.preferences.memory.MemorySource(
            sourceId="src-1",memoryId="m",kind="import",attachedAt="2026-12-20",attachedBy="import")
        val group = MemorySourceLines.groups(listOf(source), { error("No chat lookup") }, { it }).single()
        assertEquals(listOf(MemorySourceLines.Line.Imported,
            MemorySourceLines.Line.Labeled(MemorySourceLines.Label.DATE,"2026-12-20")), group)
    }
}
