package org.teslasoft.assistant.util

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.Logger
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.logstore.DiagnosticLogs
import org.teslasoft.assistant.preferences.logstore.EncryptedLogStore
import org.teslasoft.assistant.preferences.logstore.LogRetention
import org.teslasoft.assistant.preferences.logstore.LogStoreKey
import org.teslasoft.assistant.ui.activities.ChatActivity

/** Exercises the installed watch, Android main looper and real encrypted Error Log together. */
@RunWith(AndroidJUnit4::class)
class ScreenFreezeWatchInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app: Context = instrumentation.targetContext.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val device = UiDevice.getInstance(instrumentation)

    @Test
    fun aBlockedMainThreadIsSavedWhileStillBlockedAndCompletedInTheSameEntry() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val exited = CountDownLatch(1)
        val baseline = Logger.splitEntries(Logger.getCrashLog(app)).toSet()
        val existing = baseline.filter { !it.contains("[ScreenFreeze]") }.toSet()
        main.post {
            try { blockUiUntilReleased(entered, release) } finally { exited.countDown() }
        }
        assertTrue("the intentional stall started", entered.await(5, TimeUnit.SECONDS))
        val early: String
        try {
            early = awaitValue("a saved report while the main thread remains blocked") {
                Logger.splitEntries(Logger.getCrashLog(app)).firstOrNull {
                    it !in baseline && it.contains("[ScreenFreeze]") && it.contains("still stuck after") &&
                        it.contains("ScreenFreezeWatchInstrumentedTest.blockUiUntilReleased")
                }
            }
            assertEquals("saving the report must not require main to recover", 1L, exited.count)
            assertTrue(early.contains("Main thread while stuck"))
            assertTrue(early.contains("Other threads at"))
        } finally {
            release.countDown()
            assertTrue("the intentional stall was released", exited.await(5, TimeUnit.SECONDS))
        }
        val id = Regex("Freeze id: ([^\\n]+)").find(early)!!.groupValues[1].trim()
        val completed = awaitValue("the completed report replacing the early entry") {
            Logger.splitEntries(Logger.getCrashLog(app)).firstOrNull {
                it.contains("Freeze id: $id\n") && it.contains("this is the complete record")
            }
        }
        val entries = Logger.splitEntries(Logger.getCrashLog(app))
        assertEquals(1, entries.count { it.contains("Freeze id: $id\n") })
        assertTrue("unrelated existing errors survive the replacement", entries.containsAll(existing))

        // Reopen the encrypted file/key through fresh objects. Reading a cached
        // string from the existing Logger alone does not prove the report was saved.
        val directory = DiagnosticLogs.fileOf(app, "crash").parentFile!!
        val key = LogStoreKey(app, File(directory, "key"), File(directory, "log_key.bak"),
            logsExist = { true }, quarantine = { false }, report = {})
        val reopened = EncryptedLogStore(directory, DiagnosticLogs.Entries, key::get)
            .read("crash", LogRetention(500, 30))
        assertNotNull("the real on-disk report can be decrypted after reopening", reopened)
        assertTrue(reopened!!.contains(completed))
    }

    @Test
    fun aRealChatWaitingOnStorageLeavesMainResponsiveAndItsDrawerWorksAfterLoadingAndResume() {
        val chatId = UUID.randomUUID().toString()
        val endpointId = "startup-test-${UUID.randomUUID()}"
        val endpoints = ApiEndpointPreferences.getApiEndpointPreferences(app)
        endpoints.setApiEndpoint(app, ApiEndpointObject("Startup test", "https://fixture.invalid/v1",
            "synthetic-not-a-credential", id = endpointId))
        Preferences.getPreferences(app, chatId).setApiEndpointId(endpointId)
        ChatPreferences.getChatPreferences().saveChatHistory(app, chatId,
            arrayListOf(hashMapOf<String, Any>("message" to "Fixture message", "isBot" to true,
                MessageIdentity.KEY to UUID.randomUUID().toString())), synchronous = true)
        val before = Logger.splitEntries(Logger.getCrashLog(app)).toSet()
        val ownsLock = CountDownLatch(1)
        val release = CountDownLatch(1)
        val owner = Thread({
            synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                ownsLock.countDown()
                release.await(30, TimeUnit.SECONDS)
            }
        }, "freeze-test-storage-owner")
        var scenario: ActivityScenario<ChatActivity>? = null
        owner.start()
        try {
            assertTrue(ownsLock.await(5, TimeUnit.SECONDS))
            val screen = ActivityScenario.launch<ChatActivity>(Intent(app, ChatActivity::class.java)
                .putExtra("chatId", chatId).putExtra("name", "Startup test"))
            scenario = screen
            awaitValue("the real startup worker waiting on the held chat-list lock") {
                Thread.getAllStackTraces().entries.firstOrNull { (thread, stack) ->
                    thread.state == Thread.State.BLOCKED && stack.any {
                        it.className == ChatActivity::class.java.name && it.methodName == "prepareChatStartup"
                    }
                }
            }
            screen.onActivity { assertFalse("the actual chat is still loading", it.chatStartupComplete) }
            val until = SystemClock.uptimeMillis() + ScreenFreezeReport.EARLY_WRITE_MS + 1_000
            while (SystemClock.uptimeMillis() < until) {
                val answered = CountDownLatch(1)
                main.post { answered.countDown() }
                assertTrue("main still answers while loading waits", answered.await(1, TimeUnit.SECONDS))
                Thread.sleep(100)
            }
            val reported = Logger.splitEntries(Logger.getCrashLog(app)).any {
                it !in before && it.contains("[ScreenFreeze]")
            }
            instrumentation.sendStatus(0, Bundle().apply {
                putString("stalled_chat_startup_main_responds", "true")
                putString("stalled_chat_startup_saved_freeze_report", reported.toString())
            })
            release.countDown()
            owner.join(5_000)
            awaitValue("the chat becoming ready after storage is released") {
                var ready = false
                screen.onActivity { ready = it.chatStartupComplete }
                true.takeIf { ready }
            }
            assertDrawerOpensAndCloses(screen)
            tap(screen, R.id.btn_back)
            // Reproduce the risky path: background the chat while the full-width
            // drawer is still settling, then require the resumed drawer to finish
            // opening and accept its close-button tap.
            screen.moveToState(Lifecycle.State.CREATED)
            screen.moveToState(Lifecycle.State.RESUMED)
            awaitDrawerOpen(screen)
            closeDrawer(screen)
        } finally {
            release.countDown()
            owner.join(5_000)
            scenario?.close()
            endpoints.deleteApiEndpoint(app, endpointId)
            SecurePrefs.get(app, "chat_$chatId").edit().clear().commit()
            SecurePrefs.get(app, "settings.$chatId").edit().clear().commit()
            assertFalse("no test storage owner remains", owner.isAlive)
        }
    }

    private fun assertDrawerOpensAndCloses(screen: ActivityScenario<ChatActivity>) {
        tap(screen, R.id.btn_back)
        awaitDrawerOpen(screen)
        closeDrawer(screen)
    }

    private fun awaitDrawerOpen(screen: ActivityScenario<ChatActivity>) {
        awaitValue("the drawer opening") {
            var open = false
            screen.onActivity {
                val drawer = it.findViewById<View>(R.id.chat_drawer_panel).parent as DrawerLayout
                open = drawer.isDrawerOpen(GravityCompat.START)
            }
            true.takeIf { open }
        }
    }

    private fun closeDrawer(screen: ActivityScenario<ChatActivity>) {
        tap(screen, R.id.drawer_close)
        awaitValue("the drawer closing") {
            var closed = false
            screen.onActivity {
                val drawer = it.findViewById<View>(R.id.chat_drawer_panel).parent as DrawerLayout
                closed = !drawer.isDrawerVisible(GravityCompat.START)
            }
            true.takeIf { closed }
        }
    }

    private fun tap(screen: ActivityScenario<ChatActivity>, viewId: Int) {
        val bounds = Rect()
        screen.onActivity {
            assertTrue("the control is visible", it.findViewById<View>(viewId).getGlobalVisibleRect(bounds))
        }
        assertTrue("the device injected the tap", device.click(bounds.centerX(), bounds.centerY()))
    }

    private fun blockUiUntilReleased(entered: CountDownLatch, release: CountDownLatch) {
        entered.countDown()
        release.await(12, TimeUnit.SECONDS)
    }

    private fun <T : Any> awaitValue(description: String, read: () -> T?): T {
        val until = SystemClock.uptimeMillis() + 8_000
        while (SystemClock.uptimeMillis() < until) {
            read()?.let { return it }
            Thread.sleep(100)
        }
        throw AssertionError("Timed out waiting for $description")
    }
}
