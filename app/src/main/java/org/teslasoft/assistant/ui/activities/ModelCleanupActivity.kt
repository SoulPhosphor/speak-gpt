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

import org.teslasoft.assistant.ui.style.UiAppearance

import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.repeatOnLifecycle
import org.teslasoft.assistant.tts.api.*
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.FavoriteModelsPreferences
import org.teslasoft.assistant.preferences.ModelPickerScope
import org.teslasoft.assistant.preferences.RecentModelsPreferences
import org.teslasoft.assistant.preferences.models.ClearedSelectedModels
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.models.EndpointCatalogCheck
import org.teslasoft.assistant.preferences.models.ModelCleanupPolicy
import org.teslasoft.assistant.preferences.models.ModelCleanupReferences
import org.teslasoft.assistant.preferences.models.ModelCleanupReferencesLoader
import org.teslasoft.assistant.preferences.models.ModelCleanupReport
import org.teslasoft.assistant.preferences.models.ModelCleanupReportStore
import org.teslasoft.assistant.preferences.models.ModelIdentity
import org.teslasoft.assistant.providers.ModelCatalogAvailabilityClient
import org.teslasoft.assistant.theme.ThemeManager
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Saved, user-triggered availability report for Favorites, Recent models,
 *  Model Rules, saved TTS models and the background jobs' selected models. */
class ModelCleanupActivity : SettingsPageActivity() {

    private data class ScreenData(
        val references: ModelCleanupReferences,
        val report: ModelCleanupReport,
        val endpointLabels: Map<String, String>,
        /** Jobs' selected models the latest check found unavailable and cleared. */
        val cleared: List<ClearedSelectedModels.Entry> = emptyList()
    )

    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null
    private var textUnchecked: TextView? = null
    private var textGenerated: TextView? = null
    private var btnCheck: MaterialButton? = null
    private var progress: View? = null
    private var favoritesContainer: LinearLayout? = null
    private var rulesContainer: LinearLayout? = null
    private var noFavorites: TextView? = null
    private var noRules: TextView? = null
    private var btnDeleteFavorites: MaterialButton? = null
    private var btnDeleteRules: MaterialButton? = null
    private var recentsContainer: LinearLayout? = null
    private var noRecents: TextView? = null
    private var btnDeleteRecents: MaterialButton? = null
    private var clearedContainer: LinearLayout? = null
    private var noCleared: TextView? = null

    private var ttsContainer: LinearLayout? = null
    private var noTts: TextView? = null
    private var btnDeleteTts: MaterialButton? = null
    private lateinit var ttsCleanup: TtsModelCleanupViewModel

