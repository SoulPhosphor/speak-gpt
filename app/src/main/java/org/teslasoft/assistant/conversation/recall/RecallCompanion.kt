package org.teslasoft.assistant.conversation.recall

import org.teslasoft.assistant.preferences.memory.scan.ScanMessageScope

/** Saved-card permissions never grant access to the underlying transcript. */
data class RecallCompanion(val persona: String, val linkedId: String? = null) {
    fun allows(scope: ScanMessageScope?): Boolean {
        val p = scope?.companionPersonaId?.takeIf { it.isNotBlank() }
        val id = scope?.companionId?.takeIf { it.isNotBlank() }
        if (p == null && id == null) return persona.isBlank() && linkedId == null
        return (p == null || p == persona) && (id == null || id == linkedId)
    }

    /** Same boundary on the index side, before loading vector blobs or keyword hits.
     * A stale index entry must also pass the current exchange check in RecallEngine. */
    fun sql(): Pair<String, Array<String>> {
        val p = "NULLIF(p.scope_companion_persona,'')"
        val id = "NULLIF(p.scope_companion,'')"
        if (persona.isBlank() && linkedId == null) return " AND $p IS NULL AND $id IS NULL" to emptyArray()
        return " AND p.scope_known=1 AND ($p IS NOT NULL OR $id IS NOT NULL) AND ($p IS NULL OR $p=?) AND ($id IS NULL OR $id=?)" to
            arrayOf(persona, linkedId.orEmpty())
    }
}
