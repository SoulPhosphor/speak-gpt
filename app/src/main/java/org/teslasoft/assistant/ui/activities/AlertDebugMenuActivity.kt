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

import org.teslasoft.assistant.ui.util.ScreenChrome

import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.elevation.SurfaceColors
import com.google.android.material.materialswitch.MaterialSwitch
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.chat.ResizeTrace

/**
 * The "Alerts, Errors & Logs" screen, opened from the single full-width tile
 * under the Debug header in Settings. Holds the NON-audio diagnostics: the
 * model-error toggles, every log's recording toggle and retention fields, and
 * a shortcut row down to Audio Debugging (where everything microphone/voice
 * related lives). The audio toggles (VAD logging, Audio Health, transcription
 * chime) moved out to [AudioDebuggingActivity] so audio settings sit together
 * under Voice; the "open this log" rows moved out to [LogCabinActivity]
 * (owner instruction, Aug 16 2026) so every log lives in one place, reached
 * from its own Settings row. Only the toggle/retention configuration for each
 * log stays here.
 *
 * Deliberately NOT tiles: the error toggles read better as inline switch rows
 * (label + description), and the shortcut row reads better as a plain
 * "label >" row that opens the target when tapped.
 *
 * The error toggles are global preferences (one error policy per app); chatId
 * is only threaded through so the destination screens keep the same intent
 * contract they had when launched from Settings.
 */
class AlertDebugMenuActivity : SettingsPageActivity() {

    private var preferences: Preferences? = null
    private var chatId = ""

    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null

