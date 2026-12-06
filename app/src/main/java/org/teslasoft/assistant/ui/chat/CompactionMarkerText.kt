package org.teslasoft.assistant.ui.chat

import org.teslasoft.assistant.R

/** The words on the chat's compaction marker: whether the AI receives the compaction or the full chat. */
object CompactionMarkerText {
    fun of(compactionInUse: Boolean): Int =
        if (compactionInUse) R.string.manual_compaction_marker else R.string.manual_compaction_marker_uncompacted
}
