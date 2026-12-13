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

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.WindowInsets
import android.view.ViewGroup
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.Job
import org.teslasoft.assistant.logexport.LogExportSources
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.elevation.SurfaceColors
import com.google.android.material.materialswitch.MaterialSwitch
import org.teslasoft.assistant.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.Logger
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.util.ErrorLogChatLinks
import org.teslasoft.assistant.ui.util.LogSearch
import org.teslasoft.assistant.ui.util.LogSearchBar
import org.teslasoft.assistant.ui.util.ScreenChrome

class LogsActivity : SettingsPageActivity() {

    companion object {
        /** An Error Log entry header immediately followed by the database-
         *  health tag (§15.15). Group 1 is the "[timestamp]" portion —
         *  exactly the part the owner wants rendered in red. The optional
         *  seconds / AM-PM pieces mirror Logger's header-matching regex so
         *  entries from older formats still match. */
        private val HEALTH_HEADER = Regex(
            "(?m)^(\\[\\d{4}-\\d{2}-\\d{2} \\d{1,2}:\\d{2}(?::\\d{2})?(?: [AP]M)?]) \\[DatabaseHealth]"
        )

        /** A whole "Outcome: Incomplete" or "Outcome: Empty" line in a Response
         *  Lifecycle entry — the outcomes the owner wants in red, so a cut-off
         *  or empty reply is easy to spot. Stopped, Cancelled and Complete stay
         *  the default color, which keeps them visually distinct from a failure. */
        private val LIFECYCLE_RED_OUTCOME = Regex("(?m)^Outcome: (?:Incomplete|Empty)$")


    }

