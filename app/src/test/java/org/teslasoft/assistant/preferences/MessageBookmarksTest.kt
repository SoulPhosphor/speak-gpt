package org.teslasoft.assistant.preferences

import android.content.SharedPreferences
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class MessageBookmarksTest {
    private val keys = setOf("chat", "content_modified_at", "search_revision", "search_projection_fingerprint")

    private class MemoryFirstFailures(val backing: FakeSharedPreferences, val failAgain: Boolean) : SharedPreferences by backing {
        var attempts = 0
        override fun edit(): SharedPreferences.Editor {
            val editor = backing.edit()
            return object : SharedPreferences.Editor by editor {
                override fun putString(key: String?, value: String?): SharedPreferences.Editor {
                    editor.putString(key, value)
                    return this
                }
                override fun putLong(key: String?, value: Long): SharedPreferences.Editor {
                    editor.putLong(key, value)
                    return this
                }
                override fun commit(): Boolean {
                    editor.commit()
                    attempts++
                    return !failAgain && attempts > 1
                }
            }
        }
    }

    @Test fun successfulToggleCommitsOnce() {
        val message = hashMapOf<String, Any>("message" to "answer")
        var commits = 0
        assertTrue(MessageBookmarks.toggleAndSave(message) { changed ->
            assertTrue(changed)
            commits++
            true
        })
        assertEquals(1, commits)
        assertTrue(MessageBookmarks.isBookmarked(message))
    }

    @Test fun failedAdditionRestoresHistoryAndRemovesNewMetadataEvenWhenRollbackDiskWriteFails() {
        for (failAgain in listOf(false, true)) {
            val message = hashMapOf<String, Any>("message" to "answer")
            val backing = FakeSharedPreferences().apply {
                edit().putString("chat", Gson().toJson(message)).putString("unrelated", "keep").commit()
            }
            val previous = backing.all
            val prefs = MemoryFirstFailures(backing, failAgain)
            assertFalse(MessageBookmarks.toggleAndSave(message) { changed ->
                assertTrue(changed)
                PreferenceCommitRollback.commit(prefs, prefs.edit()
                    .putString("chat", Gson().toJson(message))
                    .putLong("content_modified_at", 100L)
                    .putString("search_revision", "new revision")
                    .putString("search_projection_fingerprint", "new fingerprint"), keys)
            })
            assertEquals(2, prefs.attempts)
            assertEquals(previous, backing.all)
            assertFalse(MessageBookmarks.isBookmarked(message))
        }
    }

    @Test fun unreadableRollbackSnapshotStopsTheWriteWithoutChangingTheMessageOrStoredHistory() {
        val message = hashMapOf<String, Any>("message" to "answer")
        val backing = FakeSharedPreferences().apply { edit().putString("chat", Gson().toJson(message)).commit() }
        val previous = backing.all
        val prefs = object : SharedPreferences by backing {
            override fun getAll(): MutableMap<String, *> = throw IllegalStateException("unreadable")
        }
        assertFalse(MessageBookmarks.toggleAndSave(message) {
            PreferenceCommitRollback.commit(prefs, prefs.edit().putString("chat", Gson().toJson(message)), keys)
        })
        assertFalse(MessageBookmarks.isBookmarked(message))
        assertEquals(previous, backing.all)
    }

    @Test fun failedRemovalRestoresTheExactPreviousMarkerAndAllExistingMetadata() {
        for (original in listOf(true, "true")) {
            val message = hashMapOf<String, Any>("message" to "answer", MessageBookmarks.KEY to original)
            val backing = FakeSharedPreferences().apply {
                edit().putString("chat", Gson().toJson(message))
                    .putLong("content_modified_at", 10L)
                    .putString("search_revision", "old revision")
                    .putString("search_projection_fingerprint", "old fingerprint").commit()
            }
            val previous = backing.all
            val prefs = MemoryFirstFailures(backing, false)
            assertFalse(MessageBookmarks.toggleAndSave(message) {
                PreferenceCommitRollback.commit(prefs, prefs.edit()
                    .putString("chat", Gson().toJson(message))
                    .putLong("content_modified_at", 100L)
                    .putString("search_revision", "new revision")
                    .putString("search_projection_fingerprint", "new fingerprint"), keys)
            })
            assertEquals(original, message[MessageBookmarks.KEY])
            assertEquals(previous, backing.all)
        }
    }

    private fun bookmark(number: Int? = null, title: String? = null, notes: String? = null) =
        hashMapOf<String, Any>("message" to "text", MessageBookmarks.KEY to true).apply {
            number?.let { put(MessageBookmarks.KEY_NUMBER, it) }
            title?.let { put(MessageBookmarks.KEY_TITLE, it) }
            notes?.let { put(MessageBookmarks.KEY_NOTES, it) }
        }

    @Test fun theFirstBookmarkIsNumberOneAndEachNewOneIsOneMore() {
        assertEquals(1, MessageBookmarks.nextNumber(listOf(hashMapOf<String, Any>("message" to "a"))))
        assertEquals(3, MessageBookmarks.nextNumber(listOf(bookmark(1), hashMapOf("message" to "b"), bookmark(2))))
    }

    @Test fun aRemovedNumberIsNeverReusedForANewBookmark() {
        // Bookmarks 1, 2 and 3; 2 was removed: the next is 4, not a second 3.
        assertEquals(4, MessageBookmarks.nextNumber(listOf(bookmark(1), bookmark(3))))
    }

    @Test fun unnumberedBookmarksAreCountedSoTheirShownNumbersAreNotRepeated() {
        val messages = listOf(bookmark(), bookmark())
        assertEquals(mapOf(0 to 1, 1 to 2), MessageBookmarks.displayNumbers(messages))
        assertEquals(3, MessageBookmarks.nextNumber(messages))
    }

    @Test fun shownNumbersKeepStoredNumbersAndNumberTheRestByChatOrder() {
        val messages = listOf(bookmark(5), hashMapOf<String, Any>("message" to "plain"), bookmark(), bookmark(2))
        assertEquals(mapOf(0 to 5, 2 to 2, 3 to 2), MessageBookmarks.displayNumbers(messages))
    }

    @Test fun aNumberReadBackFromStorageAsADecimalIsTheSameNumber() {
        val stored = Gson().fromJson(Gson().toJson(bookmark(3)), HashMap::class.java)
        @Suppress("UNCHECKED_CAST")
        assertEquals(3, MessageBookmarks.number(stored as Map<String, *>))
    }

    @Test fun removingABookmarkRemovesItsTitleNotesAndNumber() {
        val message = bookmark(2, "Trip", "Packing list")
        MessageBookmarks.set(message, false)
        assertEquals(mapOf("message" to "text"), message)
    }

    @Test fun aFailedRemovalPutsTheTitleAndNotesBack() {
        val message = bookmark(2, "Trip", "Packing list")
        val before = HashMap(message)
        assertFalse(MessageBookmarks.toggleAndSave(message) { false })
        assertEquals(before, message)
    }

    @Test fun blankTitleAndNotesAreNotStoredButTheNumberIs() {
        val message = hashMapOf<String, Any>("message" to "text")
        MessageBookmarks.setDetails(message, "   ", "", 4)
        assertTrue(MessageBookmarks.isBookmarked(message))
        assertEquals("", MessageBookmarks.title(message))
        assertEquals(4, MessageBookmarks.number(message))
        assertTrue(MessageBookmarks.hasDetails(message))
        MessageBookmarks.setDetails(message, "  Trip ", "Notes", 4)
        assertEquals("Trip", MessageBookmarks.title(message))
    }

    @Test fun anOldBookmarkWithoutDetailsHasNothingToShow() {
        assertFalse(MessageBookmarks.hasDetails(bookmark()))
        assertFalse(MessageBookmarks.hasDetails(hashMapOf<String, Any>(MessageBookmarks.KEY_TITLE to "Left over")))
    }

    @Test fun aNewVersionOfAReplyKeepsTheBookmarkWithItsDetails() {
        val copy = hashMapOf<String, Any>("message" to "new")
        MessageBookmarks.copy(bookmark(2, "Trip", "Notes"), copy)
        assertEquals("Trip", MessageBookmarks.title(copy))
        assertEquals("Notes", MessageBookmarks.notes(copy))
        assertEquals(2, MessageBookmarks.number(copy))
        val plain = hashMapOf<String, Any>("message" to "new")
        MessageBookmarks.copy(hashMapOf<String, Any>("message" to "old"), plain)
        assertFalse(MessageBookmarks.isBookmarked(plain))
    }
}
