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

package org.teslasoft.assistant.preferences

import android.content.Context
import android.content.SharedPreferences
import org.teslasoft.assistant.preferences.chatnavigation.ChatListIndex
import org.teslasoft.assistant.preferences.includes.SummarizerProjectionContract
import org.teslasoft.assistant.ui.chat.ChatNameStyle
import org.teslasoft.assistant.util.Hash
import androidx.core.content.edit
import org.teslasoft.assistant.preferences.tts.AppTtsVoicePreferences
import java.util.Locale

class Preferences internal constructor(
    private var preferences: SharedPreferences,
    private var gp: SharedPreferences,
    private var chatId: String,
    private var defaultPreferences: SharedPreferences? = preferences,
    private val ttsVoicePreferences: AppTtsVoicePreferences = AppTtsVoicePreferences(gp),
    private val diagnosticContext: Context? = null
) {
    companion object {
        fun getPreferences(context: Context, xchatId: String) : Preferences {
            val globalPreferences =
                context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            return Preferences(
                SecurePrefs.get(context, "settings.$xchatId"),
                globalPreferences,
                xchatId,
                if (globalPreferences.contains("always_speak_mode") &&
                    globalPreferences.contains("audio")) {
                    null
                } else {
                    // The legacy default profile is the migration source for
                    // settings that moved from per-chat to the global store
                    // (Always Speak Responses, and the speech-to-text engine).
                    // Keep it available until every such value has migrated.
                    SecurePrefs.get(context, "settings.")
                },
                AppTtsVoicePreferences.getPreferences(context),
                context.applicationContext
            )
        }

        /**
         * Per-log retention bounds for the three user-configurable diagnostic
         * logs (Memory Diagnostics, Whisper Performance, Memory Usage). The
         * owner set these ceilings (July 23 2026): a log keeps entries until it
         * exceeds the entry-count cap OR the age cap, whichever comes first
         * (the existing [Logger.trimByEntries] behaviour). The Error and Voice
         * logs are deliberately NOT configurable and keep their own constants
         * in Logger. Floors are 1 (a value of 0 would erase the log on the next
         * write). Defaults match the diagnostics' pre-split behaviour (the old
         * shared Performance Log's 2000-entry default exceeded the cap).
         * The entry ceiling was lowered to 50 (owner ruling, July 31 2026):
         * a hundreds/thousands-deep diagnostic log is unnecessary, so every
         * configurable log — the three diagnostics plus the Provider Failure
         * Log — keeps at most 50 entries.
         */
        const val LOG_MAX_ENTRIES_LIMIT = 50
        /** Number of Past Messages to Send, as specified (M.4 item 1). */
        const val MEMORY_CONTEXT_HELPER_DEFAULT_PAST_EXCHANGES = 4
        const val LOG_MAX_DAYS_LIMIT = 30
        const val LOG_DEFAULT_MAX_ENTRIES = 50
        const val LOG_DEFAULT_MAX_DAYS = 7
        /** Per-chat key prefix of a Summarizer run's saved mark (SummarizerRunRecords). */
        const val RUN_SAVED_PREFIX = "summarizer_run_saved_"
        /** System Logs' own default "Maximum Logs Saved" (owner spec). */
        const val SYSTEM_LOG_DEFAULT_MAX_ENTRIES = 10
        const val CONDENSED_KIND_SUMMARY = "summary"
        const val CONDENSED_KIND_COMPACTION = "compaction"
        private val COMPACTION_STATE_KEYS = listOf(
            "summarizer_summary",
            "summarizer_folded",
            "summarizer_over_length",
            "summarizer_episode",
            "manual_compaction_boundary",
            "condensed_conversation_kind",
            "compaction_regeneration_lock_boundary",
            "compaction_stale",
            "compaction_versions"
        )

        private const val LAST_SUCCESS_ENDPOINT_ID = "last_success_endpoint_id"
        private const val LAST_SUCCESS_MODEL = "last_success_model"
        private const val LAST_SUCCESS_ROUTING = "last_success_routing"
        private const val LAST_SUCCESS_PERSONA_ID = "last_success_persona_id"
        private const val LAST_SUCCESS_ROUTING_OVERRIDE = "last_success_routing_override"
        private const val LAST_CHAT_ARCHIVE_ENABLED = "last_chat_archive_enabled"

        /** Clamp a max-entries value to [1, LOG_MAX_ENTRIES_LIMIT]. Pure, unit-tested. */
        fun coerceLogMaxEntries(value: Int): Int = value.coerceIn(1, LOG_MAX_ENTRIES_LIMIT)

        /** Clamp a max-days value to [1, LOG_MAX_DAYS_LIMIT]. Pure, unit-tested. */
        fun coerceLogMaxDays(value: Int): Int = value.coerceIn(1, LOG_MAX_DAYS_LIMIT)

        /** The Image Generation Log's retention clamp
         *  (image-generation-rebuild-plan.md §13): identical ceilings to the
         *  error-log fields, but the floor is ZERO because zero means
         *  unlimited — only for these two fields. Pure, unit-tested. */
        fun coerceImageGenRetention(value: Int, cap: Int): Int = value.coerceIn(0, cap)
    }

    /**
     * Sets the shared preferences file for the given chat ID in the context provided.
     *
     * @param chatId The chat ID for which the settings are to be set.
     * @param context The context in which the shared preferences will be accessed.
     */
    fun setPreferences(chatId: String, context: Context) {
        this.chatId = chatId
        this.preferences = SecurePrefs.get(context, "settings.$chatId")
    }

    /**
     * Retrieves a global String value from the shared preferences.
     *
     * @param param The key of the value to retrieve.
     * @param default The default value to return if the key is not found.
     * @return The value associated with the specified key or the default value if the key is not found.
     */
    private fun getGlobalString(param: String?, default: String?) : String {
        return gp.getString(param, default).toString()
    }

    /**
     * Puts a global String value in the shared preferences.
     *
     * @param param The key with which the value is to be associated.
     * @param value The value to be stored.
     */
    private fun putGlobalString(param: String, value: String, default: String = "") {
        val oldValue = getGlobalString(param, default)

        if (oldValue != value) {
            gp.edit {
                putString(param, value)
            }
        }
    }

    /**
     * Get global boolean
     *
     * @param param The key of the value to retrieve.
     * @param default The default value to return if the key is not found.
     * */
    private fun getGlobalBoolean(param: String?, default: Boolean) : Boolean {
        return gp.getBoolean(param, default)
    }

    /**
     * Set global boolean
     *
     * @param param The key with which the value is to be associated.
     * @param value The value to be stored.
     * */
    private fun putGlobalBoolean(param: String, value: Boolean, default: Boolean = false) {
        val oldValue = getGlobalBoolean(param, default)

        if (oldValue != value) {
            gp.edit {
                putBoolean(param, value)
            }
        }
    }

    /**
     * Get global int
     *
     * @param param The key of the value to retrieve.
     * @param default The default value to return if the key is not found.
     * */
    private fun getGlobalInt(param: String?, default: Int) : Int {
        return gp.getInt(param, default)
    }

    /**
     * Set global int
     *
     * @param param The key with which the value is to be associated.
     * @param value The value to be stored.
     * */
    private fun putGlobalInt(param: String, value: Int, default: Int = 0) {
        val oldValue = getGlobalInt(param, default)

        if (oldValue != value) {
            gp.edit {
                putInt(param, value)
            }
        }
    }

    /**
     * Retrieves a String value from the shared preferences.
     *
     * @param param The key of the value to retrieve.
     * @param default The default value to return if the key is not found.
     * @return The value associated with the specified key or the default value if the key is not found.
     */
    private fun getString(param: String?, default: String?) : String {
        return preferences.getString(param, default).toString()
    }

    /**
     * Puts a String value in the shared preferences.
     *
     * @param param The key with which the value is to be associated.
     * @param value The value to be stored.
     */
    private fun putString(param: String, value: String, default: String = "") {
        val oldValue = getString(param, default)

        if (oldValue != value) {
            preferences.edit { putString(param, value) }
        }
    }

    /**
     * Retrieves a Boolean value from the shared preferences.
     *
     * @param param The key of the value to retrieve.
     * @param default The default value to return if the key is not found.
     * @return The value associated with the specified key or the default value if the key is not found.
     */
    private fun getBoolean(param: String?, default: Boolean) : Boolean {
        return preferences.getBoolean(param, default)
    }

    /**
     * Puts a Boolean value in the shared preferences.
     *
     * @param param The key with which the value is to be associated.
     * @param value The value to be stored.
     */
    private fun putBoolean(param: String, value: Boolean, default: Boolean = false) {
        val oldValue = getBoolean(param, default)

        if (oldValue != value) {
            preferences.edit { putBoolean(param, value) }
        }
    }

    /**
     * Whether to play an audible alert when a response fails (e.g. the model is
     * overloaded or the connection drops), so the user knows a reply isn't coming.
     *
     * @return whether the error sound is enabled
     * */
    fun getErrorSound() : Boolean {
        return getGlobalBoolean("error_sound", true)
    }

    /**
     * Enable or disable the audible alert played when a response fails.
     *
     * @param state whether the error sound is enabled
     * */
    fun setErrorSound(state: Boolean) {
        putGlobalBoolean("error_sound", state, true)
    }

    /**
     * Whether to play a short, pleasant ascending tone once the user's speech has
     * been transcribed, so they know dictation finished (and a reply is on the
     * way) without watching the screen. The counterpart to [getErrorSound]: same
     * alarm-stream routing so it stays audible on silent, opposite cadence (rising
     * instead of falling). Off by default — it's an opt-in convenience.
     *
     * @return whether the transcription-complete tone is enabled
     * */
    fun getTranscriptionDoneSound() : Boolean {
        return getGlobalBoolean("transcription_done_sound", false)
    }

    /**
     * Enable or disable the tone played once speech has been transcribed.
     *
     * @param state whether the transcription-complete tone is enabled
     * */
    fun setTranscriptionDoneSound(state: Boolean) {
        putGlobalBoolean("transcription_done_sound", state, false)
    }

    /**
     * Retrieves the model name from the shared preferences.
     *
     * @return The model name or "gpt-4o" if not found. GPT4-o is now much more capable than gpt 3.5 and 15x cheaper.
     */
    fun getModel() : String {
        var model = getString("model", "gpt-4o")

        // Migrate from legacy dated model
        if (model == "gpt-4-1106-preview") model = "gpt-4-turbo-preview"
        return model
    }

    /**
     * Sets the model name in the shared preferences.
     *
     * @param model The model name to be stored.
     */
    fun setModel(model: String) {
        // Migrate from legacy dated model
        if (model == "gpt-4-1106-preview") {
            putString("model", "gpt-4-turbo-preview")
        } else {
            putString("model", model)
        }
        chatListSettingChanged()
    }

    /**
     * Retrieves the max tokens value from the shared preferences.
     *
     * @return The maximum token value or 1500 if not found.
     */
    fun getMaxTokens() : Int {
        return getString("max_tokens", "1500").toInt()
    }

    /**
     * Sets the max tokens value in the shared preferences.
     *
     * @param tokens The maximum token value to be stored.
     */
    fun setMaxTokens(tokens: Int) {
        putString("max_tokens", tokens.toString())
    }

    /** Whether the user permanently dismissed the destructive Condense hint. */
    fun getNeverShowCondenseHint(): Boolean {
        return getGlobalBoolean("never_show_condense_hint", false)
    }

    fun setNeverShowCondenseHint(value: Boolean) {
        putGlobalBoolean("never_show_condense_hint", value)
    }

    /** Whether the user permanently dismissed the Reduce (image) hint. Kept
     *  separate from the Condense hint on purpose: reducing an image is a
     *  different action from condensing a document, and hiding one must not
     *  silently hide the other. */
    fun getNeverShowReduceHint(): Boolean {
        return getGlobalBoolean("never_show_reduce_hint", false)
    }

    fun setNeverShowReduceHint(value: Boolean) {
        putGlobalBoolean("never_show_reduce_hint", value)
    }

    /**
     * Retrieves the image model name from the shared preferences.
     *
     * @return The imageModel value or "gpt-image-1" if not found.
     */
    fun getImageModel() : String {
        return getString("imageModel", "gpt-image-1")
    }

    /**
     * Sets the image model name in the shared preferences.
     *
     * @param imageModel The resolution value to be stored.
     */
    fun setImageModel(imageModel: String) {
        putString("imageModel", imageModel)
    }

    /**
     * Retrieves the resolution from the shared preferences.
     *
     * @return The resolution value or "1024x1024" if not found.
     */
    fun getResolution() : String {
        return getString("resolution", "1024x1024")
    }

    /**
     * Sets the resolution in the shared preferences.
     *
     * @param resolution The resolution value to be stored.
     */
    fun setResolution(resolution: String) {
        putString("resolution", resolution)
    }

    /**
     * Retrieves the app-wide Always Speak Responses preference.
     *
     * Older releases stored this inside settings.<chatId>. Until the user changes
     * the switch again, fall back to that legacy value so the upgrade preserves
     * their existing choice. Every new write uses the durable global store.
     */
    fun getNotSilence() : Boolean {
        if (!gp.contains("always_speak_mode")) {
            val legacyDefault = try {
                defaultPreferences?.getBoolean("always_speak_mode", false) ?: false
            } catch (_: Exception) {
                false
            }
            gp.edit().putBoolean("always_speak_mode", legacyDefault).commit()
        }
        return getGlobalBoolean("always_speak_mode", false)
    }

    /**
     * Sets the app-wide Always Speak Responses preference.
     *
     * @param mode mode.
     * @param commitImmediately true for a direct user toggle, making the choice
     * durable before returning; false only for non-interactive initialization.
     */
    fun setNotSilence(mode: Boolean, commitImmediately: Boolean = true) {
        if (!gp.contains("always_speak_mode") ||
            getGlobalBoolean("always_speak_mode", false) != mode
        ) {
            val editor = gp.edit().putBoolean("always_speak_mode", mode)
            if (commitImmediately) editor.commit() else editor.apply()
        }
    }

    /**
     * This chat's Always Speak Responses, set from Quick Settings (owner ruling,
     * Oct 9 2026). A chat that has never set it follows the app-wide setting
     * ([getNotSilence]); setting it here never changes that default. Stored as
     * a string tri-state ("" = follow the default), like memory_enabled.
     */
    fun getChatAlwaysSpeak(): Boolean {
        return when (getString("chat_always_speak", "")) {
            "true" -> true
            "false" -> false
            else -> getNotSilence()
        }
    }

    fun setChatAlwaysSpeak(enabled: Boolean) {
        putString("chat_always_speak", if (enabled) "true" else "false")
    }

    /**
     * Migration-only reader for the removed Function Calling feature's
     * stored value (image-generation-rebuild-plan.md §15 removed the
     * feature; §14 seeds Let the AI Create Images from this value once).
     * Nothing writes it any more; the stored key is erased with the other
     * legacy fields after the rebuild is verified.
     */
    fun getLegacyFunctionCallingForMigration() : Boolean {
        return getBoolean("function_calling", false)
    }

    /**
     * Set amoled pitch black mode
     *
     * @param mode amoled pitch black mode
     * */
    fun setAmoledPitchBlack(mode: Boolean) {
        putGlobalBoolean("amoled_pitch_black", mode)
    }

    /**
     * Get amoled pitch black mode
     *
     * @return amoled pitch black mode
     * */
    fun getAmoledPitchBlack() : Boolean {
        // Legacy preference is retained on disk; palettes now own the appearance.
        return false
    }

    /**
     * Retrieves the auto language detection status in the shared preferences.
     *
     * @return uto language detection status to be stored (true for enabled, false otherwise).
     */
    fun getAutoLangDetect() : Boolean {
        return getBoolean("autoLangDetect", false)
    }

    /**
     * Sets the auto language detection status in the shared preferences.
     *
     * @param mode - The auto language detection status to be stored (true for enabled, false otherwise).
     */
    fun setAutoLangDetect(mode: Boolean) {
        putBoolean("autoLangDetect", mode)
    }

    /**
     * Desktop mode - automatically focus message input once chat is opened, press enter to send message, shift+enter to add new line
     *
     * This param is global and applies across all chats and activities in the app
     *
     * @return desktop mode status
     * */
    fun getDesktopMode() : Boolean {
        return getGlobalBoolean("desktopMode", false)
    }

    /**
     * Set desktop mode
     *
     * This param is global and applies across all chats and activities in the app
     *
     * @param mode desktop mode status
     * */
    fun setDesktopMode(mode: Boolean) {
        putGlobalBoolean("desktopMode", mode)
    }

    /**
     * Retrieves the hide model names status from the shared preferences.
     *
     * @return The hide model names status, true if enabled or false otherwise.
     */
    fun getHideModelNames() : Boolean {
        try {
            return getGlobalString("hide_model_names", "true") == "true"
        } catch (_: Exception) {
            val hideModelNames = getGlobalBoolean("hide_model_names", false)
            gp.edit()?.remove("hide_model_names")?.apply()
            putGlobalString("hide_model_names", if (hideModelNames) "true" else "false")
            return hideModelNames
        }
    }

    /**
     * Enable/disable hide model names.
     *
     * @param state mode.
     */
    fun setHideModelNames(state: Boolean) {
        try {
            putGlobalString("hide_model_names", if (state) "true" else "false")
        } catch (_: Exception) {
            gp.edit()?.remove("hide_model_names")?.apply()
            putGlobalString("hide_model_names", if (state) "true" else "false")
        }
    }

    /** Appearance controls for the adaptable chat message shell. */
    fun getStaggeredResponses(): Boolean =
        getGlobalBoolean("chat_staggered_responses", true)

    fun setStaggeredResponses(state: Boolean) {
        putGlobalBoolean("chat_staggered_responses", state, true)
    }

    fun getShowChatProfileImages(): Boolean =
        getGlobalBoolean("chat_show_profile_images", true)

    fun setShowChatProfileImages(state: Boolean) {
        putGlobalBoolean("chat_show_profile_images", state, true)
    }

    fun getShowBookmarkIndicatorInChatList(): Boolean =
        getGlobalBoolean("chat_list_bookmark_indicator", true)

    fun setShowBookmarkIndicatorInChatList(state: Boolean) {
        putGlobalBoolean("chat_list_bookmark_indicator", state, true)
    }

    fun getShowModelNamesInChatList(): Boolean =
        getGlobalBoolean("chat_list_model_names", false)

    fun setShowModelNamesInChatList(state: Boolean) {
        putGlobalBoolean("chat_list_model_names", state, false)
    }

    fun getShowChatStartDateInChatList(): Boolean =
        getGlobalBoolean("chat_list_start_date", false)

    fun setShowChatStartDateInChatList(state: Boolean) {
        putGlobalBoolean("chat_list_start_date", state, false)
    }

    fun getLockFolderLocationInChatList(): Boolean =
        getGlobalBoolean("chat_list_lock_folders", false)

    fun setLockFolderLocationInChatList(state: Boolean) {
        putGlobalBoolean("chat_list_lock_folders", state, false)
    }

    fun getOpenFoldersInSeparateArea(): Boolean =
        getGlobalBoolean("chat_list_separate_folders", false)

    fun setOpenFoldersInSeparateArea(state: Boolean) {
        putGlobalBoolean("chat_list_separate_folders", state, false)
    }

    /** Pinned Chats Act Like Folders; off by default. */
    fun getPinnedChatsActLikeFolders(): Boolean =
        getGlobalBoolean("chat_list_pinned_as_folder", false)

    fun setPinnedChatsActLikeFolders(state: Boolean) {
        putGlobalBoolean("chat_list_pinned_as_folder", state, false)
    }

    /** Per-entry Copy buttons in the log viewer; on by default. */
    fun getShowLogCopyButtons(): Boolean =
        getGlobalBoolean("logs_show_copy_buttons", true)

    fun setShowLogCopyButtons(state: Boolean) {
        putGlobalBoolean("logs_show_copy_buttons", state, true)
    }

    /** Client Opens With Last Used Chat Open; off by default. */
    fun getOpenLastUsedChatAtLaunch(): Boolean =
        getGlobalBoolean("open_last_used_chat_at_launch", false)

    fun setOpenLastUsedChatAtLaunch(state: Boolean) {
        putGlobalBoolean("open_last_used_chat_at_launch", state, false)
    }

    /** Show Chat Memory Scan Status (App Appearance): the Create Outline
     *  screen's Memory Scan Progress line. On by default (owner ruling, Nov 18
     *  2026). */
    fun getShowChatMemoryScanStatus(): Boolean =
        getGlobalBoolean("show_chat_memory_scan_status", true)

    fun setShowChatMemoryScanStatus(state: Boolean) {
        putGlobalBoolean("show_chat_memory_scan_status", state, true)
    }

    fun getDocumentsEnabled(): Boolean = getGlobalBoolean("documents_enabled", false)
    fun documentSettingsGeneration(): Long = gp.getLong("documents_generation", 0L)

    private fun documentSetting(key: String, value: Boolean) = synchronized(gp) {
        if (gp.getBoolean(key, false) != value) {
            gp.edit().putBoolean(key, value).putLong("documents_generation", documentSettingsGeneration() + 1).apply()
        }
    }

    fun setDocumentsEnabled(value: Boolean) = documentSetting("documents_enabled", value)
    fun getAutomaticDocumentCreation() = getGlobalBoolean("documents_auto_create", false)
    fun setAutomaticDocumentCreation(value: Boolean) = documentSetting("documents_auto_create", value)
    fun getAutomaticDocumentEditing() = getGlobalBoolean("documents_auto_edit", false)
    fun setAutomaticDocumentEditing(value: Boolean) = documentSetting("documents_auto_edit", value)

    /** Per-model settings are always enabled; models without saved values
     *  inherit defaults from their API endpoint profile automatically. */
    fun getModelSettingsEnabled(): Boolean = true

    fun setModelSettingsEnabled(state: Boolean) {
        putGlobalBoolean("model_settings_enabled", true, true)
    }

    /** Model Picker Settings: show lightbulb next to extended-thinking models. Default on. */
    fun getThinkingModelIndicatorEnabled(): Boolean =
        getGlobalBoolean("thinking_model_indicator_enabled", true)

    fun setThinkingModelIndicatorEnabled(state: Boolean) {
        putGlobalBoolean("thinking_model_indicator_enabled", state, true)
    }

    /** Model Picker Settings: default value for per-model automatic provider switching. Default off. */
    fun getAutoSwitchProviderDefault(): Boolean =
        getGlobalBoolean("auto_switch_provider_default", false)

    fun setAutoSwitchProviderDefault(state: Boolean) {
        putGlobalBoolean("auto_switch_provider_default", state, false)
    }

    /** Model Picker Settings: pre-selected routing mode when choosing a new provider (Preferred or Only). */
    fun getDefaultProviderRouting(): String {
        val raw = getGlobalString(
            "default_provider_routing",
            org.teslasoft.assistant.preferences.dto.FavoriteModelObject.ROUTING_ONLY
        )
        return if (raw == org.teslasoft.assistant.preferences.dto.FavoriteModelObject.ROUTING_PREFERRED) {
            org.teslasoft.assistant.preferences.dto.FavoriteModelObject.ROUTING_PREFERRED
        } else {
            org.teslasoft.assistant.preferences.dto.FavoriteModelObject.ROUTING_ONLY
        }
    }

    fun setDefaultProviderRouting(mode: String) {
        val valid = if (mode == org.teslasoft.assistant.preferences.dto.FavoriteModelObject.ROUTING_PREFERRED) {
            org.teslasoft.assistant.preferences.dto.FavoriteModelObject.ROUTING_PREFERRED
        } else {
            org.teslasoft.assistant.preferences.dto.FavoriteModelObject.ROUTING_ONLY
        }
        putGlobalString(
            "default_provider_routing",
            valid,
            org.teslasoft.assistant.preferences.dto.FavoriteModelObject.ROUTING_ONLY
        )
    }

    /** This chat's own provider routing, set when the chat uses a provider or
     *  routing that is not the model's saved favorite (a trial, or a model that
     *  is not a favorite). JSON from [ChatModelRouting]; empty = none. */
    fun getChatRoutingOverride(): String = getString("chat_routing_override", "")

    fun setChatRoutingOverride(json: String) {
        putString("chat_routing_override", json)
    }

    /** Per-chat notice shown in the chat header when auto-switch moved away from an unavailable provider. */
    fun getProviderFallbackNotice(): String = getString("chat_provider_fallback_notice", "")

    fun setProviderFallbackNotice(json: String) {
        putString("chat_provider_fallback_notice", json)
    }

    /** Per-chat same-day sticky working provider for Preferred routing (JSON from PreferredStickyProvider). */
    fun getPreferredStickyProvider(): String = getString("chat_preferred_sticky_provider", "")

    fun setPreferredStickyProvider(json: String) {
        putString("chat_preferred_sticky_provider", json)
    }

    /** The routing override of the last chat that got a successful reply, so a
     *  new chat starts with exactly the same provider. Empty = none. */
    fun getLastSuccessfulRoutingOverride(): String =
        getGlobalString(LAST_SUCCESS_ROUTING_OVERRIDE, "")

    /** The saved chat last open on the chat screen; blank when the last one
     *  was a new chat not yet sent. */
    fun getLastUsedChatId(): String = getGlobalString("last_used_chat_id", "")

    fun setLastUsedChatId(chatId: String) {
        putGlobalString("last_used_chat_id", chatId, "")
    }

    fun getShowCompanionImagesInChatList(): Boolean =
        getGlobalBoolean("chat_list_companion_images", false)

    fun setShowCompanionImagesInChatList(state: Boolean) {
        putGlobalBoolean("chat_list_companion_images", state, false)
    }

    /** Chat Behavior > Identity: the name shown beside the user's own chat
     *  messages when no Roleplay Character or Glamour name applies. Blank
     *  means the built-in "User" label. Display-only, never sent to a model. */
    fun getDefaultDisplayedUsername(): String = getGlobalString("chat_default_displayed_username", "")

    fun setDefaultDisplayedUsername(name: String) {
        putGlobalString("chat_default_displayed_username", name, "")
    }

    /** Apply to Previous Chats with No Name. Default off: until turned on,
     *  the Default Displayed Username only reaches messages sent afterward. */
    fun getApplyDefaultUsernameToPreviousChats(): Boolean =
        getGlobalBoolean("chat_default_username_apply_previous", false)

    fun setApplyDefaultUsernameToPreviousChats(state: Boolean) {
        putGlobalBoolean("chat_default_username_apply_previous", state, false)
    }

    /** Chat Behavior > Identity: when both a Roleplay Character and a Glamour
     *  name apply, the Roleplay Character's name wins. Default on. */
    fun getRoleplayNamesReplaceGlamour(): Boolean =
        getGlobalBoolean("chat_roleplay_names_replace_glamour", true)

    fun setRoleplayNamesReplaceGlamour(state: Boolean) {
        putGlobalBoolean("chat_roleplay_names_replace_glamour", state, true)
    }

    fun getShowChatNames(): Boolean = getGlobalBoolean("chat_show_names", true)

    fun setShowChatNames(state: Boolean) {
        putGlobalBoolean("chat_show_names", state, true)
    }

    fun getBoldUserChatName(): Boolean = getGlobalBoolean("chat_bold_user_name", false)

    fun setBoldUserChatName(state: Boolean) {
        putGlobalBoolean("chat_bold_user_name", state)
    }

    fun getBoldAiChatName(): Boolean = getGlobalBoolean("chat_bold_ai_name", false)

    fun setBoldAiChatName(state: Boolean) {
        putGlobalBoolean("chat_bold_ai_name", state)
    }

    fun getShowAiBubble(): Boolean = getGlobalBoolean("chat_show_ai_bubble", true)

    fun setShowAiBubble(state: Boolean) {
        putGlobalBoolean("chat_show_ai_bubble", state, true)
    }

    fun getShowUserBubble(): Boolean = getGlobalBoolean("chat_show_user_bubble", true)

    fun setShowUserBubble(state: Boolean) {
        putGlobalBoolean("chat_show_user_bubble", state, true)
    }

    /**
     * Positive UI for the existing negative preference. Keeping one source of
     * truth preserves every stored value without a destructive key rewrite.
     */
    fun getShowModelNames(): Boolean = !getHideModelNames()

    fun setShowModelNames(state: Boolean) {
        setHideModelNames(!state)
    }

    fun getShowTokenUsage(): Boolean = getGlobalBoolean("chat_show_token_usage", false)

    fun setShowTokenUsage(state: Boolean) {
        putGlobalBoolean("chat_show_token_usage", state)
    }

    /** Show User Tokens (Appearance): the user's own messages show an
     *  estimated token count in Message Details. Off by default. */
    fun getShowUserTokens(): Boolean = getGlobalBoolean("chat_show_user_tokens", false)

    fun setShowUserTokens(state: Boolean) {
        putGlobalBoolean("chat_show_user_tokens", state)
    }

    /** Whether the per-message reasoning-effort glyph is shown on AI replies
     *  (Chat Settings → Thinking Indicator). Default on. Hiding it never
     *  touches the per-message stored level, so turning it back on restores
     *  every glyph exactly. */
    fun getShowThinkingIndicator(): Boolean = getGlobalBoolean("chat_show_thinking_indicator", true)

    /** Show Message Number (Chat Settings): "Message N" in each message's
     *  information pop-up. Off by default (owner ruling, Nov 18 2026). */
    fun getShowMessageNumber(): Boolean = getGlobalBoolean("chat_show_message_number", false)

    fun setShowMessageNumber(state: Boolean) {
        putGlobalBoolean("chat_show_message_number", state, false)
    }

    fun setShowThinkingIndicator(state: Boolean) {
        putGlobalBoolean("chat_show_thinking_indicator", state, true)
    }

    /** Whether the Thinking disclosure (the collapsible reasoning block under
     *  an AI reply) is shown at all, on current and past chats alike (Chat
     *  Settings → Show Thinking). Default on. This gates display only — the
     *  reasoning text itself is still requested and stored exactly as before,
     *  so turning this back on restores it everywhere unchanged. */
    fun getShowThinking(): Boolean = getGlobalBoolean("chat_show_thinking", true)

    fun setShowThinking(state: Boolean) {
        putGlobalBoolean("chat_show_thinking", state, true)
    }

    /** Include Thinking in the individual chat export dialog. Default on;
     *  remembered between exports. */
    fun getChatExportIncludeThinking(): Boolean =
        getGlobalBoolean("chat_export_include_thinking", true)

    fun setChatExportIncludeThinking(state: Boolean) {
        putGlobalBoolean("chat_export_include_thinking", state, true)
    }

    /** Places the per-response read-aloud control beside the assistant name.
     * Default on. Off preserves the original action-row placement. */
    fun getTopPositionedAudioControl(): Boolean =
        getGlobalBoolean("chat_top_positioned_audio_control", true)

    fun setTopPositionedAudioControl(state: Boolean) {
        putGlobalBoolean("chat_top_positioned_audio_control", state, true)
    }

    /** Chat Behaviors: whether messages may be newly hidden from the AI.
     *  Off by default. Turning it off never changes messages already hidden. */
    fun getUseMemoryTypeImageHints(): Boolean = getGlobalBoolean("memory_browser_image_hints", true)

    fun setUseMemoryTypeImageHints(state: Boolean) {
        putGlobalBoolean("memory_browser_image_hints", state, true)
    }

    fun getShowMemoryText(): Boolean = getGlobalBoolean("memory_browser_show_text", true)

    fun setShowMemoryText(state: Boolean) {
        putGlobalBoolean("memory_browser_show_text", state, true)
    }

    /** Chat Behaviors: Automatically Insert Second Asterisk (off by default). */
    fun getAutoInsertSecondAsterisk(): Boolean =
        getGlobalBoolean("chat_auto_insert_second_asterisk", false)

    fun setAutoInsertSecondAsterisk(state: Boolean) {
        putGlobalBoolean("chat_auto_insert_second_asterisk", state, false)
    }

    fun getAllowMessageVisibility(): Boolean =
        getGlobalBoolean("chat_allow_message_visibility", false)

    fun setAllowMessageVisibility(state: Boolean) {
        putGlobalBoolean("chat_allow_message_visibility", state, false)
    }

    /** Chat Behaviors: Bookmark Titles and Notes (off by default). Turning it
     *  off only stops asking for them; existing titles and notes are kept. */
    fun getShareToday(): Boolean = getGlobalBoolean("share_today", true)

    fun setShareToday(enabled: Boolean) = putGlobalBoolean("share_today", enabled, true)

    fun getBookmarkDetails(): Boolean =
        getGlobalBoolean("chat_bookmark_details", false)

    fun setBookmarkDetails(state: Boolean) {
        putGlobalBoolean("chat_bookmark_details", state, false)
    }

    /** Renamed presentation of Desktop Mode; the stored key and behavior stay intact. */
    fun getHardwareKeyboardShortcuts(): Boolean = getDesktopMode()

    fun setHardwareKeyboardShortcuts(state: Boolean) {
        setDesktopMode(state)
    }

    /** Scroll to Top / Bottom arrows in the chat's side margin. */
    fun getShowChatScrollNavigation(): Boolean =
        getGlobalBoolean("chat_scroll_navigation", true)

    fun setShowChatScrollNavigation(state: Boolean) {
        putGlobalBoolean("chat_scroll_navigation", state, true)
    }

    /** True: the arrows sit in the left margin; false (default): the right. */
    fun getChatScrollNavigationOnLeft(): Boolean =
        getGlobalBoolean("chat_scroll_navigation_left", false)

    fun setChatScrollNavigationOnLeft(state: Boolean) {
        putGlobalBoolean("chat_scroll_navigation_left", state, false)
    }

    fun getHighlightFullSizeAttachments(): Boolean =
        getGlobalBoolean("chat_highlight_full_size_attachments", false)

    fun setHighlightFullSizeAttachments(state: Boolean) {
        putGlobalBoolean("chat_highlight_full_size_attachments", state, false)
    }

    fun getUserChatNameFont(): String = getGlobalString("chat_user_name_font", "roboto")

    fun setUserChatNameFont(fontId: String) {
        putGlobalString("chat_user_name_font", fontId, "roboto")
    }

    fun getUserChatNameSizeSp(): Int = getGlobalInt("chat_user_name_size_sp", ChatNameStyle.DEFAULT_SIZE_SP)

    fun setUserChatNameSizeSp(sizeSp: Int) {
        putGlobalInt("chat_user_name_size_sp", sizeSp, ChatNameStyle.DEFAULT_SIZE_SP)
    }

    fun getAiChatNameFont(): String = getGlobalString("chat_ai_name_font", "roboto")

    fun setAiChatNameFont(fontId: String) {
        putGlobalString("chat_ai_name_font", fontId, "roboto")
    }

    fun getAiChatNameSizeSp(): Int = getGlobalInt("chat_ai_name_size_sp", ChatNameStyle.DEFAULT_SIZE_SP)

    fun setAiChatNameSizeSp(sizeSp: Int) {
        putGlobalInt("chat_ai_name_size_sp", sizeSp, ChatNameStyle.DEFAULT_SIZE_SP)
    }

    /** Default name styles (Name Style screen): italic joins the existing bold
     *  settings so Normal / Bold / Italic / Bold Italic are both flags. */
    fun getItalicUserChatName(): Boolean = getGlobalBoolean("chat_italic_user_name", false)

    fun setItalicUserChatName(state: Boolean) {
        putGlobalBoolean("chat_italic_user_name", state)
    }

    fun getItalicAiChatName(): Boolean = getGlobalBoolean("chat_italic_ai_name", false)

    fun setItalicAiChatName(state: Boolean) {
        putGlobalBoolean("chat_italic_ai_name", state)
    }

    /**
     * Retrieves the custom host URL for API requests.
     *
     * @return The custom host URL as a string. If no custom host URL is set, it returns the default value "https://api.openai.com".
     */
    @Deprecated("Use ApiEndpointPreferences instead")
    fun getCustomHost() : String {
        return getGlobalString("custom_host", "https://api.openai.com/v1/")
    }

    /**
     * Sets the custom host URL for API requests.
     *
     * @param host The custom host URL to be set.
     */
    @Deprecated("Use ApiEndpointPreferences instead")
    fun setCustomHost(host: String) {
        putGlobalString("custom_host", host)
    }

    /**
     * Get debug mode
     * */
    fun getDebugMode() : Boolean {
        return getGlobalBoolean("debug_mode", false)
    }

    /**
     * Set debug mode
     * */
    fun setDebugMode(state: Boolean) {
        putGlobalBoolean("debug_mode", state)
    }

    /**
     * Retrieves system message. System messages allow you to make ChatGPT more reliable.
     *
     * @return System message.
     */
    fun getSystemMessage() : String {
        return getGlobalString("system_message", "")
    }

    /**
     * Sets system message. System messages allow you to make ChatGPT more reliable.
     *
     * @param message The system message.
     */
    fun setSystemMessage(message: String) {
        putGlobalString("system_message", message)
    }

    /**
     * Retrieves the end separator from the shared preferences.
     *
     * @return The end separator value or an empty String if not found.
     */
    fun getEndSeparator() : String {
        return getString("end", "")
    }

    /**
     * Sets the end separator in the shared preferences.
     *
     * @param separator The end separator value to be stored.
     */
    fun setEndSeparator(separator: String) {
        putString("end", separator)
    }

    /**
     * Retrieves the prefix from the shared preferences.
     *
     * @return The prefix value or an empty String if not found.
     */
    fun getPrefix() : String {
        return getString("prefix", "")
    }

    /**
     * Sets the prefix in the shared preferences.
     *
     * @param prefix The prefix value to be stored.
     */
    fun setPrefix(prefix: String) {
        putString("prefix", prefix)
    }

    /**
     * Retrieves the speech-to-text engine.
     *
     * This is a single app-wide choice — one microphone engine for the whole
     * app, the way a keyboard is chosen once for the device — so it lives in
     * the global store, not per chat.
     *
     * Recognized values:
     *  - "google"        — Android on-device dictation (default)
     *  - "whisper"       — API Voice Service (user-configured API speech-to-text)
     *  - "whisper-local" — on-device whisper.cpp (user must download a model)
     *
     * Older releases stored this inside settings.<chatId> and seeded each new
     * chat from the default profile. Until the global value exists, fall back
     * once to that legacy default so the upgrade preserves the user's existing
     * choice; every new write uses the durable global store.
     *
     * @return The speech-to-text engine or "google" if not found.
     */
    fun getAudioModel() : String {
        if (!gp.contains("audio")) {
            val legacyDefault = try {
                defaultPreferences?.getString("audio", null)
            } catch (_: Exception) {
                null
            }
            gp.edit().putString("audio", legacyDefault ?: "google").commit()
        }
        return getGlobalString("audio", "google")
    }

    /**
     * Sets the app-wide speech-to-text engine. The choice applies in every
     * conversation and on the assistant screen, and survives restarts.
     *
     * @param model The speech-to-text engine value to be stored.
     */
    fun setAudioModel(model: String) {
        putGlobalString("audio", model)
    }

    /**
     * Engine the runtime should actually use. Identical to [getAudioModel]
     * now that on-device Whisper is wired up; kept as a separate function
     * so the dispatch sites in ChatActivity / AssistantFragment route
     * through one well-named accessor. The fallback for the
     * "whisper-local selected but no model installed" case lives in the
     * dispatchers themselves, not here, because choosing the fallback
     * surfaces UI (a snackbar).
     */
    fun getEffectiveAudioModel() : String = getAudioModel()

    /**
     * Active on-device Whisper model name (e.g. "base.en"). Empty string when
     * no model has been picked yet. Independent of which models are installed
     * on disk — see LocalWhisperStorage for that.
     *
     * Stored globally rather than per-chat: the downloaded model file is a
     * device-level resource, so it makes more sense for the "active model"
     * choice to follow the device than each conversation.
     */
    fun getActiveLocalWhisperModel() : String {
        return getGlobalString("audio_local_model", "")
    }

    fun setActiveLocalWhisperModel(name: String) {
        putGlobalString("audio_local_model", name)
    }

    /**
     * Retrieves the prompt from the shared preferences.
     *
     * @return The prompt value or an empty String if not found.
     */
    fun getPrompt() : String {
        return getString("prompt", "")
    }

    /**
     * Sets the prompt in the shared preferences.
     *
     * @param prompt The prompt value to be stored.
     */
    fun setPrompt(prompt: String) {
        putString("prompt", prompt)
    }


    /**
     * Sets the assistant name in the shared preferences.
     *
     * @param name The assistant name value to be stored.
     */
    fun setAssistantName(name: String) {
        putString("assistant_name", name)
    }

    /**
     * Retrieves the assistant name from the shared preferences.
     *
     * @return The assistant name value or "Assistant" if not found.
     */
    fun getAssistantName() : String {
        return getString("assistant_name", "Assistant")
    }

    /**
     * Sets the avatar type in the shared preferences.
     *
     * @param type The avatar value (file/builtin/url) to be stored.
     */
    fun setAvatarType(type: String) {
        putString("avatar_type", type)
    }

    /**
     * Retrieves the avatar type from the shared preferences.
     *
     * @return The avatar type value or "Assistant" if not found.
     */
    fun getAvatarType() : String {
        return getString("avatar_type", "builtin")
    }

    fun getAvatarTypeByChatId(chatId: String, context: Context) : String {
        val sharedPreferences = SecurePrefs.get(context, "settings.$chatId")
        return sharedPreferences.getString("avatar_type", "builtin").toString()
    }

    /**
     * Sets the avatar Id in the shared preferences.
     *
     * @param id The avatar Id value to be stored.
     */
    fun setAvatarId(id: String) {
        putString("avatar_id", id)
    }

    /**
     * Retrieves the avatar Id from the shared preferences.
     *
     * @return The avatar Id value or "speakgpt" if not found.
     */
    fun getAvatarId() : String {
        return getString("avatar_id", "gpt")
    }

    fun getAvatarIdByChatId(chatId: String, context: Context) : String {
        val sharedPreferences = SecurePrefs.get(context, "settings.$chatId")
        return sharedPreferences.getString("avatar_id", "gpt").toString()
    }

    /**
     * Retrieves the language from the shared preferences.
     *
     * @return The language value or an english if not found.
     */
    fun getLanguage() : String {
        return getGlobalString("lang", "en")
    }

    /**
     * Sets the language in the shared preferences.
     *
     * @param lang The language value to be stored.
     */
    fun setLanguage(lang: String) {
        putGlobalString("lang", lang)
    }

    /**
     * The language used for Google speech-to-text dictation, kept separate
     * from the spoken-voice language. When the user has not chosen one, it
     * falls back to the device's primary language if that language is one the
     * picker supports, otherwise English. The stored value persists across
     * dictation-engine changes.
     */
    fun getDictationLanguage(): String {
        val stored = getGlobalString("dictation_lang", "")
        if (stored.isNotEmpty()) return stored
        val device = Locale.getDefault().language
        return if (supportedDictationLanguages.contains(device)) device else "en"
    }

    fun setDictationLanguage(lang: String) {
        putGlobalString("dictation_lang", lang)
    }

    // Language codes the Select Language picker offers; used to decide whether
    // the device's primary language is a usable default for Google dictation.
    private val supportedDictationLanguages = setOf(
        "en", "fr", "de", "it", "ja", "ko", "zh_CN", "zh_TW", "es", "uk", "ru", "pl", "tr"
    )

    // Voice identity is app-wide even when this Preferences instance belongs to a chat.
    fun getVoice(): String = ttsVoicePreferences.getVoice()
    fun setVoice(model: String) = ttsVoicePreferences.setVoice(model)
    fun getTtsEngine(): String = ttsVoicePreferences.getTtsEngine()
    fun setTtsEngine(engine: String) = ttsVoicePreferences.setTtsEngine(engine)
    fun getOpenAIVoice(): String = ttsVoicePreferences.getOpenAIVoice()
    fun setOpenAIVoice(voice: String) = ttsVoicePreferences.setOpenAIVoice(voice)
    fun getOpenAITtsModel(): String = ttsVoicePreferences.getOpenAITtsModel()
    fun setOpenAITtsModel(model: String) = ttsVoicePreferences.setOpenAITtsModel(model)
    fun getSelectedTtsVoice() = ttsVoicePreferences.getSelectedTtsVoice()
    fun saveSelectedTtsVoice(selection: org.teslasoft.assistant.preferences.tts.TtsVoiceSelection): Boolean =
        ttsVoicePreferences.saveSelectedTtsVoice(selection)
    fun isTtsVoicePermanentlyUnavailable(selection: org.teslasoft.assistant.preferences.tts.TtsVoiceSelection): Boolean =
        ttsVoicePreferences.isTtsVoicePermanentlyUnavailable(selection)
    fun markTtsVoicePermanentlyUnavailable(selection: org.teslasoft.assistant.preferences.tts.TtsVoiceSelection) =
        ttsVoicePreferences.markTtsVoicePermanentlyUnavailable(selection)

    /** Voice dialogs always open the app-wide selector. */
    fun ttsPreferenceScope(): String = ""

    fun getVoiceBrowserFilters(providerId: String): String =
        getGlobalString("voice_browser_filters_$providerId", "")

    fun setVoiceBrowserFilters(providerId: String, encoded: String) {
        putGlobalString("voice_browser_filters_$providerId", encoded, "")
    }

    /**
     * Set temperature. Min value 0, max 2
     *
     * @param temperature temperature
     * */
    fun setTemperature(temperature: Float) {
        putString("temperature", temperature.toString())
    }

    /**
     * Set frequency penalty. Min value -2, max 2
     *
     * @param frequencyPenalty frequency penalty
     * */
    fun setFrequencyPenalty(frequencyPenalty: Float) {
        putString("frequency_penalty", frequencyPenalty.toString())
    }

    /**
     * Get frequency penalty. Min value -2, max 2
     *
     * @return frequency penalty
     * */
    fun getFrequencyPenalty() : Float {
        return samplingValue("frequency_penalty", 0f)
    }

    /**
     * Set presence penalty. Min value -2, max 2
     *
     * @param presencePenalty presence penalty
     * */
    fun setPresencePenalty(presencePenalty: Float) {
        putString("presence_penalty", presencePenalty.toString())
    }

    /**
     * Get presence penalty. Min value -2, max 2
     *
     * @return presence penalty
     * */
    fun getPresencePenalty() : Float {
        return samplingValue("presence_penalty", 0f)
    }

    /**
     * Get temperature. Min value 0, max 2
     *
     * @return temperature
     * */
    fun getTemperature() : Float = samplingValue("temperature", 0.7f)

    private fun samplingValue(key: String, fallback: Float): Float {
        preferences.getString(key, null)?.toFloatOrNull()?.let { return it }
        val context = diagnosticContext ?: return fallback
        if (chatId.isBlank()) return fallback
        return ApiEndpointPreferences.getApiEndpointPreferences(context)
            .samplingDefault(getApiEndpointId(), key) ?: fallback
    }

    /** A missing field follows the endpoint until the user overrides it. */
    internal fun applyModelSampling(
        values: org.teslasoft.assistant.preferences.dto.FavoriteModelObject?, streaming: Boolean?
    ) {
        preferences.edit {
            if (streaming == null) remove("streaming") else putBoolean("streaming", streaming)
            fun field(key: String, value: Float?) {
                if (value == null) remove(key) else putString(key, value.toString())
            }
            field("temperature", values?.temperature)
            field("topP", values?.topP)
            field("frequency_penalty", values?.frequencyPenalty)
            field("presence_penalty", values?.presencePenalty)
        }
    }

    /**
     * Whether replies for this settings file use the streaming Chat Completions
     * path. An explicit chat value wins. A selected model may instead
     * inherit its endpoint's streaming preset.
     */
    fun setStreaming(streaming: Boolean) {
        // Persist even the ON value so every newly-created chat has an
        // explicit value and can never fall back to a later global change.
        preferences.edit { putBoolean("streaming", streaming) }
    }

    fun getStreaming(): Boolean {
        if (!preferences.contains("streaming") && chatId.isNotBlank() && diagnosticContext != null) {
            ApiEndpointPreferences.getApiEndpointPreferences(diagnosticContext)
                .streamingDefault(getApiEndpointId())?.let { return it }
        }
        return getBoolean("streaming", true)
    }

    /**
     * Set top P. Min value 0 max 1
     *
     * @param topP top P
     * */
    fun setTopP(topP: Float) {
        putString("topP", topP.toString())
    }

    /**
     * Get top P. Min value 0 max 1
     *
     * @return top P
     * */
    fun getTopP() : Float {
        return samplingValue("topP", 1f)
    }

    /**
     * Set seed
     *
     * @param seed seed
     * */
    fun setSeed(seed: String) {
        putString("seed", seed)
    }

    /**
     * Get seed
     *
     * @return seed
     * */
    fun getSeed() : String {
        return getString("seed", "")
    }

    /**
     * This conversation's own reasoning-effort override (chat-redesign-plan.md
     * §7.5/§7.9), as a ReasoningEffort serialized value.
     *
     * Tri-state by design:
     *  - empty string  → the conversation has NO override yet; it inherits the
     *    favorite's saved default (and Auto beneath that).
     *  - any value, INCLUDING "auto" → the conversation owns and persists its
     *    own choice. "auto" is a real persisted decision ("send no explicit
     *    effort"), not an alias for inherit and not an alias for a middle level.
     *
     * The override is never cleared automatically: if the conversation switches
     * to a non-reasoning model the control is hidden, but this value is
     * preserved so switching back does not erase the user's last choice.
     *
     * @return the serialized override, or "" when the conversation inherits.
     */
    fun getReasoningEffortOverride() : String {
        return getString("reasoning_effort", "")
    }

    /**
     * Persist this conversation's reasoning-effort override. Pass a
     * ReasoningEffort serialized value ("auto" included) to record an explicit
     * per-conversation choice.
     */
    fun setReasoningEffortOverride(effort: String) {
        putString("reasoning_effort", effort)
    }

    /**
     * Automatically send messages after voice input is complete
     *
     * @return auto send
     * */
    fun autoSend() : Boolean {
        return getGlobalBoolean("auto_send", true)
    }

    /**
     * Automatically send messages after voice input is complete
     *
     * @param state auto send
     * */
    fun setAutoSend(state: Boolean) {
        putGlobalBoolean("auto_send", state, true)
    }

    /**
     * Hands-free conversation mode. When enabled, after the assistant finishes
     * speaking the microphone automatically restarts so the conversation can
     * continue without tapping. Works with Google speech recognition and spoken
     * (auto-send) responses.
     *
     * @return hands-free mode status
     * */
    fun getHandsFreeMode() : Boolean {
        return getGlobalBoolean("hands_free_mode", false)
    }

    /**
     * Enable/disable hands-free conversation mode.
     *
     * @param state hands-free mode status
     * */
    fun setHandsFreeMode(state: Boolean) {
        putGlobalBoolean("hands_free_mode", state, false)
    }

    /**
     * Seconds of silence tolerated after you start speaking before your turn is
     * treated as finished. Gives you time to think mid-sentence.
     *
     * @return silence seconds (default 5)
     * */
    fun getHandsFreeSilenceSeconds() : Int {
        return getGlobalString("hands_free_silence_seconds", "5").toIntOrNull() ?: 5
    }

    /**
     * Set the hands-free silence tolerance in seconds.
     * */
    fun setHandsFreeSilenceSeconds(seconds: Int) {
        putGlobalString("hands_free_silence_seconds", seconds.toString(), "5")
    }

    /**
     * Seconds to wait for you to start speaking after the mic opens before the
     * hands-free loop gives up and stops listening.
     *
     * @return no-speech seconds (default 10)
     * */
    fun getHandsFreeNoSpeechSeconds() : Int {
        return getGlobalString("hands_free_no_speech_seconds", "10").toIntOrNull() ?: 10
    }

    /**
     * Set the hands-free no-speech timeout in seconds.
     * */
    fun setHandsFreeNoSpeechSeconds(seconds: Int) {
        putGlobalString("hands_free_no_speech_seconds", seconds.toString(), "10")
    }

    /**
     * Voice-activity-detection method used to decide when a hands-free turn
     * has ended when on-device Whisper is the STT engine. One of the ids in
     * [org.teslasoft.assistant.stt.VadMethods] ("energy", "webrtc", ...).
     * Defaults to Silero: a neural detector that is the most accurate at
     * telling speech from background noise. When its runtime can't load on a
     * device it transparently falls back to Energy, so hands-free always works.
     *
     * @return VAD method id
     * */
    fun getVadMethod() : String {
        return getGlobalString("vad_method", "silero")
    }

    /**
     * Set the hands-free voice-activity-detection method.
     * */
    fun setVadMethod(method: String) {
        putGlobalString("vad_method", method, "silero")
    }

    /**
     * WebRTC VAD aggressiveness (libfvad mode) used when [getVadMethod] is
     * "webrtc". 0 = most sensitive (hears the most speech), 3 = most
     * aggressive (rejects the most noise, may miss quiet/distant speech).
     * Defaults to 1 (medium-high). See
     * [org.teslasoft.assistant.stt.VadMethods].
     *
     * @return fvad mode 0..3 (default 1)
     * */
    fun getVadWebRtcMode() : Int {
        return (getGlobalString("vad_webrtc_mode", "1").toIntOrNull() ?: 1).coerceIn(0, 3)
    }

    /**
     * Set the WebRTC VAD aggressiveness (clamped to 0..3).
     * */
    fun setVadWebRtcMode(mode: Int) {
        putGlobalString("vad_webrtc_mode", mode.coerceIn(0, 3).toString(), "1")
    }

    fun getVadLoggingEnergy() : Boolean {
        return getGlobalBoolean("vad_logging_energy", false)
    }

    fun setVadLoggingEnergy(state: Boolean) {
        putGlobalBoolean("vad_logging_energy", state, false)
    }

    fun getVadLoggingWebrtc() : Boolean {
        return getGlobalBoolean("vad_logging_webrtc", false)
    }

    fun setVadLoggingWebrtc(state: Boolean) {
        putGlobalBoolean("vad_logging_webrtc", state, false)
    }

    fun getVadLoggingSilero() : Boolean {
        return getGlobalBoolean("vad_logging_silero", false)
    }

    fun setVadLoggingSilero(state: Boolean) {
        putGlobalBoolean("vad_logging_silero", state, false)
    }

    // Audio Health is a separate diagnostic from the VAD logging toggles above:
    // it answers "did the microphone deliver usable audio?" (dead/muted mic,
    // clipping, route changes) rather than "was there speech?". Independent
    // toggle so it can be turned on without the per-frame VAD spam.
    fun getAudioHealthLogging() : Boolean {
        return getGlobalBoolean("audio_health_logging", false)
    }

    fun setAudioHealthLogging(state: Boolean) {
        putGlobalBoolean("audio_health_logging", state, false)
    }

    // ---- Advanced VAD tuning (on-device Whisper hands-free only) ----------
    // These exist because the field showed the one-size-fits-all energy gate
    // failing real users: the gate (min 600 RMS) was tuned against a desk fan
    // on one device, but a quiet voice / distant mic never clears it — WebRTC
    // hears the speech and the gate throws it away ("voiced N, gated 0").
    // Defaults preserve the long-standing behaviour; the advanced settings
    // screen explains how to read the diagnostics and adjust.

    /** Energy gate over the WebRTC vote: on (default) rejects steady noise
     *  (fan/AC) the GMM mislabels as voice; off trusts the WebRTC vote alone.
     *  Ignored by the Energy method (energy IS its detector). */
    fun getVadEnergyGateEnabled() : Boolean {
        return getGlobalBoolean("vad_energy_gate", true)
    }

    fun setVadEnergyGateEnabled(state: Boolean) {
        putGlobalBoolean("vad_energy_gate", state, true)
    }

    /** Absolute minimum frame RMS to count as speech (default 600). Lower it
     *  when diagnostics show "speech heard but below the energy gate". */
    fun getVadMinSpeechRms() : Int {
        return (getGlobalString("vad_min_speech_rms", "600").toIntOrNull() ?: 600).coerceIn(50, 5000)
    }

    fun setVadMinSpeechRms(value: Int) {
        putGlobalString("vad_min_speech_rms", value.coerceIn(50, 5000).toString(), "600")
    }

    /** Multiplier over the adaptive noise floor (default 2.5). */
    fun getVadFloorFactor() : Float {
        return (getGlobalString("vad_floor_factor", "2.5").toFloatOrNull() ?: 2.5f).coerceIn(1.0f, 8.0f)
    }

    fun setVadFloorFactor(value: Float) {
        putGlobalString("vad_floor_factor", value.coerceIn(1.0f, 8.0f).toString(), "2.5")
    }

    /** Cap on the adaptive speech threshold so a loud opening frame can't pin
     *  the gate above the user's own voice (default 1400). */
    fun getVadEnergyCeiling() : Int {
        return (getGlobalString("vad_energy_ceiling", "1400").toIntOrNull() ?: 1400).coerceIn(200, 8000)
    }

    fun setVadEnergyCeiling(value: Int) {
        putGlobalString("vad_energy_ceiling", value.coerceIn(200, 8000).toString(), "1400")
    }

    /** Milliseconds of detected speech required before a turn counts as
     *  started (default 0 = first speech frame starts the turn). Raising it
     *  stops a door slam / cough from starting a turn. */
    fun getVadMinSpeechMs() : Int {
        return (getGlobalString("vad_min_speech_ms", "0").toIntOrNull() ?: 0).coerceIn(0, 2000)
    }

    fun setVadMinSpeechMs(value: Int) {
        putGlobalString("vad_min_speech_ms", value.coerceIn(0, 2000).toString(), "0")
    }

    /** Hysteresis (two-level gate): once speech starts, the gate drops to
     *  [getVadHysteresisExitPercent] of itself so the quieter words of the
     *  same sentence keep counting as speech. Default on — built for rooms
     *  whose loudness keeps changing. */
    fun getVadHysteresisEnabled() : Boolean {
        return getGlobalBoolean("vad_hysteresis", true)
    }

    fun setVadHysteresisEnabled(state: Boolean) {
        putGlobalBoolean("vad_hysteresis", state, true)
    }

    /** Exit level of the hysteresis gate, as a percentage of the entry gate
     *  (default 50). Lower = harder to be cut off mid-sentence, but steady
     *  noise can keep a turn alive longer once one has started. */
    fun getVadHysteresisExitPercent() : Int {
        return (getGlobalString("vad_hysteresis_exit", "50").toIntOrNull() ?: 50).coerceIn(20, 95)
    }

    fun setVadHysteresisExitPercent(value: Int) {
        putGlobalString("vad_hysteresis_exit", value.coerceIn(20, 95).toString(), "50")
    }

    /** Speech-hold (hangover): after speech, dips up to this long still count
     *  as speech (default 0 = off). Effectively adds to the pause time before
     *  a turn ends. */
    fun getVadHangoverMs() : Int {
        return (getGlobalString("vad_hangover_ms", "0").toIntOrNull() ?: 0).coerceIn(0, 2000)
    }

    fun setVadHangoverMs(value: Int) {
        putGlobalString("vad_hangover_ms", value.coerceIn(0, 2000).toString(), "0")
    }

    /** Silero-only: speech probability (percent) required to call a moment
     *  speech (default 50). The energy-gate settings don't apply to the
     *  neural detector. */
    fun getVadSileroThreshold() : Int {
        return (getGlobalString("vad_silero_threshold", "50").toIntOrNull() ?: 50).coerceIn(5, 95)
    }

    fun setVadSileroThreshold(value: Int) {
        putGlobalString("vad_silero_threshold", value.coerceIn(5, 95).toString(), "50")
    }

    // ---- Advanced on-device Whisper decoding -------------------------------
    // Mapped 1:1 onto whisper.cpp's whisper_full_params; defaults match what
    // the JNI layer always hardcoded, so leaving these alone changes nothing.

    /** "beam" (default, better punctuation/structure) or "greedy" (faster). */
    fun getWhisperDecoder() : String {
        return getGlobalString("whisper_decoder", "beam")
    }

    fun setWhisperDecoder(value: String) {
        putGlobalString("whisper_decoder", if (value == "greedy") "greedy" else "beam", "beam")
    }

    fun getWhisperBeamSize() : Int {
        return (getGlobalString("whisper_beam_size", "5").toIntOrNull() ?: 5).coerceIn(1, 8)
    }

    fun setWhisperBeamSize(value: Int) {
        putGlobalString("whisper_beam_size", value.coerceIn(1, 8).toString(), "5")
    }

    /** Sampling temperature; 0 = deterministic (whisper.cpp default). */
    fun getWhisperTemperature() : Float {
        return (getGlobalString("whisper_temperature", "0").toFloatOrNull() ?: 0f).coerceIn(0f, 1f)
    }

    fun setWhisperTemperature(value: Float) {
        putGlobalString("whisper_temperature", value.coerceIn(0f, 1f).toString(), "0")
    }

    fun getWhisperSuppressBlank() : Boolean {
        return getGlobalBoolean("whisper_suppress_blank", true)
    }

    fun setWhisperSuppressBlank(state: Boolean) {
        putGlobalBoolean("whisper_suppress_blank", state, true)
    }

    fun getWhisperSingleSegment() : Boolean {
        return getGlobalBoolean("whisper_single_segment", false)
    }

    fun setWhisperSingleSegment(state: Boolean) {
        putGlobalBoolean("whisper_single_segment", state, false)
    }

    /** Guide on-device Whisper to emit normal sentence punctuation and keep
     *  that guidance active across long multi-minute recordings (default on). */
    fun getWhisperPunctuationGuidance() : Boolean {
        return getGlobalBoolean("whisper_punctuation_guidance", true)
    }

    fun setWhisperPunctuationGuidance(state: Boolean) {
        putGlobalBoolean("whisper_punctuation_guidance", state, true)
    }

    /** Optional text whispered to the decoder as context/style priming. */
    fun getWhisperInitialPrompt() : String {
        return getGlobalString("whisper_initial_prompt", "")
    }

    fun setWhisperInitialPrompt(value: String) {
        putGlobalString("whisper_initial_prompt", value, "")
    }

    /** false (default) = no_context: each clip decoded fresh. true lets the
     *  decoder condition on text from earlier clips in the same session. */
    fun getWhisperUsePrevContext() : Boolean {
        return getGlobalBoolean("whisper_use_prev_context", false)
    }

    fun setWhisperUsePrevContext(state: Boolean) {
        putGlobalBoolean("whisper_use_prev_context", state, false)
    }

    /** Strip "[Music]"/"(applause)"-style non-speech annotations (default on). */
    fun getWhisperCleanupTranscript() : Boolean {
        return getGlobalBoolean("whisper_cleanup_transcript", true)
    }

    fun setWhisperCleanupTranscript(state: Boolean) {
        putGlobalBoolean("whisper_cleanup_transcript", state, true)
    }

    /** Log the exact decode parameters + timing of every transcription to the
     *  Event log, for tuning sessions. */
    fun getWhisperDebugParams() : Boolean {
        return getGlobalBoolean("whisper_debug_params", false)
    }

    fun setWhisperDebugParams(state: Boolean) {
        putGlobalBoolean("whisper_debug_params", state, false)
    }

    // ---- Device TTS delivery -------------------------------------------------

    /** Speech rate for the device (Google) TTS engine; 1.0 = normal. */
    fun getTtsSpeechRate() : Float {
        return (getGlobalString("tts_speech_rate", "1.0").toFloatOrNull() ?: 1.0f).coerceIn(0.5f, 2.5f)
    }

    fun setTtsSpeechRate(value: Float) {
        putGlobalString("tts_speech_rate", value.coerceIn(0.5f, 2.5f).toString(), "1.0")
    }

    /** Voice pitch for the device (Google) TTS engine; 1.0 = normal. */
    fun getTtsPitch() : Float {
        return (getGlobalString("tts_pitch", "1.0").toFloatOrNull() ?: 1.0f).coerceIn(0.5f, 2.0f)
    }

    fun setTtsPitch(value: Float) {
        putGlobalString("tts_pitch", value.coerceIn(0.5f, 2.0f).toString(), "1.0")
    }

    /**
     * Retrieves the encrypted API key from the shared preferences.
     *
     * @param context The context to access the encrypted shared preferences.
     * @return The decrypted API key or an empty String if not found.
     */
    @Deprecated("Use ApiEndpointPreferences instead")
    fun getApiKey(context: Context) : String {
        return EncryptedPreferences.getEncryptedPreference(context, "api", "api_key")
    }

    /**
     * Sets the encrypted API key in the shared preferences.
     *
     * @param key The API key to be stored in an encrypted form.
     * @param context The context to access the encrypted shared preferences.
     */
    @Deprecated("Use ApiEndpointPreferences instead")
    fun setApiKey(key: String, context: Context) {
        EncryptedPreferences.setEncryptedPreference(context, "api", "api_key", key)
    }

    /**
     * Now users can set API endpoints per chat
     *
     * @return API endpoint ID
     * */
    fun getApiEndpointId() : String {
        return getString("api_endpoint_id", Hash.hash("Default"))
    }

    /**
     * Now users can set API endpoints per chat
     *
     * @param id API endpoint ID
     * */
    fun setApiEndpointId(id: String) {
        putString("api_endpoint_id", id)
    }

    /**
     * Users can set a persona per chat. The persona prompt is merged before the
     * system message when building requests.
     *
     * @return Persona ID, or an empty String when no persona is selected
     * */
    fun getPersonaId() : String {
        return getString("persona_id", "")
    }

    /**
     * Set the active persona for this chat.
     *
     * @param id Persona ID, or an empty String to clear the selection
     * */
    fun setPersonaId(id: String) {
        putString("persona_id", id)
        chatListSettingChanged()
    }

    /**
     * Get the active activation prompt for this chat.
     *
     * @return Activation prompt ID, or an empty String when none is selected
     * */
    fun getActivationPromptId() : String {
        return getString("activation_prompt_id", "")
    }

    /**
     * Set the active activation prompt for this chat. The prompt text itself is
     * stored separately via [setPrompt] so the existing chat-activation flow
     * keeps working; this id only tracks which library entry is selected so the
     * UI can show its label and highlight it.
     *
     * @param id Activation prompt ID, or an empty String to clear the selection
     * */
    fun setActivationPromptId(id: String) {
        putString("activation_prompt_id", id)
    }

    /**
     * The companion from the most recent chat whose assistant response
     * completed successfully. A new chat may inherit only this qualified
     * companion, never a selection from an unopened or unsuccessful chat.
     */
    fun getLastSuccessfulPersonaId() : String {
        return getGlobalString(LAST_SUCCESS_PERSONA_ID, "")
    }

    /**
     * The activation prompt last applied in any chat (global, not per-chat),
     * seeded into new chats independently of the successful-chat snapshot.
     *
     * @return Activation prompt ID, or an empty String when the last selection
     *         was none (or none was ever set).
     * */
    fun getLastUsedActivationPromptId() : String {
        return getGlobalString("last_used_activation_prompt_id", "")
    }

    /**
     * Record the activation prompt just applied so future new chats default to
     * it.
     *
     * @param id Activation prompt ID, or an empty String for none.
     * */
    fun setLastUsedActivationPromptId(id: String) {
        putGlobalString("last_used_activation_prompt_id", id)
    }

    /**
     * One-shot guard (per chat) so a new chat seeds its companion from the last
     * successful chat and its activation prompt from the existing global default
     * exactly once. After that the chat's own selections always win.
     * */
    fun isPersonaActivationSeeded() : Boolean {
        return getBoolean("persona_activation_seeded", false)
    }

    fun setPersonaActivationSeeded(seeded: Boolean) {
        putBoolean("persona_activation_seeded", seeded)
    }

    /**
     * The provider (API endpoint), model, routing, and companion that the LAST
     * conversation to receive a successful reply used. A brand-new chat restores
     * this snapshot once, so a chat that was merely opened or failed can never
     * become the source. Routing defaults to "automatic" (mirrors
     * FavoriteModelObject.ROUTING_AUTOMATIC).
     */
    fun getLastSuccessfulEndpointId() : String {
        return getGlobalString(LAST_SUCCESS_ENDPOINT_ID, "")
    }

    fun getLastSuccessfulModel() : String {
        return getGlobalString(LAST_SUCCESS_MODEL, "")
    }

    fun getLastSuccessfulRouting() : String {
        return getGlobalString(LAST_SUCCESS_ROUTING, "automatic")
    }

    fun setLastSuccessfulConfig(
        endpointId: String,
        model: String,
        routing: String,
        personaId: String,
        routingOverride: String = ""
    ): Boolean {
        if (endpointId.isBlank() || model.isBlank() || personaId.isBlank()) return false
        return gp.edit()
            .putString(LAST_SUCCESS_ENDPOINT_ID, endpointId)
            .putString(LAST_SUCCESS_MODEL, model)
            .putString(LAST_SUCCESS_ROUTING, routing)
            .putString(LAST_SUCCESS_PERSONA_ID, personaId)
            .putString(LAST_SUCCESS_ROUTING_OVERRIDE, routingOverride)
            .commit()
    }

    /**
     * One-shot per chat: a brand-new chat restores its provider/model from the
     * last successful config exactly once. After that the chat's own choice
     * always wins, so re-opening an untouched empty chat never overwrites a
     * selection the user just made in the Summoning Circle.
     */
    fun isProviderSeeded() : Boolean {
        return getBoolean("provider_seeded", false)
    }

    fun setProviderSeeded(seeded: Boolean) {
        putBoolean("provider_seeded", seeded)
    }

    /**
     * A deleted chat can leave its hashed settings file behind. Clear only the
     * model/companion inheritance values for the exact new chat ID so its startup
     * cannot be suppressed by stale one-shot guards. apply() updates process
     * memory before returning and writes to disk in the background.
     */
    fun resetNewChatInheritance() {
        preferences.edit()
            .remove("persona_id")
            .remove("persona_activation_seeded")
            .remove("provider_seeded")
            .apply()
    }

    /**
     * Resolves the three Quick Settings values whose new-chat behavior is not
     * inherited from another conversation. Each resolved value is written to
     * the new chat immediately, including when it equals the global default,
     * so later global changes cannot alter an existing chat. Direct writes
     * also replace stale values left behind when a deleted chat ID is reused.
     */
    fun initializeNewChatQuickSettings() {
        val memoryEnabled = resolveDefaultChatMemoryEnabled()
        val applyModelRules = getAutoApplyModelRules()
        val archiveEnabled = getLastChatArchiveEnabled()

        preferences.edit()
            .putString("memory_enabled", if (memoryEnabled) "true" else "false")
            .putBoolean("apply_model_rules", applyModelRules)
            .putBoolean("memory_excluded", !archiveEnabled)
            .apply()
        chatListSettingChanged()
    }

    /**
     * The lorebooks currently enabled for this chat. This includes the
     * companion's default and linked books plus any temporary chat-level books
     * selected from Quick Settings. Stored comma-separated.
     *
     * Falls back to the legacy single-book "lorebook_id" key from the beta so
     * a chat that had one active book before the multi-select keeps it.
     *
     * @return List of lorebook IDs (possibly empty)
     * */
    fun getActiveLoreBookIds() : ArrayList<String> {
        val joined = getString("active_lorebook_ids", "")
        if (joined.isNotEmpty()) {
            return ArrayList(joined.split(",").map { it.trim() }.filter { it.isNotEmpty() })
        }
        val legacy = getString("lorebook_id", "")
        return if (legacy != "") arrayListOf(legacy) else arrayListOf()
    }

    /**
     * Set the lorebooks enabled for this chat.
     *
     * @param ids Lorebook IDs; an empty list means none of the displayed books
     * are enabled
     * */
    fun setActiveLoreBookIds(ids: List<String>) {
        putString("active_lorebook_ids", ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(","))
        // The legacy key must not resurrect an old selection once the
        // multi-select has been written (including writing an empty list).
        putString("lorebook_id", "")
    }

    /** One-shot guard for initializing a new chat's lorebook selection. After
     * initialization the chat's own Quick Settings selection always wins. */
    fun isLoreBooksSeeded() : Boolean {
        return getBoolean("lorebooks_seeded", false)
    }

    fun setLoreBooksSeeded(seeded: Boolean) {
        putBoolean("lorebooks_seeded", seeded)
    }

    /** Companion whose linked-book selection was last reconciled. An empty
     * value means the new all-linked-books-on default has not been initialized. */
    fun getLoreBookSelectionPersonaId(): String =
        getString("lorebook_selection_persona_id", "")

    fun setLoreBookSelectionPersonaId(personaId: String) {
        putString("lorebook_selection_persona_id", personaId)
    }

    /** Displayed ids known at the last reconciliation. Newly linked or added
     * books can default on without re-enabling one deliberately turned off. */
    fun getLoreBookSelectionKnownIds(): ArrayList<String> =
        ArrayList(getString("lorebook_selection_known_ids", "")
            .split(",").map { it.trim() }.filter { it.isNotEmpty() })

    fun setLoreBookSelectionKnownIds(ids: List<String>) {
        putString(
            "lorebook_selection_known_ids",
            ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(",")
        )
    }

    /** Optional specialty lorebooks added only to this chat. They do not alter
     * the selected companion or its permanently linked lorebooks. */
    fun getChatExtraLoreBookIds(): ArrayList<String> =
        ArrayList(getString("chat_extra_lorebook_ids", "")
            .split(",").map { it.trim() }.filter { it.isNotEmpty() })

    fun setChatExtraLoreBookIds(ids: List<String>) {
        putString(
            "chat_extra_lorebook_ids",
            ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(",")
        )
    }

    /**
     * Memory kill switch (companion memory system): with memory OFF for a
     * chat, nothing from the memory store is injected (enforcer phase).
     * INJECTION ONLY — since Step 1.1 of the external-memory counterplan
     * (§4(f), storage/injection independence) this switch no longer affects
     * transcript capture or review eligibility; "Archive this chat" (the
     * exclusion pref) is the only capture consent. Rows excluded under the
     * old coupling keep their stored state.
     * Per-chat value; a chat that has never set it follows the global default.
     * Stored as a string tri-state ("" = follow global) so the auto-naming
     * copy block can move an unset value without pinning it.
     *
     * QUICK SETTINGS IS AUTHORITATIVE (owner ruling, July 10 2026): an
     * explicit per-chat value always wins, even over the global Memory
     * engine picker — a chat switched ON injects memory regardless of the
     * engine tier, a chat switched OFF never does. Only an UNSET chat
     * follows the globals, and its default is derived from the engine
     * picker (memory injects by default when the engine includes
     * associative search) combined with the Memory settings default toggle.
     * */
    fun getChatMemoryEnabled() : Boolean {
        return when (getString("memory_enabled", "")) {
            "true" -> true
            "false" -> false
            else -> resolveDefaultChatMemoryEnabled()
        }
    }

    private fun resolveDefaultChatMemoryEnabled(): Boolean =
        getMemoryEngine() in setOf("associative", "both") && getDefaultMemoryEnabled()

    fun getChatMemoryEnabledRaw() : String {
        return getString("memory_enabled", "")
    }

    fun setChatMemoryEnabledRaw(value: String) {
        putString("memory_enabled", value)
    }

    fun setChatMemoryEnabled(enabled: Boolean) {
        putString("memory_enabled", if (enabled) "true" else "false")
    }

    /** Global default for the memory kill switch (Settings → Memory). */
    fun getDefaultMemoryEnabled() : Boolean {
        return getGlobalBoolean("default_memory_enabled", true)
    }

    fun setDefaultMemoryEnabled(enabled: Boolean) {
        putGlobalBoolean("default_memory_enabled", enabled, true)
    }

    /**
     * The persistent "Use Importance Ratings" master toggle (canonical recovery
     * plan §7.1). On by default: while Off, importance controls are hidden,
     * retrieval ignores every importance value, and new memories store the
     * neutral 0 — but stored values are never erased, so turning it back On
     * restores them. Enforcement lands in later phases; Phase 1 only persists
     * the setting.
     */
    fun getUseImportanceRatings() : Boolean {
        return getGlobalBoolean("use_importance_ratings", true)
    }

    fun setUseImportanceRatings(enabled: Boolean) {
        putGlobalBoolean("use_importance_ratings", enabled, true)
    }

    /** Memory Context Helper Settings: the helper is off until the user turns
     *  it on (conversation_recall_plan.md G38). */
    fun getMemoryContextHelperEnabled(): Boolean =
        getGlobalBoolean("memory_context_helper_enabled", false)

    fun setMemoryContextHelperEnabled(enabled: Boolean) {
        org.teslasoft.assistant.conversation.recall.RecallContinuity.shared.clear()
        putGlobalBoolean("memory_context_helper_enabled", enabled, false)
    }

    /** The helper method; "code_based" is the only one built (Stage 2). */
    fun getMemoryContextHelperMethod(): String =
        getGlobalString("memory_context_helper_method", "code_based")

    fun setMemoryContextHelperMethod(method: String) {
        org.teslasoft.assistant.conversation.recall.RecallContinuity.shared.clear()
        putGlobalString("memory_context_helper_method", method, "code_based")
    }

    /** Number of Past Messages to Send (conversation_recall_plan.md M.4 item
     *  1): how many recent exchanges the API helper receives. Default 4; any
     *  whole number from 0 up. */
    fun getMemoryContextHelperPastExchanges(): Int =
        getGlobalString("memory_context_helper_past_exchanges", "").toIntOrNull()
            ?.takeIf { it >= 0 } ?: MEMORY_CONTEXT_HELPER_DEFAULT_PAST_EXCHANGES

    fun setMemoryContextHelperPastExchanges(value: Int) {
        putGlobalString("memory_context_helper_past_exchanges", value.coerceAtLeast(0).toString())
    }

    /* Memory Context Helper Tool API (M.4): the API helper's own endpoint,
     * model, routing and parameters, separate from every other model. Empty
     * = not configured; nothing ever falls back to another job's model. */

    fun getMemoryContextHelperEndpointId(): String =
        getGlobalString("memory_context_helper_endpoint_id", "")

    fun setMemoryContextHelperEndpointId(id: String) {
        putGlobalString("memory_context_helper_endpoint_id", id)
    }

    fun getMemoryContextHelperModel(): String =
        getGlobalString("memory_context_helper_model", "")

    fun setMemoryContextHelperModel(model: String) {
        putGlobalString("memory_context_helper_model", model)
    }

    /** The helper's own provider routing for its selected model. "" = none. */
    fun getMemoryContextHelperRoutingOverride(): String =
        getGlobalString("memory_context_helper_routing_override", "")

    fun setMemoryContextHelperRoutingOverride(json: String) {
        putGlobalString("memory_context_helper_routing_override", json)
    }

    fun getMemoryContextHelperStreaming(): Boolean =
        getGlobalString("memory_context_helper_streaming", "").toBooleanStrictOrNull()
            ?: RecommendedModelParameters.STREAMING

    fun setMemoryContextHelperStreaming(value: Boolean) {
        putGlobalString("memory_context_helper_streaming", value.toString())
    }

    fun getMemoryContextHelperTemperature(): Float =
        getGlobalString("memory_context_helper_temperature", "").toFloatOrNull()
            ?: RecommendedModelParameters.TEMPERATURE

    fun setMemoryContextHelperTemperature(value: Float) {
        putGlobalString("memory_context_helper_temperature", value.toString())
    }

    fun getMemoryContextHelperTopP(): Float =
        getGlobalString("memory_context_helper_top_p", "").toFloatOrNull()
            ?: RecommendedModelParameters.TOP_P

    fun setMemoryContextHelperTopP(value: Float) {
        putGlobalString("memory_context_helper_top_p", value.toString())
    }

    fun getMemoryContextHelperFrequencyPenalty(): Float =
        getGlobalString("memory_context_helper_frequency_penalty", "").toFloatOrNull()
            ?: RecommendedModelParameters.FREQUENCY_PENALTY

    fun setMemoryContextHelperFrequencyPenalty(value: Float) {
        putGlobalString("memory_context_helper_frequency_penalty", value.toString())
    }

    fun getMemoryContextHelperPresencePenalty(): Float =
        getGlobalString("memory_context_helper_presence_penalty", "").toFloatOrNull()
            ?: RecommendedModelParameters.PRESENCE_PENALTY

    fun setMemoryContextHelperPresencePenalty(value: Float) {
        putGlobalString("memory_context_helper_presence_penalty", value.toString())
    }

    /** Lorebook Settings and the RAG Active Memory Settings override; see
     *  LorebookLimits. A stored -1 means the field is empty. */
    fun getLorebookLimitSettings(): org.teslasoft.assistant.preferences.lorebook.LorebookLimits.Settings =
        org.teslasoft.assistant.preferences.lorebook.LorebookLimits.Settings(
            maxEntries = getGlobalInt("lorebook_max_entries",
                org.teslasoft.assistant.preferences.lorebook.LorebookLimits.DEFAULT_MAX_ENTRIES),
            characterLimitEnabled = getGlobalBoolean("lorebook_character_limit_enabled", false),
            maxCharacters = getGlobalInt("lorebook_max_characters", -1).takeIf { it >= 0 },
            memoryOverrideEnabled = getGlobalBoolean("rag_lorebook_entry_limit_enabled", false),
            memoryOverrideEntries = getGlobalInt("rag_lorebook_max_entries", -1).takeIf { it >= 0 },
            activeTurns = getGlobalInt("lorebook_active_turns",
                org.teslasoft.assistant.preferences.lorebook.LorebookLimits.DEFAULT_ACTIVE_TURNS)
        )

    fun setLorebookMaxEntries(value: Int) {
        putGlobalInt("lorebook_max_entries", value,
            org.teslasoft.assistant.preferences.lorebook.LorebookLimits.DEFAULT_MAX_ENTRIES)
    }

    fun setLorebookActiveTurns(value: Int) {
        putGlobalInt("lorebook_active_turns", value,
            org.teslasoft.assistant.preferences.lorebook.LorebookLimits.DEFAULT_ACTIVE_TURNS)
    }

    fun setLorebookCharacterLimitEnabled(enabled: Boolean) {
        putGlobalBoolean("lorebook_character_limit_enabled", enabled, false)
    }

    /** null clears the field. */
    fun setLorebookMaxCharacters(value: Int?) {
        putGlobalInt("lorebook_max_characters", value ?: -1, -1)
    }

    fun setRagLorebookEntryLimitEnabled(enabled: Boolean) {
        putGlobalBoolean("rag_lorebook_entry_limit_enabled", enabled, false)
    }

    /** null clears the field. */
    fun setRagLorebookMaxEntries(value: Int?) {
        putGlobalInt("rag_lorebook_max_entries", value ?: -1, -1)
    }

    /**
     * Display-only preference for the review/archive status line beneath chat
     * rows. It does not enable, disable, or modify any memory processing.
     */
    fun getShowMemoryStatusOnChatList(): Boolean {
        return getGlobalBoolean("show_memory_status_on_chat_list", true)
    }

    fun setShowMemoryStatusOnChatList(enabled: Boolean) {
        putGlobalBoolean("show_memory_status_on_chat_list", enabled, true)
    }

    /**
     * Lore books per-chat switch (Quick Settings). Same tri-state pattern
     * and the same authority rule as [getChatMemoryEnabled]: Quick Settings
     * is God (owner ruling, July 10 2026) — an explicit per-chat value wins
     * over the global Memory engine picker; an unset chat follows the
     * engine-derived default (lore books are on when the engine includes
     * lorebooks). Independent of the memory switch, so any combination —
     * both, either one alone, or neither — works per chat.
     * */
    fun getChatLoreBooksEnabled() : Boolean {
        return when (getString("lorebooks_enabled", "")) {
            "true" -> true
            "false" -> false
            else -> getMemoryEngine() in setOf("lorebooks", "both")
        }
    }

    fun getChatLoreBooksEnabledRaw() : String {
        return getString("lorebooks_enabled", "")
    }

    fun setChatLoreBooksEnabledRaw(value: String) {
        putString("lorebooks_enabled", value)
    }

    fun setChatLoreBooksEnabled(enabled: Boolean) {
        putString("lorebooks_enabled", if (enabled) "true" else "false")
    }

    /**
     * Memory diagnostics logging (Alerts, Errors & Logs). Off by default —
     * when on, the memory system writes what it's doing (transcript capture
     * decisions, librarian/model events, migrations) to the Event log, the
     * same opt-in pattern as the VAD logging toggles. Nothing memory-related
     * logs while this is off.
     */
    fun getMemoryDebugLogging() : Boolean {
        return getGlobalBoolean("memory_debug_logging", false)
    }

    fun setMemoryDebugLogging(enabled: Boolean) {
        putGlobalBoolean("memory_debug_logging", enabled, false)
    }

    /**
     * Whisper performance logging (Alerts, Errors & Logs). Off by default —
     * when on, one line per on-device transcription is written to the
     * Performance Log: how long the audio was, how long the model load took (0
     * when already warm), how long the actual decode ran, plus a compact memory
     * snapshot at that instant. This is the direct diagnostic for "Whisper
     * suddenly takes forever to transcribe": it separates a longer recording
     * from a cold model load from a genuinely slower decode, and correlates the
     * slow turn with the memory pressure at that moment.
     */
    fun getWhisperPerfLogging() : Boolean {
        return getGlobalBoolean("whisper_perf_logging", false)
    }

    fun setWhisperPerfLogging(enabled: Boolean) {
        putGlobalBoolean("whisper_perf_logging", enabled, false)
    }

    /**
     * Memory usage logging (Alerts, Errors & Logs). Off by default — when on, a
     * lightweight app-wide heartbeat writes the process's memory footprint
     * (Java heap, native heap, total PSS, thread count, and the system's
     * available/low-memory state) to the Performance Log every ~60s, plus a
     * line whenever Android asks the app to trim memory. Runs process-wide (not
     * only in a chat) so a leak that grows while the app sits idle is still
     * captured. Left on across a long session, a steadily-climbing PSS or
     * thread count is what a leak looks like.
     */
    fun getMemoryUsageLogging() : Boolean {
        return getGlobalBoolean("memory_usage_logging", false)
    }

    fun setMemoryUsageLogging(enabled: Boolean) {
        putGlobalBoolean("memory_usage_logging", enabled, false)
    }

    /**
     * Text to Speech lifecycle logging (Alerts, Errors & Logs). Off by
     * default — when on, every assistant turn where readback is expected
     * writes its TTS lifecycle (requested / onStart / onDone / onError /
     * skipped, with the turn/utterance id) to its own log, so a reply that
     * completed but was never read aloud can be diagnosed: never reached
     * pronounce(), requested but never started, started then failed, or
     * completed normally (pointing at audio routing/output instead). Written
     * independent of the VAD logging toggles, which govern the separate
     * per-frame voice-pipeline trail.
     */
    fun getTtsLifecycleLogging() : Boolean {
        return getGlobalBoolean("tts_lifecycle_logging", false)
    }

    fun setTtsLifecycleLogging(enabled: Boolean) {
        putGlobalBoolean("tts_lifecycle_logging", enabled, false)
    }

    /**
     * Keyboard Chat Interaction Debugging (Alerts, Errors & Logs). When on,
     * each chat keyboard/composer resize is written to the Error Log with its
     * anchor drift and step-by-step trace. Off by default.
     */
    fun getKeyboardChatInteractionDebugging() : Boolean {
        return getGlobalBoolean("keyboard_chat_interaction_debugging", false)
    }

    fun setKeyboardChatInteractionDebugging(enabled: Boolean) {
        putGlobalBoolean("keyboard_chat_interaction_debugging", enabled, false)
    }

    /** Document editor keyboard/viewport traces in the Error Log; off by default. */
    fun getKeyboardDocumentInteractionDebugging(): Boolean =
        getGlobalBoolean("keyboard_document_interaction_debugging", false)

    fun setKeyboardDocumentInteractionDebugging(enabled: Boolean) {
        putGlobalBoolean("keyboard_document_interaction_debugging", enabled, false)
    }

    /**
     * Log entry ordering for the Logs viewer. On (the default) shows each log
     * newest entry first; off shows oldest first. Remembered app-wide so a
     * person's chosen order carries across every log and across sessions until
     * they flip it again.
     */
    fun getLogsNewestFirst() : Boolean {
        return getGlobalBoolean("logs_newest_first", true)
    }

    fun setLogsNewestFirst(enabled: Boolean) {
        putGlobalBoolean("logs_newest_first", enabled, true)
    }

    /**
     * Per-log retention settings (owner spec, July 23 2026). Each of the three
     * user-configurable diagnostic logs — Memory Diagnostics, Whisper
     * Performance, Memory Usage — carries its own independent "Maximum Logs
     * Saved" (entry count) and "Maximum Days Saved" (age) value, edited on the
     * Alerts, Errors & Logs screen and consumed by [Logger.log]. Reads and
     * writes are clamped through [coerceLogMaxEntries]/[coerceLogMaxDays] so a
     * value out of bounds (e.g. left over from a future edit, or an
     * over-ceiling entry the UI catches) can never reach the trimmer. Values
     * absent on first open fall back to the shared defaults, never overwritten
     * with a default once the user has set one (the getters only read).
     */
    fun getMemoryLogMaxEntries() : Int {
        return coerceLogMaxEntries(getGlobalInt("memory_log_max_entries", LOG_DEFAULT_MAX_ENTRIES))
    }

    fun setMemoryLogMaxEntries(value: Int) {
        putGlobalInt("memory_log_max_entries", coerceLogMaxEntries(value), LOG_DEFAULT_MAX_ENTRIES)
    }

    fun getMemoryLogMaxDays() : Int {
        return coerceLogMaxDays(getGlobalInt("memory_log_max_days", LOG_DEFAULT_MAX_DAYS))
    }

    fun setMemoryLogMaxDays(value: Int) {
        putGlobalInt("memory_log_max_days", coerceLogMaxDays(value), LOG_DEFAULT_MAX_DAYS)
    }

    fun getWhisperPerfLogMaxEntries() : Int {
        return coerceLogMaxEntries(getGlobalInt("whisper_perf_log_max_entries", LOG_DEFAULT_MAX_ENTRIES))
    }

    fun setWhisperPerfLogMaxEntries(value: Int) {
        putGlobalInt("whisper_perf_log_max_entries", coerceLogMaxEntries(value), LOG_DEFAULT_MAX_ENTRIES)
    }

    fun getWhisperPerfLogMaxDays() : Int {
        return coerceLogMaxDays(getGlobalInt("whisper_perf_log_max_days", LOG_DEFAULT_MAX_DAYS))
    }

    fun setWhisperPerfLogMaxDays(value: Int) {
        putGlobalInt("whisper_perf_log_max_days", coerceLogMaxDays(value), LOG_DEFAULT_MAX_DAYS)
    }

    fun getMemoryUsageLogMaxEntries() : Int {
        return coerceLogMaxEntries(getGlobalInt("memory_usage_log_max_entries", LOG_DEFAULT_MAX_ENTRIES))
    }

    fun setMemoryUsageLogMaxEntries(value: Int) {
        putGlobalInt("memory_usage_log_max_entries", coerceLogMaxEntries(value), LOG_DEFAULT_MAX_ENTRIES)
    }

    fun getMemoryUsageLogMaxDays() : Int {
        return coerceLogMaxDays(getGlobalInt("memory_usage_log_max_days", LOG_DEFAULT_MAX_DAYS))
    }

    fun setMemoryUsageLogMaxDays(value: Int) {
        putGlobalInt("memory_usage_log_max_days", coerceLogMaxDays(value), LOG_DEFAULT_MAX_DAYS)
    }

    fun getTtsLifecycleLogMaxEntries() : Int {
        return coerceLogMaxEntries(getGlobalInt("tts_lifecycle_log_max_entries", LOG_DEFAULT_MAX_ENTRIES))
    }

    fun setTtsLifecycleLogMaxEntries(value: Int) {
        putGlobalInt("tts_lifecycle_log_max_entries", coerceLogMaxEntries(value), LOG_DEFAULT_MAX_ENTRIES)
    }

    fun getTtsLifecycleLogMaxDays() : Int {
        return coerceLogMaxDays(getGlobalInt("tts_lifecycle_log_max_days", LOG_DEFAULT_MAX_DAYS))
    }

    fun setTtsLifecycleLogMaxDays(value: Int) {
        putGlobalInt("tts_lifecycle_log_max_days", coerceLogMaxDays(value), LOG_DEFAULT_MAX_DAYS)
    }

    /**
     * System Logs (Alerts, Errors & Logs). Off by default — when on, each
     * process exit reported on the next launch is written to the System Logs
     * channel. The Error Log copy of an app-breaking exit does not depend on
     * this toggle.
     */
    fun getSystemLogging() : Boolean {
        return getGlobalBoolean("system_logging", false)
    }

    fun setSystemLogging(enabled: Boolean) {
        putGlobalBoolean("system_logging", enabled, false)
    }

    // --- Conversation indexing logs (Owner, 2026-11-25) ---------------------
    // Keys and defaults live in IndexingLogSettings, which indexing reads directly.

    fun getIndexingErrorDetails(): Boolean = getGlobalBoolean(
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.ERROR_DETAILS,
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.ERROR_DETAILS_DEFAULT
    )

    fun setIndexingErrorDetails(enabled: Boolean) = putGlobalBoolean(
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.ERROR_DETAILS, enabled,
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.ERROR_DETAILS_DEFAULT
    )

    fun getIndexingActivityLogging(): Boolean = getGlobalBoolean(
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.ACTIVITY,
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.ACTIVITY_DEFAULT
    )

    fun setIndexingActivityLogging(enabled: Boolean) = putGlobalBoolean(
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.ACTIVITY, enabled,
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.ACTIVITY_DEFAULT
    )

    fun getIndexingDetailedDiagnostics(): Boolean = getGlobalBoolean(
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.DETAILED,
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.DETAILED_DEFAULT
    )

    fun setIndexingDetailedDiagnostics(enabled: Boolean) = putGlobalBoolean(
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.DETAILED, enabled,
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.DETAILED_DEFAULT
    )

    fun getIndexingLogMaxEntries(): Int = coerceLogMaxEntries(getGlobalInt(
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.MAX_ENTRIES, LOG_DEFAULT_MAX_ENTRIES
    ))

    fun setIndexingLogMaxEntries(value: Int) = putGlobalInt(
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.MAX_ENTRIES,
        coerceLogMaxEntries(value), LOG_DEFAULT_MAX_ENTRIES
    )

    fun getIndexingLogMaxDays(): Int = coerceLogMaxDays(getGlobalInt(
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.MAX_DAYS, LOG_DEFAULT_MAX_DAYS
    ))

    fun setIndexingLogMaxDays(value: Int) = putGlobalInt(
        org.teslasoft.assistant.conversation.index.IndexingLogSettings.MAX_DAYS,
        coerceLogMaxDays(value), LOG_DEFAULT_MAX_DAYS
    )

    fun getSystemLogMaxEntries() : Int {
        return coerceLogMaxEntries(getGlobalInt("system_log_max_entries", SYSTEM_LOG_DEFAULT_MAX_ENTRIES))
    }

    fun setSystemLogMaxEntries(value: Int) {
        putGlobalInt("system_log_max_entries", coerceLogMaxEntries(value), SYSTEM_LOG_DEFAULT_MAX_ENTRIES)
    }

    fun getSystemLogMaxDays() : Int {
        return coerceLogMaxDays(getGlobalInt("system_log_max_days", LOG_DEFAULT_MAX_DAYS))
    }

    fun setSystemLogMaxDays(value: Int) {
        putGlobalInt("system_log_max_days", coerceLogMaxDays(value), LOG_DEFAULT_MAX_DAYS)
    }

    // Provider Failure Log (owner ruling, July 31 2026): records the raw
    // provider name and server error of failed replies so a consistently bad
    // provider can be spotted. Same configurable retention as the diagnostics.
    fun getProviderFailLogMaxEntries() : Int {
        return coerceLogMaxEntries(getGlobalInt("provider_fail_log_max_entries", LOG_DEFAULT_MAX_ENTRIES))
    }

    fun setProviderFailLogMaxEntries(value: Int) {
        putGlobalInt("provider_fail_log_max_entries", coerceLogMaxEntries(value), LOG_DEFAULT_MAX_ENTRIES)
    }

    fun getProviderFailLogMaxDays() : Int {
        return coerceLogMaxDays(getGlobalInt("provider_fail_log_max_days", LOG_DEFAULT_MAX_DAYS))
    }

    fun setProviderFailLogMaxDays(value: Int) {
        putGlobalInt("provider_fail_log_max_days", coerceLogMaxDays(value), LOG_DEFAULT_MAX_DAYS)
    }

    /** Whether failed replies are recorded to the Provider Failure Log. Off by
     *  default; independent of the always-on in-chat error display. */
    fun getLogChatFailures() : Boolean {
        return getGlobalBoolean("log_chat_failures", false)
    }

    fun setLogChatFailures(state: Boolean) {
        putGlobalBoolean("log_chat_failures", state, false)
    }

    // Response Lifecycle Log: the temporary, opt-in record of how each
    // user-visible AI reply ended (completion status, token usage, request
    // limits, termination). Off by default; same configurable retention as the
    // other diagnostic logs (default 50 entries / 7 days, clamped to the shared
    // ceilings). Each lifecycle block is trimmed as a whole entry.
    fun getResponseLifecycleLogMaxEntries() : Int {
        return coerceLogMaxEntries(getGlobalInt("response_lifecycle_log_max_entries", LOG_DEFAULT_MAX_ENTRIES))
    }

    fun setResponseLifecycleLogMaxEntries(value: Int) {
        putGlobalInt("response_lifecycle_log_max_entries", coerceLogMaxEntries(value), LOG_DEFAULT_MAX_ENTRIES)
    }

    fun getResponseLifecycleLogMaxDays() : Int {
        return coerceLogMaxDays(getGlobalInt("response_lifecycle_log_max_days", LOG_DEFAULT_MAX_DAYS))
    }

    fun setResponseLifecycleLogMaxDays(value: Int) {
        putGlobalInt("response_lifecycle_log_max_days", coerceLogMaxDays(value), LOG_DEFAULT_MAX_DAYS)
    }

    /** Whether each user-visible reply's lifecycle is recorded to the Response
     *  Lifecycle Log. Off by default; a temporary diagnostic that logs both
     *  completed and cut-off streams so they can be compared. */
    fun getResponseLifecycleLogging() : Boolean {
        return getGlobalBoolean("response_lifecycle_logging", false)
    }

    fun setResponseLifecycleLogging(state: Boolean) {
        putGlobalBoolean("response_lifecycle_logging", state, false)
    }

    /**
     * Reversible per-chat Archive pause. New turns continue accumulating in
     * the private transcript queue while paused, but the durable analysis
     * bookmark keeps the chat out of review. Resuming makes every turn after
     * the last successfully archived boundary eligible, including the whole
     * paused span. Distinct from the injection switch above, which controls
     * whether saved memory is used in this chat.
     * */
    fun isChatExcludedFromMemory() : Boolean {
        return getBoolean("memory_excluded", false)
    }

    fun setChatExcludedFromMemory(excluded: Boolean) {
        putBoolean("memory_excluded", excluded)
        chatListSettingChanged()
    }

    /** Keeps this chat's chat-list row in step with a setting the list shows. */
    private fun chatListSettingChanged() {
        val context = diagnosticContext ?: return
        if (chatId.isNotBlank()) ChatListIndex.settingsChanged(context, chatId)
    }

    /** A conversation request was added to this chat's usage log, which can
     *  change the model shown for it in the chat list. */
    fun chatUsageRecorded() {
        val context = diagnosticContext ?: return
        if (chatId.isNotBlank()) ChatListIndex.contentChanged(context, chatId)
    }

    /** User-facing Archive choice. It remains per-chat and also seeds only the
     * next chat's initial Archive value; it is not a separate global toggle. */
    fun setChatArchiveEnabled(enabled: Boolean) {
        preferences.edit().putBoolean("memory_excluded", !enabled).apply()
        putGlobalBoolean(LAST_CHAT_ARCHIVE_ENABLED, enabled, true)
        chatListSettingChanged()
    }

    private fun getLastChatArchiveEnabled(): Boolean =
        getGlobalBoolean(LAST_CHAT_ARCHIVE_ENABLED, true)

    /* ---------------------------------------------------------------------- *
     * Conversation-level memory policy (canonical recovery plan §4.4/§4.5,
     * Phase 1 item 12). This is ordinary conversation metadata, stored in the
     * chat's own settings file — separate from memories and never memory
     * provenance (item 13); it is never copied into a Pending or Active memory.
     *
     * Phase 1 only PERSISTS these. Retrieval and analysis do not yet read them,
     * so defaults resolve to "use the app/batch default" and current behavior
     * is unchanged. Enforcement lands in the retrieval and archiver phases.
     *
     * The access/extraction values are tri-states like [getChatMemoryEnabled]:
     * "" (unset → follow the effective default), "true", or "false". The empty
     * default is what keeps behavior unchanged until a later phase reads them.
     * ---------------------------------------------------------------------- */

    /** "Memories Used in This Conversation" — General pool On/Off (§4.4). */
    fun getChatMemoryGeneralAccessRaw() : String = getString("memory_general_access", "")

    fun setChatMemoryGeneralAccessRaw(value: String) { putString("memory_general_access", value) }

    /** "Memories Used in This Conversation" — current-companion pool On/Off
     *  (§4.4), meaningful only while a valid companion is assigned. */
    fun getChatMemoryCompanionAccessRaw() : String = getString("memory_companion_access", "")

    fun setChatMemoryCompanionAccessRaw(value: String) { putString("memory_companion_access", value) }

    /** "Create From This Conversation" — General Memories extraction (§4.5). */
    fun getChatAnalyzeGeneralRaw() : String = getString("analyze_general", "")

    fun setChatAnalyzeGeneralRaw(value: String) { putString("analyze_general", value) }

    /** "Create From This Conversation" — Companion Memories extraction (§4.5). */
    fun getChatAnalyzeCompanionRaw() : String = getString("analyze_companion", "")

    fun setChatAnalyzeCompanionRaw(value: String) { putString("analyze_companion", value) }

    /** "Create From This Conversation" — Model Rules extraction (§4.5). */
    fun getChatAnalyzeModelRulesRaw() : String = getString("analyze_model_rules", "")

    fun setChatAnalyzeModelRulesRaw(value: String) { putString("analyze_model_rules", value) }

    /** "Do Not Analyze This Conversation" (§4.5): prevents single or batch
     *  analysis until changed. Distinct from the capture-time exclusion above
     *  ([isChatExcludedFromMemory]); stored separately per the plan's list. */
    fun isChatDoNotAnalyze() : Boolean = getBoolean("analysis_do_not", false)

    fun setChatDoNotAnalyze(value: Boolean) { putBoolean("analysis_do_not", value) }

    /** Optional Analysis Note (§4.5): extraction-only guidance for an
     *  exceptional conversation. Sent only to the analyzer, never injected into
     *  chat, never saved as memory or displayed as provenance. Empty = none. */
    fun getChatAnalysisNote() : String = getString("analysis_note", "")

    fun setChatAnalysisNote(value: String) { putString("analysis_note", value) }

    /** Use Default vs Custom for this conversation's analysis policy (§4.5):
     *  "" (or "default") inherits the current app/batch defaults; "custom"
     *  stores this conversation's own selected streams. */
    fun getChatConversationPolicyMode() : String = getString("conversation_policy_mode", "")

    fun setChatConversationPolicyMode(value: String) { putString("conversation_policy_mode", value) }

    /** Preferred processing method for this conversation's analysis where
     *  approved (§8.2.2): "" (unset → ask/app default), "api", "computer", or
     *  "ask". Stored only; the run UI resolves it in a later phase. */
    fun getChatProcessingMethod() : String = getString("analysis_processing_method", "")

    fun setChatProcessingMethod(value: String) { putString("analysis_processing_method", value) }

    /**
     * Memory engine tier (global): "none" = character config + activation
     * prompts only; "lorebooks" = trigger-based lorebook tier (the default);
     * "associative" = associative search retrieval only (requires an
     * embedding model); "both" = lorebooks and associative search together.
     * The former "full" value is migrated to "both" on read.
     */

    /** Conversation recall has its own global limits, independent of saved memories. */
    fun getConversationRecallEnabled(): Boolean = getGlobalBoolean("conversation_recall_enabled", false)
    fun setConversationRecallEnabled(enabled: Boolean) {
        putGlobalBoolean("conversation_recall_enabled", enabled)
        if (!enabled) org.teslasoft.assistant.conversation.recall.RecallContinuity.shared.clear()
    }
    fun getConversationRecallMaximumExchanges(): Int =
        getGlobalString("conversation_recall_maximum_exchanges", "3").toIntOrNull()?.takeIf { it in 1..10 } ?: 3
    fun setConversationRecallMaximumExchanges(value: Int) {
        require(value in 1..10)
        putGlobalString("conversation_recall_maximum_exchanges", value.toString())
    }
    fun getConversationRecallCharacters(): Int =
        getGlobalString("conversation_recall_characters", "6000").toIntOrNull()?.takeIf { it in 1000..32000 } ?: 6000
    fun setConversationRecallCharacters(value: Int) {
        require(value in 1000..32000)
        putGlobalString("conversation_recall_characters", value.toString())
    }

    fun getMemoryEngine() : String {
        val stored = getGlobalString("memory_engine", "lorebooks")
        if (stored == "full") return "both"
        return stored
    }

    fun setMemoryEngine(engine: String) {
        putGlobalString("memory_engine", engine)
        if (engine in setOf("associative", "both", "full")) diagnosticContext?.let { context ->
            if (!org.teslasoft.assistant.conversation.index.ConversationIndexSetting.isOn(context))
                org.teslasoft.assistant.conversation.index.ConversationIndexRuntime.turnOn(context)
        }
    }

    /**
     * Memory Analysis Type (owner ruling, plan_one_page.md): which memory
     * system one Memory Assistant run creates suggestions for. "associative"
     * (default) files saved-memory drafts exactly as before; "lorebook" files
     * keyword-triggered lore book entry suggestions into the Lorebooks Pending
     * area instead. One run only ever creates one kind — there is no "both".
     * Global and sticky, defaulting to associative.
     */
    fun getMemoryAnalysisType() : String {
        val stored = getGlobalString("memory_analysis_type", "associative")
        return if (stored == "lorebook") "lorebook" else "associative"
    }

    fun setMemoryAnalysisType(type: String) {
        putGlobalString("memory_analysis_type", if (type == "lorebook") "lorebook" else "associative")
    }

    /**
     * Archivist model (global, decision D7): an endpoint profile id from
     * ApiEndpointPreferences plus a model name. Phase 4 uses it for the
     * standing-packet compressor; Phase 6's Archivist runs use the same
     * setting. Empty = not configured (the packet falls back to raw records).
     */
    fun getArchivistEndpointId() : String {
        return getGlobalString("archivist_endpoint_id", "")
    }

    fun setArchivistEndpointId(id: String) {
        putGlobalString("archivist_endpoint_id", id)
    }

    fun getArchivistModel() : String {
        return getGlobalString("archivist_model", "")
    }

    fun setArchivistModel(model: String) {
        putGlobalString("archivist_model", model)
    }

    /** Memory Assistant-only provider-routing override. Provider details still
     * live on the selected model favorite; this value chooses which of those
     * saved details the Memory Assistant uses without changing normal chat. */
    fun getArchivistRoutingType(): String {
        val stored = getGlobalString("archivist_routing_type", "automatic")
        return when (stored) {
            "preferred", "only" -> stored
            else -> "automatic"
        }
    }

    fun setArchivistRoutingType(type: String) {
        putGlobalString(
            "archivist_routing_type",
            when (type) {
                "preferred", "only" -> type
                else -> "automatic"
            }
        )
    }

    /* Memory Assistant tuning (owner spec, July 9 2026 —
     * `Memory System/memory_settings_reorg_spec.md`). All global. The cap and
     * minimum importance are ENFORCED IN CODE in the Archivist runner, never
     * only in the extraction prompt. User-facing name: "Memory Assistant"
     * (Archivist stays the internal name only). */

    /** Maximum Suggestions Per Conversation: 0 = off (no cap). */
    fun getArchivistMaxSuggestions(): Int =
        getGlobalString("archivist_max_suggestions", "0").toIntOrNull()?.coerceAtLeast(0) ?: 0

    fun setArchivistMaxSuggestions(value: Int) {
        putGlobalString("archivist_max_suggestions", value.coerceAtLeast(0).toString())
    }

    /** Conversation Amount Per Request. Values are transcript-token targets,
     * not total request sizes; request headroom is applied by the runner. */
    fun getArchivistConversationAmount(): String =
        org.teslasoft.assistant.preferences.memory.archivist.ArchivistRequestBudget
            .normalizeChoice(getGlobalString("archivist_conversation_amount", "auto"))

    fun setArchivistConversationAmount(value: String) {
        putGlobalString(
            "archivist_conversation_amount",
            org.teslasoft.assistant.preferences.memory.archivist.ArchivistRequestBudget
                .normalizeChoice(value)
        )
    }

    /** Custom Conversation Tokens Per Request. Invalid legacy values fall back
     * to the approved suggested value; the UI rejects new values below 1,000. */
    fun getArchivistCustomConversationTokens(): Int {
        val budget = org.teslasoft.assistant.preferences.memory.archivist.ArchivistRequestBudget
        return budget.validateCustomTarget(
            getGlobalString("archivist_custom_conversation_tokens", "8000").toIntOrNull()
        ) ?: budget.CUSTOM_SUGGESTED_TOKENS
    }

    fun setArchivistCustomConversationTokens(value: Int) {
        val budget = org.teslasoft.assistant.preferences.memory.archivist.ArchivistRequestBudget
        val valid = budget.validateCustomTarget(value) ?: budget.CUSTOM_SUGGESTED_TOKENS
        putGlobalString("archivist_custom_conversation_tokens", valid.toString())
    }

    /** Carry forward an explicitly chosen legacy amount; Auto becomes 8,000. */
    fun getMemoryScannerAverageTokens(): Int {
        getGlobalString("memory_scanner_average_tokens", "").toIntOrNull()?.takeIf { it > 0 }?.let { return it }
        val budget = org.teslasoft.assistant.preferences.memory.archivist.ArchivistRequestBudget
        return when (getArchivistConversationAmount()) {
            budget.CHOICE_SMALL -> budget.SMALL_TOKENS
            budget.CHOICE_LARGE -> budget.LARGE_TOKENS
            budget.CHOICE_CUSTOM -> getArchivistCustomConversationTokens()
            else -> budget.STANDARD_TOKENS
        }
    }

    fun getMemoryScannerMaximumTokens(): Int = maxOf(
        getMemoryScannerAverageTokens(),
        getGlobalString("memory_scanner_maximum_tokens", "").toIntOrNull()?.takeIf { it > 0 }
            ?: org.teslasoft.assistant.util.ConversationTokenChunks.DEFAULT_MAXIMUM_TOKENS
    )

    fun setMemoryScannerTokenAmounts(average: Int, maximum: Int) {
        if (average <= 0 || maximum < average) return
        putGlobalString("memory_scanner_average_tokens", average.toString())
        putGlobalString("memory_scanner_maximum_tokens", maximum.toString())
    }

    /** Earlier conversation text repeated before a scanner section, read
     *  again from the chat (Stage 6B.1): about this many tokens on average. */
    fun getMemoryScannerEarlierAverageTokens(): Int =
        getGlobalString("memory_scanner_earlier_average_tokens", "").toIntOrNull()?.takeIf { it > 0 }
            ?: org.teslasoft.assistant.preferences.memory.scan.ScanContext.DEFAULT_EARLIER_AVERAGE_TOKENS

    /** Never more earlier conversation text than this in one request. */
    fun getMemoryScannerEarlierMaximumTokens(): Int = maxOf(
        getMemoryScannerEarlierAverageTokens(),
        getGlobalString("memory_scanner_earlier_maximum_tokens", "").toIntOrNull()?.takeIf { it > 0 }
            ?: org.teslasoft.assistant.preferences.memory.scan.ScanContext.DEFAULT_EARLIER_MAXIMUM_TOKENS
    )

    fun setMemoryScannerEarlierTokenAmounts(average: Int, maximum: Int) {
        if (average <= 0 || maximum < average) return
        putGlobalString("memory_scanner_earlier_average_tokens", average.toString())
        putGlobalString("memory_scanner_earlier_maximum_tokens", maximum.toString())
    }

    /** The Memory Scanner's own provider routing for its selected model (see
     *  getSummarizerRoutingOverride). "" = none. */
    fun getMemoryScannerRoutingOverride(): String =
        getGlobalString("memory_scanner_routing_override", "")

    /** True once the older routing setting was carried over (DedicatedModelRouting). */
    fun getMemoryScannerRoutingMigrated(): Boolean = getGlobalBoolean("memory_scanner_routing_migrated", false)

    fun setMemoryScannerRoutingMigrated() {
        putGlobalBoolean("memory_scanner_routing_migrated", true)
    }

    fun setMemoryScannerRoutingOverride(json: String) {
        putGlobalString("memory_scanner_routing_override", json)
    }

    /* The Memory Scanner's parameters besides Temperature (which keeps its
     * existing setting below), shown on Advanced Memory Settings. */

    fun getMemoryScannerStreaming(): Boolean =
        getGlobalString("memory_scanner_streaming", "").toBooleanStrictOrNull() ?: RecommendedModelParameters.STREAMING

    fun setMemoryScannerStreaming(value: Boolean) {
        putGlobalString("memory_scanner_streaming", value.toString())
    }

    fun getMemoryScannerTopP(): Float =
        getGlobalString("memory_scanner_top_p", "").toFloatOrNull() ?: RecommendedModelParameters.TOP_P

    fun setMemoryScannerTopP(value: Float) {
        putGlobalString("memory_scanner_top_p", value.toString())
    }

    fun getMemoryScannerFrequencyPenalty(): Float =
        getGlobalString("memory_scanner_frequency_penalty", "").toFloatOrNull()
            ?: RecommendedModelParameters.FREQUENCY_PENALTY

    fun setMemoryScannerFrequencyPenalty(value: Float) {
        putGlobalString("memory_scanner_frequency_penalty", value.toString())
    }

    fun getMemoryScannerPresencePenalty(): Float =
        getGlobalString("memory_scanner_presence_penalty", "").toFloatOrNull()
            ?: RecommendedModelParameters.PRESENCE_PENALTY

    fun setMemoryScannerPresencePenalty(value: Float) {
        putGlobalString("memory_scanner_presence_penalty", value.toString())
    }

    /** Analysis temperature, 0.0–2.0. Recommended/default 0.3. */
    fun getArchivistTemperature(): Float =
        getGlobalString("archivist_temperature", "0.3").toFloatOrNull()?.coerceIn(0.0f, 2.0f) ?: 0.3f

    fun setArchivistTemperature(value: Float) {
        putGlobalString("archivist_temperature", value.coerceIn(0.0f, 2.0f).toString())
    }

    /** Minimum Importance a draft must reach to be filed. 0 = No Minimum (the
     *  default): the Memory Assistant suggests whatever it judges worth
     *  suggesting, with no importance floor. 1–5 keep the older numeric floor. */
    fun getArchivistMinImportance(): Int =
        getGlobalString("archivist_min_importance", "0").toIntOrNull()?.coerceIn(0, 5) ?: 0

    fun setArchivistMinImportance(value: Int) {
        putGlobalString("archivist_min_importance", value.coerceIn(0, 5).toString())
    }

    // The former "archivist_card_suggestions" toggle is retired (Phase 2 review):
    // analyzer card-placement suggestions were removed from the response contract,
    // the candidate, the filer, and the UI. The persisted key is left as dormant
    // compatibility baggage until the Phase 10 cleanup — it has no UI, and no
    // runtime reader or writer.

    /** Custom Associative Memory (extraction) prompt; "" = use the built-in
     *  ArchivistPrompt.SYSTEM (that type's Reset action clears back to ""). */
    fun getArchivistCustomPrompt(): String =
        getGlobalString("archivist_custom_prompt", "")

    fun setArchivistCustomPrompt(value: String) {
        putGlobalString("archivist_custom_prompt", value)
    }

    /** Custom Lorebook Memory prompt; "" = use the built-in
     *  ArchivistPrompt.LOREBOOK_SYSTEM (that type's Reset action clears back to
     *  ""). Stored separately from the Associative prompt because the two
     *  analysis types require different output schemas — the Associative prompt
     *  is never used for a Lorebook run. */
    fun getArchivistLorebookPrompt(): String =
        getGlobalString("archivist_lorebook_prompt", "")

    fun setArchivistLorebookPrompt(value: String) {
        putGlobalString("archivist_lorebook_prompt", value)
    }

    /**
     * Per-chat scene selection (Phase 4, D8): the active world, roleplay
     * character and user persona for this chat, as memory-store ids; "" =
     * none. Prefs are the source of truth — the enforcer mirrors them into
     * the store's app_state at generation time. All three are in the
     * auto-naming copy block (they'd silently vanish on rename otherwise).
     */
    fun getChatWorldId() : String {
        return getString("memory_world_id", "")
    }

    fun setChatWorldId(id: String) {
        putString("memory_world_id", id)
    }

    fun getChatRoleplayCharacterId() : String {
        return getString("memory_roleplay_character_id", "")
    }

    fun setChatRoleplayCharacterId(id: String) {
        putString("memory_roleplay_character_id", id)
    }

    fun getChatUserPersonaId() : String {
        return getString("memory_user_persona_id", "")
    }

    fun setChatUserPersonaId(id: String) {
        putString("memory_user_persona_id", id)
    }

    /** This chat's own displayed username (Change Username), or "" when the
     *  chat shows its normal names. Display only: it never changes which
     *  identity's information is sent to the model. */
    fun getChatUsername() : String {
        return getString("chat_username_override", "")
    }

    fun setChatUsername(name: String) {
        putString("chat_username_override", name)
    }

    /**
     * Per-chat Project scope selector (owner_approved_rules §4, Revision 3).
     * Empty = no project. Like the scene selectors it lives in the auto-naming
     * copy block. Selection is a ranking BOOST, never an eligibility gate:
     * project memories retrieve on relevance even with none selected (Stage 3.5).
     */
    fun getChatProjectId() : String {
        return getString("memory_project_id", "")
    }

    fun setChatProjectId(id: String) {
        putString("memory_project_id", id)
    }

    /**
     * Documents the user has attached but not yet sent (the Includes strip
     * above the message box), as the JSON produced by
     * `ChatInclude.listToJson`. Empty = nothing attached.
     *
     * Only PENDING attachments live here. Once a message is sent its
     * attachments move into that message's own record inside the chat history
     * blob, so they are saved atomically with the text they belong to and are
     * carried by a rename with the rest of the history. This key exists purely
     * so an attachment picked before the app was closed is still waiting when
     * it reopens.
     */
    fun getPendingIncludes() : String {
        return getString("pending_includes", "")
    }

    fun setPendingIncludes(json: String, synchronous: Boolean = false): Boolean {
        if (!synchronous) {
            return runCatching {
                putString("pending_includes", json)
                true
            }.getOrDefault(false)
        }

        val key = "pending_includes"
        val hadPrevious = runCatching { preferences.contains(key) }.getOrDefault(false)
        val previous = runCatching { preferences.getString(key, null) }.getOrNull()

        val committed = runCatching {
            val editor = preferences.edit()
            editor.putString(key, json)
            editor.commit()
        }.getOrDefault(false)
        if (committed) return true

        // SharedPreferences updates its process-local map before waiting for
        // the disk write. A false commit result therefore still needs a
        // compensating edit so this process cannot observe the rejected
        // attachment transition. Even if that second disk write also fails,
        // it restores the previous in-memory value before returning.
        runCatching {
            val rollback = preferences.edit()
            if (hadPrevious) rollback.putString(key, previous) else rollback.remove(key)
            rollback.commit()
        }
        return false
    }

    /**
     * Per-chat Campaign selector (owner_approved_rules §3/§12 rev 3, Stage 3.0).
     * Empty = none. Selecting a campaign is the owner-chosen explicit signal
     * that a chat is inside that playthrough: it makes campaign-scoped memories
     * eligible, and it defines the narrator/GM path — the campaign's GM
     * companion being the chat's active companion is what lets companion
     * memories into roleplay. In the auto-naming copy block like the rest.
     */
    fun getChatCampaignId() : String {
        return getString("memory_campaign_id", "")
    }

    fun setChatCampaignId(id: String) {
        putString("memory_campaign_id", id)
    }

    /**
     * Model rules (owner_approved_rules §11, Revision 6). Rules apply
     * automatically to any chat whose endpoint id and exact model id match,
     * ON by default. Preserved legacy strings use their compatibility path.
     * Two toggles gate that, mirroring the "Use memory" pattern:
     *  - a GLOBAL default ("Automatically Apply Model Rules", AI System
     *    Settings) — default on;
     *  - a PER-CHAT override ("Apply Model Rules", Quick Settings) that starts
     *    from the global default and can turn rules off (or on) for one chat.
     * The per-chat value is in the auto-naming copy block like every other
     * per-chat setting. No profiles — the model string on each rule decides
     * what matches (see ModelRuleMatcher / MemoryStore).
     */
    fun getAutoApplyModelRules() : Boolean {
        return getGlobalBoolean("auto_apply_model_rules", true)
    }

    fun setAutoApplyModelRules(state: Boolean) {
        putGlobalBoolean("auto_apply_model_rules", state, true)
    }

    fun getChatApplyModelRules() : Boolean {
        return getBoolean("apply_model_rules", getAutoApplyModelRules())
    }

    fun setChatApplyModelRules(state: Boolean) {
        putBoolean("apply_model_rules", state, getAutoApplyModelRules())
    }

    /**
     * "Allow active companion memories in roleplay" (owner_approved_rules §3,
     * rev 3 — owner-added toggle, global, default OFF). OFF: companion memories
     * do not enter RP/campaign mode beyond the narrator/GM path. ON: the active
     * chat companion's approved active memories may participate in retrieval
     * during RP/campaign mode (normal scope/status/relevance/cooldown rules
     * still apply — participation, never forced injection).
     */
    fun getAllowCompanionMemoriesInRoleplay() : Boolean {
        return getGlobalBoolean("memory_companion_in_roleplay", false)
    }

    fun setAllowCompanionMemoriesInRoleplay(allowed: Boolean) {
        putGlobalBoolean("memory_companion_in_roleplay", allowed)
    }

    /* ------------------------------------------------------------------
     * Image generation (image-generation-rebuild-plan.md §5/§14). Every
     * image-generation setting is app-wide (owner ruling, 2026-07-29),
     * like the Summarizer settings: one configuration for the whole app.
     * ImageGenerationMigration seeds these once from the default settings
     * profile; the legacy per-chat copies (imageModel, resolution,
     * function_calling) stop being read as the rebuild rewires each path,
     * and are removed only after migration tests plus a stable release
     * (§14). The legacy imagine_command copy was removed outright — it had
     * no remaining reader anywhere in the app.
     * ------------------------------------------------------------------ */

    /** Let the AI Create Images: whether the create_image tool is offered
     *  to the conversation model. Independent from `/imagine`. */
    fun getAiCreateImagesEnabled(): Boolean =
        getGlobalBoolean("image_gen_let_ai_create", false)

    fun setAiCreateImagesEnabled(value: Boolean) {
        putGlobalBoolean("image_gen_let_ai_create", value)
    }

    /** Ask Before Creating (default on): the confirmation card shown before
     *  a model-initiated image is generated. */
    fun getAskBeforeAiImages(): Boolean =
        getGlobalBoolean("image_gen_ask_before_creating", true)

    fun setAskBeforeAiImages(value: Boolean) {
        putGlobalBoolean("image_gen_ask_before_creating", value, true)
    }

    /** Image Service endpoint profile id (global). "" = not configured. It
     *  may differ from any conversation endpoint (§3). */
    fun getImageGeneratorEndpointId(): String =
        getGlobalString("image_gen_endpoint_id", "")

    fun setImageGeneratorEndpointId(id: String) {
        putGlobalString("image_gen_endpoint_id", id)
    }

    /** Image Model on that endpoint. "" = not configured. */
    fun getImageGeneratorModel(): String =
        getGlobalString("image_gen_model", "")

    fun setImageGeneratorModel(model: String) {
        val changed = getImageGeneratorModel() != model
        if (changed) rememberImageLegacyDefaults()
        putGlobalString("image_gen_model", model)
        val models = runCatching { org.json.JSONObject(getGlobalString("image_gen_models_by_endpoint", "{}")) }
            .getOrDefault(org.json.JSONObject())
        models.put(getImageGeneratorEndpointId(), model)
        putGlobalString("image_gen_models_by_endpoint", models.toString())
        if (changed) restoreImageLegacyDefaults()
    }

    /** Switches the image connection and restores only that connection's saved model. */
    fun selectImageGeneratorEndpoint(id: String) {
        val oldId = getImageGeneratorEndpointId()
        if (oldId == id) return
        setImageGeneratorModel(getImageGeneratorModel())
        val models = runCatching { org.json.JSONObject(getGlobalString("image_gen_models_by_endpoint", "{}")) }
            .getOrDefault(org.json.JSONObject())
        rememberImageLegacyDefaults()
        setImageGeneratorEndpointId(id)
        putGlobalString("image_gen_model", models.optString(id, ""))
        restoreImageLegacyDefaults()
    }

    private fun rememberImageLegacyDefaults() {
        val root = runCatching { org.json.JSONObject(getGlobalString("image_gen_legacy_defaults", "{}")) }.getOrDefault(org.json.JSONObject())
        val endpoint = root.optJSONObject(getImageGeneratorEndpointId()) ?: org.json.JSONObject()
        endpoint.put(getImageGeneratorModel(), org.json.JSONObject().put("shape", getImageGeneratorShape().storedValue)
            .put("quality", getImageGeneratorQuality().storedValue))
        root.put(getImageGeneratorEndpointId(), endpoint)
        putGlobalString("image_gen_legacy_defaults", root.toString())
    }

    private fun restoreImageLegacyDefaults() {
        val saved = runCatching { org.json.JSONObject(getGlobalString("image_gen_legacy_defaults", "{}")) }.getOrNull()
            ?.optJSONObject(getImageGeneratorEndpointId())?.optJSONObject(getImageGeneratorModel())
        setImageGeneratorShape(org.teslasoft.assistant.imagegen.ImageShape.fromStored(saved?.optString("shape")))
        setImageGeneratorQuality(org.teslasoft.assistant.imagegen.ImageQuality.fromStored(saved?.optString("quality")))
    }

    /** Explicit provider settings are scoped to the endpoint and exact model ID. */
    fun getImageGeneratorParameters(): Map<String, String> {
        val root = runCatching { org.json.JSONObject(getGlobalString("image_gen_parameters", "{}")) }.getOrNull()
            ?: return emptyMap()
        val values = root.optJSONObject(getImageGeneratorEndpointId())?.optJSONObject(getImageGeneratorModel())
            ?: return emptyMap()
        return values.keys().asSequence().associateWith { values.optString(it) }
    }

    fun setImageGeneratorParameters(values: Map<String, String>) {
        val root = runCatching { org.json.JSONObject(getGlobalString("image_gen_parameters", "{}")) }
            .getOrDefault(org.json.JSONObject())
        val endpoint = root.optJSONObject(getImageGeneratorEndpointId()) ?: org.json.JSONObject()
        endpoint.put(getImageGeneratorModel(), org.json.JSONObject(values))
        root.put(getImageGeneratorEndpointId(), endpoint)
        putGlobalString("image_gen_parameters", root.toString())
    }


    /** Default Shape (§5/§11). Unknown stored values read as AUTOMATIC. */
    fun getImageGeneratorShape(): org.teslasoft.assistant.imagegen.ImageShape =
        org.teslasoft.assistant.imagegen.ImageShape.fromStored(
            getGlobalString("image_gen_default_shape", "automatic")
        )

    fun setImageGeneratorShape(shape: org.teslasoft.assistant.imagegen.ImageShape) {
        putGlobalString("image_gen_default_shape", shape.storedValue, "automatic")
    }

    /** Default Quality (§5/§11). Unknown stored values read as AUTOMATIC. */
    fun getImageGeneratorQuality(): org.teslasoft.assistant.imagegen.ImageQuality =
        org.teslasoft.assistant.imagegen.ImageQuality.fromStored(
            getGlobalString("image_gen_default_quality", "automatic")
        )

    fun setImageGeneratorQuality(quality: org.teslasoft.assistant.imagegen.ImageQuality) {
        putGlobalString("image_gen_default_quality", quality.storedValue, "automatic")
    }

    /** App-wide Enable `/imagine` (default on). The only reader of this
     *  feature's on/off state; the old per-chat copy is gone. */
    fun getImagineCommandGlobal(): Boolean =
        getGlobalBoolean("image_gen_imagine_command", true)

    fun setImagineCommandGlobal(value: Boolean) {
        putGlobalBoolean("image_gen_imagine_command", value, true)
    }

    /** Image Gallery spec section 9. Off is the fail-safe default. Turning it
     * on only offers Delete All in a later confirmation; it never deletes by
     * itself. */
    fun getDeleteImagesWithChat(): Boolean =
        getGlobalBoolean("image_gen_delete_images_with_chat", false)

    fun setDeleteImagesWithChat(value: Boolean) {
        putGlobalBoolean("image_gen_delete_images_with_chat", value)
    }

    /** §14 seeding marker: stamped only after every global value above has
     *  been written by ImageGenerationMigration. */
    fun getImageGenerationSeeded(): Boolean =
        getGlobalBoolean("image_gen_settings_seeded", false)

    fun setImageGenerationSeeded() {
        putGlobalBoolean("image_gen_settings_seeded", true)
    }

    /** §13 Image Generation Error Recording: off until the user enables it.
     *  Actionable errors appear in chat either way; this gates only the
     *  Image Generation Errors log entries. */
    fun getImageGenErrorLogging(): Boolean =
        getGlobalBoolean("image_gen_error_logging", false)

    fun setImageGenErrorLogging(value: Boolean) {
        putGlobalBoolean("image_gen_error_logging", value)
    }

    /** §13 Successful Image Tracking: off until the user enables it —
     *  successes are never recorded automatically. */
    fun getSuccessfulImageTracking(): Boolean =
        getGlobalBoolean("image_gen_success_tracking", false)

    fun setSuccessfulImageTracking(value: Boolean) {
        putGlobalBoolean("image_gen_success_tracking", value)
    }

    /** §13 Image Generation Log retention: Maximum Image Information Saved.
     *  Same logic as the error-log retention fields with one difference —
     *  ZERO means unlimited (only here, never on the error logs). */
    fun getImageGenLogMaxEntries(): Int =
        coerceImageGenRetention(
            getGlobalInt("image_gen_log_max_entries", LOG_DEFAULT_MAX_ENTRIES),
            LOG_MAX_ENTRIES_LIMIT
        )

    fun setImageGenLogMaxEntries(value: Int) {
        putGlobalInt(
            "image_gen_log_max_entries",
            coerceImageGenRetention(value, LOG_MAX_ENTRIES_LIMIT),
            LOG_DEFAULT_MAX_ENTRIES
        )
    }

    /** §13 Image Generation Log retention: Maximum Days Saved; zero means
     *  unlimited. */
    fun getImageGenLogMaxDays(): Int =
        coerceImageGenRetention(
            getGlobalInt("image_gen_log_max_days", LOG_DEFAULT_MAX_DAYS),
            LOG_MAX_DAYS_LIMIT
        )

    fun setImageGenLogMaxDays(value: Int) {
        putGlobalInt(
            "image_gen_log_max_days",
            coerceImageGenRetention(value, LOG_MAX_DAYS_LIMIT),
            LOG_DEFAULT_MAX_DAYS
        )
    }

    /* ------------------------------------------------------------------
     * Conversation summarizer (conversation-summary-plan.md §5 +
     * conversation-summary-errors.md). Global settings mirror the Memory
     * Assistant pattern (endpoint profile id + model + tuning values);
     * per-chat state lives in this chat's settings file so it is encrypted
     * like the messages, copied wholesale by a rename, and carried by both
     * backup formats. Deletion clears it via
     * ChatPreferences.clearSummarizerState (decision 9).
     * ------------------------------------------------------------------ */

    /** Summarizer endpoint profile id (global). "" = not configured. */
    fun getSummarizerEndpointId(): String =
        getGlobalString("summarizer_endpoint_id", "")

    fun setSummarizerEndpointId(id: String) {
        putGlobalString("summarizer_endpoint_id", id)
    }

    /** Explicit Summary Model name on that endpoint. "" = not configured. */
    fun getSummarizerModel(): String =
        getGlobalString("summarizer_model", "")

    fun setSummarizerModel(model: String) {
        putGlobalString("summarizer_model", model)
    }

    /** Summarizer-only provider-routing override. Provider details remain on
     * the selected model favorite and ordinary chat routing is untouched. */
    fun getSummarizerRoutingType(): String {
        val stored = getGlobalString("summarizer_routing_type", "automatic")
        return when (stored) {
            "preferred", "only" -> stored
            else -> "automatic"
        }
    }

    fun setSummarizerRoutingType(type: String) {
        putGlobalString(
            "summarizer_routing_type",
            when (type) {
                "preferred", "only" -> type
                else -> "automatic"
            }
        )
    }

    /** The Summarizer's own provider routing for its selected model, used when
     *  that routing is not the one saved on a Summarizer favorite (a model that
     *  is not a favorite, or a provider tried that is not one of its favorite
     *  providers). "" = none. */
    fun getSummarizerRoutingOverride(): String =
        getGlobalString("summarizer_routing_override", "")

    /** True once the older routing setting was carried over (DedicatedModelRouting). */
    fun getSummarizerRoutingMigrated(): Boolean = getGlobalBoolean("summarizer_routing_migrated", false)

    fun setSummarizerRoutingMigrated() {
        putGlobalBoolean("summarizer_routing_migrated", true)
    }

    fun setSummarizerRoutingOverride(json: String) {
        putGlobalString("summarizer_routing_override", json)
    }

    /* The Summarizer's parameters, shown on Summarizer Settings: what every
     * Summarizer request sends. Like Quick Settings, selecting a model loads
     * its own saved settings (or the recommended ones) here while Enable Model
     * Settings is on. Never read from an API profile. */

    fun getSummarizerStreaming(): Boolean =
        getGlobalString("summarizer_streaming", "").toBooleanStrictOrNull() ?: RecommendedModelParameters.STREAMING

    fun setSummarizerStreaming(value: Boolean) {
        putGlobalString("summarizer_streaming", value.toString())
    }

    fun getSummarizerTemperature(): Float =
        getGlobalString("summarizer_temperature", "").toFloatOrNull() ?: RecommendedModelParameters.TEMPERATURE

    fun setSummarizerTemperature(value: Float) {
        putGlobalString("summarizer_temperature", value.toString())
    }

    fun getSummarizerTopP(): Float =
        getGlobalString("summarizer_top_p", "").toFloatOrNull() ?: RecommendedModelParameters.TOP_P

    fun setSummarizerTopP(value: Float) {
        putGlobalString("summarizer_top_p", value.toString())
    }

    fun getSummarizerFrequencyPenalty(): Float =
        getGlobalString("summarizer_frequency_penalty", "").toFloatOrNull()
            ?: RecommendedModelParameters.FREQUENCY_PENALTY

    fun setSummarizerFrequencyPenalty(value: Float) {
        putGlobalString("summarizer_frequency_penalty", value.toString())
    }

    fun getSummarizerPresencePenalty(): Float =
        getGlobalString("summarizer_presence_penalty", "").toFloatOrNull()
            ?: RecommendedModelParameters.PRESENCE_PENALTY

    fun setSummarizerPresencePenalty(value: Float) {
        putGlobalString("summarizer_presence_penalty", value.toString())
    }

    /** Complete Messages default (owner-approved default: 20) — the
     *  recent-window count new chats start with. */
    fun getSummarizerDefaultWindow(): Int =
        getGlobalString("summarizer_default_window", "20").toIntOrNull()?.coerceAtLeast(1) ?: 20

    fun setSummarizerDefaultWindow(value: Int) {
        putGlobalString("summarizer_default_window", value.coerceAtLeast(1).toString())
    }

    /** Compaction Average Token Amount (owner ruling, Nov 2 2026; default
     *  4000): about how many tokens of whole messages one compaction
     *  request sends. */
    fun getCompactionAverageTokens(): Int =
        getGlobalString("compaction_average_tokens", "").toIntOrNull()
            ?: org.teslasoft.assistant.util.summarizer.CompactionBatches.DEFAULT_TOKENS

    fun setCompactionAverageTokens(value: Int) {
        if (value <= getCompactionMaximumTokens()) {
            putGlobalString("compaction_average_tokens", value.toString())
        }
    }

    /** Maximum estimated message tokens per compaction request. A sentence
     *  larger than this is kept whole and sent alone. Legacy averages larger
     *  than the default still get a compatible maximum. */
    fun getCompactionMaximumTokens(): Int = maxOf(
        getCompactionAverageTokens(),
        getGlobalString("compaction_maximum_tokens", "").toIntOrNull()
            ?.takeIf { it > 0 }
            ?: org.teslasoft.assistant.util.ConversationTokenChunks.DEFAULT_MAXIMUM_TOKENS
    )

    fun setCompactionMaximumTokens(value: Int) {
        if (value > 0 && value >= getCompactionAverageTokens()) {
            putGlobalString("compaction_maximum_tokens", value.toString())
        }
    }

    /** Summary Length in words (decision 13; default 300). */
    fun getSummarizerLength(): Int =
        getGlobalString("summarizer_length", "300").toIntOrNull()?.coerceAtLeast(10) ?: 300

    fun setSummarizerLength(value: Int) {
        putGlobalString("summarizer_length", value.coerceAtLeast(10).toString())
    }

    /** Global title-model choice, independent of conversation summarization. Default off. */
    fun getUseSummarizerForTitles(): Boolean =
        getGlobalString("summarizer_for_titles", "false") == "true"

    fun setUseSummarizerForTitles(value: Boolean) {
        putGlobalString("summarizer_for_titles", value.toString())
    }

    /** Whether new chats start with the summarizer on (decision 2 toggle). */
    fun getSummarizerOnForNewChats(): Boolean =
        getGlobalString("summarizer_on_new_chats", "false") == "true"

    fun setSummarizerOnForNewChats(value: Boolean) {
        putGlobalString("summarizer_on_new_chats", value.toString())
    }

    /** Whether the Compaction & Summarizing status shade starts expanded in a
     *  new chat (default on). Collapsing or expanding during a run is
     *  remembered per chat without changing this default. */
    fun getStatusShadeStartsExpanded(): Boolean =
        getGlobalString("status_shade_starts_expanded", "true") == "true"

    fun setStatusShadeStartsExpanded(value: Boolean) {
        putGlobalString("status_shade_starts_expanded", value.toString())
    }

    /** Editing or regenerating a summarized message rewrites its summary
     *  section without asking (owner ruling, Oct 4 2026). Default on. */
    fun getSummarizerAlwaysResummarize(): Boolean =
        getGlobalString("summarizer_always_resummarize", "true") == "true"

    fun setSummarizerAlwaysResummarize(value: Boolean) {
        putGlobalString("summarizer_always_resummarize", value.toString())
    }

    /** This chat's remembered answer to "Resummarize Conversation Section?":
     *  "" = ask, "yes" = always rewrite, "no" = always keep. */
    fun getSummaryResummarizeChoice(): String = getString("summary_resummarize_choice", "")

    fun setSummaryResummarizeChoice(value: String) {
        putString("summary_resummarize_choice", value)
    }

    /** Selected prompt slot, 0–4 (decision 6). */
    fun getSummarizerSelectedSlot(): Int =
        getGlobalString("summarizer_selected_slot", "0").toIntOrNull()?.coerceIn(0, 4) ?: 0

    fun setSummarizerSelectedSlot(slot: Int) {
        putGlobalString("summarizer_selected_slot", slot.coerceIn(0, 4).toString())
    }

    /** A slot's display name; shipped names for slots one and two, "Slot N"
     *  supplied by the caller for the empty slots. "" = never renamed. */
    fun getSummarizerSlotName(slot: Int): String =
        getGlobalString("summarizer_slot_name_$slot", "")

    fun setSummarizerSlotName(slot: Int, name: String) {
        putGlobalString("summarizer_slot_name_$slot", name)
    }

    /** A slot's stored prompt text. "" = never written (slots one and two
     *  then read as their shipped prompts at the call site). */
    fun getSummarizerSlotPrompt(slot: Int): String =
        getGlobalString("summarizer_slot_prompt_$slot", "")

    fun setSummarizerSlotPrompt(slot: Int, prompt: String) {
        putGlobalString("summarizer_slot_prompt_$slot", prompt)
    }

    /** Slot-selection recency (newest first, CSV of slot indexes) — backs the
     *  empty-prompt fallback rule of decision 7. */
    fun getSummarizerSlotRecency(): String =
        getGlobalString("summarizer_slot_recency", "")

    fun setSummarizerSlotRecency(csv: String) {
        putGlobalString("summarizer_slot_recency", csv)
    }

    /** The single Image Summary Prompt (global). "" = never written; the call
     *  site then reads the shipped SummarizerPrompts.IMAGE_SUMMARY default so a
     *  summary can never run on empty instructions. */
    fun getImageSummaryPrompt(): String =
        getGlobalString("image_summary_prompt", "")

    fun setImageSummaryPrompt(prompt: String) {
        putGlobalString("image_summary_prompt", prompt)
    }

    /** One saved Summarizer Prompts collection (JSON prompt variants), keyed
     *  by SummarizerPromptSets.Kind.storageKey. "" = never saved; the older
     *  slot and image prompt settings are then carried over on read. */
    fun getSummarizerPromptSet(kind: String): String =
        getGlobalString("summarizer_prompt_set_$kind", "")

    fun setSummarizerPromptSet(kind: String, json: String) {
        putGlobalString("summarizer_prompt_set_$kind", json)
    }

    /** Per-chat Use Summarizer state: "" = never stamped, else "true"/"false".
     *  Stamped once per chat (see ChatActivity) so flipping the new-chats
     *  default later never silently changes what an existing chat sends. */
    fun getChatUseSummarizerRaw(): String =
        getString("use_summarizer", "")

    fun setChatUseSummarizerRaw(value: String) {
        putString("use_summarizer", value)
    }

    fun getChatUseSummarizer(): Boolean = getChatUseSummarizerRaw() == "true"

    /** This chat's Experimental Mode. Off in every new chat; stays on in a
     *  chat until turned off there. */
    fun getChatExperimentalMode(): Boolean = readExperimentalSetup()?.enabled
        ?: getBoolean("experimental_mode", false)

    fun getExperimentalSetupRaw(): String = getString("experimental_setup", "")

    /** Null means unreadable saved setup, never an automatic replacement. */
    fun readExperimentalSetup(): org.teslasoft.assistant.conversation.setup.ExperimentalSetup? {
        val raw = getExperimentalSetupRaw()
        return if (raw.isBlank()) {
            org.teslasoft.assistant.conversation.setup.ExperimentalSetup.legacy(getBoolean("experimental_mode", false))
        } else runCatching {
            org.teslasoft.assistant.conversation.setup.ExperimentalSetupCodec.decode(raw)
        }.getOrNull()
    }

    /** Commit the confirmed return to regular chat together with its model and routing. */
    fun leaveExperimentalSetup(setup: org.teslasoft.assistant.conversation.setup.ExperimentalSetup): Boolean {
        require(!setup.enabled && setup.models.size >= 2)
        val first = setup.models.first()
        val settings = first.settings()
        val values = linkedMapOf<String, Any>(
            "experimental_setup" to org.teslasoft.assistant.conversation.setup.ExperimentalSetupCodec.encode(setup),
            "experimental_mode" to false, "model" to first.modelId, "api_endpoint_id" to first.endpointId,
            "chat_routing_override" to first.settingsJson, "reasoning_effort" to settings.reasoningEffort
        )
        settings.streaming?.let { values["streaming"] = it }
        settings.temperature?.let { values["temperature"] = it.toString() }
        settings.frequencyPenalty?.let { values["frequency_penalty"] = it.toString() }
        settings.presencePenalty?.let { values["presence_penalty"] = it.toString() }
        settings.topP?.let { values["topP"] = it.toString() }
        val previous = preferences.all.filterKeys { it in values }
        fun write(source: Map<String, *>): Boolean = preferences.edit().apply {
            for (key in values.keys) when (val value = source[key]) {
                is Boolean -> putBoolean(key, value)
                is String -> putString(key, value)
                else -> remove(key)
            }
        }.commit()
        if (!write(values)) {
            write(previous)
            return false
        }
        chatListSettingChanged()
        return true
    }

    fun saveExperimentalSetup(setup: org.teslasoft.assistant.conversation.setup.ExperimentalSetup): Boolean {
        val raw = org.teslasoft.assistant.conversation.setup.ExperimentalSetupCodec.encode(setup)
        val previousRaw = preferences.getString("experimental_setup", null)
        val hadLegacy = preferences.contains("experimental_mode")
        val previousLegacy = getBoolean("experimental_mode", false)
        if (preferences.edit().putString("experimental_setup", raw)
                .putBoolean("experimental_mode", setup.enabled).commit()) return true
        // SharedPreferences updates memory before a failed disk commit; restore both old values.
        preferences.edit().apply {
            if (previousRaw == null) remove("experimental_setup") else putString("experimental_setup", previousRaw)
            if (hadLegacy) putBoolean("experimental_mode", previousLegacy) else remove("experimental_mode")
        }.commit()
        return false
    }

    fun getChatLastMessageOnly(): Boolean = readExperimentalSetup()?.usesLastMessageOnly
        ?: getBoolean("experimental_mode", false)

    fun setChatExperimentalMode(enabled: Boolean) {
        if (getExperimentalSetupRaw().isBlank()) putBoolean("experimental_mode", enabled)
        else readExperimentalSetup()?.let {
            saveExperimentalSetup(it.copy(mode = if (enabled) {
                if (it.mode == org.teslasoft.assistant.conversation.setup.ExperimentalSetup.Mode.PARALLEL) it.mode
                else org.teslasoft.assistant.conversation.setup.ExperimentalSetup.Mode.SINGLE
            } else org.teslasoft.assistant.conversation.setup.ExperimentalSetup.Mode.OFF))
        }
    }

    fun setChatUseSummarizer(enabled: Boolean) {
        putString("use_summarizer", if (enabled) "true" else "false")
    }

    /** Whether regular requests currently use the persisted summary/compacted
     * projection. Turning this off sends the complete canonical transcript but
     * deliberately preserves the summary, bookmark, and compaction marker. */
    fun getUseSummarizedConversationProjection(): Boolean =
        getString("use_summarized_conversation_projection", "true") != "false"

    fun setUseSummarizedConversationProjection(enabled: Boolean) {
        putString("use_summarized_conversation_projection", enabled.toString())
    }

    /** Summary / Compaction review hints (owner ruling, Oct 3 2026): once
     *  hidden, that confirmation is skipped for the rest of this chat. */
    fun getHideUncompactHint(): Boolean = getString("hide_uncompact_hint", "false") == "true"

    fun setHideUncompactHint(hide: Boolean) {
        putString("hide_uncompact_hint", hide.toString())
    }

    fun getHideRecompactHint(): Boolean = getString("hide_recompact_hint", "false") == "true"

    fun setHideRecompactHint(hide: Boolean) {
        putString("hide_recompact_hint", hide.toString())
    }

    fun getHideUnsummarizeHint(): Boolean = getString("hide_unsummarize_hint", "false") == "true"

    fun setHideUnsummarizeHint(hide: Boolean) {
        putString("hide_unsummarize_hint", hide.toString())
    }

    fun getHideResummarizeHint(): Boolean = getString("hide_resummarize_hint", "false") == "true"

    fun setHideResummarizeHint(hide: Boolean) {
        putString("hide_resummarize_hint", hide.toString())
    }

    /** Retained without changing the Boolean storage APIs used by existing callers. */
    var summarizerStorageFailure: Throwable? = null
        private set

    fun reportSummarizerStorageFailure(operation: String, error: Throwable, privateValues: List<String> = emptyList()) {
        summarizerStorageFailure = error
        diagnosticContext?.let {
            Logger.logAsync(it, "crash", "Summarizer storage", "error",
                org.teslasoft.assistant.util.summarizer.SummarizerDiagnostics.localDetail(operation, error, privateValues))
        }
    }

    private fun summarizerStorageCommit(operation: String, privateValues: List<String> = emptyList(), action: () -> Boolean): Boolean = try {
        val saved = action()
        if (!saved) reportSummarizerStorageFailure(operation,
            java.io.IOException("SharedPreferences.commit() returned false"), privateValues)
        saved
    } catch (e: Exception) {
        if (e is kotlinx.coroutines.CancellationException) throw e
        reportSummarizerStorageFailure(operation, e, privateValues)
        false
    }

    /** This chat's usage log (UsageLog JSON). Entries are only ever added, so
     *  usage already spent survives message deletes and regenerations. */
    fun getUsageLog(): String = getString("usage_log", "")

    /** The reply a regeneration removed (RegenerationRecovery JSON), kept
     *  until the regeneration settles so it can be put back. */
    fun getPendingRegeneration(): String = getString("pending_regeneration", "")

    /** Committed synchronously, before the reply is removed from history. */
    fun commitPendingRegeneration(json: String): Boolean = try {
        preferences.edit().putString("pending_regeneration", json).commit()
    } catch (_: Exception) {
        false
    }

    fun clearPendingRegeneration() {
        putString("pending_regeneration", "")
    }

    /** Committed synchronously: a recorded charge must survive a process kill.
     *  A rejected write restores the previous value in the process map. */
    fun commitUsageLog(json: String): Boolean {
        val key = "usage_log"
        val hadPrevious = runCatching { preferences.contains(key) }.getOrDefault(false)
        val previous = runCatching { preferences.getString(key, null) }.getOrNull()
        return try {
            val committed = preferences.edit().putString(key, json).commit()
            if (!committed) {
                runCatching {
                    val rollback = preferences.edit()
                    if (hadPrevious) rollback.putString(key, previous) else rollback.remove(key)
                    rollback.commit()
                }
            }
            committed
        } catch (_: Exception) {
            false
        }
    }

    /** The automatic Summarizer's sections (SummarySections JSON). Separate
     *  from the single summary that Compact keeps in summarizer_summary. */
    fun getSummarySections(): String = getString("summary_sections", "")

    /** Committed synchronously: a section is conversation state that must
     *  survive a process kill once written. */
    fun commitSummarySections(json: String, runSaved: String? = null): Boolean {
        val key = "summary_sections"
        val runKey = RUN_SAVED_PREFIX + "SUMMARIZING"
        val hadPrevious = runCatching { preferences.contains(key) }.getOrDefault(false)
        val previous = runCatching { preferences.getString(key, null) }.getOrNull()
        val hadRun = runCatching { preferences.contains(runKey) }.getOrDefault(false)
        val previousRun = runCatching { preferences.getString(runKey, null) }.getOrNull()
        fun rollBack() {
            runCatching {
                val rollback = preferences.edit()
                if (hadPrevious) rollback.putString(key, previous) else rollback.remove(key)
                if (runSaved != null) {
                    if (hadRun) rollback.putString(runKey, previousRun) else rollback.remove(runKey)
                }
                rollback.commit()
            }
        }
        return summarizerStorageCommit(
            "Summarizing: commitSummarySections",
            org.teslasoft.assistant.util.summarizer.SummarizerDiagnostics.privateSectionValues(json)
        ) {
            try {
                // The run's saved mark goes in the same write, so an interrupted run is told
                // apart from one whose section was saved (Owner, 2026-11-25).
                val editor = preferences.edit().putString(key, json)
                if (runSaved != null) editor.putString(runKey, runSaved)
                val committed = editor.commit()
                if (!committed) {
                    // Android installs an edit in the process-local map before
                    // it knows whether the disk write succeeded. Restore the
                    // prior value so rejected sections cannot affect model
                    // projection or be persisted by an unrelated later edit.
                    rollBack()
                }
                committed
            } catch (error: Exception) {
                rollBack()
                throw error
            }
        }
    }

    /** Failed auto-name attempts for this untitled chat, kept across visits so
     *  the summarizer backup is reached after the chat model's attempts. */
    fun getAutoNameAttempts(): Int =
        getString("auto_name_attempts", "0").toIntOrNull() ?: 0

    fun setAutoNameAttempts(value: Int) {
        putString("auto_name_attempts", value.toString())
    }

    fun getSummarizerCatchUpPending(): Boolean =
        getString("summarizer_catch_up_pending", "false") == "true"

    fun setSummarizerCatchUpPending(value: Boolean) {
        putString("summarizer_catch_up_pending", value.toString())
    }

    /** Last condensed form written for the summary-window action label. */
    fun getCondensedConversationKind(): String =
        getString("condensed_conversation_kind", CONDENSED_KIND_SUMMARY)

    fun setCondensedConversationKind(kind: String) {
        putString(
            "condensed_conversation_kind",
            if (kind == CONDENSED_KIND_COMPACTION) kind else CONDENSED_KIND_SUMMARY
        )
    }

    /** Per-chat Complete Messages window; "" = follow the global default. */
    fun getChatSummarizerWindow(): Int {
        val raw = getString("summarizer_window", "")
        return raw.toIntOrNull()?.coerceAtLeast(1) ?: getSummarizerDefaultWindow()
    }

    fun setChatSummarizerWindow(value: Int) {
        putString("summarizer_window", value.coerceAtLeast(1).toString())
    }

    /** The chat's rolling summary text ("" = none yet). */
    fun getSummarizerSummary(): String =
        getString("summarizer_summary", "")

    /** Projection contract that produced the persisted rolling summary. */
    fun getSummarizerProjectionVersion(): Int =
        getString("summarizer_projection_version", "0").toIntOrNull() ?: 0

    /**
     * One-time bridge for conversations condensed before regeneration locks
     * existed. Capture the live summary/compaction bookmarks before a future
     * projection migration is allowed to clear them.
     */
    private fun ensureCondensedRegenerationLockMigration(): Boolean {
        if (getString("condensed_regeneration_lock_migrated", "false") == "true") {
            return true
        }
        val summaryBoundary = maxOf(
            getString("summary_regeneration_lock_boundary", "0").toIntOrNull() ?: 0,
            getSummarizerFoldedCount()
        )
        val compactionBoundary = maxOf(
            getString("compaction_regeneration_lock_boundary", "0").toIntOrNull() ?: 0,
            getManualCompactionBoundary()
        )
        return summarizerStorageCommit("Summarizing/Compacting: ensureCondensedRegenerationLockMigration") {
            preferences.edit()
                .putString("summary_regeneration_lock_boundary", summaryBoundary.toString())
                .putString("compaction_regeneration_lock_boundary", compactionBoundary.toString())
                .putString("condensed_regeneration_lock_migrated", "true")
                .commit()
        }
    }

    fun getSummaryRegenerationLockBoundary(): Int {
        ensureCondensedRegenerationLockMigration()
        return getString("summary_regeneration_lock_boundary", "0")
            .toIntOrNull()?.coerceAtLeast(0) ?: 0
    }

    fun getCompactionRegenerationLockBoundary(): Int {
        ensureCondensedRegenerationLockMigration()
        return getString("compaction_regeneration_lock_boundary", "0")
            .toIntOrNull()?.coerceAtLeast(0) ?: 0
    }

    /** A usable batch permanently fixes its processed prefix into history. */
    fun advanceSummaryRegenerationLockBoundary(value: Int): Boolean =
        advanceCondensedRegenerationLockBoundary(
            "summary_regeneration_lock_boundary", value
        )

    private fun advanceCondensedRegenerationLockBoundary(key: String, value: Int): Boolean {
        if (!ensureCondensedRegenerationLockMigration()) return false
        val current = getString(key, "0").toIntOrNull()?.coerceAtLeast(0) ?: 0
        val next = maxOf(current, value.coerceAtLeast(0))
        if (next == current) return true
        return summarizerStorageCommit("${if (key.startsWith("compaction")) "Compacting" else "Summarizing"}: advanceCondensedRegenerationLockBoundary") {
            preferences.edit().putString(key, next.toString()).commit()
        }
    }

    /** Direct realignment after canonical messages inside a locked prefix are deleted. */
    fun setSummaryRegenerationLockBoundary(value: Int) {
        ensureCondensedRegenerationLockMigration()
        summarizerStorageCommit("Summarizing: setSummaryRegenerationLockBoundary") {
            preferences.edit().putString("summary_regeneration_lock_boundary", value.coerceAtLeast(0).toString()).commit()
        }
    }

    fun setCompactionRegenerationLockBoundary(value: Int) {
        ensureCondensedRegenerationLockMigration()
        summarizerStorageCommit("Compacting: setCompactionRegenerationLockBoundary") {
            preferences.edit().putString("compaction_regeneration_lock_boundary", value.coerceAtLeast(0).toString()).commit()
        }
    }

    /**
     * Invalidates only incompatible derived Summarizer state. Canonical chat
     * history and its Include ownership are untouched, so the next cycle
     * safely rebuilds from conversation text alone. The independently projected
     * Include layer and its user-selected forms remain untouched.
     * A failed commit is reported to the caller, which must omit the stale
     * summary and use a zero bookmark rather than risk duplicate payloads.
     */
    fun ensureSummarizerProjectionCompatibility(): Boolean {
        // VERSION 3 keeps attachment payloads out of summary/compaction. Lock
        // the already-condensed history before invalidating older derived text.
        if (!ensureCondensedRegenerationLockMigration()) return false
        if (getSummarizerProjectionVersion() == SummarizerProjectionContract.VERSION) {
            return true
        }
        return summarizerStorageCommit("Summarizing/Compacting: ensureSummarizerProjectionCompatibility") {
            preferences.edit()
                .putString("summarizer_summary", "")
                .putString("summarizer_folded", "0")
                .putString("summarizer_over_length", "false")
                .putString("summarizer_episode", "")
                .putString("manual_compaction_boundary", "0")
                .putString("compaction_versions", "")
                .putString(
                    "summarizer_projection_version",
                    SummarizerProjectionContract.VERSION.toString()
                )
                .commit()
        }
    }

    /** The fold-in bookmark: how many of the chat's oldest stored messages
     *  are already folded into the summary. */
    fun getSummarizerFoldedCount(): Int =
        getString("summarizer_folded", "0").toIntOrNull()?.coerceAtLeast(0) ?: 0

    /** Over-length marker (owner ruling): the saved summary exceeded the
     *  configured length + 10%, so the next fold-in must compress it. */
    fun getSummarizerOverLength(): Boolean =
        getString("summarizer_over_length", "") == "true"

    /** The ongoing failure-episode category name ("" = last fold-in
     *  succeeded); drives error dedup and the once-per-episode sound. */
    fun getSummarizerEpisode(): String =
        getString("summarizer_episode", "")

    fun setSummarizerEpisode(value: String) {
        putString("summarizer_episode", value)
    }

    /** The chat's Summarizer Errors log (JSON via SummarizerErrorLog). */
    fun getSummarizerErrors(): String =
        getString("summarizer_errors", "")

    fun setSummarizerErrors(json: String) {
        putString("summarizer_errors", json)
    }

    /**
     * Whether the chat has a summarizer/compaction failure the user has NOT yet
     * opened. Drives the top-bar error badge's look: a new failure sets it so
     * the badge shows as an alert (red number on white, theme-independent),
     * opening the errors list clears it so the badge relaxes to its neutral
     * reminder look while the log still has entries (owner ruling, Aug 31 2026).
     */
    fun getSummarizerErrorsUnseen(): Boolean =
        getString("summarizer_errors_unseen", "false") == "true"

    /**
     * Writes an interruption report's Summarizer Errors entries, episode and
     * unseen badge in one synchronous commit (Owner, 2026-11-25); false when
     * it did not reach the disk, so the caller keeps the report for later.
     */
    fun commitSummarizerInterruptionReport(errorsJson: String, episode: String?): Boolean = try {
        val editor = preferences.edit()
            .putString("summarizer_errors", errorsJson)
            .putString("summarizer_errors_unseen", "true")
        if (episode != null) editor.putString("summarizer_episode", episode)
        editor.commit()
    } catch (_: Exception) {
        false
    }

    fun setSummarizerErrorsUnseen(value: Boolean) {
        putString("summarizer_errors_unseen", if (value) "true" else "false")
    }

    /**
     * Commits a successful fold-in atomically: the updated summary, the
     * advanced bookmark, the over-length marker, and the episode reset are
     * one synchronous commit, so the summary and bookmark can never be saved
     * without each other (errors doc §2.13).
     *
     * @return false when the commit failed — the caller must treat the
     *         fold-in as unsaved and leave its in-memory state unchanged.
     */
    fun commitSummarizerFoldIn(summary: String, foldedCount: Int, overLength: Boolean): Boolean {
        return summarizerStorageCommit("Summarizing: commitSummarizerFoldIn", listOf(summary)) {
            preferences.edit()
                .putString("summarizer_summary", summary)
                .putString("summarizer_folded", foldedCount.coerceAtLeast(0).toString())
                .putString("summarizer_over_length", if (overLength) "true" else "false")
                .putString("summarizer_episode", "")
                .putString("condensed_conversation_kind", CONDENSED_KIND_SUMMARY)
                .putString(
                    "summarizer_projection_version",
                    SummarizerProjectionContract.VERSION.toString()
                )
                .commit()
        }
    }

    /** Restores the exact pre-operation derived state after an atomic cancel. */
    fun restoreSummarizerState(
        summary: String,
        foldedCount: Int,
        overLength: Boolean,
        episode: String,
        condensedKind: String
    ): Boolean = summarizerStorageCommit("Summarizing: restoreSummarizerState", listOf(summary)) {
        preferences.edit()
            .putString("summarizer_summary", summary)
            .putString("summarizer_folded", foldedCount.coerceAtLeast(0).toString())
            .putString("summarizer_over_length", overLength.toString())
            .putString("summarizer_episode", episode)
            .putString("condensed_conversation_kind", condensedKind)
            .putString(
                "summarizer_projection_version",
                SummarizerProjectionContract.VERSION.toString()
            )
            .commit()
    }

    /**
     * Commits a user-requested Compact operation as one unit. The rolling
     * summary, fold bookmark, and visible manual boundary must never describe
     * different snapshots after a failure or cancellation.
     */
    fun commitManualCompaction(
        summary: String,
        foldedCount: Int,
        overLength: Boolean,
        boundaryCount: Int,
        /** The compaction version tabs after this compaction (CompactionVersions). */
        versionsJson: String? = null,
        /** The compaction regeneration lock to save with it. */
        regenerationLock: Int? = null,
        /** This run's saved mark, written in the same commit (Owner, 2026-11-25). */
        runSaved: String? = null
    ): Boolean {
        return summarizerStorageCommit("Compacting: commitManualCompaction", listOf(summary)) {
            val editor = preferences.edit()
            if (runSaved != null) editor.putString(RUN_SAVED_PREFIX + "COMPACTING", runSaved)
            if (versionsJson != null) editor.putString("compaction_versions", versionsJson)
            if (regenerationLock != null) {
                editor.putString("compaction_regeneration_lock_boundary", regenerationLock.coerceAtLeast(0).toString())
            }
            editor
                .putString("summarizer_summary", summary)
                .putString("summarizer_folded", foldedCount.coerceAtLeast(0).toString())
                .putString("summarizer_over_length", if (overLength) "true" else "false")
                .putString("summarizer_episode", "")
                .putString("manual_compaction_boundary", boundaryCount.coerceAtLeast(0).toString())
                .putString("condensed_conversation_kind", CONDENSED_KIND_COMPACTION)
                .putString("compaction_stale", "false")
                .putString(
                    "summarizer_projection_version",
                    SummarizerProjectionContract.VERSION.toString()
                )
                .commit()
        }
    }

    /** The compaction version tabs, as stored (CompactionVersions JSON). */
    fun getCompactionVersions(): String = getString("compaction_versions", "")

    /** This chat's outlines (ChatOutlines JSON), newest tab last. */
    fun getChatOutlines(): String = getString("chat_outlines", "")

    fun setChatOutlines(json: String, runSaved: String? = null) {
        if (runSaved == null) {
            putString("chat_outlines", json)
            return
        }
        // The outline and this run's saved mark land together (Owner, 2026-11-25).
        preferences.edit {
            putString("chat_outlines", json)
            putString(RUN_SAVED_PREFIX + "OUTLINING", runSaved)
        }
    }

    /** What the Summarizer run of [kind] last saved for this chat ("" when none): SummarizerRunRecords. */
    fun getSummarizerRunSaved(kind: String): String = getString(RUN_SAVED_PREFIX + kind, "")

    /** The Chat Outline screen's Tags line, exactly as written. */
    fun getChatOutlineTags(): String = getString("chat_outline_tags", "")

    fun setChatOutlineTags(tags: String) {
        putString("chat_outline_tags", tags)
    }

    /** Direct realignment of the version tabs after a deletion. */
    fun setCompactionVersions(json: String) {
        putString("compaction_versions", json)
    }

    /**
     * Use This Summary: the chosen version's text becomes the compacted text
     * sent to the main AI, the compaction marker moves to the end of what it
     * covers, and the version list records which version is in use, all in
     * one commit.
     */
    fun commitCompactionVersionSwitch(
        summary: String,
        boundaryCount: Int,
        versionsJson: String,
        regenerationLock: Int
    ): Boolean {
        if (getSummarizerProjectionVersion() != SummarizerProjectionContract.VERSION) return false
        return summarizerStorageCommit("Compacting: commitCompactionVersionSwitch", listOf(summary)) {
            preferences.edit()
                .putString("summarizer_summary", summary)
                .putString("summarizer_folded", boundaryCount.coerceAtLeast(0).toString())
                .putString("summarizer_over_length", "false")
                .putString("manual_compaction_boundary", boundaryCount.coerceAtLeast(0).toString())
                .putString("compaction_versions", versionsJson)
                .putString("compaction_regeneration_lock_boundary", regenerationLock.coerceAtLeast(0).toString())
                .commit()
        }
    }

    /** Everything a compaction run writes, as stored (null = absent), so a
     *  compaction the user cancels can be put back exactly (owner ruling,
     *  Oct 4 2026: Cancel gets rid of the whole thing). */
    fun compactionCheckpoint(): Map<String, String?> =
        COMPACTION_STATE_KEYS.associateWith { key ->
            if (preferences.contains(key)) preferences.getString(key, null) else null
        }

    fun restoreCompactionCheckpoint(state: Map<String, String?>): Boolean {
        return summarizerStorageCommit("Compacting: restoreCompactionCheckpoint", listOfNotNull(state["summarizer_summary"])) {
            val editor = preferences.edit()
            state.forEach { (key, value) ->
                if (value == null) editor.remove(key) else editor.putString(key, value)
            }
            editor.commit()
        }
    }

    /** Compacted messages were deleted and the user kept the compacted
     *  text; the Compaction Summary screen says the messages changed until
     *  it is recompacted or saved (owner ruling, Oct 4 2026). */
    fun getCompactionStale(): Boolean = getString("compaction_stale", "false") == "true"

    fun setCompactionStale(value: Boolean) {
        putString("compaction_stale", value.toString())
    }

    /** Number of oldest canonical messages through the latest manual marker. */
    /** This chat's image request waiting for the user's Create or Cancel
     *  (PendingImageApproval, encoded), or "" when none is waiting. */
    fun getPendingImageApproval(): String = getString("pending_image_approval", "")

    /** Saves this chat's waiting image request; "" removes it. */
    fun setPendingImageApproval(encoded: String) {
        putString("pending_image_approval", encoded)
    }

    fun getManualCompactionBoundary(): Int =
        getString("manual_compaction_boundary", "0")
            .toIntOrNull()?.coerceAtLeast(0) ?: 0

    /** Direct boundary realignment after a canonical-history deletion. */
    fun setManualCompactionBoundary(value: Int) {
        putString("manual_compaction_boundary", value.coerceAtLeast(0).toString())
    }

    /** User edit of the summary text (bookmark untouched), committed
     *  synchronously so a hand correction is never lost to a process kill. */
    fun commitSummarizerSummaryEdit(summary: String): Boolean {
        // Never let text loaded from a pre-6.2 summary editor session bless
        // stale attachment-derived material as current. The UI establishes
        // compatibility before loading the field; any other caller that did
        // not do so gets a safe invalidation and must retry from fresh text.
        if (getSummarizerProjectionVersion() != SummarizerProjectionContract.VERSION) {
            ensureSummarizerProjectionCompatibility()
            return false
        }
        return summarizerStorageCommit("Summarizing: commitSummarizerSummaryEdit", listOf(summary)) {
            preferences.edit()
                .putString("summarizer_summary", summary)
                .putString("summarizer_over_length", "false")
                .putString(
                    "summarizer_projection_version",
                    SummarizerProjectionContract.VERSION.toString()
                )
                .commit()
        }
    }

    /** Adjusts the fold-in bookmark when a stored message before it is
     *  deleted, so the folded prefix stays aligned with the stored list. */
    fun decrementSummarizerFoldedCount() {
        val current = getSummarizerFoldedCount()
        if (current > 0) {
            putString("summarizer_folded", (current - 1).toString())
        }
    }

    /** Direct bookmark realignment for bulk deletions. */
    fun setSummarizerFoldedCount(value: Int) {
        putString("summarizer_folded", value.coerceAtLeast(0).toString())
    }

    /**
     * Get logit biases config ID
     *
     * @return logit biases config ID
     * */
    fun getLogitBiasesConfigId() : String {
        return getString("logit_biases_config_id", "")
    }

    /**
     * Set logit biases config ID
     *
     * @param id logit biases config ID
     * */
    fun setLogitBiasesConfigId(id: String) {
        putString("logit_biases_config_id", id)
    }

    /**
     * Retrieves the old (non-encrypted) API key from the shared preferences.
     *
     * @return The old API key or an empty String if not found.
     */
    @Deprecated("Should be removed in future releases")
    fun getOldApiKey() : String {
        return getString("api_key", "")
    }

    /**
     * Sets the API key to the value of the old API key, if it exists.
     * This method is used to migrate to a new API key storage system.
     * It retrieves the old API key from the preferences, sets it to the new API key storage system,
     * and removes it from the old storage system.
     *
     * @param context The context used to access the preferences.
     */
    fun secureApiKey(context: Context) {
        if (getOldApiKey() != "") {
            setApiKey(getOldApiKey(), context)
            preferences.edit { remove("api_key") }
        }
    }
}
