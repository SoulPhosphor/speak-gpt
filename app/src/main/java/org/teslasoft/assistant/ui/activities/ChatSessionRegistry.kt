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

package org.teslasoft.assistant.ui.activities

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/**
 * The hands-free conversation that is running without its chat screen.
 *
 * At most one: only a hands-free conversation continues after its screen
 * closes, and only one can use the microphone. A chat screen opened on the
 * same chat attaches to it instead of reading the chat again. Touched on the
 * main thread only; the deletion and restore hooks hop to it.
 */
internal object ChatSessionRegistry {

    private val main = Handler(Looper.getMainLooper())
    private var continuing: ChatSession? = null

    /** The conversation running without a screen on [chatId], if any. */
    fun continuing(chatId: String?): ChatSession? =
        continuing?.takeIf { !it.closed && !chatId.isNullOrBlank() && it.chatId == chatId }

    /** The conversation running without a screen, on any chat. */
    fun current(): ChatSession? = continuing?.takeIf { !it.closed }

    /** [session]'s screen closed and its hands-free conversation goes on. */
    fun keep(session: ChatSession) {
        val previous = continuing
        continuing = session
        if (previous != null && previous !== session && !previous.closed) {
            previous.endWithoutScreen("another conversation continued without its screen")
        }
    }

    /** [session] has a screen again, or it ended. */
    fun release(session: ChatSession) {
        if (continuing === session) continuing = null
    }

    /** The hands-free service ended: a conversation with no screen ends with it. */
    fun serviceEnded() {
        main.post { current()?.endWithoutScreen("the hands-free service ended") }
    }

    /**
     * The microphone is about to be used on [starting]'s chat: a conversation
     * running with no screen on another chat is hung up first.
     */
    fun microphoneWanted(starting: ChatSession) {
        current()?.takeIf { it !== starting }?.hangUpWithoutScreen()
    }

    /** Chats were deleted: a conversation on one of them stops and writes nothing more. */
    fun chatsDeleted(chatIds: Set<String>) {
        main.post { current()?.takeIf { it.chatId in chatIds }?.chatRemovedWithoutScreen() }
    }

    /** A restore replaced every chat: the conversation's copy is no longer the chat. */
    fun chatSetReplaced() {
        main.post { current()?.chatRemovedWithoutScreen() }
    }
}

/**
 * Whether any of the app's screens is showing now (started and not yet
 * stopped). Registered by the application.
 */
internal object AppScreens : Application.ActivityLifecycleCallbacks {

    @Volatile private var started = 0

    val visible: Boolean get() = started > 0

    fun register(app: Application) = app.registerActivityLifecycleCallbacks(this)

    override fun onActivityStarted(activity: Activity) { started++ }
    override fun onActivityStopped(activity: Activity) { if (started > 0) started-- }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityResumed(activity: Activity) {}
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}
}
