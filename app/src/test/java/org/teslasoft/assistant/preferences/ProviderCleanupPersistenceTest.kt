package org.teslasoft.assistant.preferences

import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.preferences.models.ProviderCleanupPolicy

class ProviderCleanupPersistenceTest {
    private fun only(provider: String) = FavoriteModelObject("model", "profile", FavoriteModelObject.ROUTING_ONLY, provider)

    @Test fun savingAutomaticKeepsTheFavoriteAndItsSettingsWithoutRequiringPinnedProviders() {
        val preferences = FakeSharedPreferences()
        val favorites = FavoriteModelsPreferences.createSeparateForTest(preferences, { setOf("profile") })
        favorites.addFavoriteModel(only("gone").apply { reasoningEffort = "high"; temperature = 0.6f })
        val expected = favorites.getFavorite("model", "profile")!!
        val draft = expected.copy().apply { routingType = FavoriteModelObject.ROUTING_AUTOMATIC }
        val replacement = ProviderCleanupPolicy.fromEditor(draft, setOf("live"))!!
        assertTrue(favorites.applyProviderCleanup(expected, replacement))
        val reopened = FavoriteModelsPreferences.createSeparateForTest(preferences, { setOf("profile") })
        val saved = reopened.getFavorite("model", "profile")!!
        assertEquals(FavoriteModelObject.ROUTING_AUTOMATIC, saved.routingType)
        assertTrue(saved.selectedProvider.isEmpty())
        assertEquals("high", saved.reasoningEffort)
        assertEquals(0.6f, saved.temperature)
    }

    @Test fun cleanupPersistsProvidersWithoutErasingPinsOrUnrelatedSettingsSavedDuringEditing() {
        val preferences = FakeSharedPreferences()
        val favorites = FavoriteModelsPreferences.createSeparateForTest(preferences, { setOf("profile") })
        favorites.addFavoriteModel(only("gone"))
        favorites.setFavoriteProviders("model", "profile", listOf("gone", "live"))
        favorites.setPinned(only("gone"), true)
        val expected = favorites.getFavorite("model", "profile")!!
        // A different settings screen saves reasoning/sampling after cleanup opened.
        favorites.addFavoriteModel(expected.copy().apply { reasoningEffort = "high"; temperature = 0.7f })
        val replacement = ProviderCleanupPolicy.withoutUnavailable(expected, setOf("live"))!!
        assertTrue(favorites.applyProviderCleanup(expected, replacement))

        val reopened = FavoriteModelsPreferences.createSeparateForTest(preferences, { setOf("profile") })
        val saved = reopened.getFavorite("model", "profile")!!
        assertEquals("live", saved.selectedProvider)
        assertEquals(listOf("live"), saved.favoriteProviders)
        assertEquals("high", saved.reasoningEffort)
        assertEquals(0.7f, saved.temperature)
        assertEquals("true", reopened.getFavoriteModels().single()["pinned"])
    }

    @Test fun anOldCleanupActionCannotReplaceNewerRoutingOrResurrectADeletedFavorite() {
        val favorites = FavoriteModelsPreferences.createSeparateForTest(FakeSharedPreferences(), { setOf("profile") })
        favorites.addFavoriteModel(only("gone"))
        val old = favorites.getFavorite("model", "profile")!!
        favorites.addFavoriteModel(only("new"))
        assertFalse(favorites.applyProviderCleanup(old, null))
        assertEquals("new", favorites.getFavorite("model", "profile")!!.selectedProvider)
        val current = favorites.getFavorite("model", "profile")!!
        assertTrue(favorites.applyProviderCleanup(current, null))
        assertFalse(favorites.isFavorite("model", "profile"))
        assertFalse(favorites.applyProviderCleanup(current, only("live")))
        assertFalse(favorites.isFavorite("model", "profile"))
    }

    @Test fun deletionIsScopedToTheExactProfileAndJobStore() {
        val first = FakeSharedPreferences()
        val second = FakeSharedPreferences()
        val favorites = FavoriteModelsPreferences.createSeparateForTest(first, { setOf("profile", "other") })
        val otherJob = FavoriteModelsPreferences.createSeparateForTest(second, { setOf("profile") })
        favorites.addFavoriteModel(only("gone"))
        favorites.addFavoriteModel(only("live").apply { endpointId = "other" })
        otherJob.addFavoriteModel(only("job-provider"))
        assertTrue(favorites.applyProviderCleanup(favorites.getFavorite("model", "profile")!!, null))
        assertTrue(favorites.isFavorite("model", "other"))
        assertEquals("job-provider", otherJob.getFavorite("model", "profile")!!.selectedProvider)
    }
}
