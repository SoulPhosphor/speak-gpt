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

package org.teslasoft.assistant.preferences.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.preferences.memory.archivist.ArchivistResponseParser
import org.teslasoft.assistant.preferences.memory.archivist.ArchivistRuntimeProtocol
import org.teslasoft.assistant.preferences.memory.archivist.ArchivistSceneContext
import org.teslasoft.assistant.preferences.memory.archivist.ArchivistTarget

class MemoryTargetRulesTest {

    private fun record(
        scope: String,
        companionIds: List<String> = emptyList(),
        worldIds: List<String> = emptyList(),
        campaignIds: List<String> = emptyList(),
        rpIds: List<String> = emptyList()
    ) = MemoryRecord(
        memoryId = "mem-1",
        scope = scope,
        content = "Test memory content",
        embeddingText = null,
        tagsJson = "[]",
        importance = 0,
        worldIds = worldIds,
        roleplayCharacterIds = rpIds,
        campaignIds = campaignIds,
        projectIds = emptyList(),
        protectionJson = null,
        modeHintsJson = "[]",
        createdAt = "2026-12-25T00:00:00Z",
        updatedAt = null,
        status = "active",
        supersedes = null,
        companionIds = companionIds,
        entityRefs = emptyList(),
        changeLog = emptyList()
    )

    @Test
    fun roleplayScopesRequireEitherARealTargetOrExplicitUnlinked() {
        for (scope in listOf("world", "campaign", "rp_character")) {
            assertFalse("$scope with nothing chosen must be rejected",
                MemoryTargetRules.hasValidFormSelection(scope, emptyList(), explicitlyUnlinked = false))
            assertTrue("$scope with explicit Unlinked is valid",
                MemoryTargetRules.hasValidFormSelection(scope, emptyList(), explicitlyUnlinked = true))
            assertTrue("$scope with a real target is valid",
                MemoryTargetRules.hasValidFormSelection(scope, listOf("t1"), explicitlyUnlinked = false))
        }
    }

    @Test
    fun companionAlwaysRequiresARealOwnerEvenIfUnlinkedFlagWereTrue() {
        assertFalse(MemoryTargetRules.hasValidFormSelection("companion", emptyList(), explicitlyUnlinked = false))
        assertFalse(MemoryTargetRules.hasValidFormSelection("companion", emptyList(), explicitlyUnlinked = true))
        assertTrue(MemoryTargetRules.hasValidFormSelection("companion", listOf("comp-1"), explicitlyUnlinked = false))
        assertTrue(MemoryTargetRules.isMissingRequiredOwner(record("companion")))
        assertFalse(MemoryTargetRules.isMissingRequiredOwner(record("companion", companionIds = listOf("comp-1"))))
        assertFalse(MemoryTargetRules.isMissingRequiredOwner(record("world")))
    }

    @Test
    fun targetLinkFilterSeparatesUnlinkedAndLinkedRoleplayMemories() {
        val unlinkedWorld = record("world")
        val linkedWorld = record("world", worldIds = listOf("w1"))
        val unlinkedChar = record("rp_character")
        val realLife = record("real_life")

        assertTrue(MemoryTargetRules.matchesTargetLinkFilter(unlinkedWorld, MemoryTargetRules.FILTER_UNLINKED))
        assertTrue(MemoryTargetRules.matchesTargetLinkFilter(unlinkedChar, MemoryTargetRules.FILTER_UNLINKED))
        assertFalse(MemoryTargetRules.matchesTargetLinkFilter(linkedWorld, MemoryTargetRules.FILTER_UNLINKED))
        assertFalse(MemoryTargetRules.matchesTargetLinkFilter(realLife, MemoryTargetRules.FILTER_UNLINKED))

        assertTrue(MemoryTargetRules.matchesTargetLinkFilter(linkedWorld, MemoryTargetRules.FILTER_LINKED))
        assertFalse(MemoryTargetRules.matchesTargetLinkFilter(unlinkedWorld, MemoryTargetRules.FILTER_LINKED))
        assertFalse(MemoryTargetRules.matchesTargetLinkFilter(realLife, MemoryTargetRules.FILTER_LINKED))

        for (m in listOf(unlinkedWorld, linkedWorld, unlinkedChar, realLife)) {
            assertTrue(MemoryTargetRules.matchesTargetLinkFilter(m, MemoryTargetRules.FILTER_ALL))
        }
    }

    @Test
    fun scannerAcceptsEmptyOrExplicitUnlinkedForRoleplayScopesWhileRejectingUnknownRefs() {
        val protocol = ArchivistRuntimeProtocol.create(
            ArchivistSceneContext(null, null, null, null, null),
            emptyList(),
            listOf(ArchivistTarget("w1", "world", "Aethelgard", "active"))
        )
        val raw = """{
            "memories": [
                {"scope": "world", "content": "The sunken citadel floods at dusk.", "target_refs": []},
                {"scope": "rp_character", "content": "Slate carries a silver dagger.", "target_refs": ["unlinked"]}
            ]
        }"""
        val parsed = ArchivistResponseParser.complete(raw, protocol, null)
        assertEquals(2, parsed.memories.size)
        assertTrue(parsed.memories.all { it.targetIds.isEmpty() && !it.unresolvedTargetReference })

        val badRef = """{"memories":[{"scope":"world","content":"Some lore","target_refs":["T999"]}]}"""
        var failed = false
        try {
            ArchivistResponseParser.complete(badRef, protocol, null)
        } catch (_: Exception) {
            failed = true
        }
        assertTrue("Unknown non-unlinked target reference must still fail completeness", failed)
    }
}
