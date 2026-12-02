package org.teslasoft.assistant.conversation

import java.util.concurrent.Executors
import org.teslasoft.assistant.preferences.ChatPreferences

/**
 * Runs the cleanup of new chats that were left unsaved, one at a time and in
 * the order asked, on a thread of its own and under the chat list lock. Never
 * on the main thread: that lock can be held for seconds by a disk commit or a
 * backup.
 */
object PendingConversationCleanup {
    private val thread = Executors.newSingleThreadExecutor { work ->
        Thread(work, "pending-conversation-cleanup").apply { isDaemon = true }
    }

    fun run(work: () -> Unit) {
        thread.execute { synchronized(ChatPreferences.CHAT_LIST_LOCK) { work() } }
    }

    /** Background threads only: returns once every cleanup asked for before
     *  this call has finished, so a chat about to be reused is never cleared
     *  after it was picked. */
    fun awaitQueued() {
        thread.submit {}.get()
    }
}
