package org.teslasoft.assistant.providers

import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject

class ProviderRoutingRecoveryTest {
    private fun only(provider: String) = FavoriteModelObject("model", "profile",
        FavoriteModelObject.ROUTING_ONLY, provider)

    @Test fun replacingAConfirmedMissingDefaultIsNotATrialAndKeepsOnlyMode() {
        val old = only("gone").apply {
            favoriteProviders = listOf("gone", "starred")
            providerOrder = listOf("gone", "starred")
            ignoredProviders = listOf("gone", "ignored")
            reasoningEffort = "high"
            temperature = 0.7f
        }
        val replacement = ProviderRoutingRecovery.replacement(old, only("new"), setOf("new", "starred"))!!
        assertEquals("new", replacement.selectedProvider)
        assertEquals(FavoriteModelObject.ROUTING_ONLY, replacement.routingType)
        assertEquals(listOf("starred"), replacement.favoriteProviders)
        assertEquals("high", replacement.reasoningEffort)
        assertEquals(0.7f, replacement.temperature)
        assertEquals("gone", old.selectedProvider)
    }

    @Test fun aValidDefaultStillAllowsTheExistingTrialBehavior() {
        assertNull(ProviderRoutingRecovery.replacement(only("old"), only("new"), setOf("old", "new")))
    }

    @Test fun unknownDiscoveryOrAnUnavailableReplacementNeverRewritesTheFavorite() {
        assertNull(ProviderRoutingRecovery.replacement(only("gone"), only("new"), null))
        assertNull(ProviderRoutingRecovery.replacement(only("gone"), only("new"), emptySet()))
        assertNull(ProviderRoutingRecovery.replacement(only("gone"), only(""), setOf("new")))
    }

    @Test fun aDifferentProfileOrModelCannotBeRepairedUsingThisDiscovery() {
        assertNull(ProviderRoutingRecovery.replacement(only("gone"), only("new").apply { endpointId = "other" }, setOf("new")))
        assertNull(ProviderRoutingRecovery.replacement(only("gone"), only("new").apply { modelId = "other" }, setOf("new")))
    }

    @Test fun theBadgeFollowsTheSavedDefaultAndClearsForAnyOrAValidProvider() {
        val available = setOf("new")
        assertTrue(ProviderRoutingRecovery.unavailableDefault(only("gone"), available))
        assertFalse(ProviderRoutingRecovery.unavailableDefault(only("NEW"), available))
        assertFalse(ProviderRoutingRecovery.unavailableDefault(only("gone"), null))
        assertFalse(ProviderRoutingRecovery.unavailableDefault(only(""), available))
        assertFalse(ProviderRoutingRecovery.unavailableDefault(only("gone").apply {
            routingType = FavoriteModelObject.ROUTING_AUTOMATIC
        }, available))
    }

    @Test fun confirmedMissingProvidersAreNotOfferedAndUnknownResultsDoNotHideChoices() {
        val providers = listOf("gone", "New", "starred")
        assertEquals(listOf("New", "starred"), ProviderRoutingRecovery.visibleProviders(providers, setOf("new", "starred")))
        assertEquals(providers, ProviderRoutingRecovery.visibleProviders(providers, null))
        assertTrue(ProviderRoutingRecovery.visibleProviders(providers, emptySet()).isEmpty())
    }
}
