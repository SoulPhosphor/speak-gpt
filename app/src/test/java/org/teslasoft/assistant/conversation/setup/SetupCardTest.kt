package org.teslasoft.assistant.conversation.setup

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.ui.chat.setup.SetupCards
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject

class SetupCardTest {
    private fun model(name: String) = SetupModel("id-$name", "endpoint", name, "https://example.org",
        "/chat", "Bearer", "test", Gson().toJson(FavoriteModelObject(name, "endpoint")))

    @Test fun oneCardAtATimeKeepsOrderAndPrimaryAcrossReopen() {
        val first = model("first")
        val single = ExperimentalSetup(mode = ExperimentalSetup.Mode.PARALLEL).selectCard(null, first)
        assertThrows(IllegalArgumentException::class.java) { single.validate() }
        val second = model("second")
        val pair = single.selectCard(null, second)
        val changed = pair.selectCard(first.id, model("new"))
        assertEquals(first.id, changed.primaryId)
        assertEquals(listOf(model("new").copy(id = first.id), second), changed.models)
        assertEquals(changed, ExperimentalSetupCodec.decode(ExperimentalSetupCodec.encode(changed)))
        assertEquals(first, pair.models.first())
    }

    @Test fun twoBlankCardsKeepTheirPositionsEvenWhenFilledBackwards() {
        var draft = ExperimentalSetup(mode = ExperimentalSetup.Mode.PARALLEL)
        val cards = SetupCards(draft)
        assertEquals(2, cards.size)
        assertNull(cards.id(0))
        assertNull(cards.id(1))
        draft = cards.select(draft, 1, model("bottom"))
        assertThrows(IllegalArgumentException::class.java) { draft.validate() }
        val restored = SetupCards(draft, cards.ids())
        draft = restored.select(draft, 0, model("top"))
        assertEquals(listOf("top", "bottom"), draft.models.map { it.modelId })
        draft.validate()
        repeat(3) { restored.add() }
        assertEquals(4, restored.size)
        assertNull(restored.id(2))
        assertNull(restored.id(3))
        repeat(2) { draft = restored.remove(draft, 2) }
        draft = restored.remove(draft, 0)
        assertEquals(2, restored.size)
        assertNull(restored.id(0))
        assertEquals("bottom", draft.models.single().modelId)
        assertThrows(IllegalArgumentException::class.java) { draft.validate() }
    }

    @Test fun rejectsDuplicateStaleAndFifthChoices() {
        val setup = (1..4).fold(ExperimentalSetup()) { draft, i -> draft.selectCard(null, model("m$i")) }
        assertThrows(IllegalArgumentException::class.java) { setup.selectCard(null, model("extra")) }
        assertThrows(IllegalArgumentException::class.java) { setup.selectCard("id-m1", model("m2")) }
        assertThrows(IllegalArgumentException::class.java) { setup.selectCard("missing", model("extra")) }
        assertEquals(4, setup.selectCard("id-m4", model("extra")).models.size)
    }
}