    /**
     * Response Lifecycle rendering: color every "Outcome: Incomplete" and
     * "Outcome: Empty" line red. Nothing else is recolored, so intentional
     * Stopped/Cancelled outcomes and normal Complete outcomes remain plain and
     * clearly not failures.
     */
    private fun renderLifecycleLog(raw: String): CharSequence {
        if (raw.isEmpty() ||
            (!raw.contains("Outcome: Incomplete") && !raw.contains("Outcome: Empty"))
        ) return raw
        return try {
            val spannable = android.text.SpannableString(raw)
            val red = com.google.android.material.color.MaterialColors.getColor(this@LogsActivity, R.attr.appLogErrorTextColor, "appLogErrorTextColor")
            for (match in LIFECYCLE_RED_OUTCOME.findAll(raw)) {
                spannable.setSpan(
                    android.text.style.ForegroundColorSpan(red),
                    match.range.first, match.range.last + 1,
                    android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            spannable
        } catch (_: Exception) {
            raw
        }
    }

    /**
     * Error Log rendering (§15.15, owner B13 ruling): database-health lines'
     * date+time render in RED so they stand out when scanning; everything
     * else stays plain. Only the "crash" channel gets this pass.
     */
    private fun renderErrorLog(raw: String, view: TextView): CharSequence {
        // Chat names in a line become links that open the chat (owner design,
        // Nov 18 2026); the marker after each name is never shown.
        val linked = ErrorLogChatLinks.render(raw) { chatId -> openLoggedChat(chatId) }
        if (linked !== raw) view.movementMethod = android.text.method.LinkMovementMethod.getInstance()
        if (linked.isEmpty() || !linked.contains("[DatabaseHealth]")) return linked
        return try {
            val spannable = android.text.SpannableString(linked)
            val red = com.google.android.material.color.MaterialColors.getColor(this@LogsActivity, R.attr.appLogErrorTextColor, "appLogErrorTextColor")
            for (match in HEALTH_HEADER.findAll(linked)) {
                val group = match.groups[1] ?: continue
                spannable.setSpan(
                    android.text.style.ForegroundColorSpan(red),
                    group.range.first, group.range.last + 1,
                    android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            spannable
        } catch (_: Exception) {
            linked
        }
    }

    /** Opens a chat named in the error log, only if it still exists; a chat
     *  deleted since then is left alone. */
    private fun openLoggedChat(chatId: String) {
        lifecycleScope.launch {
            val name = withContext(Dispatchers.IO) {
                try {
                    val list = ChatPreferences.getChatPreferences()
                        .getChatListResult(this@LogsActivity, includeFirstMessage = false)
                    list.chats.firstOrNull { ChatPreferences.storedChatId(it) == chatId }
                        ?.let { it["name"] ?: "" }
                } catch (_: Exception) {
                    null
                }
            } ?: return@launch
            if (isFinishing || isDestroyed) return@launch
            startActivity(
                Intent(this@LogsActivity, ChatActivity::class.java)
                    .putExtra("chatId", chatId)
                    .putExtra("name", name)
                    .setAction(Intent.ACTION_VIEW)
            )
        }
    }

    /**
     * Show this log's title. Every log's header carries the trailing Search
     * icon, so all use the left-aligned icon-aware title.
     */
    private fun setHeader(titleRes: Int) {
        val text = getString(titleRes)
        this.title = text
        activityLogsTitle?.text = text
    }

    /** The current log's stored contents, before ordering/spacing. */
    private fun rawForType(): String = when (logType) {
        "crash" -> Logger.getCrashLog(this)
        "event" -> Logger.getEventLog(this)
        "memory" -> Logger.getMemoryLog(this)
        "performance" -> Logger.getPerformanceLog(this)
        "whisper_perf" -> Logger.getWhisperPerfLog(this)
        "memory_usage" -> Logger.getMemoryUsageLog(this)
        "provider_fail" -> Logger.getProviderFailLog(this)
        "response_lifecycle" -> Logger.getResponseLifecycleLog(this)
        "image_gen_errors" -> Logger.getImageGenErrorsLog(this)
        "image_gen" -> Logger.getImageGenLog(this)
        "tts_lifecycle" -> Logger.getTtsLifecycleLog(this)
        Logger.SYSTEM_LOG_TYPE -> Logger.getSystemLog(this)
        Logger.INDEXING_LOG_TYPE -> Logger.getIndexingLog(this)
        else -> ""
    }

    private var renderJob: Job? = null
    private var stored = emptyList<String>()
    private var showCopy = true

    private fun renderLog() {
        renderJob?.cancel()
        val source = stored
        val newest = newestFirst
        val query = searchBar?.query.orEmpty()
        val links = logType == "crash"
        renderJob = lifecycleScope.launch {
            val rows = withContext(Dispatchers.Default) {
                val ordered = if (newest) source.asReversed() else source
                val plain = ordered.map { if (links && "[chat:" in it) ErrorLogChatLinks.parse(it).first else it }
                val visible = LogSearch.matchingIndices(plain, query)
                Rows(ordered, plain, Logger.repeatedRows(ordered, visible))
            }
            displayed = rows.plain
            logEntries?.adapter = rows
            btnCopyLog?.isEnabled = true
        }
    }

    private class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val text: TextView = view.findViewById(R.id.log_entry_text)
        val movement = text.movementMethod
        val copy: MaterialButton = view.findViewById(R.id.btn_log_entry_copy)
    }

    private inner class Rows(val entries: List<String>, val plain: List<String>, val visible: List<Pair<Int, Int>>) :
        RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = visible.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(layoutInflater.inflate(R.layout.view_log_entry, parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val (index, copies) = visible[position]
            val entry = entries[index]
            holder.text.movementMethod = holder.movement
            val rendered = when (logType) {
                "crash" -> renderErrorLog(entry, holder.text)
                "response_lifecycle" -> renderLifecycleLog(entry)
                else -> entry
            }
            holder.text.text = highlightHeadline(rendered)
            if (copies > 1) holder.text.append("\n× $copies")
            holder.copy.visibility = if (showCopy) View.VISIBLE else View.GONE
            holder.copy.setOnClickListener {
                copyEntries(plain, index)
            }
        }
    }

    private fun highlightHeadline(text: CharSequence): CharSequence {
        val range = Logger.errorHeadline(text.toString()) ?: return text
        val red = com.google.android.material.color.MaterialColors.getColor(
            this, R.attr.appLogErrorTextColor, "appLogErrorTextColor")
        return android.text.SpannableString(text).apply {
            setSpan(android.text.style.ForegroundColorSpan(red), range.first, range.last + 1,
                android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun copyEntries(entries: List<String>, index: Int? = null) {
        lifecycleScope.launch {
            val content = withContext(Dispatchers.Default) {
                val key = index?.let { Logger.entryMinuteKey(entries[it]) }
                when {
                    index == null -> entries.joinToString("\n\n")
                    key == null -> entries[index]
                    else -> entries.filter { Logger.entryMinuteKey(it) == key }.joinToString("\n\n")
                }
            }
            if (content.isBlank()) Toast.makeText(this@LogsActivity, R.string.label_log_empty, Toast.LENGTH_SHORT).show()
            else if (!copyToClipboard(content)) openExport()
        }
    }

    /** Copies [content]; false when the phone refused it (too large for the
     *  clipboard), with nothing shown. */
    private fun copyToClipboard(content: String): Boolean {
        // Copy to the clipboard so the user can paste the log to a developer
        // or coding bot before clearing it. Local-only — the stored log
        // already excludes secrets (see ERROR_CODES.md).
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        try {
            clipboard.setPrimaryClip(ClipData.newPlainText(this.title ?: "log", content))
        } catch (_: RuntimeException) {
            return false
        }
        Toast.makeText(this, R.string.label_log_copied, Toast.LENGTH_SHORT).show()
        return true
    }

    /** Clipboard overflow uses the same complete-record export as the header. */
    private fun openExport() {
        startActivity(Intent(this, LogExportActivity::class.java).putExtra("source", logType))
    }

    private var btnClearLog: MaterialButton? = null
    private var btnCopyLog: MaterialButton? = null
    private var btnBack: ImageButton? = null
    private var btnVoiceAdvanced: ImageButton? = null
    private var actionBar: ConstraintLayout? = null
    private var activityLogsTitle: TextView? = null
    private var btnLogSearch: ImageButton? = null
    private var searchBar: LogSearchBar? = null
    private var switchNewestFirst: MaterialSwitch? = null
    private var logEntries: RecyclerView? = null
    private var displayed = emptyList<String>()
    private var logType = ""
    private var newestFirst = true
    private var root: ConstraintLayout? = null
    private var preferences: Preferences? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)

        setContentView(R.layout.activity_logs)

        logType = intent.extras?.getString("type").toString()

        btnClearLog = findViewById(R.id.btn_clear_log)
        btnCopyLog = findViewById(R.id.btn_copy_log)
        btnBack = findViewById(R.id.btn_back)
        btnVoiceAdvanced = findViewById(R.id.btn_voice_advanced)
        actionBar = findViewById(R.id.action_bar)
        activityLogsTitle = findViewById(R.id.activity_logs_title)
        btnLogSearch = findViewById(R.id.btn_log_search)
        switchNewestFirst = findViewById(R.id.switch_newest_first)
        logEntries = findViewById(R.id.log_entries)
        logEntries?.layoutManager = LinearLayoutManager(this)
        val source = LogExportSources.all.firstOrNull { it.id == logType }
        if (source == null) { finish(); return }
        setHeader(source.title)
        btnBack?.setOnClickListener { finish() }
        btnClearLog?.isEnabled = false
        btnCopyLog?.isEnabled = false
        btnCopyLog?.setOnClickListener { copyEntries(displayed) }
        switchNewestFirst?.isEnabled = false
        if (logType == "event") {
            btnVoiceAdvanced?.visibility = View.VISIBLE
            btnVoiceAdvanced?.setOnClickListener {
                startActivity(Intent(this, VoiceAdvancedSettingsActivity::class.java))
            }
        }
        root = findViewById(R.id.root)
        searchBar = LogSearchBar(
            findViewById(R.id.root),
            findViewById(R.id.log_search_panel),
            findViewById(R.id.log_search_field)
        ) { if (preferences != null) renderLog() }
        btnLogSearch?.setOnClickListener { searchBar?.toggle() }
        findViewById<ImageButton>(R.id.btn_export_logs).setOnClickListener { openExport() }

        val chatId = intent.getStringExtra("chatId").orEmpty()
        lifecycleScope.launch {
            val prefs = withContext(Dispatchers.IO) {
                val prefs = Preferences.getPreferences(this@LogsActivity, chatId)
                val entries = Logger.entriesForDisplay(rawForType(), false)
                Triple(prefs, entries, prefs.getLogsNewestFirst())
            }
            preferences = prefs.first
            stored = prefs.second
            newestFirst = prefs.third
            showCopy = preferences?.getShowLogCopyButtons() ?: true
            switchNewestFirst?.isChecked = newestFirst
            switchNewestFirst?.isEnabled = true
            switchNewestFirst?.setOnCheckedChangeListener { _, checked ->
                newestFirst = checked
                preferences?.setLogsNewestFirst(checked)
                renderLog()
            }
            reloadAmoled()
            renderLog()
            btnClearLog?.isEnabled = true
            wireClear()
        }
    }

    private fun wireClear() {
        btnClearLog?.setOnClickListener {
            MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                .setTitle(R.string.label_clear_log)
                .setMessage(R.string.msg_clear_log_confirm)
                .setPositiveButton(R.string.yes) { _, _ ->
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) {
                            when (logType) {
                                "crash" -> Logger.clearCrashLog(this@LogsActivity)
                                "event" -> Logger.clearEventLog(this@LogsActivity)
                                "memory" -> Logger.clearMemoryLog(this@LogsActivity)
                                "performance" -> Logger.clearPerformanceLog(this@LogsActivity)
                                "whisper_perf" -> Logger.clearWhisperPerfLog(this@LogsActivity)
                                "memory_usage" -> Logger.clearMemoryUsageLog(this@LogsActivity)
                                "provider_fail" -> Logger.clearProviderFailLog(this@LogsActivity)
                                "response_lifecycle" -> Logger.clearResponseLifecycleLog(this@LogsActivity)
                                "image_gen_errors" -> Logger.clearImageGenErrorsLog(this@LogsActivity)
                                "image_gen" -> Logger.clearImageGenLog(this@LogsActivity)
                                "tts_lifecycle" -> Logger.clearTtsLifecycleLog(this@LogsActivity)
                                Logger.SYSTEM_LOG_TYPE -> Logger.clearSystemLog(this@LogsActivity)
                                Logger.INDEXING_LOG_TYPE -> Logger.clearIndexingLog(this@LogsActivity)
                            }
                            Logger.entriesForDisplay(rawForType(), false)
                        }.let { stored = it }
                        renderLog()
                    }
                }
                .setNegativeButton(R.string.no) { _, _ -> }
                .show()
        }

    }

    override fun onResume() {
        super.onResume()
        reloadAmoled()
    }

    private fun reloadAmoled() {
        try {
            if (isDarkThemeEnabled() && preferences?.getAmoledPitchBlack()!!) {
                window.setBackgroundDrawableResource(R.color.amoled_window_background)
                root?.setBackgroundColor(ResourcesCompat.getColor(resources, R.color.amoled_window_background, theme))
                actionBar?.setBackgroundColor(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
                val tint = ColorStateList.valueOf(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
                btnBack?.backgroundTintList = tint
                btnVoiceAdvanced?.backgroundTintList = tint
                btnLogSearch?.backgroundTintList = tint
                findViewById<ImageButton>(R.id.btn_export_logs).backgroundTintList = tint
                findViewById<android.view.View>(R.id.log_search_panel)
                    ?.setBackgroundColor(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
            } else {
                root?.setBackgroundColor(SurfaceColors.SURFACE_0.getColor(this))
                ScreenChrome.apply(this, actionBar, btnBack, btnVoiceAdvanced, btnLogSearch, findViewById(R.id.btn_export_logs))
                ScreenChrome.applyHeaderPanel(this, findViewById(R.id.log_search_panel))
            }
        } catch (_: Exception) {
            root?.setBackgroundColor(SurfaceColors.SURFACE_0.getColor(this))
            ScreenChrome.apply(this, actionBar, btnBack, btnVoiceAdvanced, btnLogSearch, findViewById(R.id.btn_export_logs))
            ScreenChrome.applyHeaderPanel(this, findViewById(R.id.log_search_panel))
        }
    }

    /** Edge-to-edge (API 35+): the header extends under the status bar and
     *  the bottom actions clear the navigation bar, as on the other settings
     *  screens. */
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Build.VERSION.SDK_INT < 35) return
        try {
            val insets = window.decorView.rootWindowInsets
            actionBar?.setPadding(0, insets.getInsets(WindowInsets.Type.statusBars()).top, 0, 0)
            val params = btnClearLog?.layoutParams as? ConstraintLayout.LayoutParams ?: return
            params.bottomMargin = (24 * resources.displayMetrics.density).toInt() +
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            btnClearLog?.layoutParams = params
        } catch (_: Exception) { /* Window insets are not available yet. */ }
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
}
