package org.teslasoft.assistant.preferences

import android.app.Application
import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class FavoriteEndpointMoveTest {
    private fun favorites(): FavoriteModelsPreferences {
        val prefs = RuntimeEnvironment.getApplication().getSharedPreferences("move", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        return FavoriteModelsPreferences.createSeparateForTest(prefs, { setOf("old", "new") })
    }

    @Test fun saveMovesProfileAndProviderWithoutLosingModelSettings() {
        val store = favorites()
        val model = FavoriteModelObject("same", "old", FavoriteModelObject.ROUTING_ONLY, "first")
        model.temperature = 0.25f
        model.showReasoning = false
        store.setPinned(model, true)
        val draft = model.copy().apply { endpointId = "new"; selectedProvider = "second" }
        assertEquals("first", store.getFavorite("same", "old")?.selectedProvider)
        assertTrue(store.moveRoute("old", draft))
        assertNull(store.getFavorite("same", "old"))
        val result = requireNotNull(store.getFavorite("same", "new"))
        assertEquals("second", result.selectedProvider)
        assertEquals(model.temperature, result.temperature)
        assertFalse(result.showReasoning)
        assertEquals("true", store.getFavoriteModels().single()["pinned"])
    }

    @Test fun missingEndpointOrDeletedSourceCannotLoseOrRecreateAFavorite() {
        val store = favorites()
        store.addFavoriteModel(FavoriteModelObject("same", "old"))
        assertFalse(store.moveRoute("old", FavoriteModelObject("same", "missing")))
        assertTrue(store.isFavorite("same", "old"))
        store.removeFavoriteModel("same", "old")
        assertFalse(store.moveRoute("old", FavoriteModelObject("same", "new")))
        assertTrue(store.getFavoriteModels().isEmpty())
    }

    @Test fun cleanupRejectsStaleChoicesThenMovesTheFreshFavoriteToADirectProfile() {
        val store = favorites()
        val scanned = FavoriteModelObject("same", "old", FavoriteModelObject.ROUTING_ONLY, "first")
        store.addFavoriteModel(scanned)
        val changed = scanned.copy().apply { selectedProvider = "second" }
        store.addFavoriteModel(changed)
        val direct = FavoriteModelObject("same", "new")
        assertFalse(store.moveRoute("old", direct, scanned))
        assertEquals("second", store.getFavorite("same", "old")?.selectedProvider)
        assertFalse(store.isFavorite("same", "new"))
        assertTrue(store.moveRoute("old", direct, changed))
        val result = requireNotNull(store.getFavorite("same", "new"))
        assertEquals(FavoriteModelObject.ROUTING_AUTOMATIC, result.routingType)
        assertTrue(result.selectedProvider.isEmpty())
        assertFalse(store.isFavorite("same", "old"))
    }

    @Test fun existingDestinationKeepsItsParametersWithOneNewRoute() {
        val store = favorites()
        store.addFavoriteModel(FavoriteModelObject("same", "old"))
        store.addFavoriteModel(FavoriteModelObject("same", "new").apply { topP = 0.75f })
        val chosen = FavoriteModelObject("same", "new", FavoriteModelObject.ROUTING_ONLY, "selected")
        assertTrue(store.moveRoute("old", chosen))
        assertEquals(1, store.getFavoriteModels().size)
        assertEquals(0.75f, store.getFavorite("same", "new")?.topP)
        assertEquals("selected", store.getFavorite("same", "new")?.selectedProvider)
    }
}
