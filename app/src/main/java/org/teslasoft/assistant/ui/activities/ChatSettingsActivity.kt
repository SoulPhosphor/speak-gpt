/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 **************************************************************************/

package org.teslasoft.assistant.ui.activities

import org.teslasoft.assistant.ui.style.UiAppearance

import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.ImageButton
import android.widget.RadioGroup
import android.widget.ScrollView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.chatsearch.ChatSearchIndexManager
import org.teslasoft.assistant.preferences.username.DefaultUsernameFill
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.util.ScreenChrome

/** Chat appearance, information, interface, and identity controls. */
class ChatSettingsActivity : SettingsPageActivity() {

    private lateinit var preferences: Preferences
    // The Default Displayed Username saves on every keystroke; the background
    // fill runs once the user leaves the screen (after turning Apply to
    // Previous Chats on, or with a changed name), so a half-typed name is
    // never written into old chats.
    private var usernameWhenShown: String? = null
    private var applyTurnedOn = false
    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null

    override fun onResume() {
        super.onResume()
        usernameWhenShown = preferences.getDefaultDisplayedUsername()
    }

    override fun onPause() {
        super.onPause()
        val name = preferences.getDefaultDisplayedUsername()
        if ((applyTurnedOn || name != usernameWhenShown) &&
            preferences.getApplyDefaultUsernameToPreviousChats()
        ) {
            DefaultUsernameFill.schedule(this)
        }
        usernameWhenShown = name
        applyTurnedOn = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_chat_settings)

        preferences = Preferences.getPreferences(this, "")
        actionBar = findViewById(R.id.action_bar)
        btnBack = findViewById(R.id.btn_back)

