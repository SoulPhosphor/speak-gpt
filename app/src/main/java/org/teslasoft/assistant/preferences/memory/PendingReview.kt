package org.teslasoft.assistant.preferences.memory

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** User-owned staging only. None of these records participates in retrieval. */
enum class ReviewDecision { KEEP, RETIRE, CONNECT, DELETE }
enum class ReviewOrigin { SCANNER, MANUAL }

data class ReviewMember(
    val original: MemoryRecord,
    val edited: MemoryRecord = original,
    val decision: ReviewDecision = ReviewDecision.KEEP,
    val origin: ReviewOrigin = ReviewOrigin.MANUAL,
    val relationships: String = ""
) {
    val id: String get() = original.memoryId
    val active: Boolean get() = original.status == "active"
    val middleDecision: ReviewDecision get() = if (active) ReviewDecision.RETIRE else ReviewDecision.CONNECT
    val textChanged: Boolean get() = edited.title != original.title || edited.content != original.content
    fun restoreText(): ReviewMember = copy(edited = edited.copy(title = original.title, content = original.content))
}

data class PendingReview(
    val original: MemoryRecord,
    val edited: MemoryRecord = original,
    val members: List<ReviewMember> = emptyList(),
    /** IDs the user removed, with the version they saw. Never filters match detection. */
    val excluded: Map<String, String> = emptyMap(),
    val expanded: Boolean = true,
    val revision: Long = 0,
    val parentRelationships: String = ""
) {
    val id: String get() = original.memoryId
    val comparison: MemoryRecord get() = edited.copy(embeddingText =
        if (MemorySourceText.changed(original,edited.content,edited.tagsJson)) null else edited.embeddingText)
    fun withSelection(ids: Set<String>, records: Map<String, ReviewMember>): PendingReview {
        val existing = members.associateBy { it.id }
        val additions = ids - existing.keys
        return copy(
            members = ids.map { existing[it] ?: records.getValue(it) },
            excluded = (excluded + members.filter { it.id !in ids }.associate { it.id to fingerprint(it.original) }) - ids,
            expanded = if (additions.isNotEmpty()) true else expanded
        )
    }
    companion object {
        /** Includes identity and version so archive/restore and imported same-ID records are stale too. */
        fun fingerprint(m: MemoryRecord): String = MessageDigest.getInstance("SHA-256")
            .digest(listOf(PendingMatchPresentation.reviewFingerprint(m), m.memoryId, m.createdAt,
                m.updatedAt.orEmpty(), m.supersedes.orEmpty(), m.entityRefs.sorted().joinToString("\u0000"),
                m.protectionJson.orEmpty(), m.modeHintsJson, m.suggestedCardType.orEmpty(),
                m.suggestedCardId.orEmpty(), m.suggestedSection.orEmpty()).joinToString("\u0001").toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}

/** Whole records use the existing backup codec; no second memory-field schema. */
object PendingReviewCodec {
    // The portable memory codec deliberately omits proposal-placement metadata.
    // Review snapshots must retain it for exact source revalidation.
    private fun encodeRecord(m: MemoryRecord): String = JSONObject().apply {
        put("memory", MemorySeedCodec.encodeSingleMemory(m))
        put("cardType", m.suggestedCardType ?: JSONObject.NULL)
        put("cardId", m.suggestedCardId ?: JSONObject.NULL)
        put("section", m.suggestedSection ?: JSONObject.NULL)
    }.toString()
    private fun decodeRecord(text: String): MemoryRecord {
        val o = JSONObject(text)
        fun optional(k: String): String? = if (o.isNull(k)) null else o.getString(k)
        return requireNotNull(MemorySeedCodec.decodeSingleMemory(o.getString("memory"))).copy(
            suggestedCardType = optional("cardType"), suggestedCardId = optional("cardId"), suggestedSection = optional("section"))
    }

    fun encode(review: PendingReview): String = JSONObject().apply {
        put("version", 1)
        put("original", encodeRecord(review.original))
        put("edited", encodeRecord(review.edited))
        put("expanded", review.expanded)
        put("revision", review.revision)
        put("parentRelationships", review.parentRelationships)
        put("excluded", JSONObject(review.excluded))
        put("members", JSONArray().apply { review.members.forEach { put(JSONObject(encodeMember(it))) } })
    }.toString()

    fun encodeMember(member: ReviewMember): String = JSONObject().apply {
        put("original", encodeRecord(member.original)); put("edited", encodeRecord(member.edited))
        put("decision", member.decision.name); put("origin", member.origin.name); put("relationships", member.relationships)
    }.toString()
    fun decodeMember(text: String): ReviewMember = JSONObject(text).let { o ->
        ReviewMember(decodeRecord(o.getString("original")), decodeRecord(o.getString("edited")),
            ReviewDecision.valueOf(o.getString("decision")), ReviewOrigin.valueOf(o.getString("origin")), o.getString("relationships"))
    }

    fun decode(text: String): PendingReview {
        val root = JSONObject(text)
        require(root.getInt("version") == 1)
        fun record(o: JSONObject, name: String) = decodeRecord(o.getString(name))
        val members = root.getJSONArray("members")
        val excluded = root.getJSONObject("excluded")
        return PendingReview(record(root, "original"), record(root, "edited"),
            (0 until members.length()).map { decodeMember(members.getJSONObject(it).toString()) }, excluded.keys().asSequence().associateWith { excluded.getString(it) },
            root.getBoolean("expanded"), root.getLong("revision"), root.getString("parentRelationships")).also { review ->
            require(review.original.status == "draft" && review.edited.memoryId == review.id)
            require(review.members.map { it.id }.distinct().size == review.members.size)
            require(review.members.all { it.original.status in setOf("active", "archived", "superseded") && it.edited.memoryId == it.id && it.id != review.id })
        }
    }
}

/** Selection lives independently of the current page/search. */
data class ReviewSelection(val initial: Set<String>, val selected: Set<String> = initial) {
    val additions: Set<String> get() = selected - initial
    val removals: Set<String> get() = initial - selected
    val changed: Boolean get() = selected != initial
    val updating: Boolean get() = removals.isNotEmpty()
    fun toggle(id: String): ReviewSelection = copy(selected = if (id in selected) selected - id else selected + id)
}