    private lateinit var reportStore: ModelCleanupReportStore
    private var screenData: ScreenData? = null
    private var scanning = false
    private var refreshGeneration = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_model_cleanup)
        reportStore = ModelCleanupReportStore.get(this)
        bindViews()
        ttsCleanup = ViewModelProvider(this)[TtsModelCleanupViewModel::class.java]
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                ttsCleanup.ui.collect { state ->
                    setScanningUi(scanning || state.busy)
                    state.result?.let { result ->
                        ttsCleanup.consumeResult()
                        val removed = result.getOrNull()
                        if (removed != null) {
                            Toast.makeText(this@ModelCleanupActivity,
                                resources.getQuantityString(R.plurals.model_cleanup_removed_tts,
                                    removed.removed, removed.removed), Toast.LENGTH_SHORT).show()
                            refreshFromLocal()
                            removed.recoveryFailure?.let { showTtsFailure(it) }
                        } else {
                            showTtsFailure((result.exceptionOrNull() as? TtsException)?.failure
                                ?: ttsFailure(TtsFailureKind.REMOVE_FAILED)) { ttsCleanup.remove(state.targets) }
                        }
                    }
                }
            }
        }

        btnBack?.setOnClickListener { finish() }
        btnCheck?.setOnClickListener { runScan() }
        btnDeleteFavorites?.setOnClickListener { confirmDeleteFavorites() }
        btnDeleteRules?.setOnClickListener { confirmDeleteRuleTargets() }
        btnDeleteRecents?.setOnClickListener { confirmDeleteRecents() }
        btnDeleteTts?.setOnClickListener { confirmDeleteTts() }

        // Local-only reconciliation. This is intentionally not a scan.
        refreshFromLocal()
    }

    private fun bindViews() {
        actionBar = findViewById(R.id.action_bar)
        btnBack = findViewById(R.id.btn_back)
        textUnchecked = findViewById(R.id.text_unchecked_endpoints)
        textGenerated = findViewById(R.id.text_report_generated)
        btnCheck = findViewById(R.id.btn_check_models)
        progress = findViewById(R.id.model_cleanup_progress)
        favoritesContainer = findViewById(R.id.container_unavailable_favorites)
        rulesContainer = findViewById(R.id.container_unavailable_rules)
        noFavorites = findViewById(R.id.text_no_unavailable_favorites)
        noRules = findViewById(R.id.text_no_unavailable_rules)
        btnDeleteFavorites = findViewById(R.id.btn_delete_all_favorites)
        btnDeleteRules = findViewById(R.id.btn_delete_all_rules)
        recentsContainer = findViewById(R.id.container_unavailable_recents)
        noRecents = findViewById(R.id.text_no_unavailable_recents)
        btnDeleteRecents = findViewById(R.id.btn_delete_all_recents)
        clearedContainer = findViewById(R.id.container_cleared_selected)
        noCleared = findViewById(R.id.text_no_cleared_selected)
        ttsContainer = findViewById(R.id.container_unavailable_tts)
        noTts = findViewById(R.id.text_no_unavailable_tts)
        btnDeleteTts = findViewById(R.id.btn_delete_all_tts)
    }

    private fun refreshFromLocal() {
        val generation = ++refreshGeneration
        lifecycleScope.launch {
            try {
                val data = withContext(Dispatchers.IO) {
                    val references = ModelCleanupReferencesLoader.load(this@ModelCleanupActivity)
                    val saved = reportStore.load()
                    val pruned = ModelCleanupPolicy.prune(saved, references)
                    if (references.isComplete) reportStore.save(pruned)
                    ScreenData(
                        references, pruned, currentEndpointLabels(),
                        ClearedSelectedModels.get(this@ModelCleanupActivity).load()
                    )
                }
                if (generation != refreshGeneration || ttsCleanup.ui.value.busy) return@launch
                screenData = data
                render(data)
                if (!data.references.ttsReadable) showTtsFailure(ttsFailure(TtsFailureKind.STORAGE))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                showCheckFailed()
            }
        }
    }

    /**
     * Silent model-cleanup of hidden reasoning-learning data (owner ruling, Aug
     * 2026): for every endpoint whose catalog was CONCLUSIVELY read this scan,
     * drop the learned reasoning-capability and rejected-level entries for model
     * ids no longer in that catalog. Never runs on an inconclusive (Unchecked)
     * endpoint. It is invisible — no report, no notice — and the data
     * self-heals, so a rare OpenRouter-alias false-drop simply re-learns. Fully
     * best-effort: a failure here never affects the visible cleanup scan.
     */
    private fun purgeStaleReasoningLearning(
        endpoints: Map<String, org.teslasoft.assistant.preferences.dto.ApiEndpointObject>,
        checks: Map<String, EndpointCatalogCheck>
    ) {
        try {
            val prefs = ApiEndpointPreferences.getApiEndpointPreferences(this)
            checks.forEach { (endpointId, check) ->
                if (check !is EndpointCatalogCheck.Checked) return@forEach
                val endpoint = endpoints[endpointId] ?: return@forEach
                val live = check.modelIds
                val prunedRejected = org.teslasoft.assistant.reasoning.RejectedReasoningLevelStore
                    .retainOnly(endpoint.reasoningRejectedLevelsByModel, live)
                val prunedCapability = org.teslasoft.assistant.reasoning.ReasoningCapabilityStore
                    .retainOnly(endpoint.reasoningCapabilityByModel, live)
                var changed = false
                if (prunedRejected != endpoint.reasoningRejectedLevelsByModel) {
                    endpoint.reasoningRejectedLevelsByModel = prunedRejected
                    changed = true
                }
                if (prunedCapability != endpoint.reasoningCapabilityByModel) {
                    endpoint.reasoningCapabilityByModel = prunedCapability
                    changed = true
                }
                if (changed) prefs.setApiEndpoint(this, endpoint)
            }
        } catch (_: Exception) { /* a silent cache clean must never break the scan */ }
    }

    private fun runScan() {
        if (scanning || ttsCleanup.ui.value.busy) return
        scanning = true
        setScanningUi(true)
        lifecycleScope.launch {
            try {
                val data = withContext(Dispatchers.IO) {
                    val references = ModelCleanupReferencesLoader.load(this@ModelCleanupActivity)
                    if (!references.ttsReadable) throw TtsException(ttsFailure(TtsFailureKind.STORAGE))
                    check(references.isComplete) { "Saved model references could not be read." }
                    val endpoints = ApiEndpointPreferences.getApiEndpointPreferences(this@ModelCleanupActivity)
                        .getApiEndpointsList(this@ModelCleanupActivity)
                        .associateBy { it.id }
                    val previous = reportStore.load()
                    val labels = LinkedHashMap(previous.endpointLabels)
                    endpoints.values.forEach { labels[it.id] = endpointDisplayLabel(it) }

                    val targetsByEndpoint = references.allTargets.groupBy { it.endpointId }
                    val checks = coroutineScope {
                        targetsByEndpoint.keys.map { endpointId ->
                            async {
                                endpointId to (endpoints[endpointId]?.let {
                                    ModelCatalogAvailabilityClient.check(
                                        it,
                                        targetsByEndpoint[endpointId]
                                            .orEmpty()
                                            .map { target -> target.modelId }
                                            .toSet(),
                                        references.ttsTargets.filter { target -> target.endpointId == endpointId }
                                            .map { target -> target.modelId }.toSet()
                                    )
                                } ?: EndpointCatalogCheck.Unchecked)
                            }
                        }.awaitAll().toMap()
                    }
                    val report = ModelCleanupPolicy.update(
                        previous = previous,
                        currentTargets = references.allTargets,
                        checks = checks,
                        endpointLabels = labels,
                        generatedAtMillis = System.currentTimeMillis()
                    )
                    reportStore.save(report)
                    // A job's selected model that is unavailable is cleared,
                    // so the user chooses a new one (owner ruling, Nov 8 2026).
                    val cleared = ClearedSelectedModels.findUnavailable(references.selectedTargets, checks)
                    ClearedSelectedModels.get(this@ModelCleanupActivity)
                        .clearAndRemember(this@ModelCleanupActivity, cleared)
                    val textEndpointIds = references.textTargets.map { it.endpointId }.toSet()
                    purgeStaleReasoningLearning(endpoints, checks.filterKeys { it in textEndpointIds })
                    ScreenData(references, report, labels, cleared)
                }
                screenData = data
                render(data)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: TtsException) {
                showTtsFailure(error.failure)
            } catch (_: Exception) {
                showCheckFailed()
            } finally {
                scanning = false
                setScanningUi(ttsCleanup.ui.value.busy)
            }
        }
    }

    private fun showCheckFailed() {
        Toast.makeText(this, R.string.model_cleanup_check_failed, Toast.LENGTH_LONG).show()
    }

    private fun render(data: ScreenData) {
        val report = data.report
        textGenerated?.text = if (report.hasReport) {
            getString(R.string.model_cleanup_report_generated, formatReportTime(report.generatedAtMillis))
        } else {
            getString(R.string.model_cleanup_no_report)
        }

        val uncheckedNotes = report.uncheckedEndpointIds.map { endpointId ->
            getString(
                R.string.model_cleanup_endpoint_unchecked,
                displayLabel(endpointId, data)
            )
        }
        textUnchecked?.apply {
            visibility = if (uncheckedNotes.isEmpty()) View.GONE else View.VISIBLE
            text = uncheckedNotes.joinToString("\n\n")
        }
        renderCleared(data)
        val unavailableRecents = data.references.recentTargets.intersect(report.unavailable)
        renderGroups(recentsContainer, unavailableRecents, data)
        noRecents?.visibility = if (unavailableRecents.isEmpty()) View.VISIBLE else View.GONE
        btnDeleteRecents?.visibility = if (unavailableRecents.isEmpty()) View.GONE else View.VISIBLE
        val unavailableFavorites = data.references.favorites.intersect(report.unavailable)
        val unavailableRules = data.references.ruleTargets.intersect(report.unavailable)
        val unavailableTts = data.references.ttsTargets.intersect(report.unavailable)
        renderGroups(favoritesContainer, unavailableFavorites, data)
        renderGroups(rulesContainer, unavailableRules, data)
        renderGroups(ttsContainer, unavailableTts, data)
        noTts?.visibility = if (data.references.ttsReadable && unavailableTts.isEmpty()) View.VISIBLE else View.GONE
        btnDeleteTts?.visibility = if (unavailableTts.isEmpty()) View.GONE else View.VISIBLE
        btnDeleteTts?.isEnabled = data.references.isComplete && !scanning && !ttsCleanup.ui.value.busy
        noFavorites?.visibility = if (unavailableFavorites.isEmpty()) View.VISIBLE else View.GONE
        noRules?.visibility = if (unavailableRules.isEmpty()) View.VISIBLE else View.GONE
        btnDeleteFavorites?.visibility = if (unavailableFavorites.isEmpty()) View.GONE else View.VISIBLE
        btnDeleteRules?.visibility = if (unavailableRules.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun renderGroups(
        container: LinearLayout?,
        targets: Set<ModelIdentity>,
        data: ScreenData
    ) {
        val parent = container ?: return
        parent.removeAllViews()
        targets.groupBy { it.endpointId }
            .toList()
            .sortedBy { (endpointId, _) -> displayLabel(endpointId, data).lowercase(Locale.getDefault()) }
            .forEach { (endpointId, models) ->
                parent.addView(TextView(this, null, 0, R.style.Widget_App_Row_Title).apply {
                    text = displayLabel(endpointId, data)
                    setPadding(UiAppearance.pixels(this@ModelCleanupActivity.resources, R.dimen.preserved_runtime_model_cleanup_activity_appearance_1), UiAppearance.pixels(this@ModelCleanupActivity.resources, R.dimen.preserved_runtime_model_cleanup_activity_spacing_1), UiAppearance.pixels(this@ModelCleanupActivity.resources, R.dimen.preserved_runtime_model_cleanup_activity_appearance_2), UiAppearance.pixels(this@ModelCleanupActivity.resources, R.dimen.preserved_runtime_model_cleanup_activity_spacing_2))
                })
                models.sortedBy { it.modelId.lowercase(Locale.getDefault()) }.forEach { target ->
                    parent.addView(TextView(this, null, 0, R.style.Widget_App_Row_Subtitle).apply {
                        text = target.modelId
                        setPadding(UiAppearance.pixels(this@ModelCleanupActivity.resources, R.dimen.preserved_runtime_model_cleanup_activity_spacing_3), UiAppearance.pixels(this@ModelCleanupActivity.resources, R.dimen.preserved_runtime_model_cleanup_activity_spacing_4), UiAppearance.pixels(this@ModelCleanupActivity.resources, R.dimen.preserved_runtime_model_cleanup_activity_appearance_3), UiAppearance.pixels(this@ModelCleanupActivity.resources, R.dimen.preserved_runtime_model_cleanup_activity_spacing_5))
                    })
                }
            }
    }

    private fun confirmDeleteFavorites() {
        val data = screenData ?: return
        val targets = data.references.favorites.intersect(data.report.unavailable)
        if (targets.isEmpty()) return
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.model_cleanup_delete_favorites_confirm_title)
            .setMessage(R.string.model_cleanup_delete_favorites_confirm_message)
            .setPositiveButton(R.string.model_cleanup_delete_all) { _, _ ->
                lifecycleScope.launch {
                    // Removed from every list that holds it (chat, Summarizer,
                    // Memory Scanner); counted once per model.
                    val removed = withContext(Dispatchers.IO) {
                        val removedAny = ModelPickerScope.entries
                            .filter { it != ModelPickerScope.IMAGE_GENERATION }
                            .sumOf { scope ->
                                FavoriteModelsPreferences.getPreferences(this@ModelCleanupActivity, scope)
                                    .removeFavoriteModels(targets)
                            }
                        if (removedAny > 0) targets.size else 0
                    }
                    Toast.makeText(
                        this@ModelCleanupActivity,
                        resources.getQuantityString(
                            R.plurals.model_cleanup_removed_favorites,
                            removed,
                            removed
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                    refreshFromLocal()
                }
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ -> }
            .show()
    }

    private fun renderCleared(data: ScreenData) {
        val container = clearedContainer ?: return
        container.removeAllViews()
        data.cleared.forEach { entry ->
            val text = getString(
                when (entry.scope) {
                    ModelPickerScope.SUMMARIZER -> R.string.model_cleanup_cleared_summarizer
                    ModelPickerScope.MEMORY_CONTEXT_HELPER -> R.string.model_cleanup_cleared_memory_context_helper
                    else -> R.string.model_cleanup_cleared_memory_scanner
                },
                entry.target.modelId, displayLabel(entry.target.endpointId, data)
            )
            container.addView(TextView(this, null, 0, R.style.Widget_App_ModelCleanup_ClearedLine).apply {
                this.text = text
            })
        }
        noCleared?.visibility = if (data.cleared.isEmpty()) View.VISIBLE else View.GONE
    }

    /** Removes every listed unavailable model from every job's Recent list. */
    private fun confirmDeleteRecents() {
        // Never against an old report while a new check is running.
        if (scanning || ttsCleanup.ui.value.busy) return
        val data = screenData ?: return
        val targets = data.references.recentTargets.intersect(data.report.unavailable)
        if (targets.isEmpty()) return
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.model_cleanup_delete_recents_confirm_title)
            .setMessage(R.string.model_cleanup_delete_recents_confirm_message)
            .setPositiveButton(R.string.model_cleanup_delete_all) { _, _ ->
                if (scanning) return@setPositiveButton
                lifecycleScope.launch {
                    val removed = withContext(Dispatchers.IO) {
                        ModelPickerScope.entries
                            .filter { it != ModelPickerScope.IMAGE_GENERATION }
                            .forEach { scope ->
                                val recents = RecentModelsPreferences(this@ModelCleanupActivity, scope)
                                targets.forEach(recents::remove)
                            }
                        targets.size
                    }
                    Toast.makeText(
                        this@ModelCleanupActivity,
                        resources.getQuantityString(R.plurals.model_cleanup_removed_recents, removed, removed),
                        Toast.LENGTH_SHORT
                    ).show()
                    refreshFromLocal()
                }
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ -> }
            .show()
    }

    private fun confirmDeleteRuleTargets() {
        val data = screenData ?: return
        val targets = data.references.ruleTargets.intersect(data.report.unavailable)
        if (targets.isEmpty()) return
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.model_cleanup_delete_rules_confirm_title)
            .setMessage(R.string.model_cleanup_delete_rules_confirm_message)
            .setPositiveButton(R.string.model_cleanup_delete_all) { _, _ ->
                lifecycleScope.launch {
                    val removed = withContext(Dispatchers.IO) {
                        if (!MemoryStore.isProvisioned(this@ModelCleanupActivity)) 0
                        else MemoryStore.getInstance(this@ModelCleanupActivity)
                            .removeModelTargets(targets)
                            .removedTargets
                    }
                    Toast.makeText(
                        this@ModelCleanupActivity,
                        resources.getQuantityString(
                            R.plurals.model_cleanup_removed_rule_targets,
                            removed,
                            removed
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                    refreshFromLocal()
                }
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ -> }
            .show()
    }

    private fun confirmDeleteTts() {
        val data = screenData ?: return
        if (!data.references.isComplete || scanning || ttsCleanup.ui.value.busy) return
        val targets = data.references.ttsTargets.intersect(data.report.unavailable)
        if (targets.isEmpty()) return
        val actions = layoutInflater.inflate(R.layout.dialog_two_actions_cancel_first, null)
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.model_cleanup_delete_tts_confirm_title)
            .setMessage(R.string.model_cleanup_delete_tts_confirm_message)
            .setView(actions).create()
        actions.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dialog.dismiss() }
        }
        actions.findViewById<MaterialButton>(R.id.btn_dialog_primary_action).apply {
            setText(R.string.btn_ok)
            setOnClickListener {
                dialog.dismiss()
                ttsCleanup.remove(targets)
            }
        }
        dialog.show()
    }

    private fun ttsFailure(kind: TtsFailureKind) = TtsFailure(TtsOperation.MODELS, TtsTarget(""), "", kind)

    private fun showTtsFailure(failure: TtsFailure, retry: () -> Unit = {}) {
        TtsVoiceDialogs.show(this, "", failure, retry)
    }

    private fun setScanningUi(active: Boolean) {
        btnCheck?.isEnabled = !active
        btnDeleteFavorites?.isEnabled = !active
        btnDeleteRules?.isEnabled = !active
        btnDeleteRecents?.isEnabled = !active
        btnDeleteTts?.isEnabled = !active && screenData?.references?.isComplete == true
        progress?.visibility = if (active) View.VISIBLE else View.GONE
    }

    private fun currentEndpointLabels(): Map<String, String> = try {
        ApiEndpointPreferences.getApiEndpointPreferences(this)
            .getApiEndpointsList(this)
            .associate { it.id to endpointDisplayLabel(it) }
    } catch (_: Exception) {
        emptyMap()
    }

    private fun endpointDisplayLabel(endpoint: ApiEndpointObject): String = when {
        endpoint.provider.isNotBlank() &&
            !endpoint.provider.equals(endpoint.label, ignoreCase = true) ->
            "${endpoint.provider} — ${endpoint.label}"
        endpoint.label.isNotBlank() -> endpoint.label
        endpoint.provider.isNotBlank() -> endpoint.provider
        else -> endpoint.id
    }

    private fun displayLabel(endpointId: String, data: ScreenData): String =
        data.endpointLabels[endpointId]
            ?: data.report.endpointLabels[endpointId]
            ?: getString(R.string.model_cleanup_unknown_endpoint)

    private fun formatReportTime(epochMillis: Long): String =
        DateTimeFormatter.ofPattern("MMMM d, yyyy h:mm a", Locale.getDefault())
            .format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Build.VERSION.SDK_INT < 35) return
        try {
            actionBar?.setPadding(
                UiAppearance.pixels(this@ModelCleanupActivity.resources, R.dimen.preserved_runtime_model_cleanup_activity_appearance_4),
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.statusBars()).top,
                UiAppearance.pixels(this@ModelCleanupActivity.resources, R.dimen.preserved_runtime_model_cleanup_activity_appearance_5),
                UiAppearance.pixels(this@ModelCleanupActivity.resources, R.dimen.preserved_runtime_model_cleanup_activity_appearance_6)
            )
            findViewById<ScrollView>(R.id.scroll)?.setPadding(
                UiAppearance.pixels(this@ModelCleanupActivity.resources, R.dimen.preserved_runtime_model_cleanup_activity_appearance_7),
                UiAppearance.pixels(this@ModelCleanupActivity.resources, R.dimen.preserved_runtime_model_cleanup_activity_appearance_8),
                UiAppearance.pixels(this@ModelCleanupActivity.resources, R.dimen.preserved_runtime_model_cleanup_activity_appearance_9),
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom + UiAppearance.pixels(this@ModelCleanupActivity.resources, R.dimen.preserved_runtime_model_cleanup_activity_spacing_6)
            )
        } catch (_: Exception) { }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

}
