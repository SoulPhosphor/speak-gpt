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

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.constraintlayout.widget.ConstraintLayout
import com.google.gson.Gson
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
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.models.EndpointCatalogCheck
import org.teslasoft.assistant.preferences.models.ModelCleanupPolicy
import org.teslasoft.assistant.preferences.models.ModelCleanupReferences
import org.teslasoft.assistant.preferences.models.ModelCleanupReferencesLoader
import org.teslasoft.assistant.preferences.models.ModelCleanupReport
import org.teslasoft.assistant.preferences.models.ModelCleanupReportStore
import org.teslasoft.assistant.preferences.models.ModelIdentity
import org.teslasoft.assistant.providers.ModelCatalogAvailabilityClient
import org.teslasoft.assistant.providers.ProviderCleanupScanner
import org.teslasoft.assistant.providers.RecentOnlyProvidersStore
import org.teslasoft.assistant.preferences.models.ProviderCleanupFavorite
import org.teslasoft.assistant.preferences.models.ProviderCleanupPolicy
import org.teslasoft.assistant.preferences.models.ProviderCleanupSnapshot
import org.teslasoft.assistant.ui.util.ModelCleanupRemovalDialog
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
        val cleared: List<ClearedSelectedModels.Entry> = emptyList(),
        val providerFavorites: List<ProviderCleanupFavorite> = emptyList(),
        val endpoints: Map<String, ApiEndpointObject> = emptyMap()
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
    private var hintClosedForVisit = false
    private var modifying = false
    private val rowActions = ArrayList<View>()
    private enum class Category { FAVORITES, RECENTS, RULES, TTS }

    private val providerEditor = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) result.data?.let(::applyProviderEditorResult)
        refreshFromLocal()
    }

    private fun isBusy() = scanning || modifying || ttsCleanup.ui.value.busy

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_model_cleanup)
        reportStore = ModelCleanupReportStore.get(this)
        bindViews()
        hintClosedForVisit = savedInstanceState?.getBoolean(STATE_HINT_CLOSED) ?: false
        configureHint()
        ttsCleanup = ViewModelProvider(this)[TtsModelCleanupViewModel::class.java]
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                ttsCleanup.ui.collect { state ->
                    setScanningUi(scanning || modifying || state.busy)
                    state.result?.let { result ->
                        ttsCleanup.consumeResult()
                        val removed = result.getOrNull()
                        if (removed != null) {
                            if (removed.removed > 0) showModelRemovalToast(Category.TTS, state.targets)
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

    private fun configureHint() {
        val hint = findViewById<View>(R.id.model_cleanup_hint)
        val preferences = getSharedPreferences(PREFS_UI_HINTS, MODE_PRIVATE)
        hint.visibility = if (hintClosedForVisit || preferences.getBoolean(KEY_HINT_HIDDEN, false)) {
            View.GONE
        } else {
            View.VISIBLE
        }
        findViewById<MaterialButton>(R.id.btn_close_model_cleanup_hint).setOnClickListener {
            hintClosedForVisit = true
            hint.visibility = View.GONE
        }
        findViewById<MaterialButton>(R.id.btn_hide_model_cleanup_hint).setOnClickListener {
            preferences.edit().putBoolean(KEY_HINT_HIDDEN, true).apply()
            hintClosedForVisit = true
            hint.visibility = View.GONE
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Rotation/process recreation is still the same screen visit. A new
        // entry starts without this state, so Close only lasts for this visit.
        outState.putBoolean(STATE_HINT_CLOSED, hintClosedForVisit)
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
                    val pruned = if (references.isComplete) reportStore.update {
                        ModelCleanupPolicy.prune(it, references)
                    } else reportStore.load()
                    val endpoints = ApiEndpointPreferences.getApiEndpointPreferences(this@ModelCleanupActivity)
                        .getApiEndpointsList(this@ModelCleanupActivity).associateBy { it.id }
                    ScreenData(
                        references, pruned, currentEndpointLabels(),
                        ClearedSelectedModels.get(this@ModelCleanupActivity).load(),
                        ProviderCleanupFavorite.load(this@ModelCleanupActivity), endpoints
                    )
                }
                if (generation != refreshGeneration || isBusy()) return@launch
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
        if (isBusy()) return
        ++refreshGeneration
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
                    val providerFavorites = ProviderCleanupFavorite.load(this@ModelCleanupActivity)
                    val modelReport = ModelCleanupPolicy.update(
                        previous = previous,
                        currentTargets = references.allTargets,
                        checks = checks,
                        endpointLabels = labels,
                        generatedAtMillis = System.currentTimeMillis()
                    )
                    val report = ProviderCleanupScanner.scan(this@ModelCleanupActivity, modelReport, providerFavorites, endpoints)
                    reportStore.save(report)
                    val confirmedRoutes = report.providerSnapshots.keys - report.uncheckedProviderTargets
                    val effectiveChecks = checks.mapValues { (endpointId, check) ->
                        if (check is EndpointCatalogCheck.Checked) check.copy(modelIds = check.modelIds +
                            confirmedRoutes.filter { it.endpointId == endpointId }.map { it.modelId })
                        else check
                    }
                    // A job's selected model that is unavailable is cleared,
                    // so the user chooses a new one (owner ruling, Nov 8 2026).
                    val cleared = ClearedSelectedModels.findUnavailable(references.selectedTargets, effectiveChecks)
                        .filter { it.target in report.unavailable }
                    ClearedSelectedModels.get(this@ModelCleanupActivity)
                        .clearAndRemember(this@ModelCleanupActivity, cleared)
                    val textEndpointIds = references.textTargets.map { it.endpointId }.toSet()
                    purgeStaleReasoningLearning(endpoints, effectiveChecks.filterKeys { it in textEndpointIds })
                    ScreenData(references, report, labels, cleared, providerFavorites, endpoints)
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
                setScanningUi(modifying || ttsCleanup.ui.value.busy)
            }
        }
    }

    private fun showCheckFailed() {
        Toast.makeText(this, R.string.model_cleanup_check_failed, Toast.LENGTH_LONG).show()
    }

    private fun render(data: ScreenData) {
        rowActions.clear()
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
        val providerNotes = report.uncheckedProviderTargets.map { target ->
            getString(R.string.model_cleanup_provider_unchecked, target.modelId)
        }
        textUnchecked?.apply {
            val notes = uncheckedNotes + providerNotes
            visibility = if (notes.isEmpty()) View.GONE else View.VISIBLE
            text = notes.joinToString("\n\n")
        }
        renderCleared(data)
        val unavailableRecents = data.references.recentTargets.intersect(report.unavailable)
        renderGroups(recentsContainer, unavailableRecents, data, Category.RECENTS)
        noRecents?.visibility = if (unavailableRecents.isEmpty()) View.VISIBLE else View.GONE
        btnDeleteRecents?.visibility = if (unavailableRecents.isEmpty()) View.GONE else View.VISIBLE
        val unavailableFavorites = data.references.favorites.intersect(report.unavailable)
        val unavailableRules = data.references.ruleTargets.intersect(report.unavailable)
        val unavailableTts = data.references.ttsTargets.intersect(report.unavailable)
        renderGroups(favoritesContainer, unavailableFavorites, data, Category.FAVORITES)
        renderGroups(rulesContainer, unavailableRules, data, Category.RULES)
        renderGroups(ttsContainer, unavailableTts, data, Category.TTS)
        noTts?.visibility = if (data.references.ttsReadable && unavailableTts.isEmpty()) View.VISIBLE else View.GONE
        btnDeleteTts?.visibility = if (unavailableTts.isEmpty()) View.GONE else View.VISIBLE
        btnDeleteTts?.isEnabled = data.references.isComplete && !scanning && !ttsCleanup.ui.value.busy
        noFavorites?.visibility = if (unavailableFavorites.isEmpty()) View.VISIBLE else View.GONE
        noRules?.visibility = if (unavailableRules.isEmpty()) View.VISIBLE else View.GONE
        btnDeleteFavorites?.visibility = if (unavailableFavorites.isEmpty()) View.GONE else View.VISIBLE
        btnDeleteRules?.visibility = if (unavailableRules.isEmpty()) View.GONE else View.VISIBLE
        val providerCount = renderProviders(data)
        val sections = listOf(
            R.id.section_cleanup_cleared to data.cleared.isNotEmpty(),
            R.id.section_cleanup_favorites to unavailableFavorites.isNotEmpty(),
            R.id.section_cleanup_recents to unavailableRecents.isNotEmpty(),
            R.id.section_cleanup_rules to unavailableRules.isNotEmpty(),
            R.id.section_cleanup_tts to unavailableTts.isNotEmpty(),
            R.id.section_cleanup_providers to (providerCount > 0)
        ).map { (id, populated) -> findViewById<View>(id) to populated }
        findViewById<LinearLayout>(R.id.model_cleanup_sections).apply {
            removeAllViews()
            sections.filter { it.second }.forEach { addView(it.first) }
            sections.filterNot { it.second }.forEach { addView(it.first) }
        }
        setScanningUi(isBusy())
    }

    private fun renderGroups(
        container: LinearLayout?,
        targets: Set<ModelIdentity>,
        data: ScreenData,
        category: Category
    ) {
        val parent = container ?: return
        parent.removeAllViews()
        targets.groupBy { it.endpointId }
            .toList()
            .sortedBy { (endpointId, _) -> displayLabel(endpointId, data).lowercase(Locale.getDefault()) }
            .forEach { (endpointId, models) ->
                parent.addView(TextView(this, null, 0, R.style.Widget_App_ModelCleanup_EndpointHeading).apply {
                    text = displayLabel(endpointId, data)
                })
                models.sortedBy { it.modelId.lowercase(Locale.getDefault()) }.forEach { target ->
                    val row = layoutInflater.inflate(R.layout.view_model_cleanup_model, parent, false)
                    row.findViewById<TextView>(R.id.cleanup_model_name).text = target.modelId
                    row.findViewById<ImageButton>(R.id.cleanup_remove_model).apply {
                        contentDescription = getString(R.string.model_cleanup_remove_one_desc, target.modelId)
                        setOnClickListener {
                            if (!isBusy()) ModelCleanupRemovalDialog.show(this@ModelCleanupActivity, target.modelId) {
                                deleteModels(category, setOf(target))
                            }
                        }
                        rowActions.add(this)
                    }
                    parent.addView(row)
                }
            }
    }

    private fun targetsFor(category: Category, data: ScreenData): Set<ModelIdentity> = when (category) {
        Category.FAVORITES -> data.references.favorites
        Category.RECENTS -> data.references.recentTargets
        Category.RULES -> data.references.ruleTargets
        Category.TTS -> data.references.ttsTargets
    }.intersect(data.report.unavailable)

    private fun confirmDeleteFavorites() = confirmDeleteAll(Category.FAVORITES,
        R.string.model_cleanup_delete_favorites_confirm_title, R.string.model_cleanup_delete_favorites_confirm_message)

    private fun confirmDeleteRecents() = confirmDeleteAll(Category.RECENTS,
        R.string.model_cleanup_delete_recents_confirm_title, R.string.model_cleanup_delete_recents_confirm_message)

    private fun confirmDeleteRuleTargets() = confirmDeleteAll(Category.RULES,
        R.string.model_cleanup_delete_rules_confirm_title, R.string.model_cleanup_delete_rules_confirm_message)

    private fun confirmDeleteTts() = confirmDeleteAll(Category.TTS,
        R.string.model_cleanup_delete_tts_confirm_title, R.string.model_cleanup_delete_tts_confirm_message)

    private fun confirmDeleteAll(category: Category, title: Int, message: Int) {
        val data = screenData ?: return
        if (isBusy() || !data.references.isComplete) return
        val targets = targetsFor(category, data)
        if (targets.isEmpty()) return
        val actions = layoutInflater.inflate(R.layout.dialog_two_actions_cancel_first, null)
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(title).setMessage(message).setView(actions).create()
        actions.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dialog.dismiss() }
        }
        actions.findViewById<MaterialButton>(R.id.btn_dialog_primary_action).apply {
            setText(if (category == Category.TTS) R.string.btn_ok else R.string.model_cleanup_delete_all)
            setOnClickListener { dialog.dismiss(); deleteModels(category, targets) }
        }
        dialog.show()
    }

    private fun deleteModels(category: Category, requested: Set<ModelIdentity>) {
        val data = screenData ?: return
        if (isBusy() || !data.references.isComplete) return
        val targets = requested.intersect(targetsFor(category, data))
        if (targets.isEmpty()) return
        if (category == Category.TTS) {
            ttsCleanup.remove(targets)
            return
        }
        modifying = true
        ++refreshGeneration
        setScanningUi(true)
        lifecycleScope.launch {
            try {
                val removed = withContext(Dispatchers.IO) {
                    val current = ModelCleanupReferencesLoader.load(this@ModelCleanupActivity)
                    check(current.isComplete)
                    val eligible = targets.intersect(reportStore.load().unavailable)
                    val removedTargets = LinkedHashSet<ModelIdentity>()
                    when (category) {
                        Category.FAVORITES -> ModelPickerScope.entries
                            .filter { it != ModelPickerScope.IMAGE_GENERATION }.forEach { scope ->
                                val store = FavoriteModelsPreferences.getPreferences(this@ModelCleanupActivity, scope)
                                val present = eligible.filterTo(LinkedHashSet()) { store.isFavorite(it.modelId, it.endpointId) }
                                if (store.removeFavoriteModels(present) > 0) removedTargets.addAll(present)
                            }
                        Category.RECENTS -> ModelPickerScope.entries
                            .filter { it != ModelPickerScope.IMAGE_GENERATION }.forEach { scope ->
                                val store = RecentModelsPreferences(this@ModelCleanupActivity, scope)
                                val before = store.models().map { ModelIdentity(it.endpointId, it.modelId) }.toSet()
                                eligible.intersect(before).forEach { target ->
                                    store.remove(target)
                                    if (store.models().none { it.modelId == target.modelId && it.endpointId == target.endpointId }) {
                                        removedTargets.add(target)
                                    }
                                }
                            }
                        Category.RULES -> if (MemoryStore.isProvisioned(this@ModelCleanupActivity)) {
                            val present = eligible.intersect(current.ruleTargets)
                            if (MemoryStore.getInstance(this@ModelCleanupActivity).removeModelTargets(present).removedTargets > 0) {
                                removedTargets.addAll(present)
                            }
                        }
                        Category.TTS -> Unit
                    }
                    removedTargets
                }
                if (removed.isNotEmpty()) showModelRemovalToast(category, removed) else showActionFailed()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                showActionFailed()
            } finally {
                modifying = false
                setScanningUi(scanning || ttsCleanup.ui.value.busy)
                refreshFromLocal()
            }
        }
    }

    private fun showModelRemovalToast(category: Category, removed: Set<ModelIdentity>) {
        val text = if (removed.size > 1) getString(R.string.model_cleanup_deleted_all_models)
            else getString(if (category == Category.FAVORITES) R.string.model_cleanup_deleted_favorite
                else R.string.model_cleanup_deleted_model, removed.single().modelId)
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun showActionFailed() = Toast.makeText(this, R.string.label_sorry_action_failed, Toast.LENGTH_LONG).show()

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

    private fun renderProviders(data: ScreenData): Int {
        val parent = findViewById<LinearLayout>(R.id.container_unavailable_providers)
        parent.removeAllViews()
        val affected = data.providerFavorites.mapNotNull { scoped ->
            if (scoped.target in data.report.unavailable) return@mapNotNull null
            val endpoint = data.endpoints[scoped.target.endpointId] ?: return@mapNotNull null
            val snapshot = data.report.providerSnapshots[scoped.target]?.takeIf { it.matches(endpoint) }
                ?: return@mapNotNull null
            if (ProviderCleanupPolicy.missing(scoped.favorite, snapshot.available).isEmpty()) null
                else scoped to snapshot
        }.sortedWith(compareBy({ it.first.favorite.modelId.lowercase(Locale.getDefault()) },
            { it.first.favorite.endpointId }, { it.first.scope.ordinal }))
        val names = RecentOnlyProvidersStore.get(this)
        affected.forEach { (scoped, snapshot) ->
            val favorite = scoped.favorite
            val missing = ProviderCleanupPolicy.missing(favorite, snapshot.available)
            val available = ProviderCleanupPolicy.selected(favorite).filter { slug ->
                snapshot.available.any { it.equals(slug, true) }
            }
            fun providerName(slug: String) = snapshot.providers[slug.lowercase()] ?: names.displayName(slug)
            val row = layoutInflater.inflate(R.layout.view_model_cleanup_providers, parent, false)
            row.findViewById<TextView>(R.id.cleanup_provider_model_name).text = favorite.modelId
            row.findViewById<TextView>(R.id.cleanup_provider_context).text = getString(
                R.string.model_cleanup_provider_context, displayLabel(favorite.endpointId, data),
                getString(when (scoped.scope) {
                    ModelPickerScope.SUMMARIZER -> R.string.model_cleanup_scope_summarizer
                    ModelPickerScope.MEMORY_SCANNER -> R.string.model_cleanup_scope_scanner
                    ModelPickerScope.MEMORY_CONTEXT_HELPER -> R.string.model_cleanup_scope_context_helper
                    else -> R.string.model_cleanup_scope_chat
                })
            )
            row.findViewById<TextView>(R.id.cleanup_unavailable_providers).text = resources.getQuantityString(
                R.plurals.model_cleanup_unavailable_providers, missing.size, missing.joinToString(", ", transform = ::providerName))
            row.findViewById<TextView>(R.id.cleanup_available_providers).apply {
                visibility = if (available.isEmpty()) View.GONE else View.VISIBLE
                if (available.isNotEmpty()) text = resources.getQuantityString(
                    R.plurals.model_cleanup_available_providers, available.size, available.joinToString(", ", transform = ::providerName))
            }
            row.findViewById<MaterialButton>(R.id.cleanup_edit_providers).apply {
                text = if (favorite.routingType == FavoriteModelObject.ROUTING_PREFERRED)
                    resources.getQuantityString(R.plurals.model_cleanup_edit_preferred, ProviderCleanupPolicy.selected(favorite).size)
                    else getString(R.string.model_cleanup_edit_provider_preferences)
                setOnClickListener { if (!isBusy()) openProviderEditor(scoped, data.endpoints.getValue(favorite.endpointId)) }
                rowActions.add(this)
            }
            row.findViewById<MaterialButton>(R.id.cleanup_remove_providers).apply {
                text = resources.getQuantityString(R.plurals.model_cleanup_remove_providers, missing.size)
                setOnClickListener {
                    if (!isBusy()) {
                        val updated = ProviderCleanupPolicy.withoutUnavailable(favorite, snapshot.available)
                        val remove = { saveProviderChange(scoped, updated, snapshot, missing) }
                        if (updated == null) ModelCleanupRemovalDialog.show(this@ModelCleanupActivity, favorite.modelId, remove)
                        else remove()
                    }
                }
                rowActions.add(this)
            }
            parent.addView(row)
        }
        findViewById<View>(R.id.text_no_unavailable_providers).visibility = if (affected.isEmpty()) View.VISIBLE else View.GONE
        return affected.size
    }

    private fun openProviderEditor(scoped: ProviderCleanupFavorite, endpoint: ApiEndpointObject) {
        providerEditor.launch(withSettingsPageMotion(Intent(this, ChooseProviderActivity::class.java)
            .putExtra(ChooseProviderActivity.EXTRA_CLEANUP_EDIT, true)
            .putExtra(ChooseProviderActivity.EXTRA_CLEANUP_ORIGINAL, Gson().toJson(scoped.favorite))
            .putExtra(ChooseProviderActivity.EXTRA_SCOPE, scoped.scope.name)
            .putExtra(ChooseProviderActivity.EXTRA_ENDPOINT_ID, endpoint.id)
            .putExtra(ChooseProviderActivity.EXTRA_MODEL, scoped.favorite.modelId)
            .putExtra(ChooseProviderActivity.EXTRA_ROUTING_TYPE, scoped.favorite.routingType)
            .putExtra(ChooseProviderActivity.EXTRA_HOST, endpoint.host)
            .putExtra(ChooseProviderActivity.EXTRA_API_KEY, endpoint.apiKey)
            .putExtra(ChooseProviderActivity.EXTRA_AUTH_TYPE, endpoint.authType)
            .putExtra(ChooseProviderActivity.EXTRA_DISCOVERY_PATH, endpoint.providerDiscoveryPath)))
    }

    private fun applyProviderEditorResult(result: Intent) {
        val expected = runCatching { Gson().fromJson(result.getStringExtra(ChooseProviderActivity.EXTRA_CLEANUP_ORIGINAL),
            FavoriteModelObject::class.java) }.getOrNull() ?: return
        val draft = runCatching { Gson().fromJson(result.getStringExtra(ChooseProviderActivity.EXTRA_CLEANUP_UPDATED),
            FavoriteModelObject::class.java) }.getOrNull() ?: return
        if (expected.modelId != draft.modelId) return
        val direct = result.getBooleanExtra(ChooseProviderActivity.EXTRA_DIRECT_PROFILE, false)
        val available = result.getStringArrayListExtra(ChooseProviderActivity.EXTRA_CLEANUP_AVAILABLE)?.toSet() ?: return
        if (available.isEmpty() && !direct) return
        val names = RecentOnlyProvidersStore.get(this)
        val snapshot = ProviderCleanupSnapshot(result.getStringExtra(ChooseProviderActivity.EXTRA_HOST).orEmpty(),
            result.getStringExtra(ChooseProviderActivity.EXTRA_DISCOVERY_PATH).orEmpty(),
            available.associateWith(names::displayName))
        val scoped = ProviderCleanupFavorite(ModelPickerScope.from(result.getStringExtra(ChooseProviderActivity.EXTRA_SCOPE)), expected)
        val updated = ProviderCleanupPolicy.fromEditor(draft, snapshot.available)
        if (updated == null && expected.endpointId != draft.endpointId) {
            showActionFailed()
            return
        }
        val save = { saveProviderChange(scoped, updated, snapshot, null, direct) }
        if (updated == null) ModelCleanupRemovalDialog.show(this, expected.modelId, save) else save()
    }

    private fun saveProviderChange(
        scoped: ProviderCleanupFavorite,
        updated: FavoriteModelObject?,
        snapshot: ProviderCleanupSnapshot,
        removedProviders: List<String>?,
        direct: Boolean = false
    ) {
        if (isBusy()) return
        modifying = true
        ++refreshGeneration
        setScanningUi(true)
        lifecycleScope.launch {
            try {
                val saved = withContext(Dispatchers.IO) {
                    val target = updated?.let { ModelIdentity(it.endpointId, it.modelId) } ?: scoped.target
                    val endpoint = ApiEndpointPreferences.getApiEndpointPreferences(this@ModelCleanupActivity)
                        .getApiEndpoint(this@ModelCleanupActivity, target.endpointId)
                    if (direct) {
                        check(!endpoint.isOpenRouterRouting() && endpoint.host.isNotBlank() &&
                            endpoint.host.trimEnd('/') == snapshot.host.trimEnd('/'))
                    } else check(snapshot.matches(endpoint))
                    val favorites = FavoriteModelsPreferences.getPreferences(this@ModelCleanupActivity, scoped.scope)
                    val changed = if (updated != null && target != scoped.target) {
                        favorites.moveRoute(scoped.favorite.endpointId, updated, scoped.favorite)
                    } else favorites.applyProviderCleanup(scoped.favorite, updated)
                    if (changed && !direct) {
                        // Fresh discovery is evidence only for its actual destination.
                        reportStore.update { report ->
                            report.copy(providerSnapshots = report.providerSnapshots + (target to snapshot),
                                uncheckedProviderTargets = report.uncheckedProviderTargets - target,
                                unavailable = report.unavailable - target)
                        }
                        RecentOnlyProvidersStore.get(this@ModelCleanupActivity, scoped.scope).dropUnavailable(
                            target.endpointId, target.modelId, updated?.selectedProvider.orEmpty(), snapshot.available)
                    }
                    changed
                }
                if (!saved) showActionFailed()
                else if (updated == null) showModelRemovalToast(Category.FAVORITES, setOf(scoped.target))
                else {
                    val text = when {
                        removedProviders == null -> getString(R.string.model_cleanup_providers_updated)
                        removedProviders.size > 1 -> getString(R.string.model_cleanup_deleted_all_providers)
                        else -> getString(R.string.model_cleanup_deleted_provider,
                            RecentOnlyProvidersStore.get(this@ModelCleanupActivity).displayName(removedProviders.single()))
                    }
                    Toast.makeText(this@ModelCleanupActivity, text, Toast.LENGTH_SHORT).show()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                showActionFailed()
            } finally {
                modifying = false
                setScanningUi(scanning || ttsCleanup.ui.value.busy)
                refreshFromLocal()
            }
        }
    }

    private fun ttsFailure(kind: TtsFailureKind) = TtsFailure(TtsOperation.MODELS, TtsTarget(""), "", kind)

    private fun showTtsFailure(failure: TtsFailure, retry: () -> Unit = {}) {
        TtsVoiceDialogs.show(this, "", failure, retry)
    }

    private fun setScanningUi(active: Boolean) {
        btnCheck?.isEnabled = !active
        val editable = !active && screenData?.references?.isComplete == true
        btnDeleteFavorites?.isEnabled = editable
        btnDeleteRules?.isEnabled = editable
        btnDeleteRecents?.isEnabled = editable
        rowActions.forEach { it.isEnabled = editable }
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
                0,
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.statusBars()).top,
                0,
                0
            )
            findViewById<ScrollView>(R.id.scroll)?.setPadding(
                0,
                0,
                0,
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom + dp(24)
            )
        } catch (_: Exception) { }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val PREFS_UI_HINTS = "ui_hints"
        const val KEY_HINT_HIDDEN = "model_cleanup_hint_hidden"
        const val STATE_HINT_CLOSED = "model_cleanup_hint_closed_for_visit"
    }

}
