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

import org.teslasoft.assistant.preferences.memory.CompanionSharingDefaults
import org.teslasoft.assistant.preferences.memory.CompanionSharing
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.ui.activities.memory.CompanionSharingForm
import org.teslasoft.assistant.preferences.memory.MemoryStore
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ScrollView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toDrawable
import com.google.android.material.elevation.SurfaceColors
import com.google.android.material.materialswitch.MaterialSwitch
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.lorebook.LorebookLimits
import org.teslasoft.assistant.preferences.memory.MemoryCompanionSync
import org.teslasoft.assistant.preferences.memory.librarian.EmbeddingModelStorage
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.util.NumberSettingField
import org.teslasoft.assistant.ui.widgets.AppDropdown

/**
 * "Memory Controls" — the normal user-facing controls page from the Memory
 * Settings reorganization (`Memory System/memory_settings_reorg_spec.md` §1,
 * July 9 2026). Owner-sanctioned wording, used verbatim. It holds the memory
 * defaults, the Memory Assistant entry + suggestion cap, the memory engine, the
 * Memory Assistant model, backups, and the destructive Reset at the bottom.
 * One door leads deeper: "Memory Assistant Advanced Settings" (extraction
 * tuning) inside the Memory Assistant section. "Advanced Memory Settings"
 * (diagnostics/repair) is NOT here — it sits as its own row in the Memory
 * Manager hub, directly under the Memory Controls row (owner ruling, July 9
 * 2026).
 *
 * The user-facing name is "Memory Assistant" — never "Archivist" (the internal
 * `Preferences.getArchivist*` accessors keep the code name).
 */
class MemoryControlsActivity : SettingsPageActivity() {

    private var preferences: Preferences? = null
    private var chatId = ""

    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null

    private var switchDefaultMemory: MaterialSwitch? = null
    private var switchCompanionInRoleplay: MaterialSwitch? = null
    private var switchUseImportanceRatings: MaterialSwitch? = null


    private var textMemoryEngineValue: TextView? = null