    private var switchMemoryDebug: MaterialSwitch? = null
    private var switchWhisperPerf: MaterialSwitch? = null
    private var switchMemoryUsage: MaterialSwitch? = null
    // Per-log retention blanks (owner spec, July 23 2026). Each of the three
    // configurable logs has its own "Maximum Logs Saved" + "Maximum Days Saved".
    private var fieldMemoryMaxLogs: EditText? = null
    private var fieldMemoryMaxDays: EditText? = null
    private var fieldWhisperMaxLogs: EditText? = null
    private var fieldWhisperMaxDays: EditText? = null
    private var fieldMemUsageMaxLogs: EditText? = null
    private var fieldMemUsageMaxDays: EditText? = null
    // Provider Failure Log (owner ruling, July 31 2026).
    private var switchLogChatFailures: MaterialSwitch? = null
    private var fieldProviderFailMaxLogs: EditText? = null
    private var fieldProviderFailMaxDays: EditText? = null
    // Response Lifecycle Log: toggle and its own retention pair.
    private var switchResponseLifecycle: MaterialSwitch? = null
    private var fieldResponseLifecycleMaxLogs: EditText? = null
    private var fieldResponseLifecycleMaxDays: EditText? = null
    // Text to Speech lifecycle logging: toggle and its own retention pair.
    private var switchTtsLifecycle: MaterialSwitch? = null
    private var switchKeyboardChatDebugging: MaterialSwitch? = null
    private var switchKeyboardDocumentDebugging: MaterialSwitch? = null
    private var fieldTtsLifecycleMaxLogs: EditText? = null
    private var fieldTtsLifecycleMaxDays: EditText? = null
    private var switchIndexingErrorDetails: MaterialSwitch? = null
    private var switchIndexingActivity: MaterialSwitch? = null
    private var switchIndexingDetailed: MaterialSwitch? = null
    private var fieldIndexingLogMaxLogs: EditText? = null
    private var fieldIndexingLogMaxDays: EditText? = null
    private var switchSystemLogging: MaterialSwitch? = null
    private var fieldSystemLogMaxLogs: EditText? = null
    private var fieldSystemLogMaxDays: EditText? = null
    // Image generation logs (image-generation-rebuild-plan.md §13): the two
    // recording toggles and the success log's own retention pair, where
    // ZERO means unlimited (only these two fields — never the error logs).
    private var switchImageGenErrors: MaterialSwitch? = null
    private var switchSuccessfulImageTracking: MaterialSwitch? = null
    private var fieldImageGenMaxInfo: EditText? = null
    private var fieldImageGenMaxDays: EditText? = null
    // Shortcut down to the audio-only diagnostics, so a user who lands here
    // looking for VAD logging doesn't have to know it lives under Voice.
    private var rowAudioDebugging: LinearLayout? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_alert_debug_menu)

        chatId = intent.extras?.getString("chatId", "") ?: ""
        preferences = Preferences.getPreferences(this, chatId)

        bindViews()
        applyTheme()
        loadValues()
        initLogic()
    }

    private fun bindViews() {
        actionBar = findViewById(R.id.action_bar)
        btnBack = findViewById(R.id.btn_back)

        switchMemoryDebug = findViewById(R.id.switch_memory_debug)
        switchWhisperPerf = findViewById(R.id.switch_whisper_perf)
        switchMemoryUsage = findViewById(R.id.switch_memory_usage)
        fieldMemoryMaxLogs = findViewById(R.id.field_memory_max_logs)
        fieldMemoryMaxDays = findViewById(R.id.field_memory_max_days)
        fieldWhisperMaxLogs = findViewById(R.id.field_whisper_max_logs)
        fieldWhisperMaxDays = findViewById(R.id.field_whisper_max_days)
        fieldMemUsageMaxLogs = findViewById(R.id.field_memusage_max_logs)
        fieldMemUsageMaxDays = findViewById(R.id.field_memusage_max_days)
        switchLogChatFailures = findViewById(R.id.switch_log_chat_failures)
        fieldProviderFailMaxLogs = findViewById(R.id.field_provider_fail_max_logs)
        fieldProviderFailMaxDays = findViewById(R.id.field_provider_fail_max_days)
        switchResponseLifecycle = findViewById(R.id.switch_response_lifecycle)
        fieldResponseLifecycleMaxLogs = findViewById(R.id.field_response_lifecycle_max_logs)
        fieldResponseLifecycleMaxDays = findViewById(R.id.field_response_lifecycle_max_days)
        switchTtsLifecycle = findViewById(R.id.switch_tts_lifecycle)
        switchKeyboardChatDebugging = findViewById(R.id.switch_keyboard_chat_debugging)
        switchKeyboardDocumentDebugging = findViewById(R.id.switch_keyboard_document_debugging)
        fieldTtsLifecycleMaxLogs = findViewById(R.id.field_tts_lifecycle_max_logs)
        fieldTtsLifecycleMaxDays = findViewById(R.id.field_tts_lifecycle_max_days)
        switchIndexingErrorDetails = findViewById(R.id.switch_indexing_error_details)
        switchIndexingActivity = findViewById(R.id.switch_indexing_activity)
        switchIndexingDetailed = findViewById(R.id.switch_indexing_detailed)
        fieldIndexingLogMaxLogs = findViewById(R.id.field_indexing_log_max_logs)
        fieldIndexingLogMaxDays = findViewById(R.id.field_indexing_log_max_days)
        switchSystemLogging = findViewById(R.id.switch_system_logging)
        fieldSystemLogMaxLogs = findViewById(R.id.field_system_log_max_logs)
        fieldSystemLogMaxDays = findViewById(R.id.field_system_log_max_days)
        switchImageGenErrors = findViewById(R.id.switch_image_gen_errors)
        switchSuccessfulImageTracking = findViewById(R.id.switch_successful_image_tracking)
        fieldImageGenMaxInfo = findViewById(R.id.field_image_gen_max_info)
        fieldImageGenMaxDays = findViewById(R.id.field_image_gen_max_days)
        rowAudioDebugging = findViewById(R.id.row_audio_debugging)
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

    private fun loadValues() {
        val p = preferences ?: return
        switchMemoryDebug?.isChecked = p.getMemoryDebugLogging()
        switchWhisperPerf?.isChecked = p.getWhisperPerfLogging()
        switchMemoryUsage?.isChecked = p.getMemoryUsageLogging()

        // Show each log's currently-configured retention. Set BEFORE the
        // text-watchers are wired in initLogic, so seeding the fields never
        // counts as a user edit and never re-saves a default over a real value.
        fieldMemoryMaxLogs?.setText(p.getMemoryLogMaxEntries().toString())
        fieldMemoryMaxDays?.setText(p.getMemoryLogMaxDays().toString())
        fieldWhisperMaxLogs?.setText(p.getWhisperPerfLogMaxEntries().toString())
        fieldWhisperMaxDays?.setText(p.getWhisperPerfLogMaxDays().toString())
        fieldMemUsageMaxLogs?.setText(p.getMemoryUsageLogMaxEntries().toString())
        fieldMemUsageMaxDays?.setText(p.getMemoryUsageLogMaxDays().toString())

        switchLogChatFailures?.isChecked = p.getLogChatFailures()
        fieldProviderFailMaxLogs?.setText(p.getProviderFailLogMaxEntries().toString())
        fieldProviderFailMaxDays?.setText(p.getProviderFailLogMaxDays().toString())

        switchResponseLifecycle?.isChecked = p.getResponseLifecycleLogging()
        fieldResponseLifecycleMaxLogs?.setText(p.getResponseLifecycleLogMaxEntries().toString())
        fieldResponseLifecycleMaxDays?.setText(p.getResponseLifecycleLogMaxDays().toString())

        switchTtsLifecycle?.isChecked = p.getTtsLifecycleLogging()
        switchKeyboardChatDebugging?.isChecked = p.getKeyboardChatInteractionDebugging()
        switchKeyboardDocumentDebugging?.isChecked = p.getKeyboardDocumentInteractionDebugging()
        fieldTtsLifecycleMaxLogs?.setText(p.getTtsLifecycleLogMaxEntries().toString())
        fieldTtsLifecycleMaxDays?.setText(p.getTtsLifecycleLogMaxDays().toString())

        switchIndexingErrorDetails?.isChecked = p.getIndexingErrorDetails()
        switchIndexingActivity?.isChecked = p.getIndexingActivityLogging()
        switchIndexingDetailed?.isChecked = p.getIndexingDetailedDiagnostics()
        fieldIndexingLogMaxLogs?.setText(p.getIndexingLogMaxEntries().toString())
        fieldIndexingLogMaxDays?.setText(p.getIndexingLogMaxDays().toString())
        showIndexingLogRetention(p)

        switchSystemLogging?.isChecked = p.getSystemLogging()
        fieldSystemLogMaxLogs?.setText(p.getSystemLogMaxEntries().toString())
        fieldSystemLogMaxDays?.setText(p.getSystemLogMaxDays().toString())

        switchImageGenErrors?.isChecked = p.getImageGenErrorLogging()
        switchSuccessfulImageTracking?.isChecked = p.getSuccessfulImageTracking()
        fieldImageGenMaxInfo?.setText(p.getImageGenLogMaxEntries().toString())
        fieldImageGenMaxDays?.setText(p.getImageGenLogMaxDays().toString())
    }

    private fun initLogic() {
        val p = preferences ?: return

        btnBack?.setOnClickListener { finish() }

        switchMemoryDebug?.setOnCheckedChangeListener { _, checked -> p.setMemoryDebugLogging(checked) }
        switchWhisperPerf?.setOnCheckedChangeListener { _, checked -> p.setWhisperPerfLogging(checked) }
        switchMemoryUsage?.setOnCheckedChangeListener { _, checked -> p.setMemoryUsageLogging(checked) }

        wireRetentionField(
            fieldMemoryMaxLogs, Preferences.LOG_MAX_ENTRIES_LIMIT,
            { p.getMemoryLogMaxEntries() }, { v -> p.setMemoryLogMaxEntries(v) },
            R.string.dialog_max_logs_exceeded
        )
        wireRetentionField(
            fieldMemoryMaxDays, Preferences.LOG_MAX_DAYS_LIMIT,
            { p.getMemoryLogMaxDays() }, { v -> p.setMemoryLogMaxDays(v) },
            R.string.dialog_max_days_exceeded
        )
        wireRetentionField(
            fieldWhisperMaxLogs, Preferences.LOG_MAX_ENTRIES_LIMIT,
            { p.getWhisperPerfLogMaxEntries() }, { v -> p.setWhisperPerfLogMaxEntries(v) },
            R.string.dialog_max_logs_exceeded
        )
        wireRetentionField(
            fieldWhisperMaxDays, Preferences.LOG_MAX_DAYS_LIMIT,
            { p.getWhisperPerfLogMaxDays() }, { v -> p.setWhisperPerfLogMaxDays(v) },
            R.string.dialog_max_days_exceeded
        )
        wireRetentionField(
            fieldMemUsageMaxLogs, Preferences.LOG_MAX_ENTRIES_LIMIT,
            { p.getMemoryUsageLogMaxEntries() }, { v -> p.setMemoryUsageLogMaxEntries(v) },
            R.string.dialog_max_logs_exceeded
        )
        wireRetentionField(
            fieldMemUsageMaxDays, Preferences.LOG_MAX_DAYS_LIMIT,
            { p.getMemoryUsageLogMaxDays() }, { v -> p.setMemoryUsageLogMaxDays(v) },
            R.string.dialog_max_days_exceeded
        )

        switchLogChatFailures?.setOnCheckedChangeListener { _, checked -> p.setLogChatFailures(checked) }
        wireRetentionField(
            fieldProviderFailMaxLogs, Preferences.LOG_MAX_ENTRIES_LIMIT,
            { p.getProviderFailLogMaxEntries() }, { v -> p.setProviderFailLogMaxEntries(v) },
            R.string.dialog_max_logs_exceeded
        )
        wireRetentionField(
            fieldProviderFailMaxDays, Preferences.LOG_MAX_DAYS_LIMIT,
            { p.getProviderFailLogMaxDays() }, { v -> p.setProviderFailLogMaxDays(v) },
            R.string.dialog_max_days_exceeded
        )
        switchResponseLifecycle?.setOnCheckedChangeListener { _, checked -> p.setResponseLifecycleLogging(checked) }
        wireRetentionField(
            fieldResponseLifecycleMaxLogs, Preferences.LOG_MAX_ENTRIES_LIMIT,
            { p.getResponseLifecycleLogMaxEntries() }, { v -> p.setResponseLifecycleLogMaxEntries(v) },
            R.string.dialog_max_logs_exceeded
        )
        wireRetentionField(
            fieldResponseLifecycleMaxDays, Preferences.LOG_MAX_DAYS_LIMIT,
            { p.getResponseLifecycleLogMaxDays() }, { v -> p.setResponseLifecycleLogMaxDays(v) },
            R.string.dialog_max_days_exceeded
        )
        rowAudioDebugging?.setOnClickListener {
            startActivity(Intent(this, AudioDebuggingActivity::class.java).putExtra("chatId", chatId))
        }

        switchTtsLifecycle?.setOnCheckedChangeListener { _, checked -> p.setTtsLifecycleLogging(checked) }
        switchKeyboardChatDebugging?.setOnCheckedChangeListener { _, checked ->
            p.setKeyboardChatInteractionDebugging(checked)
            ResizeTrace.enabled = checked
        }
        switchKeyboardDocumentDebugging?.setOnCheckedChangeListener { _, checked ->
            p.setKeyboardDocumentInteractionDebugging(checked)
        }
        wireRetentionField(
            fieldTtsLifecycleMaxLogs, Preferences.LOG_MAX_ENTRIES_LIMIT,
            { p.getTtsLifecycleLogMaxEntries() }, { v -> p.setTtsLifecycleLogMaxEntries(v) },
            R.string.dialog_max_logs_exceeded
        )
        wireRetentionField(
            fieldTtsLifecycleMaxDays, Preferences.LOG_MAX_DAYS_LIMIT,
            { p.getTtsLifecycleLogMaxDays() }, { v -> p.setTtsLifecycleLogMaxDays(v) },
            R.string.dialog_max_days_exceeded
        )

        // Conversation indexing logs (Owner, 2026-11-25).
        switchIndexingErrorDetails?.setOnCheckedChangeListener { _, checked -> p.setIndexingErrorDetails(checked) }
        switchIndexingActivity?.setOnCheckedChangeListener { _, checked ->
            p.setIndexingActivityLogging(checked)
            showIndexingLogRetention(p)
        }
        switchIndexingDetailed?.setOnCheckedChangeListener { _, checked ->
            p.setIndexingDetailedDiagnostics(checked)
            showIndexingLogRetention(p)
        }
        wireRetentionField(
            fieldIndexingLogMaxLogs, Preferences.LOG_MAX_ENTRIES_LIMIT,
            { p.getIndexingLogMaxEntries() }, { v -> p.setIndexingLogMaxEntries(v) },
            R.string.dialog_max_logs_exceeded
        )
        wireRetentionField(
            fieldIndexingLogMaxDays, Preferences.LOG_MAX_DAYS_LIMIT,
            { p.getIndexingLogMaxDays() }, { v -> p.setIndexingLogMaxDays(v) },
            R.string.dialog_max_days_exceeded
        )

        switchSystemLogging?.setOnCheckedChangeListener { _, checked -> p.setSystemLogging(checked) }
        wireRetentionField(
            fieldSystemLogMaxLogs, Preferences.LOG_MAX_ENTRIES_LIMIT,
            { p.getSystemLogMaxEntries() }, { v -> p.setSystemLogMaxEntries(v) },
            R.string.dialog_max_logs_exceeded
        )
        wireRetentionField(
            fieldSystemLogMaxDays, Preferences.LOG_MAX_DAYS_LIMIT,
            { p.getSystemLogMaxDays() }, { v -> p.setSystemLogMaxDays(v) },
            R.string.dialog_max_days_exceeded
        )

        // Image generation logs (plan §13).
        switchImageGenErrors?.setOnCheckedChangeListener { _, checked ->
            p.setImageGenErrorLogging(checked)
        }
        switchSuccessfulImageTracking?.setOnCheckedChangeListener { _, checked ->
            p.setSuccessfulImageTracking(checked)
        }
        wireZeroAllowedRetentionField(
            fieldImageGenMaxInfo, Preferences.LOG_MAX_ENTRIES_LIMIT,
            { p.getImageGenLogMaxEntries() }, { v -> p.setImageGenLogMaxEntries(v) },
            R.string.dialog_max_logs_exceeded
        )
        wireZeroAllowedRetentionField(
            fieldImageGenMaxDays, Preferences.LOG_MAX_DAYS_LIMIT,
            { p.getImageGenLogMaxDays() }, { v -> p.setImageGenLogMaxDays(v) },
            R.string.dialog_max_days_exceeded
        )
    }

    /**
     * The Image Generation Log's retention blanks
     * (image-generation-rebuild-plan.md §13): same saved-as-typed and
     * clamp-on-commit behavior as [wireRetentionField], with ONE
     * difference — zero is a valid stored value meaning unlimited. Only
     * these two fields carry that rule; the error logs never do.
     */
    private fun wireZeroAllowedRetentionField(
        targetField: EditText?,
        cap: Int,
        getStored: () -> Int,
        store: (Int) -> Unit,
        overCapMessageRes: Int
    ) {
        val editText = targetField ?: return

        editText.doAfterTextChanged { text ->
            val value = text?.toString()?.toIntOrNull()
            if (value != null && value in 0..cap) store(value)
        }

        val commit = {
            val value = editText.text?.toString()?.toIntOrNull()
            when {
                value == null || value < 0 -> editText.setText(getStored().toString())
                value > cap -> {
                    store(cap)
                    editText.setText(cap.toString())
                    editText.setSelection(editText.text.length)
                    showCapDialog(overCapMessageRes)
                }
                else -> store(value)
            }
        }

        editText.setOnFocusChangeListener { _, hasFocus -> if (!hasFocus) commit() }
        editText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) commit()
            false
        }
    }

    /**
     * Wire one retention blank (owner spec, July 23 2026). "Saved as typed":
     * any in-range value is persisted immediately on each edit. The ceiling is
     * enforced on commit (focus loss / IME Done) rather than mid-keystroke so a
     * dialog can't interrupt typing: a value above [cap] is clamped to [cap],
     * the field updated to show the clamp, the value stored, and the
     * owner-worded single-button dialog shown; a blank or zero field is
     * restored to the stored value. Re-seeding the text with an in-range value
     * can't recurse — the in-range branch never rewrites the field.
     */
    private fun wireRetentionField(
        targetField: EditText?,
        cap: Int,
        getStored: () -> Int,
        store: (Int) -> Unit,
        overCapMessageRes: Int
    ) {
        val editText = targetField ?: return

        editText.doAfterTextChanged { text ->
            val value = text?.toString()?.toIntOrNull()
            if (value != null && value in 1..cap) store(value)
        }

        val commit = {
            val value = editText.text?.toString()?.toIntOrNull()
            when {
                value == null || value < 1 -> editText.setText(getStored().toString())
                value > cap -> {
                    store(cap)
                    editText.setText(cap.toString())
                    editText.setSelection(editText.text.length)
                    showCapDialog(overCapMessageRes)
                }
                else -> store(value)
            }
        }

        editText.setOnFocusChangeListener { _, hasFocus -> if (!hasFocus) commit() }
        editText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) commit()
            false
        }
    }

    /**
     * The owner's single-button ("Okay") over-ceiling notice. Reuses the shared
     * single-action dialog shape (dialog_single_action.xml +
     * App.MaterialAlertDialog): the statement is the dialog TITLE (a single
     * sentence with no separate subtext, per the house dialog rule) and the one
     * primary button dismisses it.
     */
    private fun showCapDialog(messageRes: Int) {
        val view = layoutInflater.inflate(R.layout.dialog_single_action, null)
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(messageRes)
            .setCancelable(true)
            .setView(view)
            .create()
        view.findViewById<MaterialButton>(R.id.btn_dialog_action).apply {
            setText(R.string.okay)
            setOnClickListener { dialog.dismiss() }
        }
        dialog.show()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        ScreenChrome.fitSystemBarsAndKeyboard(
            findViewById<android.view.ViewGroup>(android.R.id.content)?.getChildAt(0),
            actionBar,
            findViewById<android.view.View>(R.id.scroll)
        )
    }

    private fun pxToDp(px: Int): Int {
        val density = resources.displayMetrics.density
        return (px * density).toInt()
    }

    private fun isDarkThemeEnabled(): Boolean {
        return when (resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) {
            Configuration.UI_MODE_NIGHT_YES -> true
            Configuration.UI_MODE_NIGHT_NO -> false
            Configuration.UI_MODE_NIGHT_UNDEFINED -> false
            else -> false
        }
    }

    /** The Indexing Log's retention rows sit beneath its switches and show while either is on (style guide, Number row). */
    private fun showIndexingLogRetention(p: Preferences) {
        val visible = if (p.getIndexingActivityLogging() || p.getIndexingDetailedDiagnostics()) View.VISIBLE else View.GONE
        findViewById<View>(R.id.row_indexing_log_max_logs)?.visibility = visible
        findViewById<View>(R.id.row_indexing_log_max_days)?.visibility = visible
    }

}
