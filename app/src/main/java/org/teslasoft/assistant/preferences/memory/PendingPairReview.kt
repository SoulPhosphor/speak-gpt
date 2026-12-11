package org.teslasoft.assistant.preferences.memory

/** Exactly the pair the user saw, including its relationships. No similarity
 * score authorizes a write; each decision explicitly names a Pending record. */
data class PendingPairSnapshot(
    val proposal: MemoryRecord,
    val related: MemoryRecord,
    val links: Map<String, Set<String>>,
    val reviewDrafts: Map<String, PendingReview> = emptyMap()
) {
    fun displayed(record: MemoryRecord): MemoryRecord = reviewDrafts[record.memoryId]?.comparison ?: record
    fun holdsDrafts(current: (String) -> PendingReview?): Boolean = ids.all { current(it) == reviewDrafts[it] }
    val records: List<MemoryRecord> get() = listOf(proposal, related)
    val ids: Set<String> get() = records.map { it.memoryId }.toSet()
    val isLinkedAlternative: Boolean get() =
        related.memoryId in links[proposal.memoryId].orEmpty() && proposal.memoryId in links[related.memoryId].orEmpty()
    fun holds(current: (String) -> MemoryRecord?, currentLinks: (String) -> Set<String>): Boolean =
        ids.size == 2 && records.all { shown ->
            shown.status == "draft" && current(shown.memoryId)?.let { live ->
                // Pair choices compare source fields and identity. Derived-text maintenance
                // can update the timestamp without changing anything the user reviewed.
                // Staged reviews still require their full version check at combined Save.
                live.status == "draft" && PendingReview.fingerprint(live.copy(updatedAt = shown.updatedAt)) ==
                    PendingReview.fingerprint(shown)
            } == true && links[shown.memoryId] == currentLinks(shown.memoryId)
        }
}

enum class PendingPairAction { KEEP_BOTH, EDIT, DISCARD, SAVE }