    /** Conversation Index (G.16a, Step 11); its behaviour is in its own file. */
    private var conversationIndexSection: org.teslasoft.assistant.ui.conversationindex.ConversationIndexSection? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_memory_controls)

        chatId = intent.extras?.getString("chatId", "") ?: ""
        preferences = Preferences.getPreferences(this, chatId)

        bindViews()
        lifecycleScope.launch {
            val names = withContext(Dispatchers.IO) {
                runCatching {
                    if (!MemoryStore.isProvisioned(this@MemoryControlsActivity)) emptyMap()
                    else MemoryStore.getInstance(this@MemoryControlsActivity).getCompanions()
                        .filter { it.status != "draft" }.associate { it.companionId to it.currentName }
                }
            }.getOrElse {
                android.widget.Toast.makeText(this@MemoryControlsActivity, R.string.sharing_load_failed,
                    android.widget.Toast.LENGTH_LONG).show()
                return@launch
            }
            CompanionSharingForm.bind(findViewById(R.id.sharing_section),
                CompanionSharingDefaults.read(this@MemoryControlsActivity), names, emptyList(), defaults = true) {
                CompanionSharingDefaults.save(this@MemoryControlsActivity, it)
            }
        }
        org.teslasoft.assistant.ui.conversationindex.ConversationRecallSettingsSection(this) { conversationIndexSection?.refresh() }
        applyTheme()
        initLogic()
        conversationIndexSection = org.teslasoft.assistant.ui.conversationindex.ConversationIndexSection(
            this, findViewById(R.id.section_conversation_index)
        )
    }

    override fun onResume() {
        super.onResume()
        refreshEngineRow()
        conversationIndexSection?.onResume()
    }

    override fun onPause() {
        conversationIndexSection?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        conversationIndexSection?.onDestroy()
        super.onDestroy()
    }

    private fun bindViews() {
        actionBar = findViewById(R.id.action_bar)
        btnBack = findViewById(R.id.btn_back)
        switchDefaultMemory = findViewById(R.id.switch_default_memory)
        switchCompanionInRoleplay = findViewById(R.id.switch_companion_in_roleplay)
        switchUseImportanceRatings = findViewById(R.id.switch_use_importance_ratings)
        textMemoryEngineValue = findViewById(R.id.text_memory_engine_value)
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

        findViewById<View>(R.id.row_memory_search_test)?.setOnClickListener {
            startActivity(Intent(this, MemorySearchTestActivity::class.java))
        }

        /* ---- Memory Defaults ---- */
        // Global default for the per-chat memory kill switch (a plain global
        // pref — usable before the store is even provisioned).
        switchDefaultMemory?.isChecked = preferences?.getDefaultMemoryEnabled() ?: true
        switchDefaultMemory?.setOnCheckedChangeListener { _, checked ->
            preferences?.setDefaultMemoryEnabled(checked)
        }

        // "Allow companion memories in roleplay" (owner_approved_rules §3;
        // global, default OFF). Retrieval participation only, never forced.
        switchCompanionInRoleplay?.isChecked = preferences?.getAllowCompanionMemoriesInRoleplay() ?: false
        switchCompanionInRoleplay?.setOnCheckedChangeListener { _, checked ->
            preferences?.setAllowCompanionMemoriesInRoleplay(checked)
        }

        // Importance is global, defaults ON, and is a pure retrieval/UI gate.
        // Switching it off preserves every stored rating for later re-use.
        switchUseImportanceRatings?.isChecked = preferences?.getUseImportanceRatings() ?: true
        switchUseImportanceRatings?.setOnCheckedChangeListener { _, checked ->
            preferences?.setUseImportanceRatings(checked)
        }

        // Lorebook entry limit while memory is on (owner request, Stage 2):
        // replaces Lorebook Settings' limit only while on AND a valid number
        // is entered (LorebookLimits). The field starts empty.
        val switchRagLorebookLimit = findViewById<MaterialSwitch>(R.id.switch_rag_lorebook_limit)
        val rowRagLorebookMax = findViewById<View>(R.id.row_rag_lorebook_max_entries)
        val lorebookLimits = preferences?.getLorebookLimitSettings()
        switchRagLorebookLimit?.isChecked = lorebookLimits?.memoryOverrideEnabled == true
        rowRagLorebookMax?.visibility = if (switchRagLorebookLimit?.isChecked == true) View.VISIBLE else View.GONE
        switchRagLorebookLimit?.setOnCheckedChangeListener { _, checked ->
            preferences?.setRagLorebookEntryLimitEnabled(checked)
            rowRagLorebookMax?.visibility = if (checked) View.VISIBLE else View.GONE
        }
        findViewById<EditText>(R.id.field_rag_lorebook_max_entries)?.let { field ->
            NumberSettingField.bindOptional(
                field,
                LorebookLimits.MIN_ENTRIES..LorebookLimits.MAX_ENTRIES,
                read = { preferences?.getLorebookLimitSettings()?.memoryOverrideEntries },
                write = { preferences?.setRagLorebookMaxEntries(it) }
            )
        }

        /* ---- Memory Engine ---- */
        refreshEngineRow()
        textMemoryEngineValue?.setOnClickListener { showMemoryEnginePicker() }
    }

    /* ------------------------------ memory engine ------------------------------ */

    private fun engineLabel(engine: String): String = when (engine) {
        "none" -> getString(R.string.memory_controls_engine_none)
        "associative" -> getString(R.string.memory_controls_engine_associative)
        "both" -> getString(R.string.memory_controls_engine_both)
        else -> getString(R.string.memory_controls_engine_lorebooks)
    }

    private fun refreshEngineRow() {
        val anchor = textMemoryEngineValue ?: return
        val labels = listOf("none", "lorebooks", "associative", "both").map { engineLabel(it) }
        anchor.text = engineLabel(preferences?.getMemoryEngine() ?: "lorebooks")
        AppDropdown.sizeToOptions(anchor, labels) {
            (anchor.parent as? View)?.width ?: resources.displayMetrics.widthPixels
        }
        val hasEmbedding = EmbeddingModelStorage.activeModel(this) != null
        findViewById<TextView>(R.id.text_engine_needs_model)
            ?.visibility = if (hasEmbedding) View.GONE else View.VISIBLE
    }

    private fun showMemoryEnginePicker() {
        val anchor = textMemoryEngineValue ?: return
        val engines = listOf("none", "lorebooks", "associative", "both")
        val labels = listOf(
            getString(R.string.memory_controls_engine_none),
            getString(R.string.memory_controls_engine_lorebooks),
            getString(R.string.memory_controls_engine_associative),
            getString(R.string.memory_controls_engine_both)
        )
        val hasEmbedding = EmbeddingModelStorage.activeModel(this) != null
        val disabled = if (hasEmbedding) emptySet() else setOf(2, 3)
        val current = engines.indexOf(preferences?.getMemoryEngine() ?: "lorebooks")
            .coerceAtLeast(0)
        AppDropdown.show(
            anchor,
            labels,
            selectedIndex = current,
            isOptionEnabled = { position -> position !in disabled }
        ) { position ->
            val picked = engines[position]
            preferences?.setMemoryEngine(picked)
            refreshEngineRow()
            conversationIndexSection?.refresh()
            if (picked == "associative" || picked == "both") {
                Thread {
                    try {
                        val created = MemoryCompanionSync.bootstrapFromPersonas(this)
                        org.teslasoft.assistant.preferences.memory.MemoryLog.log(
                            this, "MemorySync", "info",
                            "Tier-2 enable: bootstrap linked $created new companion(s)"
                        )
                    } catch (e: Exception) {
                        org.teslasoft.assistant.preferences.memory.MemoryLog.log(
                            this, "MemorySync", "error", "Tier-2 bootstrap failed: ${e.message}"
                        )
                    }
                }.start()
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        adjustPaddings()
    }

    private fun adjustPaddings() {
        if (Build.VERSION.SDK_INT < 35) return
        try {
            actionBar?.setPadding(
                0,
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.statusBars()).top,
                0,
                0
            )
            val scroll = findViewById<ScrollView>(R.id.scroll)
            scroll?.setPadding(
                0,
                0,
                0,
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom + pxToDp(24)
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
