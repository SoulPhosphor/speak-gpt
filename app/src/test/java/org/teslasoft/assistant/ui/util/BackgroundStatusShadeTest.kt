package org.teslasoft.assistant.ui.util

import android.content.Context
import android.os.Looper
import org.robolectric.Shadows.shadowOf
import org.teslasoft.assistant.util.summarizer.SummarizerController
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.teslasoft.assistant.util.summarizer.SummarizerController.OperationKind
import org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState
import org.teslasoft.assistant.util.summarizer.SummarizerErrorCategory
import org.teslasoft.assistant.util.summarizer.SummaryWorkQueue
import org.teslasoft.assistant.util.summarizer.ManualCompactionStorageGuard
import org.teslasoft.assistant.preferences.MessageVisibility
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.memory.archivist.Archivist
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28], application = android.app.Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class BackgroundStatusShadeTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        BackgroundStatusShade.resetStateForTest()
        Preferences.getPreferences(context, "").setStatusShadeStartsExpanded(true)
    }

    @Test
    fun statusShadeDefaultsExpandedAndRemembersPerChatWithoutChangingGlobalSetting() {
        val prefs = Preferences.getPreferences(context, "")
        assertTrue(prefs.getStatusShadeStartsExpanded())
        assertTrue(BackgroundStatusShade.isExpanded(context, "chat:chat-a"))
        assertTrue(BackgroundStatusShade.isExpanded(context, "chat:chat-b"))

        // Collapsing chat-a remembers collapsed for chat-a, leaves global setting ON,
        // and leaves a new chat (chat-b) starting expanded.
        assertFalse(BackgroundStatusShade.toggleExpanded(context, "chat:chat-a"))
        assertFalse(BackgroundStatusShade.isExpanded(context, "chat:chat-a"))
        assertTrue(prefs.getStatusShadeStartsExpanded())
        assertTrue(BackgroundStatusShade.isExpanded(context, "chat:chat-b"))

        // Turning the global setting OFF affects new chats without overwriting chat-a's override.
        prefs.setStatusShadeStartsExpanded(false)
        assertFalse(BackgroundStatusShade.isExpanded(context, "chat:chat-c"))
        assertTrue(BackgroundStatusShade.toggleExpanded(context, "chat:chat-a"))
        assertTrue(BackgroundStatusShade.isExpanded(context, "chat:chat-a"))
        assertFalse(prefs.getStatusShadeStartsExpanded())
    }

    @Test
    fun archivistProgressCarriesChatNameModelAndPercent() {
        val singleChat = Archivist.Progress(
            batchIndex = 1,
            batchCount = 1,
            conversationInBatch = 1,
            conversationsInBatch = 1,
            overallIndex = 1,
            overallCount = 1,
            sectionsDone = 3,
            sectionsTotal = 4,
            chatName = "Story Arc",
            model = "gpt-4o-mini"
        )
        assertEquals("Story Arc", singleChat.chatName)
        assertEquals("gpt-4o-mini", singleChat.model)
        assertEquals(75, singleChat.percent())
    }

    @Test
    fun styleGuideAndLayoutsDocumentStatusShadeAndPromptDropdown() {
        fun read(relative: String): String {
            val candidates = listOf(File(relative), File("app/$relative"), File("../$relative"))
            return candidates.firstOrNull { it.exists() }?.readText()
                ?: throw AssertionError("$relative not found")
        }

        val guide = read("ui-style-guide.md")
        assertTrue(guide.contains("Widget.App.StatusShade.*"))

        val settings = read("src/main/res/layout/activity_summarizer_settings.xml")
        assertTrue(settings.contains("switch_status_shade_starts_expanded"))

        val strings = read("src/main/res/values/strings.xml")
        assertTrue(strings.contains("Compaction &amp; Summarizing Status Starts Expanded"))
        assertTrue(strings.contains("Discard Older Memory Run?"))

        val summaryLayout = read("src/main/res/layout/activity_conversation_summary.xml")
        assertTrue(summaryLayout.contains("text_condensed_prompt"))
        assertTrue(summaryLayout.contains("btn_condensed_prompt_gear"))
        assertTrue(summaryLayout.contains("Widget.App.Dropdown.CanonicalValue.Trailing.Fill"))
        assertTrue(summaryLayout.contains("Widget.App.Dropdown.TrailingGear"))
    }

    @Test
    fun queuedWorkRemainsSerialWhenAWaiterIsCancelled() = runBlocking {
        val first = SummaryWorkQueue.Ticket()
        val order = mutableListOf<Int>()
        fun enqueue(index: Int) = launch(start = CoroutineStart.UNDISPATCHED) {
            val ticket = SummaryWorkQueue.Ticket()
            try {
                ticket.enter()
                assertTrue(SummaryWorkQueue.busy)
                order.add(index)
            } finally {
                ticket.release()
            }
        }
        try {
            first.enter()
            enqueue(1)
            val cancelled = enqueue(2)
            enqueue(3)
            assertEquals(3, SummaryWorkQueue.queued.value)
            cancelled.cancelAndJoin()
            assertEquals(2, SummaryWorkQueue.queued.value)
            assertTrue(order.isEmpty())
        } finally {
            first.release()
        }
        coroutineContext[kotlinx.coroutines.Job]!!.children.toList().forEach { it.join() }
        assertFalse(SummaryWorkQueue.busy)
        assertEquals(listOf(1, 3), order)
        assertEquals(0, SummaryWorkQueue.queued.value)
    }

    @Test
    fun countsFollowActiveWorkAndFailuresSurviveTheLastJob() {
        assertEquals("Compacting, 1 Error, 2 Queued", BackgroundStatusShade.shadeTitle(context, true, true, 1, 2))
        assertEquals("Summarizing, 2 Errors", BackgroundStatusShade.shadeTitle(context, false, true, 2, 0))
        assertEquals("Compacting Conversation", BackgroundStatusShade.shadeTitle(context, true, true, 0, 0))
        assertEquals("Summarizing Failed", BackgroundStatusShade.shadeTitle(context, false, false, 1, 0))
    }

    @Test
    fun longProviderMessageFollowsTheCorrectOperationReason() {
        val longError = "provider detail\n".repeat(500) + "last line"
        for (kind in listOf(OperationKind.COMPACTING, OperationKind.SUMMARIZING)) {
            val state = OperationState.Failed(kind, "Chat", SummarizerErrorCategory.SERVICE_ERROR, longError)
            val error = summaryFailureText(context, state)
            assertTrue(error.message.startsWith(context.getString(error.reason)))
            assertTrue(error.message.endsWith(longError))
        }
    }

    @Test
    fun queuedReviewsAreProtectedAndPausedWorkDoesNotReadMessages() = runBlocking {
        val blocker = SummaryWorkQueue.Ticket()
        val compact = SummarizerController(context) { "queued-compact" }
        val summary = SummarizerController(context) { "paused-summary" }
        val prefs = Preferences.getPreferences(context, "paused-summary")
        val original = prefs.getUseSummarizedConversationProjection()
        var reads = 0
        var finished = false
        try {
            blocker.enter()
            try {
                compact.runManualCompaction(
                    SummarizerController.Snapshot(listOf(SummarizerController.Entry(false, "test")), 1),
                    "Test", stillCurrent = { false }, onFinished = {}
                )
                prefs.setUseSummarizedConversationProjection(true)
                summary.runCycle(true, "Test", { reads++; null }, onFinished = { finished = true })
                assertEquals(OperationKind.COMPACTING, compact.reviewWorkKind())
                assertEquals(OperationKind.SUMMARIZING, summary.reviewWorkKind())
                prefs.setUseSummarizedConversationProjection(false)
            } finally {
                blocker.release()
                shadowOf(Looper.getMainLooper()).idle()
            }
            assertTrue(finished)
            assertEquals(0, reads)
            assertTrue(compact.reviewWorkKind() == null && summary.reviewWorkKind() == null)
        } finally {
            prefs.setUseSummarizedConversationProjection(original)
        }
    }

    @Test
    fun hidingAMessageInvalidatesTheQueuedCompactionSnapshot() {
        val row = hashMapOf<String, Any>("message" to "private", "isBot" to false)
        val frozen = ManualCompactionStorageGuard.rows(listOf(row))
        MessageVisibility.set(row, true)
        val stored = ManualCompactionStorageGuard.rows(listOf(row))
        assertFalse(ManualCompactionStorageGuard.prefixStillCurrent(frozen, stored))
    }
}
