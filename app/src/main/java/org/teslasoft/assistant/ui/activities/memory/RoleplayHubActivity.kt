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

package org.teslasoft.assistant.ui.activities.memory

import org.teslasoft.assistant.ui.style.UiAppearance

import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.WindowInsets
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toDrawable
import com.google.android.material.elevation.SurfaceColors
import org.teslasoft.assistant.ui.activities.SettingsPageActivity
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.theme.ThemeManager

/**
 * The Roleplay hub: reached from the "Roleplay" card on the main Settings
 * page. A plain chevron-row hub (house style: rows, not cards — owner ruling,
 * July 10 2026), mirroring the Memory Manager hub. Rows, in order: Roleplay
 * Characters, Worlds, Party Members, Campaigns, Tags. Kept separate from the
 * Memory manager so fiction/game state never mixes with the companion memory
 * surfaces.
 */
class RoleplayHubActivity : SettingsPageActivity() {

    private var preferences: Preferences? = null
    private var chatId = ""

    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null

    private var rowRpCharacters: LinearLayout? = null
    private var rowWorlds: LinearLayout? = null
    private var rowPartyMembers: LinearLayout? = null
    private var rowCampaigns: LinearLayout? = null
    private var rowTags: LinearLayout? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_roleplay_hub)

        chatId = intent.extras?.getString("chatId", "") ?: ""
        preferences = Preferences.getPreferences(this, chatId)

        bindViews()
        applyTheme()
        initLogic()
    }

    private fun bindViews() {
        actionBar = findViewById(R.id.action_bar)
        btnBack = findViewById(R.id.btn_back)
        rowRpCharacters = findViewById(R.id.row_rp_characters)
        rowWorlds = findViewById(R.id.row_worlds)
        rowPartyMembers = findViewById(R.id.row_party_members)
        rowCampaigns = findViewById(R.id.row_campaigns)
        rowTags = findViewById(R.id.row_tags)
    }

    @Suppress("DEPRECATION")
    private fun applyTheme() {
        ThemeManager.getThemeManager().applyTheme(this, isDarkThemeEnabled() && preferences?.getAmoledPitchBlack() == true)

        if (isDarkThemeEnabled() && preferences?.getAmoledPitchBlack() == true) {
            window.setBackgroundDrawableResource(R.color.amoled_window_background)
            if (Build.VERSION.SDK_INT <= 34) {
                window.navigationBarColor = ResourcesCompat.getColor(resources, R.color.amoled_window_background, theme)
                window.statusBarColor = ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme)
            }
            actionBar?.setBackgroundColor(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
            btnBack?.backgroundTintList = ColorStateList.valueOf(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
        } else {
            window.setBackgroundDrawable(SurfaceColors.SURFACE_0.getColor(this).toDrawable())
            if (Build.VERSION.SDK_INT <= 34) {
                window.navigationBarColor = SurfaceColors.SURFACE_0.getColor(this)
                window.statusBarColor = SurfaceColors.SURFACE_4.getColor(this)
            }
            actionBar?.setBackgroundColor(SurfaceColors.SURFACE_4.getColor(this))
            btnBack?.backgroundTintList = ColorStateList.valueOf(SurfaceColors.SURFACE_4.getColor(this))
        }
    }

    private fun initLogic() {
        btnBack?.setOnClickListener { finish() }

        rowRpCharacters?.setOnClickListener { open(MemoryRoleplayCharactersActivity::class.java) }
        rowWorlds?.setOnClickListener { open(MemoryWorldsActivity::class.java) }
        rowPartyMembers?.setOnClickListener { open(MemoryPartyMembersActivity::class.java) }
        rowCampaigns?.setOnClickListener { open(MemoryCampaignsActivity::class.java) }
        rowTags?.setOnClickListener { open(RpTagsActivity::class.java) }
    }

    private fun open(target: Class<*>) {
        startActivity(Intent(this, target).putExtra("chatId", chatId))
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        adjustPaddings()
    }

    private fun adjustPaddings() {
        if (Build.VERSION.SDK_INT < 35) return
        try {
            actionBar?.setPadding(
                UiAppearance.pixels(this@RoleplayHubActivity.resources, R.dimen.preserved_runtime_roleplay_hub_activity_appearance_1),
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.statusBars()).top,
                UiAppearance.pixels(this@RoleplayHubActivity.resources, R.dimen.preserved_runtime_roleplay_hub_activity_appearance_2),
                UiAppearance.pixels(this@RoleplayHubActivity.resources, R.dimen.preserved_runtime_roleplay_hub_activity_appearance_3)
            )
            val scroll = findViewById<ScrollView>(R.id.scroll)
            scroll?.setPadding(
                UiAppearance.pixels(this@RoleplayHubActivity.resources, R.dimen.preserved_runtime_roleplay_hub_activity_appearance_4),
                UiAppearance.pixels(this@RoleplayHubActivity.resources, R.dimen.preserved_runtime_roleplay_hub_activity_appearance_5),
                UiAppearance.pixels(this@RoleplayHubActivity.resources, R.dimen.preserved_runtime_roleplay_hub_activity_appearance_6),
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom + UiAppearance.pixels(this@RoleplayHubActivity.resources, R.dimen.preserved_runtime_roleplay_hub_activity_spacing_1)
            )
        } catch (_: Exception) { /* unused */ }
    }

    private fun pxToDp(px: Int): Int {
        val density = resources.displayMetrics.density
        return (px * density).toInt()
    }

    private fun isDarkThemeEnabled(): Boolean {
        return when (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
            Configuration.UI_MODE_NIGHT_YES -> true
            else -> false
        }
    }
}
