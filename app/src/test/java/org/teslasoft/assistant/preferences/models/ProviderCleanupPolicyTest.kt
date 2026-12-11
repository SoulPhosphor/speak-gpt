package org.teslasoft.assistant.preferences.models

import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject

class ProviderCleanupPolicyTest {
    private fun only() = FavoriteModelObject("vendor/model", "profile", FavoriteModelObject.ROUTING_ONLY, "gone")

    @Test fun choosingAutomaticRepairsRoutingButExplicitlyRemovingTheLastPinnedProviderStillDeletes() {
        val draft = only().apply {
            routingType = FavoriteModelObject.ROUTING_AUTOMATIC
            favoriteProviders = listOf("gone")
            providerOrder = listOf("gone")
            reasoningEffort = "high"
        }
        val repaired = ProviderCleanupPolicy.fromEditor(draft, setOf("live"))!!
        assertEquals(FavoriteModelObject.ROUTING_AUTOMATIC, repaired.routingType)
        assertTrue(repaired.selectedProvider.isEmpty())
        assertTrue(repaired.providerOrder.isEmpty())
        assertTrue(repaired.favoriteProviders.isEmpty())
        assertEquals("high", repaired.reasoningEffort)
        assertNull(ProviderCleanupPolicy.withoutUnavailable(draft, setOf("live")))
        assertEquals("gone", draft.selectedProvider)
    }

    @Test fun onlyModeKeepsOtherSavedProvidersAndRepairsTheMissingDefault() {
        val original = only().apply {
            favoriteProviders = listOf("Gone", "live", "backup")
            reasoningEffort = "high"
            temperature = 0.6f
        }
        val replacement = ProviderCleanupPolicy.withoutUnavailable(original, setOf("LIVE", "backup"))!!
        assertEquals(listOf("Gone"), ProviderCleanupPolicy.missing(original, setOf("live", "backup")))
        assertEquals(listOf("live", "backup"), replacement.favoriteProviders)
        assertEquals("live", replacement.selectedProvider)
        assertEquals(FavoriteModelObject.ROUTING_ONLY, replacement.routingType)
        assertEquals("high", replacement.reasoningEffort)
        assertEquals(0.6f, replacement.temperature)
        assertEquals("gone", original.selectedProvider)
        assertEquals(listOf("Gone", "live", "backup"), original.favoriteProviders)
    }

    @Test fun preferredModeRetainsPriorityAndTheFallbackSetting() {
        val original = only().apply {
            routingType = FavoriteModelObject.ROUTING_PREFERRED
            providerOrder = listOf("first", "gone", "last")
            favoriteProviders = listOf("gone", "first")
            allowFallbacks = false
            ignoredProviders = listOf("gone", "blocked")
        }
        val replacement = ProviderCleanupPolicy.withoutUnavailable(original, setOf("first", "last", "blocked"))!!
        assertEquals(listOf("first", "last"), replacement.providerOrder)
        assertEquals(listOf("first"), replacement.favoriteProviders)
        assertEquals(listOf("blocked"), replacement.ignoredProviders)
        assertFalse(replacement.allowFallbacks)
    }

    @Test fun anUnselectedLiveProviderCannotKeepAnEmptyFavoriteAlive() {
        val original = only()
        assertEquals(listOf("gone"), ProviderCleanupPolicy.missing(original, setOf("somewhere-else")))
        assertNull(ProviderCleanupPolicy.withoutUnavailable(original, setOf("somewhere-else")))
    }

    @Test fun automaticModeIgnoresInactiveRoutingAndExplicitlyIgnoredProviders() {
        val original = only().apply {
            routingType = FavoriteModelObject.ROUTING_AUTOMATIC
            providerOrder = listOf("old-preference")
            ignoredProviders = listOf("blocked")
            favoriteProviders = listOf("live")
        }
        assertEquals(listOf("live"), ProviderCleanupPolicy.selected(original))
        assertTrue(ProviderCleanupPolicy.missing(original, setOf("LIVE")).isEmpty())
        assertNotNull(ProviderCleanupPolicy.withoutUnavailable(original, setOf("LIVE")))
    }

    @Test fun aNewProviderSelectedInTheEditorPreventsDeletingTheFavorite() {
        val draft = only().apply { selectedProvider = "new"; favoriteProviders = listOf("gone") }
        val replacement = ProviderCleanupPolicy.withoutUnavailable(draft, setOf("new"))!!
        assertEquals("new", replacement.selectedProvider)
        assertTrue(replacement.favoriteProviders.isEmpty())
    }
}
