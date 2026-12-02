package org.teslasoft.assistant.ui.activities

import android.content.Context
import android.content.Intent
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject

/**
 * Deleting a message from its menu removes it from the list on screen at
 * once, so scrolling afterwards never asks for a row that no longer exists
 * (the "Inconsistency detected. Invalid view holder adapter position" crash).
 */
@RunWith(AndroidJUnit4::class)
class ChatMessageDeleteInstrumentedTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app: Context = instrumentation.targetContext.applicationContext
    private val device = UiDevice.getInstance(instrumentation)
    private val chatId = UUID.randomUUID().toString()
    private val endpointId = "delete-test-${UUID.randomUUID()}"

    @After fun tearDown() {
        ApiEndpointPreferences.getApiEndpointPreferences(app).deleteApiEndpoint(app, endpointId)
        SecurePrefs.get(app, "chat_$chatId").edit().clear().commit()
        SecurePrefs.get(app, "settings.$chatId").edit().clear().commit()
    }

    private fun storedChat(count: Int) {
        val endpoint = ApiEndpointObject("Delete test", "https://fixture.invalid/v1", "synthetic-not-a-credential", id = endpointId)
        ApiEndpointPreferences.getApiEndpointPreferences(app).setApiEndpoint(app, endpoint)
        Preferences.getPreferences(app, chatId).setApiEndpointId(endpointId)
        val rows = ArrayList<HashMap<String, Any>>()
        for (i in 0 until count) {
            rows += hashMapOf("message" to "Message number $i", "isBot" to (i % 2 == 1), MessageIdentity.KEY to UUID.randomUUID().toString())
        }
        ChatPreferences.getChatPreferences().saveChatHistory(app, chatId, rows, synchronous = true)
    }

    private fun stored() = ChatPreferences.getChatPreferences()
        .getChatByIdResult(app, chatId, DamagedChatOperation.OPENING_A_CHAT).messages

    private fun deleteThroughTheMenu(scenario: ActivityScenario<ChatActivity>, position: Int, buttonId: String) {
        scenario.onActivity { it.onMessageDeleteRequested(position) }
        val button = device.wait(Until.findObject(By.res(app.packageName, buttonId)), 10_000)
        assertNotNull("the delete choice $buttonId is shown", button)
        button.click()
    }

    private fun scrollThroughEveryRow(scenario: ActivityScenario<ChatActivity>, expected: Int) {
        scenario.onActivity { activity ->
            val list = activity.findViewById<RecyclerView>(R.id.messages)
            assertEquals(expected, list.adapter!!.itemCount)
            // Before the fix these scrolls threw IndexOutOfBoundsException
            // for a row past the shortened list.
            list.scrollToPosition(0)
            list.scrollBy(0, Int.MAX_VALUE / 4)
            list.scrollBy(0, -Int.MAX_VALUE / 4)
            list.scrollBy(0, Int.MAX_VALUE / 4)
            for (i in 0 until list.childCount) {
                val position = list.getChildAdapterPosition(list.getChildAt(i))
                assertTrue("row $position is inside the $expected messages", position < expected)
            }
        }
        instrumentation.waitForIdleSync()
    }

    private fun launch(): ActivityScenario<ChatActivity> {
        val scenario = ActivityScenario.launch<ChatActivity>(
            Intent(app, ChatActivity::class.java).putExtra("chatId", chatId).putExtra("name", "Delete test")
        )
        val until = System.currentTimeMillis() + 20_000
        while (true) {
            var shown = 0
            scenario.onActivity { shown = it.findViewById<RecyclerView>(R.id.messages)?.adapter?.itemCount ?: 0 }
            if (shown > 0) return scenario
            if (System.currentTimeMillis() > until) throw AssertionError("Timed out waiting for the chat's messages to show")
            Thread.sleep(100)
        }
    }

    @Test fun deletingOneMessageNearTheEndLeavesTheListScrollable() {
        storedChat(60)
        launch().use { scenario ->
            scenario.onActivity { it.findViewById<RecyclerView>(R.id.messages).scrollToPosition(59) }
            instrumentation.waitForIdleSync()
            deleteThroughTheMenu(scenario, 58, "message_delete_keep")
            instrumentation.waitForIdleSync()
            scrollThroughEveryRow(scenario, 59)
        }
        assertEquals(59, stored().size)
    }

    @Test fun deletingAMessageAndEverythingAfterItLeavesTheListScrollable() {
        storedChat(60)
        launch().use { scenario ->
            scenario.onActivity { it.findViewById<RecyclerView>(R.id.messages).scrollToPosition(59) }
            instrumentation.waitForIdleSync()
            deleteThroughTheMenu(scenario, 30, "message_delete_all")
            instrumentation.waitForIdleSync()
            scrollThroughEveryRow(scenario, 30)
        }
        assertEquals(30, stored().size)
    }
}
