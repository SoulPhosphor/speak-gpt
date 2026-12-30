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

package org.teslasoft.assistant.providers

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject

class ChatProviderAutoSwitchTest {

    @Test
    fun nextProviderSelectsProviderUnderneathLastActive() {
        val list = listOf("anthropic", "together", "deepinfra")
        assertEquals("together", ChatProviderAutoSwitch.nextProvider(list, "anthropic"))
        assertEquals("deepinfra", ChatProviderAutoSwitch.nextProvider(list, "together"))
        // Reaches end of list and stops — never wraps back to top.
        assertNull(ChatProviderAutoSwitch.nextProvider(list, "deepinfra"))
    }

    @Test
    fun nextProviderSkipsAlreadyTriedAndMatchesCaseInsensitively() {
        val list = listOf("Anthropic", "Together", "DeepInfra")
        assertEquals(
            "DeepInfra",
            ChatProviderAutoSwitch.nextProvider(list, "anthropic", alreadyTried = setOf("together"))
        )
    }

    @Test
    fun resolveSwitchReturnsNullWhenAutoSwitchIsOffOrUnset() {
        val favOff = FavoriteModelObject(
            modelId = "claude-sonnet",
            endpointId = "ep1",
            routingType = FavoriteModelObject.ROUTING_ONLY,
            selectedProvider = "anthropic",
            favoriteProviders = listOf("anthropic", "together"),
            autoSwitchProvider = false
        )
        val favUnset = favOff.copy().apply { autoSwitchProvider = null }
        assertNull(ChatProviderAutoSwitch.resolveSwitch(favOff, favOff))
        assertNull(ChatProviderAutoSwitch.resolveSwitch(favUnset, favUnset))
    }

    @Test
    fun resolveSwitchProducesChatOnlyRoutingWithoutMutatingFavorite() {
        val fav = FavoriteModelObject(
            modelId = "claude-sonnet",
            endpointId = "ep1",
            routingType = FavoriteModelObject.ROUTING_ONLY,
            selectedProvider = "anthropic",
            favoriteProviders = listOf("anthropic", "together", "deepinfra"),
            autoSwitchProvider = true
        )
        val plan = ChatProviderAutoSwitch.resolveSwitch(fav, fav)
        assertNotNull(plan)
        assertEquals("anthropic", plan!!.failedProvider)
        assertEquals("together", plan.nextProvider)
        assertEquals(FavoriteModelObject.ROUTING_ONLY, plan.nextRouting.routingType)
        assertEquals("together", plan.nextRouting.selectedProvider)
        assertFalse(plan.nextRouting.allowFallbacks)
        assertEquals(true, plan.nextRouting.autoSwitchProvider)
        // Stored favorite primary stays intact so a new chat resets to primary.
        assertEquals("anthropic", fav.selectedProvider)
    }

    @Test
    fun providerUnavailableErrorClassifierDistinguishesUnavailableFromAuthAndCancel() {
        assertTrue(ChatProviderAutoSwitch.isProviderUnavailableError(
            ProviderRoutingBlockedException("blocked")
        ))
        assertTrue(ChatProviderAutoSwitch.isProviderUnavailableError(
            RuntimeException("""{"error":{"code":404,"message":"No allowed providers are available for the selected model."}}""")
        ))
        assertTrue(ChatProviderAutoSwitch.isProviderUnavailableError(
            RuntimeException("HTTP 503 Service Unavailable")
        ))
        assertFalse(ChatProviderAutoSwitch.isProviderUnavailableError(CancellationException("user stop")))
        assertFalse(ChatProviderAutoSwitch.isProviderUnavailableError(
            RuntimeException("HTTP 401 Unauthorized: invalid api key")
        ))
    }

    @Test
    fun resolveSwitchInPreferredModeFallsBackToAutomaticWhenAllPreferredFail() {
        val fav = FavoriteModelObject(
            modelId = "claude-sonnet",
            endpointId = "ep1",
            routingType = FavoriteModelObject.ROUTING_PREFERRED,
            allowFallbacks = true,
            providerOrder = listOf("anthropic", "together"),
            favoriteProviders = listOf("anthropic", "together"),
            ignoredProviders = listOf("blocked-provider"),
            autoSwitchProvider = true
        )

        // Outgoing request sends allow_fallbacks = true when Allow Other Providers if Preferred Fail is ON.
        val initialPayload = ProviderRoutingResolver.resolve(true, fav).providerJson!!
        assertTrue(initialPayload.get("allow_fallbacks").asBoolean)

        // Step 1: top preferred fails -> switches to second preferred provider while staying in Preferred mode.
        val firstSwitch = ChatProviderAutoSwitch.resolveSwitch(fav, fav)
        assertNotNull(firstSwitch)
        assertEquals("together", firstSwitch!!.nextProvider)
        assertEquals(FavoriteModelObject.ROUTING_PREFERRED, firstSwitch.nextRouting.routingType)
        assertEquals(listOf("together"), firstSwitch.nextRouting.providerOrder)
        assertTrue(firstSwitch.nextRouting.allowFallbacks)
        assertTrue(ProviderRoutingResolver.resolve(true, firstSwitch.nextRouting).providerJson!!.get("allow_fallbacks").asBoolean)

        // Step 2: second preferred also fails -> falls back to Automatic preserving ignoredProviders.
        val secondSwitch = ChatProviderAutoSwitch.resolveSwitch(
            fav,
            firstSwitch.nextRouting,
            alreadyTried = setOf("anthropic")
        )
        assertNotNull(secondSwitch)
        assertEquals(FavoriteModelObject.ROUTING_AUTOMATIC, secondSwitch!!.nextProvider)
        assertEquals(FavoriteModelObject.ROUTING_AUTOMATIC, secondSwitch.nextRouting.routingType)
        assertEquals(listOf("blocked-provider"), secondSwitch.nextRouting.ignoredProviders)

        // Step 3: if Automatic also fails, stops cleanly.
        assertNull(
            ChatProviderAutoSwitch.resolveSwitch(
                fav,
                secondSwitch.nextRouting,
                alreadyTried = setOf("anthropic", "together")
            )
        )
    }

