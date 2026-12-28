/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.util.summarizer

import org.json.JSONArray
import org.json.JSONObject

/**
 * The compaction version tabs (compaction-versions-plan.md, owner-approved
 * Nov 2 2026). Each version is the whole compacted text as it stood after one
 * compaction, with the number of stored messages it covers. Up to
 * [MAX_VERSIONS] core versions are kept, each with two optional refinements.
 *
 * The version in use ([State.activeIndex]) is the one sent to the main AI and
 * the one the next compaction builds on. Its current text always lives in the
 * chat's saved compacted text (so the user's edits there count); the copy in
 * this list is refreshed from it whenever the list is rewritten. Versions
 * after the one in use are Unused: they can be put back with Use This
 * Summary until the next compaction deletes them.
 */
object CompactionVersions {

    const val MAX_VERSIONS = 4

    data class Version(
        /** Stored messages this version covers, from the first message. */
        val count: Int,
        val text: String,
        /** Where the compaction that made this version started, and the text
         *  it started from: what a redo of only this step needs. */
        val baseCount: Int,
        val baseText: String,
        // A refinement freezes its exact input in baseText, even after deletion of its parent.
        val slot: Int = 0,
        val parentSlot: Int = 0
    )

    data class State(val versions: List<Version>, val activeIndex: Int) {
        val active: Version? get() = versions.getOrNull(activeIndex)

        /** Versions after the one in use: shown as Unused. */
        fun isUnused(index: Int): Boolean = index > activeIndex && index < versions.size
    }

    private fun State.groupEnd(index: Int): Int =
        (index + 1 until versions.size).firstOrNull { versions[it].slot == 0 } ?: versions.size

    private fun State.core(index: Int): Int = (index downTo 0).first { versions[it].slot == 0 }

    private fun State.newestCore() = versions.indexOfLast { it.slot == 0 }

    fun canRefine(state: State, index: Int): Boolean {
        val core = state.newestCore()
        return core >= 0 && index in core until state.versions.size && state.versions.size - core < 3
    }

    // Retrying an older group would silently rewind the boundary and cause the
    // next compaction to discard every later group. Only explicit Use may rewind.
    fun canRetry(state: State, index: Int): Boolean {
        val core = state.newestCore()
        return core >= 0 && index in (core + 1) until state.versions.size
    }

    fun refined(state: State, index: Int, redo: Boolean, text: String): State {
        val source = state.versions[index]
        require(text.isNotBlank())
        val next = state.versions.toMutableList()
        if (redo) {
            require(canRetry(state, index))
            next[index] = source.copy(text = text)
            return State(next, index)
        }
        require(canRefine(state, index))
        val siblings = next.drop(state.core(index))
        val slot = if (siblings.any { it.slot == 1 }) 2 else 1
        next.add(Version(source.count, text, source.count, source.text, slot, source.slot))
        return State(next, next.lastIndex)
    }

    fun deleteRefinement(state: State, index: Int): State {
        val removed = state.versions[index]
        require(removed.slot != 0)
        val core = state.core(index)
        val group = core until state.groupEnd(index)
        val fallback = group.firstOrNull { state.versions[it].slot == removed.parentSlot } ?: core
        val active = if (state.activeIndex == index) fallback else state.activeIndex
        val next = state.versions.mapIndexedNotNull { i, v ->
            when {
                i == index -> null
                i in group && v.parentSlot == removed.slot -> v.copy(parentSlot = 0)
                else -> v
            }
        }
        return State(next, if (active > index) active - 1 else active)
    }

    val EMPTY = State(emptyList(), -1)

    /* ------------------------------ storage ------------------------------ */

    fun toJson(state: State): String {
        val array = JSONArray()
        for (v in state.versions) {
            array.put(
                JSONObject()
                    .put("count", v.count)
                    .put("text", v.text)
                    .put("baseCount", v.baseCount)
                    .put("baseText", v.baseText)
                    .put("slot", v.slot)
                    .put("parentSlot", v.parentSlot)
            )
        }
        return JSONObject().put("active", state.activeIndex).put("versions", array).toString()
    }

