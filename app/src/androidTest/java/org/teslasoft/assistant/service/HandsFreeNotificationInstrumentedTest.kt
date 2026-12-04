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

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.ParcelFileDescriptor
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.FileInputStream
import java.util.regex.Pattern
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
        org.teslasoft.assistant.conversation.voice.VoiceMemoryRelief.limitedForTest = null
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

        // Follow the session state, with no chat screen attached, rather than setting the service phase directly.
        onMain { session.transcriptionInProgress = true }
        shown("Transcribing")
        onMain { session.transcriptionInProgress = false }
        shown("Listening")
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
     * Pulling down the shade shows the conversation's status, its chat and
     * Hang Up at once, without expanding the notification: Android 16 keeps a
     * promoted ongoing call notification open. Collapsing it, where Android
     * offers that at all, still leaves all three visible.
     */
    @Test fun statusChatAndHangUpShowWithoutExpandingTheNotification() {
        startConversation()
        val posted = shown("Listening")
        if (Build.VERSION.SDK_INT >= 36) {
            assertTrue("Android keeps the conversation notification open in the shade",
                posted.notification.flags and Notification.FLAG_PROMOTED_ONGOING != 0)
        }
        val device = UiDevice.getInstance(instrumentation)
        device.openNotification()
        assertTrue("the shade shows the conversation",
            device.wait(Until.hasObject(By.text("Trip plans")), 15_000))
        Thread.sleep(800)
        assertAllShown(device, "as soon as the shade opens, with no tap")

        // Collapse it if Android offers a collapse control on it.
        val collapse = device.findObjects(By.desc(Pattern.compile("(?i)collapse"))).firstOrNull { toggle ->
            generateSequence(toggle) { it.parent }.take(10).any { it.hasObject(By.text("Trip plans")) }
        }
        if (collapse != null) {
            collapse.click()
            Thread.sleep(800)
        }
        val collapsed = shownOnScreen(device, "Trip plans") && shownOnScreen(device, "Hang Up")
        val stillExpanded = device.findObjects(By.desc(Pattern.compile("(?i)collapse"))).any { toggle ->
            generateSequence(toggle) { it.parent }.take(10).any { it.hasObject(By.text("Trip plans")) }
        }
        android.util.Log.i("HandsFreeNotificationTest",
            "api=${Build.VERSION.SDK_INT} hangUpVisible=$collapsed stillExpanded=$stillExpanded")
        if (!collapsed) captureNotificationFailure()
        assertAllShown(device, if (collapse != null) "after collapsing the notification" else "with no collapse control offered")
    }

    /**
     * While memory functions are limited for lack of memory, the line sits
     * under the state and above the chat and asks for the error colour. The
     * state, the whole notice and Hang Up stay visible without expanding.
     * Android 16 shows two text lines under the state and does not draw the
     * colour, so the notice, which takes both lines, hides the chat line
     * until it ends (seen in the saved screenshot). Ellipsized text is still
     * in the view, so the chat line's visibility cannot be checked here.
     * When it ends, the notification is as before.
     */
    @Test fun theMemoryNoticeShowsUnderTheStateWhileMemoryFunctionsAreLimited() {
        startConversation()
        shown("Listening")
        val notice = app.getString(org.teslasoft.assistant.R.string.hands_free_memory_limited)
        org.teslasoft.assistant.conversation.voice.VoiceMemoryRelief.limitedForTest = true
        HandsFreeService.memoryLimitedChanged(app)
        val limited = waitForValue("the memory notice in the notification") {
            find(HANDS_FREE_ID)?.takeIf { it.notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.startsWith(notice) == true }
        }
        val text = limited.notification.extras.getCharSequence(Notification.EXTRA_TEXT)!!
        assertEquals("$notice\nTrip plans", text.toString())
        assertEquals("Listening", title(limited))
        val spans = (text as? android.text.Spanned)?.getSpans(0, notice.length, android.text.style.ForegroundColorSpan::class.java).orEmpty()
        android.util.Log.i("HandsFreeNotificationTest", "api=${Build.VERSION.SDK_INT} memoryNoticeColourSpans=${spans.size}")

        val device = UiDevice.getInstance(instrumentation)
        device.openNotification()
        assertTrue("the shade shows the conversation", device.wait(Until.hasObject(By.text(Pattern.compile("(?s).*Trip plans.*"))), 15_000))
        Thread.sleep(800)
        saveShade("hands-free-notification-memory-limited.png")
        val missing = listOf("Listening", notice, "Hang Up").filter { label -> !shownOnScreenWithin(device, label) }
        if (missing.isNotEmpty()) {
            captureNotificationFailure()
            throw AssertionError("Not visible while memory functions are limited: ${missing.joinToString()}")
        }
        shell("cmd statusbar collapse")
        // The chat line returns as soon as the notice ends (checked below).

        org.teslasoft.assistant.conversation.voice.VoiceMemoryRelief.limitedForTest = false
        HandsFreeService.memoryLimitedChanged(app)
        waitFor("the notification is as before") {
            find(HANDS_FREE_ID)?.notification?.extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString() == "Trip plans"
        }
    }

    /** Like [shownOnScreen], also when Android draws the text lines as one view. */
    private fun shownOnScreenWithin(device: UiDevice, label: String): Boolean {
        if (shownOnScreen(device, label)) return true
        val pattern = Pattern.compile("(?s).*" + Pattern.quote(label) + ".*")
        return (device.findObjects(By.text(pattern)) + device.findObjects(By.desc(pattern))).any { it.visibleBounds.height() > 0 }
    }

    private fun saveShade(name: String) {
        runCatching {
            instrumentation.uiAutomation.takeScreenshot()?.let { screenshot ->
                try {
                    java.io.File(app.getExternalFilesDir(null), name).outputStream()
                        .use { screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                } finally { screenshot.recycle() }
            }
        }
    }

    private fun assertAllShown(device: UiDevice, moment: String) {
        val missing = listOf("Listening", "Trip plans", "Hang Up").filter { label -> !shownOnScreen(device, label) }
        if (missing.isNotEmpty()) {
            captureNotificationFailure()
            throw AssertionError("Not visible $moment: ${missing.joinToString()}")
        }
    }

    /**
     * Whether [label] is on screen, as a view's text or its spoken description
     * (Android may expose a notification button's label either way), allowing
     * a few seconds for the shade to finish laying the notification out.
     */
    private fun shownOnScreen(device: UiDevice, label: String): Boolean {
        val pattern = Pattern.compile("(?i)\\s*" + Pattern.quote(label) + "\\s*")
        val until = System.currentTimeMillis() + 5_000
        while (true) {
            val found = device.findObjects(By.text(pattern)) + device.findObjects(By.desc(pattern))
            if (found.any { it.visibleBounds.height() > 0 }) return true
            if (System.currentTimeMillis() > until) return false
            Thread.sleep(200)
        }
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

    /** Keep the rendered shade as test evidence when an assertion fails. */
    private fun captureNotificationFailure() {
        runCatching {
            val automation = instrumentation.uiAutomation
            automation.takeScreenshot()?.let { screenshot ->
                try {
                    java.io.File(app.getExternalFilesDir(null), "hands-free-notification-failure.png")
                        .outputStream().use { screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                } finally { screenshot.recycle() }
            }
        }
        runCatching {
            java.io.File(app.getExternalFilesDir(null), "hands-free-notification-failure.xml").outputStream().use {
                UiDevice.getInstance(instrumentation).dumpWindowHierarchy(it)
            }
        }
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
