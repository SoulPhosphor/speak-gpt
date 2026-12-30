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

package org.teslasoft.assistant.ui.fragments.dialogs

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.ChatModelRouting
import org.teslasoft.assistant.preferences.FavoriteModelsPreferences
import org.teslasoft.assistant.preferences.ModelPickerScope
import org.teslasoft.assistant.preferences.DedicatedModelRouting
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.ui.activities.ChooseProviderActivity

/**
 * Shared actions for the favorite-model list wherever it is shown — the
 * Favorite AI Models dialog and the All Models picker's favorites section — so
 * both behave identically (owner ruling: the routing gear and the remove
 * confirmation apply anywhere favorites appear in the menus).
 */
object FavoriteRoutingActions {

    /**
     * Confirm before removing a favorite, since removal also clears its
     * provider-routing preferences. Uses the shared themed dialog and the
     * standard two-action layout with "Cancel" first (dismiss) and "Okay"
     * second (proceed) per the owner's ordering; [onConfirm] runs only on Okay.
     */
    fun confirmRemove(context: Context, onConfirm: () -> Unit) {
        val actionsView = LayoutInflater.from(context).inflate(R.layout.dialog_two_actions_cancel_first, null)

        val dialog = MaterialAlertDialogBuilder(context, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.favorite_remove_title)
            .setMessage(R.string.favorite_remove_message)
            .setView(actionsView)
            .create()

        actionsView.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dialog.dismiss() }
        }

        actionsView.findViewById<MaterialButton>(R.id.btn_dialog_primary_action).apply {
            setText(R.string.okay)
            setOnClickListener {
                dialog.dismiss()
                onConfirm()
            }
        }

        dialog.show()
    }

    /**
     * Build the Choose Provider intent for a favorite's routing gear, loaded
     * with that model's stored routing, including direct API profiles
     * that can change endpoint but have no provider chart. Connection details come
     * from the favorite's own endpoint profile so the provider chart can fetch;
     * the screen writes the favorite directly on Save (EXTRA_PERSIST_DIRECTLY).
     */
    fun buildRoutingIntent(
        context: Context,
        apiEndpointPreferences: ApiEndpointPreferences,
        favoriteModelsPreferences: FavoriteModelsPreferences,
        modelId: String,
        endpointId: String,
        /** When non-null, preselect this routing type on the screen instead of
         *  the model's stored one (used by the Quick Settings Provider Mode
         *  dropdown, which opens the screen on the mode the user just picked). */
        routingTypeOverride: String? = null,
        /** When true, changing the model on the screen keeps the routing the user
         *  is on (instead of adopting the new model's saved routing). Only the
         *  Summoning Circle passes true; other callers keep per-model behavior. */
        keepRoutingOnModelChange: Boolean = false,
        returnOnBackAfterSave: Boolean = false,
        /** The chat the screen is opened for, so a trial provider or a
         *  non-favorite model's routing is saved on that chat. */
        chatId: String = "",
        /** A background job's picker edits that job's own routing. */
        scope: ModelPickerScope = ModelPickerScope.CHAT
    ): Intent? {
        val endpoint = apiEndpointPreferences.getApiEndpoint(context, endpointId)
        if (!endpoint.isOpenRouterRouting() && routingTypeOverride != null) return null

        val chat = chatId.takeIf { it.isNotBlank() }?.let { Preferences.getPreferences(context, it) }
        val editing = if (scope.isDedicated) {
            DedicatedModelRouting.of(scope).forEditing(context, endpointId, modelId)
        } else {
            chat?.let { ChatModelRouting.forEditing(context, it, endpointId, modelId) }
        }
        val storedRoutingType = routingTypeOverride
            ?: editing?.routingType
            ?: favoriteModelsPreferences.getRoutingType(modelId, endpointId)
        val storedServiceTier = editing?.serviceTier
            ?: favoriteModelsPreferences.getFavorite(modelId, endpointId)?.serviceTier
            ?: org.teslasoft.assistant.preferences.dto.FavoriteModelObject.SERVICE_TIER_STANDARD
        val routingType = if (
            routingTypeOverride == null &&
            scope == ModelPickerScope.CHAT &&
            endpoint.isOpenRouterRouting() &&
            storedRoutingType == org.teslasoft.assistant.preferences.dto.FavoriteModelObject.ROUTING_AUTOMATIC
        ) {
            Preferences.getPreferences(context, "").getDefaultProviderRouting()
        } else {
            storedRoutingType
        }

        return Intent(context, ChooseProviderActivity::class.java)
            .putExtra(ChooseProviderActivity.EXTRA_PERSIST_DIRECTLY, true)
            .putExtra(ChooseProviderActivity.EXTRA_RETURN_ON_BACK_AFTER_SAVE, returnOnBackAfterSave)
            .putExtra(
                ChooseProviderActivity.EXTRA_KEEP_ROUTING_ON_MODEL_CHANGE,
                keepRoutingOnModelChange
            )
            .putExtra(ChooseProviderActivity.EXTRA_ENDPOINT_ID, endpointId)
            .putExtra(ChooseProviderActivity.EXTRA_CHAT_ID, chatId)
            .putExtra(ChooseProviderActivity.EXTRA_SCOPE, scope.name)
            .putExtra(ChooseProviderActivity.EXTRA_MODEL, modelId)
            .putExtra(ChooseProviderActivity.EXTRA_ROUTING_TYPE, routingType)
            .putExtra(ChooseProviderActivity.EXTRA_SERVICE_TIER, storedServiceTier)
            .putExtra(ChooseProviderActivity.EXTRA_HOST, endpoint.host)
            .putExtra(ChooseProviderActivity.EXTRA_API_KEY, endpoint.apiKey)
            .putExtra(ChooseProviderActivity.EXTRA_AUTH_TYPE, endpoint.authType)
            .putExtra(
                ChooseProviderActivity.EXTRA_DISCOVERY_PATH,
                endpoint.providerDiscoveryPath.ifBlank { ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH }
            )
    }
}
