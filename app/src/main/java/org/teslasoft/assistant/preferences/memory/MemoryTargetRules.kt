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

/**
 * Shared target-link rules for saved memories (Step 4).
 *
 *  - Companion memories always require at least one owner before activation.
 *  - Roleplay scopes (world, campaign, rp_character) require an explicit choice
 *    in the editor/review form: either one or more real targets, or the
 *    deliberate Unlinked state (stored with an empty target list so automatic
 *    retrieval stays isolated until the user links a real target).
 */
object MemoryTargetRules {
    val ROLEPLAY_SCOPES: Set<String> = setOf("world", "campaign", "rp_character")

    const val FILTER_ALL = "all"
    const val FILTER_UNLINKED = "unlinked"
    const val FILTER_LINKED = "linked"

    fun isRoleplayScope(scope: String): Boolean = scope in ROLEPLAY_SCOPES

    fun targetsForScope(memory: MemoryRecord): List<String> = when (memory.scope) {
        "companion" -> memory.companionIds
        "project" -> memory.projectIds
        "world" -> memory.worldIds
        "campaign" -> memory.campaignIds
        "rp_character" -> memory.roleplayCharacterIds
        else -> emptyList()
    }

    fun isUnlinkedRoleplay(memory: MemoryRecord): Boolean =
        isRoleplayScope(memory.scope) && targetsForScope(memory).isEmpty()

    fun isLinkedRoleplay(memory: MemoryRecord): Boolean =
        isRoleplayScope(memory.scope) && targetsForScope(memory).isNotEmpty()

    /** A companion memory cannot become active without at least one owner. */
    fun isMissingRequiredOwner(memory: MemoryRecord): Boolean =
        memory.scope == "companion" && memory.companionIds.isEmpty()

    /** Form validation before saving: companion needs an owner; roleplay scopes
     *  need either real target(s) or an explicit Unlinked selection. */
    fun hasValidFormSelection(
        scope: String,
        selectedTargetIds: Collection<String>,
        explicitlyUnlinked: Boolean
    ): Boolean = when {
        scope == "companion" -> selectedTargetIds.isNotEmpty()
        isRoleplayScope(scope) -> selectedTargetIds.isNotEmpty() || explicitlyUnlinked
        else -> true
    }

    fun matchesTargetLinkFilter(memory: MemoryRecord, filter: String): Boolean = when (filter) {
        FILTER_UNLINKED -> isUnlinkedRoleplay(memory)
        FILTER_LINKED -> isLinkedRoleplay(memory)
        else -> true
    }

    fun isUnlinkedToken(raw: String?): Boolean =
        raw?.trim()?.equals("unlinked", ignoreCase = true) == true
}
