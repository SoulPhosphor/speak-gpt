package org.teslasoft.assistant.preferences

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.conversation.responsegroups.ResponseGroupEdits
import org.teslasoft.assistant.ui.chat.ChatBookmarkList

class ModelBookmarksTest {
    private fun row(): HashMap<String, Any> {
        val rows: List<HashMap<String, Any>> = Gson().fromJson(
            javaClass.classLoader!!.getResource("response-groups/history.json")!!.readText(),
            object : TypeToken<List<HashMap<String, Any>>>() {}.type)
        return rows[2].also { MessageBookmarks.set(it, false) }
    }

    @Test fun independentBookmarksSurviveReopenAndEditRollback() {
        val row = row()
        val group = ModelBookmarks.group(row)!!
        group.slots.forEachIndexed { i, slot ->
            val details = hashMapOf<String, Any>()
            MessageBookmarks.setDetails(details, "Title $i", "Notes $i", i + 1)
            ModelBookmarks.update(row, slot.slotId, details)
        }
        val reopened: HashMap<String, Any> = Gson().fromJson(Gson().toJson(row),
            object : TypeToken<HashMap<String, Any>>() {}.type)
        val messages = listOf(reopened)
        val entries = ChatBookmarkList.entries(messages)
        assertEquals(group.slots.map { it.slotId }, entries.map { it.slot })
        assertEquals(5, ChatBookmarkList.nextNumber(messages))
        val before = HashMap(reopened)
        val edits = ChatBookmarkList.apply(messages, entries.map { ChatBookmarkList.Edit(it, "Edited", it.notes) })
        assertTrue(ChatBookmarkList.entries(messages).all { it.title == "Edited" })
        ChatBookmarkList.rollBack(edits)
        assertEquals(before, reopened)
        group.slots.forEachIndexed { i, slot ->
            assertEquals("Notes $i", ChatBookmarkList.entries(messages).first().notes)
            ModelBookmarks.update(reopened, slot.slotId, null)
            assertEquals(i < group.slots.lastIndex, MessageBookmarks.isBookmarked(reopened))
        }
        assertFalse(reopened.containsKey(ModelBookmarks.KEY))
    }

    @Test fun oldBookmarkStaysWithOriginalModelAfterPromotion() {
        val row = row()
        MessageBookmarks.setDetails(row, "Original", "Note", 7)
        val group = ModelBookmarks.group(row)!!
        val other = group.slots.first { it.slotId != group.primarySlotId }
        val browsed = ResponseGroupEdits.browse(group, other.slotId, other.canonicalVersionId)
        val updated = ResponseGroupEdits.install(row, ResponseGroupEdits.promote(browsed, other.slotId, other.canonicalVersionId))
        assertFalse(ModelBookmarks.selected(updated))
        val entry = ChatBookmarkList.entries(listOf(updated)).single()
        assertEquals(group.primarySlotId, entry.slot)
        assertEquals("Original", entry.title)
        assertEquals(7, entry.number)
    }
}
