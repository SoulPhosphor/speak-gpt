package org.teslasoft.assistant.preferences.includes

import org.junit.Assert.*
import org.junit.Test

class PdfConversionProgressTest {
    @Test fun onePageUsesSpinnerAndMultiplePagesUseBar() {
        assertEquals(PdfConversionProgress.Status.CONVERTING, PdfConversionProgress(listOf(1)).status)
        val eightPages = PdfConversionProgress(listOf(8)).update(0, 3, 8)
        assertEquals(PdfConversionProgress.Status.PROCESSING, eightPages.status)
        assertFalse(eightPages.singlePage)
        assertEquals(37, eightPages.percent)
    }
    @Test fun threeSinglePageFilesAreOneJobAndNameTheCurrentFile() {
        var progress = PdfConversionProgress(listOf(1, 1, 1))
        assertFalse(progress.singlePage)
        assertEquals(PdfConversionProgress.Status.PROCESSING_FILE, progress.status)
        progress = progress.update(0, 1, 1).update(1, 0, 1)
        assertEquals(2, progress.fileNumber)
        assertEquals(3, progress.fileCount)
        assertEquals(33, progress.percent)
        progress = progress.update(1, 1, 1).update(2, 0, 1)
        assertEquals(66, progress.percent)
        assertEquals(100, progress.update(2, 1, 1).percent)
    }
    @Test fun filesAreWeightedByPagesRatherThanEqualFileShares() {
        val progress = PdfConversionProgress(listOf(1, 7)).update(0, 1, 1).update(1, 3, 7)
        assertEquals(50, progress.percent)
        assertEquals(2, progress.fileNumber)
    }
    @Test fun rendererPageCountReplacesImportMetadataBeforeCountingWork() {
        val progress = PdfConversionProgress(listOf(1)).update(0, 0, 3)
        assertFalse(progress.singlePage)
        assertEquals(33, progress.update(0, 1, 3).percent)
    }
}
