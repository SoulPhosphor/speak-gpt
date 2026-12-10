package org.teslasoft.assistant.conversation.parallel

import org.junit.Assert.assertNull
import org.junit.Test
import org.teslasoft.assistant.preferences.ChatPreferences
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ParallelReplyLookupTest {
    @Test fun renderingWithNoLiveRequestsDoesNotWaitForBackupToReleaseChatStorage() {
        val renderer = Executors.newSingleThreadExecutor()
        try {
            // A backup holds this lock while reading encrypted histories and
            // settings. No reply runs is the state in the reported freeze.
            synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                val result = renderer.submit<ParallelReplyRuns.Entry?> {
                    ParallelReplyRuns.find("absent-${UUID.randomUUID()}")
                }
                assertNull(result.get(2, TimeUnit.SECONDS))
            }
        } finally {
            renderer.shutdownNow()
            renderer.awaitTermination(2, TimeUnit.SECONDS)
        }
    }
}
