/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.service

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.FileInputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.conversation.voice.HandsFreePhase
import org.teslasoft.assistant.ui.activities.MemoryControlsActivity

/**
 * The hands-free conversation shows one call-style notification whose title
 * is its state; a reply being received or read never adds a second one, and
 * a reply still being received after the conversation ends gets its own.
 */
@RunWith(AndroidJUnit4::class)
class HandsFreeNotificationInstrumentedTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app: Context = instrumentation.targetContext.applicationContext
    private val notifications = app.getSystemService(NotificationManager::class.java)
    private val chatId = "hands-free-notification-test"
    private lateinit var session: org.teslasoft.assistant.ui.activities.ChatSession

    @Before fun setUp() {
        shell("pm grant ${app.packageName} android.permission.RECORD_AUDIO")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shell("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        }
        notifications.cancelAll()
    }

    @After fun tearDown() {
        onMain { if (::session.isInitialized) { HandsFreeService.stop(app, session.owner); session.close() } }
        waitFor("hands-free stops") { !HandsFreeService.isRunning }
        while (GenerationForegroundService.diagnostics().activeGenerations > 0) onMain { GenerationForegroundService.end(app, owner = if (::session.isInitialized) session.owner else null) }
        shell("cmd statusbar collapse")
        notifications.cancelAll()
    }

    private fun startConversation() {
        ActivityScenario.launch(MemoryControlsActivity::class.java).use {
            onMain {
                session = org.teslasoft.assistant.ui.activities.ChatSession(app).apply {
                    this.chatId = this@HandsFreeNotificationInstrumentedTest.chatId
                    chatName = "Trip plans"; setHandsFreeEngaged(true)
                }
                org.teslasoft.assistant.ui.activities.ChatSessionRegistry.microphoneWanted(session)
                HandsFreeService.start(app, session.owner, "Trip plans")
            }
            waitFor("hands-free starts") { HandsFreeService.isRunning }
        }
    }

    private fun find(id: Int): StatusBarNotification? = notifications.activeNotifications.firstOrNull { it.id == id }

    private fun title(n: StatusBarNotification): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            @Suppress("DEPRECATION")
            (n.notification.extras.getParcelable<android.app.Person>(Notification.EXTRA_CALL_PERSON))?.name?.toString()
                ?: n.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        } else n.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()

    private fun shown(title: String): StatusBarNotification =
        waitForValue("the conversation notification titled $title") { find(HANDS_FREE_ID)?.takeIf { title(it) == title } }

    @Test fun oneCallStyleNotificationShowsEachStateAndAReplyNeverAddsASecond() {
        startConversation()
        val listening = shown("Listening")
        assertEquals("Trip plans", listening.notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            assertEquals("android.app.Notification\$CallStyle", listening.notification.extras.getString(Notification.EXTRA_TEMPLATE))
        }
        assertNotNull("tapping opens the chat", listening.notification.contentIntent)
        assertTrue("its Hang Up", listening.notification.actions.orEmpty().isNotEmpty())

        onMain { HandsFreeService.showPhase(app, session.owner, HandsFreePhase.GENERATING) }
        shown("Generating Response")

        // The reply's own keep-alive starts: it shows this same notification.
        ActivityScenario.launch(MemoryControlsActivity::class.java).use {
            onMain { GenerationForegroundService.begin(app, chatId, "Trip plans", owner = session.owner) }
            waitFor("the reply keep-alive runs") { GenerationForegroundService.diagnostics().serviceRunning }
        }
        Thread.sleep(1_500)
        assertNull("no second notification", find(GENERATION_ID))
        assertNotNull(find(HANDS_FREE_ID))

        onMain { HandsFreeService.showPhase(app, session.owner, HandsFreePhase.READING) }
        shown("Reading Reply Aloud")
        onMain { HandsFreeService.showPhase(app, org.teslasoft.assistant.conversation.voice.SessionOwner("another-chat", "other"), HandsFreePhase.LISTENING) }
        Thread.sleep(500)
        assertEquals("another chat never changes it", "Reading Reply Aloud", title(find(HANDS_FREE_ID)!!))

        // The conversation ends while the reply is still being received: the
        // reply keeps a notification of its own, and nothing is left after it.
        onMain { if (::session.isInitialized) { HandsFreeService.stop(app, session.owner); session.close() } }
        waitForValue("the reply's own notification") { find(GENERATION_ID) }
        waitFor("the conversation notification goes") { find(HANDS_FREE_ID) == null }
        onMain { GenerationForegroundService.end(app, owner = if (::session.isInitialized) session.owner else null) }
        waitFor("nothing is left") { find(GENERATION_ID) == null && find(HANDS_FREE_ID) == null }
    }

    /**
     * Android draws the call-style Hang Up on the collapsed notification, with
     * the conversation's current (low-importance, silent) channel.
     */
    @Test fun hangUpShowsOnTheCollapsedNotification() {
        startConversation()
        shown("Listening")
        val automation = instrumentation.uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        shell("cmd statusbar expand-notifications")
        val row = waitForValue("the conversation in the notification shade") {
            automation.windows.firstNotNullOfOrNull { w -> w.root?.findAccessibilityNodeInfosByText("Trip plans")?.firstOrNull() }
        }
        // Collapse it if Android opened it expanded, so the collapsed form is what is checked.
        val card = generateSequence(row) { it.parent }.take(8).lastOrNull { node ->
            node.findAccessibilityNodeInfosByText("Listening").isNotEmpty()
        } ?: row
        expandToggle(card, collapse = true)?.let { it.performAction(AccessibilityNodeInfo.ACTION_CLICK); Thread.sleep(800) }
        val collapsed = automation.windows.mapNotNull { it.root }.any { root ->
            root.findAccessibilityNodeInfosByText("Trip plans").isNotEmpty() &&
                root.findAccessibilityNodeInfosByText("Hang Up").any { it.isVisibleToUser }
        }
        val stillExpanded = automation.windows.mapNotNull { it.root }.any { expandToggle(it, collapse = true) != null }
        android.util.Log.i("HandsFreeNotificationTest",
            "api=${Build.VERSION.SDK_INT} hangUpVisible=$collapsed stillExpanded=$stillExpanded")
        if (!collapsed) captureNotificationFailure()
        assertTrue("Hang Up is visible on the collapsed conversation notification", collapsed)
    }

    /** The notification's expand/collapse control, found by its spoken description. */
    private fun expandToggle(root: AccessibilityNodeInfo, collapse: Boolean): AccessibilityNodeInfo? {
        val wanted = if (collapse) "Collapse" else "Expand"
        val queue = ArrayDeque(listOf(root))
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.contentDescription?.toString()?.equals(wanted, ignoreCase = true) == true && node.isVisibleToUser) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
        }
        return null
    }

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun waitFor(what: String, timeoutMillis: Long = 15_000, condition: () -> Boolean) {
        waitForValue(what, timeoutMillis) { if (condition()) Unit else null }
    }

    private fun <T : Any> waitForValue(what: String, timeoutMillis: Long = 15_000, value: () -> T?): T {
        val until = System.currentTimeMillis() + timeoutMillis
        while (true) {
            value()?.let { return it }
            if (System.currentTimeMillis() > until) {
                captureNotificationFailure()
                throw AssertionError("Timed out waiting for: $what")
            }
            Thread.sleep(100)
        }
    }

    /** Keep the actual rendered shade when an assertion fails, rather than guessing from extras. */
    private fun captureNotificationFailure() {
        runCatching {
            val automation = instrumentation.uiAutomation
            val queue = ArrayDeque(automation.windows.mapNotNull { it.root })
            var count = 0
            while (queue.isNotEmpty() && count++ < 500) {
                val node = queue.removeFirst()
                android.util.Log.e("HandsFreeNotificationTest",
                    "shade node id=${node.viewIdResourceName} text=${node.text} " +
                        "description=${node.contentDescription} visible=${node.isVisibleToUser}")
                for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
            }
            automation.takeScreenshot()?.let { screenshot ->
                try {
                    java.io.File(app.getExternalFilesDir(null), "hands-free-notification-failure.png")
                        .outputStream().use { screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                } finally { screenshot.recycle() }
            }
        }.onFailure { android.util.Log.e("HandsFreeNotificationTest", "Could not capture notification failure", it) }
    }

    private fun shell(command: String) {
        val output: ParcelFileDescriptor = instrumentation.uiAutomation.executeShellCommand(command)
        FileInputStream(output.fileDescriptor).use { it.readBytes() }
        output.close()
    }

    private companion object {
        const val HANDS_FREE_ID = 9921
        const val GENERATION_ID = 9922
    }
}