    @Test
    fun resolveSwitchInPreferredModeNeverFallsBackToAutomaticOrUnlistedWhenAllowFallbacksIsOff() {
        val fav = FavoriteModelObject(
            modelId = "claude-sonnet",
            endpointId = "ep1",
            routingType = FavoriteModelObject.ROUTING_PREFERRED,
            allowFallbacks = false,
            providerOrder = listOf("anthropic", "together"),
            // Starred provider "fireworks" is NOT in the explicit preferred list.
            favoriteProviders = listOf("anthropic", "together", "fireworks"),
            ignoredProviders = listOf("blocked-provider"),
            autoSwitchProvider = true
        )

        // Outgoing request sends allow_fallbacks = false when Allow Other Providers if Preferred Fail is OFF.
        val initialPayload = ProviderRoutingResolver.resolve(true, fav).providerJson!!
        assertFalse(initialPayload.get("allow_fallbacks").asBoolean)

        // Step 1: top preferred fails -> switches to second explicitly picked preferred provider with allow_fallbacks = false.
        val firstSwitch = ChatProviderAutoSwitch.resolveSwitch(fav, fav)
        assertNotNull(firstSwitch)
        assertEquals("together", firstSwitch!!.nextProvider)
        assertEquals(FavoriteModelObject.ROUTING_PREFERRED, firstSwitch.nextRouting.routingType)
        assertEquals(listOf("together"), firstSwitch.nextRouting.providerOrder)
        assertFalse(firstSwitch.nextRouting.allowFallbacks)
        assertFalse(ProviderRoutingResolver.resolve(true, firstSwitch.nextRouting).providerJson!!.get("allow_fallbacks").asBoolean)

        // Step 2: all explicitly picked preferred providers failed -> MUST return null
        // (never try unlisted "fireworks" and never fall back to Automatic mode).
        assertNull(
            ChatProviderAutoSwitch.resolveSwitch(
                fav,
                firstSwitch.nextRouting,
                alreadyTried = setOf("anthropic")
            )
        )
    }

    @Test
    fun resolveSwitchInPreferredModeStepsFromStickyPromotedTopProviderToRemainingProviders() {
        val fav = FavoriteModelObject(
            modelId = "claude-sonnet",
            endpointId = "ep1",
            routingType = FavoriteModelObject.ROUTING_PREFERRED,
            providerOrder = listOf("deepinfra", "crusoe", "together"),
            favoriteProviders = listOf("deepinfra", "crusoe", "together"),
            autoSwitchProvider = true
        )
        // Sticky provider "crusoe" was promoted to #1 for today's request and then failed.
        val stickyEffective = fav.copy().apply {
            providerOrder = listOf("crusoe", "deepinfra", "together")
        }
        val firstSwitch = ChatProviderAutoSwitch.resolveSwitch(fav, stickyEffective)
        assertNotNull(firstSwitch)
        assertEquals("crusoe", firstSwitch!!.failedProvider)
        assertEquals("deepinfra", firstSwitch.nextProvider)
        assertEquals(FavoriteModelObject.ROUTING_PREFERRED, firstSwitch.nextRouting.routingType)
        assertEquals(listOf("deepinfra", "together"), firstSwitch.nextRouting.providerOrder)
    }

    @Test
    fun resolveSwitchInOnlyModeSupportsSeparatedBackupList() {
        val fav = FavoriteModelObject(
            modelId = "claude-sonnet",
            endpointId = "ep1",
            routingType = FavoriteModelObject.ROUTING_ONLY,
            selectedProvider = "deepinfra",
            favoriteProviders = listOf("crusoe"),
            autoSwitchProvider = true
        )
        val plan = ChatProviderAutoSwitch.resolveSwitch(fav, fav)
        assertNotNull(plan)
        assertEquals("deepinfra", plan!!.failedProvider)
        assertEquals("crusoe", plan.nextProvider)
    }
}
