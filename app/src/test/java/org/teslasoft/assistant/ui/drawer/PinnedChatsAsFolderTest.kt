package org.teslasoft.assistant.ui.drawer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationItem
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationProjection
import org.teslasoft.assistant.preferences.chatnavigation.FolderRecord

class PinnedChatsAsFolderTest {
    private val folder = FolderRecord("123e4567-e89b-12d3-a456-426614174000", "World")
    private val snapshot = ChatNavigationProjection.build(
        listOf(
            ChatNavigationItem("p1", "Pinned one", 4, true, null),
            ChatNavigationItem("p2", "Pinned two", 3, true, folder.id),
            ChatNavigationItem("n", "Nested", 2, false, folder.id),
            ChatNavigationItem("u", "Unfiled", 1, false, null)
        ),
        listOf(folder), ChatStorageHealth.ReadState.OK
    )

    private fun chatIds(rows: List<DrawerRow>) = rows.filterIsInstance<DrawerRow.Chat>().map { it.value.id }

    @Test fun offKeepsThePlainPinnedChatsSection() {
        val rows = DrawerHierarchyProjection.build(snapshot, false, emptySet())
        assertTrue(rows.any { it is DrawerRow.Section })
        assertFalse(rows.any { it is DrawerRow.PinnedHeader })
        assertEquals(listOf("p1", "p2", "u"), chatIds(rows))
    }

    @Test fun collapsedPinnedChatsHideEveryPinBehindTheChevronRow() {
        val rows = DrawerHierarchyProjection.build(snapshot, false, emptySet(), pinnedActLikeFolder = true, pinnedExpanded = false)
        assertTrue(DrawerRow.PinnedHeader(false) in rows)
        assertFalse(rows.any { it is DrawerRow.Section })
        assertEquals(listOf("u"), chatIds(rows))
    }

    @Test fun expandedPinnedChatsHoldEveryPinIndentedLikeAFolder() {
        val rows = DrawerHierarchyProjection.build(snapshot, false, emptySet(), pinnedActLikeFolder = true, pinnedExpanded = true)
        val header = rows.indexOf(DrawerRow.PinnedHeader(true))
        assertTrue(header >= 0)
        val inside = rows.drop(header + 1).take(2).filterIsInstance<DrawerRow.Chat>()
        assertEquals(listOf("p1", "p2"), inside.map { it.value.id })
        assertTrue(inside.all { it.nested })
        assertEquals(listOf("p1", "p2", "u"), chatIds(rows))
    }

    @Test fun lockedFoldersNeverTakePinnedChatsIntoTheirArea() {
        val rows = DrawerHierarchyProjection.build(snapshot, true, setOf(folder.id), pinnedActLikeFolder = true, pinnedExpanded = true)
        val layers = DrawerHierarchyProjection.lockedLayers(rows)
        assertEquals(listOf("n"), chatIds(layers.folderRows))
        assertTrue(DrawerRow.PinnedHeader(true) in layers.mainRows)
        assertEquals(listOf("p1", "p2", "u"), chatIds(layers.mainRows))
    }
}
