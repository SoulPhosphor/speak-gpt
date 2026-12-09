package org.teslasoft.assistant.preferences

import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject

class FavoriteProviderRecoveryPersistenceTest {
    private fun only(provider: String) = FavoriteModelObject("model", "profile", FavoriteModelObject.ROUTING_ONLY, provider)

    @Test fun replacementIsTheDefaultAfterReopeningAndTheOldProviderIsDiscarded() {
        val prefs = FakeSharedPreferences()
        val favorites = FavoriteModelsPreferences.createSeparateForTest(prefs, { setOf("profile") })
        favorites.addFavoriteModel(only("gone").apply { reasoningEffort = "high"; temperature = 0.6f })
        favorites.setFavoriteProviders("model", "profile", listOf("gone", "starred"))
        assertTrue(favorites.replaceUnavailableProvider(only("new"), setOf("new", "starred")))

        val reopened = FavoriteModelsPreferences.createSeparateForTest(prefs, { setOf("profile") })
            .getFavorite("model", "profile")!!
        assertEquals("new", reopened.selectedProvider)
        assertEquals(FavoriteModelObject.ROUTING_ONLY, reopened.routingType)
        assertEquals(listOf("starred"), reopened.favoriteProviders)
        assertEquals("high", reopened.reasoningEffort)
        assertEquals(0.6f, reopened.temperature)
    }

    @Test fun aDeletedFavoriteOrANewValidDefaultIsNotOverwrittenByAnOldRepair() {
        val favorites = FavoriteModelsPreferences.createSeparateForTest(FakeSharedPreferences(), { setOf("profile") })
        assertFalse(favorites.replaceUnavailableProvider(only("new"), setOf("new")))
        assertFalse(favorites.isFavorite("model", "profile"))
        favorites.addFavoriteModel(only("valid"))
        assertFalse(favorites.replaceUnavailableProvider(only("new"), setOf("valid", "new")))
        assertEquals("valid", favorites.getFavorite("model", "profile")!!.selectedProvider)
    }

    @Test fun aFailedSaveKeepsTheOldDefaultAndReportsNoRecovery() {
        val prefs = FakeSharedPreferences()
        var fail = false
        val refusing = object : android.content.SharedPreferences by prefs {
            override fun edit(): android.content.SharedPreferences.Editor {
                val actual = prefs.edit()
                return object : android.content.SharedPreferences.Editor by actual {
                    override fun commit(): Boolean = if (fail) false else actual.commit()
                    override fun putString(key: String?, value: String?): android.content.SharedPreferences.Editor {
                        actual.putString(key, value)
                        return this
                    }
                }
            }
        }
        val favorites = FavoriteModelsPreferences.createSeparateForTest(refusing, { setOf("profile") })
        favorites.addFavoriteModel(only("gone"))
        fail = true
        assertFalse(favorites.replaceUnavailableProvider(only("new"), setOf("new")))
        assertEquals("gone", favorites.getFavorite("model", "profile")!!.selectedProvider)
    }
}