        applyTheme()
        bindControls()
    }

    private fun applyTheme() {
        ScreenChrome.apply(this, actionBar, btnBack)
    }

    private fun bindControls() {
        btnBack?.setOnClickListener { finish() }

        bindSwitch(R.id.switch_staggered_responses, preferences.getStaggeredResponses()) {
            preferences.setStaggeredResponses(it)
        }
        bindSwitch(R.id.switch_profile_images, preferences.getShowChatProfileImages()) {
            preferences.setShowChatProfileImages(it)
        }
        bindSwitch(R.id.switch_names, preferences.getShowChatNames()) {
            preferences.setShowChatNames(it)
        }
        bindSwitch(R.id.switch_ai_bubble, preferences.getShowAiBubble()) {
            preferences.setShowAiBubble(it)
        }
        bindSwitch(R.id.switch_user_bubble, preferences.getShowUserBubble()) {
            preferences.setShowUserBubble(it)
        }
        bindSwitch(R.id.switch_model_names, preferences.getShowModelNames()) {
            preferences.setShowModelNames(it)
        }
        bindSwitch(R.id.switch_token_usage, preferences.getShowTokenUsage()) {
            preferences.setShowTokenUsage(it)
        }
        bindSwitch(R.id.switch_user_tokens, preferences.getShowUserTokens()) {
            preferences.setShowUserTokens(it)
        }
        bindSwitch(
            R.id.switch_highlight_full_size_attachments,
            preferences.getHighlightFullSizeAttachments()
        ) {
            preferences.setHighlightFullSizeAttachments(it)
        }
        bindSwitch(
            R.id.switch_hardware_keyboard_shortcuts,
            preferences.getHardwareKeyboardShortcuts()
        ) {
            preferences.setHardwareKeyboardShortcuts(it)
        }

        bindScrollNavigation()

        findViewById<MaterialSwitch>(R.id.switch_top_positioned_audio_control)?.apply {
            isChecked = preferences.getTopPositionedAudioControl()
            setOnCheckedChangeListener { _, value ->
                preferences.setTopPositionedAudioControl(value)
            }
        }

        findViewById<MaterialSwitch>(R.id.switch_thinking_indicator)?.apply {
            isChecked = preferences.getShowThinkingIndicator()
            setOnCheckedChangeListener { _, value -> preferences.setShowThinkingIndicator(value) }
        }

        findViewById<MaterialSwitch>(R.id.switch_show_message_number)?.apply {
            isChecked = preferences.getShowMessageNumber()
            setOnCheckedChangeListener { _, value -> preferences.setShowMessageNumber(value) }
        }

        findViewById<MaterialSwitch>(R.id.switch_show_thinking)?.apply {
            isChecked = preferences.getShowThinking()
            setOnCheckedChangeListener { _, value -> preferences.setShowThinking(value) }
        }

        findViewById<TextInputEditText>(R.id.field_default_username)?.apply {
            setText(preferences.getDefaultDisplayedUsername())
            doAfterTextChanged {
                preferences.setDefaultDisplayedUsername(it?.toString()?.trim().orEmpty())
            }
        }

        findViewById<MaterialSwitch>(R.id.switch_apply_previous_chats)?.apply {
            isChecked = preferences.getApplyDefaultUsernameToPreviousChats()
            setOnCheckedChangeListener { _, value ->
                preferences.setApplyDefaultUsernameToPreviousChats(value)
                applyTurnedOn = value
            }
        }

        findViewById<MaterialSwitch>(R.id.switch_roleplay_names_replace_glamour)?.apply {
            isChecked = preferences.getRoleplayNamesReplaceGlamour()
            setOnCheckedChangeListener { _, value -> preferences.setRoleplayNamesReplaceGlamour(value) }
        }

        findViewById<android.view.View>(R.id.rebuild_search_index)?.setOnClickListener { button ->
            button.isEnabled = false
            ChatSearchIndexManager.get(this).rebuild {
                runOnUiThread { if (!isFinishing && !isDestroyed) button.isEnabled = true }
            }
        }
    }

    /** Show Chat Scrolling Navigation, with its side choice shown only while on. */
    private fun bindScrollNavigation() {
        val sides = findViewById<RadioGroup>(R.id.group_scroll_navigation_side) ?: return
        sides.check(
            if (preferences.getChatScrollNavigationOnLeft()) R.id.radio_scroll_navigation_left
            else R.id.radio_scroll_navigation_right
        )
        sides.setOnCheckedChangeListener { _, checkedId ->
            preferences.setChatScrollNavigationOnLeft(checkedId == R.id.radio_scroll_navigation_left)
        }
        val shown = preferences.getShowChatScrollNavigation()
        sides.visibility = if (shown) View.VISIBLE else View.GONE
        bindSwitch(R.id.switch_scroll_navigation, shown) {
            preferences.setShowChatScrollNavigation(it)
            sides.visibility = if (it) View.VISIBLE else View.GONE
        }
    }

    private fun bindSwitch(id: Int, checked: Boolean, save: (Boolean) -> Unit) {
        findViewById<MaterialSwitch>(id)?.apply {
            isChecked = checked
            setOnCheckedChangeListener { _, value -> save(value) }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Build.VERSION.SDK_INT < 35) return
        try {
            val insets = window.decorView.rootWindowInsets
            actionBar?.setPadding(UiAppearance.pixels(this@ChatSettingsActivity.resources, R.dimen.preserved_runtime_chat_settings_activity_appearance_1), insets.getInsets(WindowInsets.Type.statusBars()).top, UiAppearance.pixels(this@ChatSettingsActivity.resources, R.dimen.preserved_runtime_chat_settings_activity_appearance_2), UiAppearance.pixels(this@ChatSettingsActivity.resources, R.dimen.preserved_runtime_chat_settings_activity_appearance_3))
            val density = resources.displayMetrics.density
            findViewById<ScrollView>(R.id.scroll)?.setPadding(
                UiAppearance.pixels(this@ChatSettingsActivity.resources, R.dimen.preserved_runtime_chat_settings_activity_appearance_4),
                UiAppearance.pixels(this@ChatSettingsActivity.resources, R.dimen.preserved_runtime_chat_settings_activity_appearance_5),
                UiAppearance.pixels(this@ChatSettingsActivity.resources, R.dimen.preserved_runtime_chat_settings_activity_appearance_6),
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom + (UiAppearance.dimension(this@ChatSettingsActivity.resources, R.dimen.preserved_runtime_chat_settings_activity_dimension_1)).toInt()
            )
        } catch (_: Exception) { /* Window insets are not available yet. */ }
    }
}
