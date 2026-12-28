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
}
