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
 *************************************************************************/

package org.teslasoft.assistant.ui.activities

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import androidx.core.content.edit
import androidx.core.splashscreen.SplashScreen
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import org.teslasoft.assistant.conversation.NewConversationCoordinator
import org.teslasoft.assistant.conversation.PendingConversationState
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.backup.portable.PortableRestoreProcessGate
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.onboarding.WelcomeActivity

/**
 * Exported launcher and startup gate only.
 *
 * The retired Chats/Playground tab surface must never be inflated here. Once
 * onboarding, storage and provider migration are settled, the task is replaced
 * by one provisional Chat-mode conversation owned by [ChatActivity].
 */
class MainActivity : FragmentActivity() {
    private lateinit var splashScreen: SplashScreen

    private sealed interface StartupDestination {
        data object LockedStorage : StartupDestination
        data object Welcome : StartupDestination
        data object RestoreRecovery : StartupDestination
        data class BlankChat(val pending: PendingConversationState) : StartupDestination
        data class LastUsedChat(val chatId: String, val chatName: String) : StartupDestination
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition { true }
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)

        val consent: SharedPreferences = getSharedPreferences("setup", MODE_PRIVATE)
        if (!consent.getBoolean("setup", false)) {
            route(StartupDestination.Welcome)
            return
        }

        Thread {
            val attempt = runCatching { resolveStartupDestination() }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    route(attempt.getOrElse { throw it })
                }
            }
        }.start()
    }

    /** Keep the established lock-before-key-migration ordering off the UI thread. */
    private fun resolveStartupDestination(): StartupDestination {
        if (!PortableRestoreProcessGate.awaitStartupRecovery()) {
            return StartupDestination.RestoreRecovery
        }
        if (SecurePrefs.isChatStorageLocked(this)) {
            return StartupDestination.LockedStorage
        }

        val preferences = Preferences.getPreferences(this, "")
        val endpoints = ApiEndpointPreferences.getApiEndpointPreferences(this)
        if (endpoints.getApiEndpoint(this, preferences.getApiEndpointId()).apiKey == "") {
            if (preferences.getApiKey(this) == "") {
                if (preferences.getOldApiKey() == "") {
                    // The new-user path clears the chat list. It must only ever
                    // do that for a user who has no chats: an unconditional
                    // write here erases every conversation on the device the
                    // moment the configured endpoint reads as keyless for any
                    // reason. An unreadable list is left alone too — it is not
                    // evidence of a new user.
                    synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                        val stored = ChatPreferences.getChatPreferences()
                            .getChatListResult(this, includeFirstMessage = false)
                        if (ChatStorageHealth.isAuthoritative(stored.state) && stored.chats.isEmpty()) {
                            org.teslasoft.assistant.preferences.chatstore.ChatListStorage.get(this)
                                .edit().rows(emptyList()).commit(async = true)
                        }
                    }
                    return StartupDestination.Welcome
                }
                preferences.secureApiKey(this)
            }
            endpoints.migrateFromLegacyEndpoint(this)
        }

        // Always run: it also finishes saving a new chat interrupted on an
        // earlier launch.
        val pending = NewConversationCoordinator(this).createOrRestoreStartupPendingConversation()
        return interruptedHandsFreeChat() ?: lastUsedChat(preferences) ?: StartupDestination.BlankChat(pending)
    }

    /** A hands-free conversation Android ended, not dismissed: the next opening returns to its chat. */
    private fun interruptedHandsFreeChat(): StartupDestination.LastUsedChat? {
        val state = org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryStore.read(this) ?: return null
        val list = ChatPreferences.getChatPreferences().getChatListResult(this, includeFirstMessage = false)
        if (!ChatStorageHealth.isAuthoritative(list.state)) return null
        val chatId = org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryRules.launchChat(state) { id ->
            list.chats.any { ChatPreferences.storedChatId(it) == id }
        } ?: return null
        val row = list.chats.first { ChatPreferences.storedChatId(it) == chatId }
        return StartupDestination.LastUsedChat(chatId, row["name"].orEmpty())
    }

    /** Client Opens With Last Used Chat Open: the last saved chat, when it
     *  is still in the chat list. A deleted chat, or a chat list that cannot
     *  be read, opens a new chat as usual. A damaged chat still opens, so
     *  the chat screen can show what happened to it. */
    private fun lastUsedChat(preferences: Preferences): StartupDestination.LastUsedChat? {
        if (!preferences.getOpenLastUsedChatAtLaunch()) return null
        val chatId = preferences.getLastUsedChatId().takeIf { it.isNotBlank() } ?: return null
        val list = ChatPreferences.getChatPreferences().getChatListResult(this, includeFirstMessage = false)
        if (!ChatStorageHealth.isAuthoritative(list.state)) return null
        val row = list.chats.firstOrNull { ChatPreferences.storedChatId(it) == chatId } ?: return null
        return StartupDestination.LastUsedChat(chatId, row["name"].orEmpty())
    }

    private fun route(destination: StartupDestination) {
        splashScreen.setKeepOnScreenCondition { false }
        when (destination) {
            StartupDestination.LockedStorage -> startActivity(
                Intent(this, ChatStorageLockedActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
            StartupDestination.Welcome -> startActivity(
                Intent(this, WelcomeActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
            StartupDestination.RestoreRecovery -> startActivity(
                Intent(this, MemoryBackupRestoreActivity::class.java)
                    .setAction(Intent.ACTION_VIEW)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
            is StartupDestination.BlankChat, is StartupDestination.LastUsedChat -> {
                val chatIntent = when (destination) {
                    is StartupDestination.BlankChat -> ChatActivity.rootIntent(
                        this,
                        destination.pending.id,
                        destination.pending.name,
                        pendingConversation = true
                    )
                    is StartupDestination.LastUsedChat ->
                        ChatActivity.rootIntent(this, destination.chatId, destination.chatName)
                    else -> return
                }.putExtra(ChatActivity.EXTRA_OPENED_AT_LAUNCH, true)
                if (isTaskRoot) {
                    // This gate is the only screen in the task, so finishing it
                    // already leaves the chat alone in it. Clearing the task as
                    // well only replays a full app-launch transition.
                    chatIntent.removeFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    chatIntent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                }
                startActivity(chatIntent)
            }
        }
        finish()
        if (destination is StartupDestination.BlankChat || destination is StartupDestination.LastUsedChat) {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}