    fun fromJson(json: String): State {
        if (json.isBlank()) return EMPTY
        return try {
            val root = JSONObject(json)
            val array = root.optJSONArray("versions") ?: JSONArray()
            val versions = (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                Version(
                    count = o.optInt("count", 0).coerceAtLeast(0),
                    text = o.optString("text", ""),
                    baseCount = o.optInt("baseCount", 0).coerceAtLeast(0),
                    baseText = o.optString("baseText", ""),
                    slot = o.optInt("slot", 0),
                    parentSlot = o.optInt("parentSlot", 0)
                )
            }
            // Never treat a malformed or orphaned slot as a deletable summary.
            val slots = mutableSetOf<Int>()
            var coreCount: Int? = null
            for (version in versions) {
                if (version.slot == 0) {
                    slots.clear()
                    coreCount = version.count
                } else if (version.slot !in 1..2 || version.count != coreCount ||
                    version.parentSlot != 0 && version.parentSlot !in slots || !slots.add(version.slot)
                ) return EMPTY
            }
            if (versions.isEmpty()) EMPTY
            else State(versions, root.optInt("active", versions.lastIndex).coerceIn(0, versions.lastIndex))
        } catch (_: Exception) {
            EMPTY
        }
    }

    /**
     * The stored versions with the version in use carrying the chat's current
     * compacted text. A chat compacted before versions existed gets its
     * current compacted text as its one version.
     */
    fun current(storedJson: String, currentText: String, boundary: Int): State {
        val stored = fromJson(storedJson)
        if (stored.versions.isEmpty()) {
            if (boundary <= 0 || currentText.isBlank()) return EMPTY
            return State(listOf(Version(boundary, currentText, 0, "")), 0)
        }
        val active = stored.active ?: return stored
        return stored.copy(
            versions = stored.versions.toMutableList().also {
                it[stored.activeIndex] = active.copy(text = currentText)
            }
        )
    }

    /** Retain the whole active group, discard later groups and expire the oldest
     *  core with its refinements when the new core exceeds the history limit. */
    fun afterCompaction(state: State, added: Version): State {
        val kept = state.versions.take(state.groupEnd(state.activeIndex))
        val cores = kept.indices.filter { kept[it].slot == 0 }
        val start = if (cores.size >= MAX_VERSIONS) cores[cores.size - MAX_VERSIONS + 1] else 0
        val all = kept.drop(start) + added
        return State(all, all.lastIndex)
    }

    /** Redo This Summary: the newest version is replaced by its redo. */
    fun afterRedoNewest(state: State, redone: Version): State {
        val all = state.versions.dropLast(1) + redone
        return State(all, all.lastIndex)
    }

    /** Redo This Summary is offered on the newest version while it is in use. */
    fun canRedo(state: State, index: Int): Boolean =
        index in state.versions.indices && index == state.versions.lastIndex &&
            index == state.activeIndex && state.versions[index].slot == 0

    /** Recompact Messages from Scratch: every version is replaced by one. */
    fun afterRecompactFromScratch(added: Version): State = State(listOf(added), 0)

    /** Use This Summary on [index]. */
    fun use(state: State, index: Int): State =
        if (index !in state.versions.indices) state else state.copy(activeIndex = index)

    /** Stored messages [start, end) were deleted: every version's coverage
     *  shrinks the same way as the chat's compaction marker. */
    fun afterRangeRemoval(state: State, start: Int, end: Int): State =
        state.copy(
            versions = state.versions.map {
                it.copy(
                    count = CondensedBoundaryRealignment.afterRangeRemoval(it.count, start, end),
                    baseCount = CondensedBoundaryRealignment.afterRangeRemoval(it.baseCount, start, end)
                )
            }
        )

    /** Stored messages at [positions] (indexes from before any removal)
     *  were deleted, possibly not next to each other (bulk delete). */
    fun afterPositionsRemoved(state: State, positions: List<Int>): State =
        positions.distinct().sortedDescending().fold(state) { acc, position ->
            afterRangeRemoval(acc, position, position + 1)
        }

    /** The furthest any kept version reaches, so replies inside any version
     *  (in use or Unused) stay fixed while that version can still be used. */
    fun furthestCount(state: State): Int = state.versions.maxOfOrNull { it.count } ?: 0
}
