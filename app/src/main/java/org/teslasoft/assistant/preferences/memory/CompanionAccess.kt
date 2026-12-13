package org.teslasoft.assistant.preferences.memory

internal object CompanionAccess {
    // One bound active ID. A missing or draft owner cannot leave an orphan visible to everyone.
    fun branch(includeShared: Boolean): String {
        val extra = if (!includeShared) "" else """
            OR m.companion_audience = 'all'
            OR (m.companion_audience = 'selected' AND EXISTS (
                SELECT 1 FROM memory_readers r WHERE r.memory_id=m.memory_id AND r.companion_id=viewer.companion_id))
        """
        return """
            (m.scope='companion' AND EXISTS (
                SELECT 1 FROM companions viewer
                JOIN memory_companions mc ON mc.memory_id=m.memory_id
                JOIN companions owner ON owner.companion_id=mc.companion_id
                WHERE viewer.companion_id=? AND viewer.status!='draft' AND owner.status!='draft'
                AND (mc.companion_id=viewer.companion_id $extra)))
        """
    }

    fun label(names: String, category: String?, mine: Boolean): String {
        val owners = names.replace('\n', ' ').replace('\r', ' ').take(160)
        val kind = if (category == "profile") "Companion profile" else "Shared history and lore"
        return if (mine) "[$kind • $owners] "
        else "[$kind • $owners • shared with you. Do not claim their experiences or adopt their nicknames.] "
    }
}
