package org.teslasoft.assistant.preferences.memory

import android.content.Context
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.memory.librarian.EmbeddingModels
import org.teslasoft.assistant.preferences.memory.librarian.EmbeddingModelStorage
import org.teslasoft.assistant.preferences.memory.librarian.SearchTuning

/** Reads existing stores only. Resolving configuration never provisions or saves preferences. */
fun MemoryConfiguration.read(
    context: Context,
    policyJson: String? = null,
    temporarySearchTuning: SearchTuning? = null,
    notes: MutableList<String>? = null
): ResolvedMemoryConfiguration {
    val model = EmbeddingModelStorage.activeModel(context) ?: EmbeddingModels.DEFAULT
    val preferences = try { Preferences.getPreferences(context, "") } catch (_: Exception) { null }
    return resolve(model, policyJson, temporarySearchTuning,
        recallPreferences = preferences?.let { ConversationRecallPreferences(
            it.getConversationRecallMaximumExchanges(), it.getConversationRecallCharacters()) } ?: ConversationRecallPreferences(),
        useImportanceRatings = preferences?.let { importanceRatings(it) } ?: true,
        contextHelper = preferences?.let { try { contextHelper(it) } catch (_: Exception) { null } }, notes = notes)
}

/** The existing global preference remains authoritative, including its failure fallback. */
fun MemoryConfiguration.importanceRatings(preferences: Preferences): Boolean =
    try { preferences.getUseImportanceRatings() } catch (_: Exception) { true }

fun MemoryConfiguration.contextHelper(preferences: Preferences): ContextHelperPreferences =
    ContextHelperPreferences(preferences.getMemoryContextHelperEnabled(),
        preferences.getMemoryContextHelperMethod(), preferences.getMemoryContextHelperPastExchanges())
