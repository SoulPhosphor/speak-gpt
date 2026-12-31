package org.teslasoft.assistant.preferences

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.preferences.models.ModelIdentity

/**
 * Device-local chat model history: the trial area of the model picker. Each
 * entry keeps the provider routing from its latest use. Its AI parameters are
 * kept separately and change only when the user saves them (Quick Settings'
 * Save Parameters to Recent Model Settings, or Model Settings); an entry that
 * leaves the list takes its saved parameters with it.
 */
class RecentModelsPreferences internal constructor(
    private val preferences: SharedPreferences,
    /** Where the list size is kept. The Summarizer's and Memory Scanner's
     *  lists follow the one Model Picker Recently Used setting, stored with the
     *  chat's list. */
    private val limitPreferences: SharedPreferences = preferences,
    private val favorites: (() -> FavoriteModelsPreferences)? = null
) {
    constructor(context: Context) : this(context, ModelPickerScope.CHAT)

    constructor(context: Context, scope: ModelPickerScope) : this(
        context.applicationContext.getSharedPreferences(fileFor(scope), Context.MODE_PRIVATE),
        context.applicationContext.getSharedPreferences(fileFor(ModelPickerScope.CHAT), Context.MODE_PRIVATE),
        { FavoriteModelsPreferences.getPreferences(context.applicationContext, scope) }
    )

    private fun favoriteKeys(): Set<String> = favorites?.invoke()?.getFavoriteModels()
        ?.mapTo(HashSet()) { key(it["endpointId"].orEmpty(), it["modelId"].orEmpty()) }.orEmpty()

    // Older installs stored favorites in both lists. Read the favorite store before
    // taking the history lock, just as promotion does, and clean each scope once.
    private inline fun <T> withHistory(block: () -> T): T {
        if (favorites != null && !preferences.getBoolean("favorites_separated", false)) {
            val owned = favoriteKeys()
            synchronized(lock) {
                if (!preferences.getBoolean("favorites_separated", false)) {
                    val rows = readModels()
                    val remaining = rows.filterNot { key(it) in owned }
                    if (rows.size != remaining.size) writeModels(remaining)
                    preferences.edit().putBoolean("favorites_separated", true).apply()
                }
            }
        }
        return synchronized(lock) { block() }
    }

    fun limit(): Int = limitPreferences.getInt("limit", DEFAULT_LIMIT).coerceIn(1, MAX_LIMIT)

    /** The entries, newest first, each carrying its saved parameters (all
     *  null when none were saved). */
    fun models(): List<FavoriteModelObject> =
        withHistory {
            val saved = readSavedParameters()
            readModels().let { limitPerEndpoint(it, limit()) }.map { model ->
                model.also { saved[key(it)]?.copySamplingTo(it) ?: clearSampling(it) }
            }
        }

    /** This model's Recent entry (routing, favorite providers and saved
     *  parameters), or null when it is not listed. */
    fun entry(target: ModelIdentity): FavoriteModelObject? = withHistory {
        models().firstOrNull { it.matches(target) }
    }

    /** The parameters saved for this Recent entry, or null. */
    fun savedParameters(target: ModelIdentity): FavoriteModelObject? = withHistory {
        if (readModels().let { limitPerEndpoint(it, limit()) }.none { it.matches(target) }) return null
        readSavedParameters()[key(target.endpointId, target.modelId)]
    }

    /** Saves [parameters]' five sampling values on the Recent entry for
     *  [target], adding the entry when the model is not listed yet. Null
     *  removes them, so the model returns to its API profile's defaults. */
    fun setSavedParameters(target: ModelIdentity, parameters: FavoriteModelObject?) {
        withHistory {
            if (target.modelId.isBlank() || target.endpointId.isBlank()) return
            val models = readModels()
            val current = models.firstOrNull { it.matches(target) }
                ?: FavoriteModelObject(target.modelId, target.endpointId)
            val rows = (listOf(current) + models.filterNot { it.matches(target) }).let { limitPerEndpoint(it, limit()) }
            val saved = readSavedParameters().toMutableMap()
            val id = key(target.endpointId, target.modelId)
            if (parameters == null || !parameters.hasSamplingParameters()) {
                saved.remove(id)
            } else {
                saved[id] = FavoriteModelObject(target.modelId, target.endpointId)
                    .also { parameters.copySamplingTo(it) }
            }
            writeModels(rows, saved)
        }
    }

    /** The providers the user marked Favorite for this Recent model. */
    fun favoriteProviders(target: ModelIdentity): List<String> = withHistory {
        readModels().let { limitPerEndpoint(it, limit()) }.firstOrNull { it.matches(target) }?.favoriteProviders.orEmpty()
    }

    /** Replaces this Recent model's favorite providers, adding the entry when
     *  the model is not listed yet. */
    fun setFavoriteProviders(target: ModelIdentity, providers: List<String>): Boolean {
        withHistory {
            if (target.modelId.isBlank() || target.endpointId.isBlank()) return false
            val cleaned = providers.filter { it.isNotBlank() }.distinctBy { it.lowercase() }
            val models = readModels()
            val existing = models.firstOrNull { it.matches(target) }
            val updated = if (existing != null) {
                listOf(existing.also { it.favoriteProviders = cleaned }) + models.filterNot { it === existing }
            } else {
                (listOf(FavoriteModelObject(target.modelId, target.endpointId, favoriteProviders = cleaned)) + models)
                    .let { limitPerEndpoint(it, limit()) }
            }
            writeModels(updated)
            return true
        }
    }

    /** Updates the provider routing of [model]'s entry and moves it first,
     *  keeping its saved parameters. */
    fun recordRouting(model: FavoriteModelObject) {
        val current = entry(ModelIdentity(model.endpointId, model.modelId)) ?: model.copy()
        model.copyRoutingTo(current)
        model.autoSwitchProvider?.let { current.autoSwitchProvider = it }
        model.retryPreferredEachTurn?.let { current.retryPreferredEachTurn = it }
        record(current)
    }

    /** A deliberate save replaces the complete profile, including cleared fields.
     * Move it to the front without changing its original addition rank. */
    internal fun saveProfile(model: FavoriteModelObject): Boolean {
        if (model.endpointId.isBlank() || model.modelId.isBlank()) return false
        if (favorites?.invoke()?.isFavorite(model.modelId, model.endpointId) == true) return false
        return withHistory {
            val id = key(model)
            val entry = model.copy().also(::clearSampling)
            val rows = (listOf(entry) + readModels().filterNot { key(it) == id }).let { limitPerEndpoint(it, limit()) }
            val saved = readSavedParameters().toMutableMap()
            if (model.hasSamplingParameters()) saved[id] = model.copy() else saved.remove(id)
            writeModels(rows, saved)
            true
        }
    }

    fun setLimit(newLimit: Int) {
        require(newLimit in 1..MAX_LIMIT)
        withHistory {
            limitPreferences.edit().putInt("limit", newLimit).apply()
            trimToLimit()
        }
    }

    /** Drops the models that no longer fit the list size, with their saved
     *  settings. */
    fun trimToLimit() {
        withHistory {
            val limit = limit()
            val rows = readModels()
            val kept = limitPerEndpoint(rows, limit)
            if (kept.size < rows.size) writeModels(kept)
        }
    }

    // Recent is stored in last-used order. Keep insertion order separately so
    // reusing an entry cannot make it appear newly added. Older lists lack addition dates and sort alphabetically.
    internal data class History(
        val limit: Int,
        val models: List<FavoriteModelObject>,
        val additionOrder: List<ModelIdentity>
    )

    // A backup and a picker refresh both need the two orders from the same read.
    internal fun history(): History = withHistory {
        val models = models()
        History(limit(), models, insertionOrder(models).map { ModelIdentity(it.endpointId, it.modelId) })
    }

    internal fun insertionOrder(): List<ModelIdentity> = withHistory {
        insertionOrder(readModels().let { limitPerEndpoint(it, limit()) }).map { ModelIdentity(it.endpointId, it.modelId) }
    }

    private fun insertionOrder(models: List<FavoriteModelObject>): List<FavoriteModelObject> {
        val byKey = models.associateBy { key(it) }
        val known = runCatching {
            gson.fromJson(preferences.getString("insertion_order", null), Array<String>::class.java)
        }.getOrNull().orEmpty().mapNotNull { byKey[it] }.distinctBy { key(it) }
        return known
    }

    internal fun recordUse(modelId: String, endpointId: String) {
        if (modelId.isBlank() || endpointId.isBlank()) return
        val target = ModelIdentity(endpointId, modelId)
        if (favorites?.invoke()?.recordUseIfFavorite(target) == true) return
        withHistory {
            val rows = readModels()
            if (rows.firstOrNull()?.matches(target) == true) return
            val entry = rows.firstOrNull { it.matches(target) } ?: FavoriteModelObject(modelId, endpointId)
            writeModels((listOf(entry) + rows.filterNot { it.matches(target) }).let { limitPerEndpoint(it, limit()) })
        }
    }

    fun record(model: FavoriteModelObject) {
        // Resolve ownership before taking the history lock. Promotion reads
        // history while holding the favorites store lock.
        if (favorites?.invoke()?.recordUseIfFavorite(ModelIdentity(model.endpointId, model.modelId)) == true) return
        withHistory {
            val limit = limit()
            if (model.modelId.isBlank() || model.endpointId.isBlank()) return
            val all = readModels()
            val earlier = all.firstOrNull { it.modelId == model.modelId && it.endpointId == model.endpointId }
            val previous = all.filterNot { it === earlier }
            // Only the routing is history; parameters are saved separately and
            // favorite providers change only through setFavoriteProviders.
            val entry = model.copy().also(::clearSampling)
            entry.favoriteProviders = earlier?.favoriteProviders.orEmpty()
            writeModels((listOf(entry) + previous).let { limitPerEndpoint(it, limit) })
        }
    }

    /** Replaces the whole list (newest first) and the limit, as a restore
     *  does. Each model's sampling fields are its saved parameters. A list
     *  whose size follows another list's setting (the Summarizer's) leaves
     *  that setting alone. */
    fun replaceAll(
        limit: Int, models: List<FavoriteModelObject>,
        additionOrder: List<ModelIdentity> = models.map { ModelIdentity(it.endpointId, it.modelId) }
    ) {
        val owned = favoriteKeys()
        withHistory {
            require(limit in 1..MAX_LIMIT)
            val kept = limit
            val list = models.filter { it.modelId.isNotBlank() && it.endpointId.isNotBlank() && key(it) !in owned }
                .distinctBy { key(it) }.let { limitPerEndpoint(it, kept) }
            val saved = list.filter { it.hasSamplingParameters() }.associate { model ->
                key(model) to FavoriteModelObject(model.modelId, model.endpointId).also { model.copySamplingTo(it) }
            }
            preferences.edit()
                .putInt("limit", kept)
                .putString("insertion_order", gson.toJson(
                    additionOrder.map { key(it.endpointId, it.modelId) }.distinct()
                        .filter { id -> list.any { key(it) == id } }
                ))
                .putString("models", gson.toJson(list.map { it.copy().also(::clearSampling) }))
                .putString("saved_parameters", gson.toJson(saved))
                .commit()
        }
    }

    fun remove(target: ModelIdentity) = removeMatching {
        it.endpointId == target.endpointId && it.modelId == target.modelId
    }

    fun removeEndpoint(endpointId: String) = removeMatching { it.endpointId == endpointId }

    private fun removeMatching(matches: (FavoriteModelObject) -> Boolean) {
        withHistory {
            val models = readModels()
            val kept = models.filterNot(matches)
            if (kept.size != models.size) writeModels(kept)
        }
    }

    private fun readModels(): List<FavoriteModelObject> =
        gson.fromJson(preferences.getString("models", null), Array<FavoriteModelObject>::class.java)
            ?.toList().orEmpty().onEach(::fillMissingLists)

    /** Gson skips constructor defaults, so a list field that an older entry
     *  never stored reads back as null. */
    @Suppress("SENSELESS_COMPARISON", "USELESS_CAST")
    private fun fillMissingLists(model: FavoriteModelObject) {
        if ((model.providerOrder as List<String>?) == null) model.providerOrder = emptyList()
        if ((model.ignoredProviders as List<String>?) == null) model.ignoredProviders = emptyList()
        if ((model.favoriteProviders as List<String>?) == null) model.favoriteProviders = emptyList()
        if ((model.routingType as String?) == null) model.routingType = FavoriteModelObject.ROUTING_AUTOMATIC
        if ((model.selectedProvider as String?) == null) model.selectedProvider = ""
        if ((model.reasoningEffort as String?) == null) model.reasoningEffort = FavoriteModelObject.REASONING_AUTO
        if ((model.serviceTier as String?) == null || model.serviceTier.isBlank()) {
            model.serviceTier = FavoriteModelObject.SERVICE_TIER_STANDARD
        }
    }

    private fun writeModels(models: List<FavoriteModelObject>, replacement: Map<String, FavoriteModelObject>? = null) {
        // Saved parameters leave with their entry.
        val kept = models.mapTo(HashSet()) { key(it) }
        val saved = replacement ?: readSavedParameters()
        val before = readModels()
        val previous = insertionOrder(before).map { key(it) }.filter { it in kept }
        val existing = before.mapTo(HashSet()) { key(it) }
        val inserted = models.map { key(it) }.filterNot { it in existing }
        val editor = preferences.edit().putString("models", gson.toJson(models))
            .putString("insertion_order", gson.toJson(inserted + previous))
        if (replacement != null || saved.keys.any { it !in kept }) {
            editor.putString("saved_parameters", gson.toJson(saved.filterKeys { it in kept }))
        }
        editor.apply()
    }

    private fun readSavedParameters(): Map<String, FavoriteModelObject> = try {
        val json = preferences.getString("saved_parameters", null)
        if (json.isNullOrBlank()) emptyMap() else {
            val type = object : com.google.gson.reflect.TypeToken<Map<String, FavoriteModelObject>>() {}.type
            gson.fromJson<Map<String, FavoriteModelObject>>(json, type).orEmpty()
        }
    } catch (_: Exception) {
        emptyMap()
    }


    private fun FavoriteModelObject.matches(target: ModelIdentity) =
        modelId == target.modelId && endpointId == target.endpointId

    private fun key(model: FavoriteModelObject) = key(model.endpointId, model.modelId)
    private fun key(endpointId: String, modelId: String) = endpointId + "\u0000" + modelId

    private fun clearSampling(model: FavoriteModelObject) {
        model.streaming = null
        model.temperature = null
        model.topP = null
        model.frequencyPenalty = null
        model.presencePenalty = null
        model.maxTokens = null
    }

    companion object {
        internal fun limitPerEndpoint(rows: List<FavoriteModelObject>, capacity: Int): List<FavoriteModelObject> {
            val counts = mutableMapOf<String, Int>()
            return rows.filter { row ->
                val count = counts.getOrDefault(row.endpointId, 0)
                counts[row.endpointId] = count + 1
                count < capacity
            }
        }

        private fun fileFor(scope: ModelPickerScope): String = scope.filePrefix + "model_picker_recents"

        private const val DEFAULT_LIMIT = 20
        private const val MAX_LIMIT = 99
        private val gson = Gson()
        private val lock = Any()
    }
}
