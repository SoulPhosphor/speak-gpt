package org.teslasoft.assistant.preferences

import android.content.Context
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.providers.ProviderRoutingRecovery

/** Save-time repair, shared by the ordinary and dedicated model pickers. */
object FavoriteProviderRecovery {
    enum class Result { NOT_NEEDED, SAVED, FAILED }

    fun save(context: Context, scope: ModelPickerScope, chat: Preferences?,
             chosen: FavoriteModelObject, available: Set<String>?, moveFrom: String? = null): Result {
        val favorites = FavoriteModelsPreferences.getPreferences(context, scope)
        if (moveFrom != null) {
            if (!favorites.moveRoute(moveFrom, chosen)) return Result.FAILED
        } else {
            val current = favorites.getFavorite(chosen.modelId, chosen.endpointId) ?: return Result.NOT_NEEDED
            if (ProviderRoutingRecovery.replacement(current, chosen, available) == null) return Result.NOT_NEEDED
            // The transaction re-reads the favorite, so a deletion or a new valid
            // default during discovery is never overwritten by an old repair.
            if (!favorites.replaceUnavailableProvider(chosen, available)) return Result.FAILED
        }
        if (scope.isDedicated) {
            val routing = DedicatedModelRouting.of(scope)
            if (routing.overrideFor(context, chosen.endpointId, chosen.modelId) != null) routing.clear(context)
            routing.recordRecent(context, chosen)
        } else {
            if (chat != null && ChatModelRouting.overrideFor(chat, chosen.endpointId, chosen.modelId) != null)
                ChatModelRouting.clear(chat)
            ChatModelRouting.recordRecent(context, chosen)
        }
        return Result.SAVED
    }
}
