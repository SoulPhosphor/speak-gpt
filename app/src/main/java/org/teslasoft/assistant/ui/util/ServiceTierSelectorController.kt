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

package org.teslasoft.assistant.ui.util

import android.content.Context
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import com.google.android.material.radiobutton.MaterialRadioButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.providers.ServiceTier
import org.teslasoft.assistant.providers.ServiceTierProvider
import org.teslasoft.assistant.usage.TokenPricingCatalogClient
import org.teslasoft.assistant.usage.TokenPricingSnapshot
import java.util.Locale

/** Shared controller for the Standard / Flex / Priority card selector. */
internal class ServiceTierSelectorController(
    private val root: View,
    private val onTierSelected: (ServiceTier) -> Unit
) {
    private val statusText: TextView? = root.findViewById(R.id.service_tier_status)
    private val cardStandard: View? = root.findViewById(R.id.card_tier_standard)
    private val cardFlex: View? = root.findViewById(R.id.card_tier_flex)
    private val cardPriority: View? = root.findViewById(R.id.card_tier_priority)
    private val radioStandard: MaterialRadioButton? = root.findViewById(R.id.radio_tier_standard)
    private val radioFlex: MaterialRadioButton? = root.findViewById(R.id.radio_tier_flex)
    private val radioPriority: MaterialRadioButton? = root.findViewById(R.id.radio_tier_priority)
    private val priceStandard: TextView? = root.findViewById(R.id.price_tier_standard)
    private val priceFlex: TextView? = root.findViewById(R.id.price_tier_flex)
    private val pricePriority: TextView? = root.findViewById(R.id.price_tier_priority)

    private var pricingJob: Job? = null
    private var selected: ServiceTier = ServiceTier.STANDARD

    init {
        cardStandard?.setOnClickListener { select(ServiceTier.STANDARD, notify = true) }
        cardFlex?.setOnClickListener { select(ServiceTier.FLEX, notify = true) }
        cardPriority?.setOnClickListener { select(ServiceTier.PRIORITY, notify = true) }
    }

    fun select(tier: ServiceTier, notify: Boolean = false) {
        selected = tier
        radioStandard?.isChecked = tier == ServiceTier.STANDARD
        radioFlex?.isChecked = tier == ServiceTier.FLEX
        radioPriority?.isChecked = tier == ServiceTier.PRIORITY
        cardStandard?.isActivated = tier == ServiceTier.STANDARD
        cardFlex?.isActivated = tier == ServiceTier.FLEX
        cardPriority?.isActivated = tier == ServiceTier.PRIORITY
        if (notify) onTierSelected(tier)
    }

    fun cancelPricing() {
        pricingJob?.cancel()
        pricingJob = null
    }

    fun loadPricing(scope: CoroutineScope, endpoint: ApiEndpointObject?, modelId: String) {
        cancelPricing()
        val ctx = root.context
        val provider = ServiceTierProvider.forEndpoint(endpoint)
        pricePriority?.text = ctx.getString(
            if (provider == ServiceTierProvider.OPENAI) R.string.service_tier_price_priority_openai
            else R.string.service_tier_price_priority_google
        )
        if (endpoint == null || modelId.isBlank()) {
            statusText?.text = ctx.getString(R.string.service_tier_pick_model_prompt)
            statusText?.isVisible = true
            priceStandard?.text = ctx.getString(R.string.service_tier_price_unavailable)
            priceFlex?.text = ctx.getString(R.string.service_tier_price_unavailable)
            return
        }
        statusText?.isVisible = false
        priceStandard?.text = ctx.getString(R.string.service_tier_price_loading)
        priceFlex?.text = ctx.getString(R.string.service_tier_price_loading)
        pricingJob = scope.launch {
            val catalog = try {
                TokenPricingCatalogClient.load(endpoint, modelId, ServiceTier.STANDARD)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            bindPricing(ctx, catalog?.modelPricing)
        }
    }

    private fun bindPricing(ctx: Context, standard: TokenPricingSnapshot?) {
        val input = standard?.inputPricePerToken
        val output = standard?.outputPricePerToken
        if (input == null && output == null) {
            priceStandard?.text = ctx.getString(R.string.service_tier_price_unavailable)
            priceFlex?.text = ctx.getString(R.string.service_tier_price_unavailable)
            return
        }
        priceStandard?.text = ctx.getString(
            R.string.service_tier_price_pair,
            formatPricePerM(input),
            formatPricePerM(output)
        )
        priceFlex?.text = ctx.getString(
            R.string.service_tier_price_flex_pair,
            formatPricePerM(input?.times(0.5)),
            formatPricePerM(output?.times(0.5))
        )
    }

    companion object {
        fun label(context: Context, tier: ServiceTier): String = when (tier) {
            ServiceTier.FLEX -> context.getString(R.string.service_tier_flex)
            ServiceTier.PRIORITY -> context.getString(R.string.service_tier_priority)
            ServiceTier.STANDARD -> context.getString(R.string.service_tier_standard)
        }

        fun formatPricePerM(perToken: Double?): String {
            if (perToken == null) return "—"
            val perM = perToken * 1_000_000.0
            if (perM == 0.0) return "$0"
            return when {
                perM >= 1.0 -> String.format(Locale.US, "$%.2f", perM)
                perM >= 0.01 -> String.format(Locale.US, "$%.3f", perM)
                else -> String.format(Locale.US, "$%.4f", perM)
            }
        }
    }
}
