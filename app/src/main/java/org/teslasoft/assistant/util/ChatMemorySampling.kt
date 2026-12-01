package org.teslasoft.assistant.util

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import org.teslasoft.assistant.ui.activities.ChatActivity
import org.teslasoft.assistant.ui.activities.ChatSessionRegistry
import java.util.Collections
import java.util.WeakHashMap

/** Keeps log viewing out of the chat-use window; screenless voice still counts as use. */
internal class ChatMemorySampling(app: Application) : Application.ActivityLifecycleCallbacks {
    private val window = MemorySamplingWindow()
    private val visibleChats = Collections.newSetFromMap(WeakHashMap<Activity, Boolean>())

    init { app.registerActivityLifecycleCallbacks(this) }

    data class State(val shouldLog: Boolean, val activity: String)

    @Synchronized fun state(): State {
        val work = ChatSessionRegistry.memorySamplingActivity()
        val visible = visibleChats.isNotEmpty()
        return State(
            window.shouldLog(SystemClock.elapsedRealtime(), visible || work.isNotEmpty()),
            work.ifEmpty { if (visible) "chat open" else "idle after chat use" }
        )
    }

    @Synchronized override fun onActivityResumed(activity: Activity) {
        if (activity is ChatActivity) {
            visibleChats.add(activity)
            window.chatUsed(SystemClock.elapsedRealtime())
        }
    }

    @Synchronized override fun onActivityPaused(activity: Activity) {
        if (visibleChats.remove(activity)) window.chatUsed(SystemClock.elapsedRealtime())
    }

    override fun onActivityDestroyed(activity: Activity) { onActivityPaused(activity) }
    override fun onActivityCreated(activity: Activity, state: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) {}
}
