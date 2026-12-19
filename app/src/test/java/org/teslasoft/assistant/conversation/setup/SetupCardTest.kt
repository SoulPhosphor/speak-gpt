package org.teslasoft.assistant.conversation.setup

import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test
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

    @Test fun rejectsDuplicateStaleAndFifthChoices() {
        val setup = (1..4).fold(ExperimentalSetup()) { draft, i -> draft.selectCard(null, model("m$i")) }
        assertThrows(IllegalArgumentException::class.java) { setup.selectCard(null, model("extra")) }
        assertThrows(IllegalArgumentException::class.java) { setup.selectCard("id-m1", model("m2")) }
        assertThrows(IllegalArgumentException::class.java) { setup.selectCard("missing", model("extra")) }
        assertEquals(4, setup.selectCard("id-m4", model("extra")).models.size)
    }
}
