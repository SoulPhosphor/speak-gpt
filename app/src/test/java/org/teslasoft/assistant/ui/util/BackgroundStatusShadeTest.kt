package org.teslasoft.assistant.ui.util

import android.content.Context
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
}
