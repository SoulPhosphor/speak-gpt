/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 **************************************************************************/

package org.teslasoft.assistant.ui.activities

import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import com.google.android.material.materialswitch.MaterialSwitch
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ModelPickerScope
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.RecentModelsPreferences
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.util.ScreenChrome
import org.teslasoft.assistant.ui.widgets.AppDropdown

/** Global settings for the model picker: thinking indicator, auto-switch default, default provider routing, and recent limit. */
class ModelPickerSettingsActivity : SettingsPageActivity() {

    private lateinit var preferences: Preferences
    private lateinit var recentModels: RecentModelsPreferences
    private lateinit var recentLimit: EditText
    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null
    private var dropdownDefaultRouting: TextView? = null

    private val routingChoices = listOf(
        FavoriteModelObject.ROUTING_PREFERRED,
        FavoriteModelObject.ROUTING_ONLY
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_model_picker_settings)

        preferences = Preferences.getPreferences(this, "")
        actionBar = findViewById(R.id.action_bar)
        btnBack = findViewById(R.id.btn_back)
        dropdownDefaultRouting = findViewById(R.id.dropdown_default_routing)

        ScreenChrome.apply(this, actionBar, btnBack)
        ScreenChrome.fitSystemBarsAndKeyboard(findViewById(R.id.root), actionBar, findViewById(R.id.scroll))

        btnBack?.setOnClickListener { finish() }

        bindSwitch(R.id.switch_thinking_model_indicator, preferences.getThinkingModelIndicatorEnabled()) {
            preferences.setThinkingModelIndicatorEnabled(it)
        }
        bindSwitch(R.id.switch_auto_switch_provider_default, preferences.getAutoSwitchProviderDefault()) {
            preferences.setAutoSwitchProviderDefault(it)
        }

        refreshDefaultRoutingLabel()
        dropdownDefaultRouting?.let { dropdown ->
            dropdown.setOnClickListener {
                val current = routingChoices.indexOf(preferences.getDefaultProviderRouting()).coerceAtLeast(0)
                val labels = routingChoices.map(::routingLabel)
                AppDropdown.show(dropdown, labels, current) { index ->
                    preferences.setDefaultProviderRouting(routingChoices[index])
                    refreshDefaultRoutingLabel()
                }
            }
        }

        recentModels = RecentModelsPreferences(this)
        recentLimit = findViewById(R.id.model_picker_recent_limit)
        recentLimit.setText(recentModels.limit().toString())
        recentLimit.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) saveRecentLimit()
        }
        recentLimit.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) recentLimit.clearFocus()
            false
        }
    }

    override fun onPause() {
        saveRecentLimit()
        super.onPause()
    }

    private fun saveRecentLimit() {
        val limit = recentLimit.text.toString().toIntOrNull()
        if (limit != null && limit in 1..99 && limit != recentModels.limit()) {
            recentModels.setLimit(limit)
            // One setting for every picker: the Summarizer's and Memory
            // Scanner's lists follow it.
            ModelPickerScope.entries.filter { it != ModelPickerScope.CHAT }.forEach { scope ->
                runCatching {
                    RecentModelsPreferences(this, scope).trimToLimit()
                }
            }
        }
        recentLimit.setText(recentModels.limit().toString())
    }

    private fun refreshDefaultRoutingLabel() {
        dropdownDefaultRouting?.text = routingLabel(preferences.getDefaultProviderRouting())
    }

    private fun routingLabel(mode: String): String = when (mode) {
        FavoriteModelObject.ROUTING_PREFERRED -> getString(R.string.choose_provider_routing_preferred)
        else -> getString(R.string.choose_provider_routing_only)
    }

    private fun bindSwitch(id: Int, checked: Boolean, save: (Boolean) -> Unit) {
        findViewById<MaterialSwitch>(id)?.apply {
            isChecked = checked
            setOnCheckedChangeListener { _, value -> save(value) }
        }
    }
}
