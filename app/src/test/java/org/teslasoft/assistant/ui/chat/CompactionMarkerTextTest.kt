package org.teslasoft.assistant.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test
import org.teslasoft.assistant.R

class CompactionMarkerTextTest {
    @Test
    fun theMarkerSaysWhetherTheCompactionOrTheFullChatIsSent() {
        assertEquals(R.string.manual_compaction_marker, CompactionMarkerText.of(compactionInUse = true))
        assertEquals(R.string.manual_compaction_marker_uncompacted, CompactionMarkerText.of(compactionInUse = false))
    }
}
