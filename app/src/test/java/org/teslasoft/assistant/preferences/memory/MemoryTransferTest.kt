package org.teslasoft.assistant.preferences.memory

import org.junit.Assert.*
import org.junit.Test
import java.io.StringWriter

class MemoryTransferTest {
    @Test fun duplicateDetectionRespectsScopeAndTarget() {
        val key = MemoryTransfer.key("companion",listOf("b","a"),"Some  text")
        assertEquals(key,MemoryTransfer.key("companion",listOf("a","b")," some TEXT "))
        assertNotEquals(key,MemoryTransfer.key("companion",listOf("a"),"some text"))
        assertNotEquals(MemoryTransfer.key("global",emptyList(),"fact"),
            MemoryTransfer.key("real_life",emptyList(),"fact"))
    }

    @Test fun groupedFailuresExportAllInvalidRowsInFileOrder() {
        val errors = (1..2000).map { TransferProblem(it,"Missing content","{\"id\":$it}") }
        val report = TransferReport("2026-12-20",0,0,errors)
        assertEquals(1,report.groups.size)
        assertEquals(2000,report.groups.values.single().size)
        val file = StringWriter()
        report.export(file,true)
        assertTrue(file.toString().endsWith("{\"id\":2000}]}"))
        assertEquals(2000,file.toString().split("\"id\"").size-1)
        val text = StringWriter()
        report.export(text,false)
        assertTrue(text.toString().contains("Missing content (2000)"))
        assertFalse(text.toString().contains("\"id\""))
    }

    @Test fun unknownDatesAreNeverInvented() {
        assertNull(PendingStamp(true,null).day)
        assertNull(PendingStamp(false,"invalid").day)
        assertNotNull(PendingStamp(true,"2026-12-20T12:00:00Z").day)
    }
}
