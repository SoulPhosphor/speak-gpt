package org.teslasoft.assistant.ui.chat.setup

import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.conversation.setup.ExperimentalSetup
import org.teslasoft.assistant.conversation.setup.ExperimentalSetupCodec
import org.teslasoft.assistant.conversation.setup.ExperimentalSetupTest.Companion.model

class ParallelModelSelectionTest {
    @Test fun cardGearUpdatesTheConnectionAndPreservesCardAndPrimary() {
        val a = model("a")
        val b = model("b")
        val draft = ExperimentalSetup(ExperimentalSetup.Mode.PARALLEL, models = listOf(a, b), primaryId = "a")
        val profile = org.teslasoft.assistant.preferences.dto.ApiEndpointObject(
            "New", "https://new.invalid", "fixture-secret", chatEndpoint = "/new/chat", id = "profile-new",
            authType = "api-key", identity = "openrouter")
        val settings = a.settings().apply { endpointId = profile.id }
        val edited = SetupModelResolver.rebind(a, settings, profile)
        val saved = draft.selectCard(a.id, edited)
        saved.validate()
        val raw = ExperimentalSetupCodec.encode(saved)
        assertFalse(raw.contains("fixture-secret"))
        val reopened = ExperimentalSetupCodec.decode(raw)
        assertEquals("a", reopened.primaryId)
        val card = reopened.models.first()
        assertEquals("a", card.id)
        assertEquals(profile.host, card.endpointHost)
        assertEquals(profile.chatEndpoint, card.chatPath)
        assertEquals(profile.authType, card.authType)
        assertEquals(profile.identity, card.endpointIdentity)
        assertEquals(profile.id, card.endpointId)
        assertEquals(profile.id, card.settings().endpointId)
        assertEquals(a.settings().temperature, card.settings().temperature)
        assertEquals(b, reopened.models.last())
    }

    @Test fun changingProfileToAnExistingCardRemovesTheOldRequestAndUpdatesTheDestination() {
        val a = model("a")
        val b = model("b")
        val c = model("c")
        val draft = ParallelModelSelection(ExperimentalSetupCodec.encode(ExperimentalSetup(models = listOf(a, b, c))))
        assertTrue(draft.replaceProfile(a.identity, model("edited", "profile-b")))
        val reopened = ParallelModelSelection(draft.raw())
        assertEquals(listOf("b", "c"), reopened.models.map { it.id })
        assertFalse(reopened.contains(a.identity))
        assertEquals("provider-edited", reopened.models.first().settings().selectedProvider)
        assertEquals(c, reopened.models.last())
    }

    @Test fun movingToAnUnusedProfileKeepsCardPositionAndId() {
        val a = model("a")
        val b = model("b")
        val draft = ParallelModelSelection(ExperimentalSetupCodec.encode(ExperimentalSetup(models = listOf(a, b))))
        val replacement = model("edited", "profile-c")
        val defaults = replacement.settings().apply {
            temperature = 0.95f
            topP = 0.75f
            streaming = true
            presencePenalty = 0.25f
            frequencyPenalty = 0.5f
        }
        assertTrue(draft.replaceProfile(a.identity, replacement.copy(settingsJson = com.google.gson.Gson().toJson(defaults))))
        val moved = ParallelModelSelection(draft.raw()).models.first().settings()
        assertEquals(a.settings().temperature, moved.temperature)
        assertEquals(a.settings().topP, moved.topP)
        assertEquals(a.settings().streaming, moved.streaming)
        assertEquals(a.settings().presencePenalty, moved.presencePenalty)
        assertEquals(a.settings().frequencyPenalty, moved.frequencyPenalty)
        assertEquals("provider-edited", moved.selectedProvider)
        assertEquals("profile-c", moved.endpointId)
        assertEquals(listOf("a", "b"), draft.models.map { it.id })
        assertEquals("profile-c", draft.models.first().endpointId)
        assertEquals(b, draft.models.last())
    }

    @Test fun limitAndDeselectUseEndpointIdentityRatherThanDisplayName() {
        val draft = ParallelModelSelection(ExperimentalSetupCodec.encode(ExperimentalSetup()))
        (1..4).forEach { assertTrue(draft.toggle(model(it.toString()))) }
        val full = draft.raw()
        assertFalse(draft.toggle(model("5")))
        assertEquals(full, draft.raw())
        // A second picker visit mints another draft id, but toggles the same endpoint/model.
        assertTrue(draft.toggle(model("new-id", "profile-2")))
        assertEquals(listOf("1", "3", "4"), draft.models.map { it.id })
        assertTrue(draft.toggle(model("5")))
        assertEquals(listOf("1", "3", "4", "5"), draft.models.map { it.id })
        assertEquals(draft.models, ParallelModelSelection(draft.raw()).models)
    }

    @Test fun cancelledPickerCannotMutateTheOriginalSetupOrItsPrimary() {
        val setup = ExperimentalSetup(ExperimentalSetup.Mode.PARALLEL, models = listOf(model("a"), model("b")), primaryId = "b")
        val raw = ExperimentalSetupCodec.encode(setup)
        val draft = ParallelModelSelection(raw)
        draft.toggle(model("fresh", "profile-b"))
        assertEquals(1, draft.models.size)
        assertEquals(setup, ExperimentalSetupCodec.decode(raw))
        assertEquals("b", setup.primaryId)
    }
    @Test fun providerChangeReplacesOnlyThatDraftAssignmentAndKeepsItsIdAndOrder() {
        val a = model("a")
        val b = model("b")
        val draft = ParallelModelSelection(ExperimentalSetupCodec.encode(ExperimentalSetup(models = listOf(a, b))))
        assertTrue(draft.update(model("new-id", "profile-b").copy(endpointLabel = "Changed label")))
        assertEquals(listOf("a", "b"), draft.models.map { it.id })
        assertEquals(a, draft.models.first())
        assertEquals("Changed label", draft.models.last().endpointLabel)
    }

    @Test fun configurationEditsReachTheSelectedSnapshotWithoutReplacingRoutingOrIdentity() {
        val a = model("a")
        val b = model("b")
        val draft = ParallelModelSelection(ExperimentalSetupCodec.encode(ExperimentalSetup(models = listOf(a, b))))
        draft.editSettings(a.identity) { it.reasoningEffort = "low"; it.showReasoning = false }
        draft.editSettings(a.identity) { it.temperature = 0.9f; it.streaming = true }
        val actual = draft.models.first()
        assertEquals(a.id, actual.id)
        assertEquals(a.endpointHost, actual.endpointHost)
        assertEquals(listOf("a", "b"), draft.models.map { it.id })
        assertEquals(b, draft.models.last())
        assertEquals("provider-a", actual.settings().selectedProvider)
        assertEquals(listOf("one", "two"), actual.settings().providerOrder)
        assertEquals(listOf("three"), actual.settings().ignoredProviders)
        assertEquals("low", actual.settings().reasoningEffort)
        assertFalse(actual.settings().showReasoning)
        assertEquals(0.9f, actual.settings().temperature)
        assertTrue(actual.settings().streaming!!)
        draft.editSettings(a.identity) { model("changed").settings().copyRoutingTo(it) }
        assertEquals("provider-changed", draft.models.first().settings().selectedProvider)
        assertEquals(0.9f, draft.models.first().settings().temperature)
        assertEquals("low", draft.models.first().settings().reasoningEffort)
        assertEquals(draft.models, ParallelModelSelection(draft.raw()).models)
        draft.editSettings(model("unselected").identity) { fail("Must not edit or add an unselected model") }
        assertEquals(2, draft.models.size)
    }

}
