package org.teslasoft.assistant.logexport

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class LogExportStateTest {
    @Test fun releasingARestoredSuccessfulPickerLoadsRecordsForTheNextExport() {
        val saved = SavedStateHandle(mapOf("initialized" to true, "picker" to true,
            "sources" to arrayListOf("event"), "all" to true, "files" to arrayListOf("/fixture/export.txt")))
        val reads = java.util.concurrent.atomic.AtomicInteger()
        val model = LogExportViewModel(RuntimeEnvironment.getApplication(), saved) { _, _, _ ->
            reads.incrementAndGet()
            LogExportSources.Capture(listOf(ExportRecord("event", 0, null, "retained record")), emptySet())
        }
        model.initialize(null)
        assertEquals(0, reads.get())
        assertTrue(model.current.loading)
        model.clearFiles(LogExportViewModel.Notice.SAVED)
        awaitPreview(model)
        assertEquals(1, reads.get())
        assertEquals(1, model.current.count)
        assertFalse(model.current.loading)
        assertFalse(model.current.busy)
        assertEquals(LogExportViewModel.Notice.SAVED, model.current.notice)
        model.update(model.current.options.copy(formats = setOf(ExportFormat.JSON)))
        awaitPreview(model)
        assertEquals(1, model.current.count)
        assertEquals(1, reads.get()) // Changing a format reuses the newly loaded records.
    }

    @Test fun previewOnlyReadsSelectedLogsAndEmptyExportsExplainWhy() {
        val reads = mutableListOf<Set<String>>()
        val model = LogExportViewModel(RuntimeEnvironment.getApplication(), SavedStateHandle()) { _, _, ids ->
            reads.add(ids)
            LogExportSources.Capture(emptyList(), emptySet())
        }
        model.initialize(null)
        awaitPreview(model)
        assertTrue(reads.isEmpty())
        model.update(ExportOptions(setOf("memory_usage", "crash")))
        awaitPreview(model)
        model.update(model.current.options.copy(filter = "ScreenFreeze"))
        awaitPreview(model)
        assertEquals(listOf(setOf("crash", "memory_usage")), reads)
        model.export()
        awaitPreview(model)
        assertEquals(2, reads.size)
        assertEquals(LogExportViewModel.Notice.EMPTY, model.current.notice)
    }

    @Test fun recordsClearedBetweenPreviewAndExportStillProduceAnEmptyDialog() {
        val reads = java.util.concurrent.atomic.AtomicInteger()
        val model = LogExportViewModel(RuntimeEnvironment.getApplication(), SavedStateHandle()) { _, _, _ ->
            val records = if (reads.incrementAndGet() == 1)
                listOf(ExportRecord("crash", 0, java.time.Instant.EPOCH, "error")) else emptyList()
            LogExportSources.Capture(records, emptySet())
        }
        model.initialize("crash")
        awaitPreview(model)
        assertEquals(1, model.current.count)
        model.export()
        awaitPreview(model)
        assertEquals(LogExportViewModel.Notice.EMPTY, model.current.notice)
        assertNotNull(model.current.detail)
        assertTrue(model.current.files.isEmpty())
    }

    private fun awaitPreview(model: LogExportViewModel) {
        val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(10)
        while ((model.current.loading || model.current.busy) && System.nanoTime() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200))
            Thread.sleep(10)
        }
        assertFalse("Retained-record preview did not finish", model.current.loading)
    }

    @Test fun aRecreatedPickerRetainsSelectionsAndCancellationNeverReportsSaveSuccess() {
        val saved = SavedStateHandle(mapOf("initialized" to true, "picker" to true,
            "sources" to arrayListOf("event", "crash"), "all" to false, "duration" to "2.5",
            "unit" to "HOURS", "formats" to arrayListOf("TXT", "JSON"), "files" to arrayListOf("/fixture/export.txt", "/fixture/export.json")))
        val model = LogExportViewModel(RuntimeEnvironment.getApplication(), saved)
        model.initialize("memory")
        assertEquals(setOf("event", "crash"), model.current.options.sources)
        assertEquals(9_000_000L, model.current.options.durationMillis())
        assertEquals(ExportFormat.entries.toSet(), model.current.options.formats)
        assertEquals(2, model.current.files.size)
        assertTrue(model.current.busy)
        model.update(ExportOptions()) // Controls cannot change the snapshot while the picker owns it.
        model.initialize("system") // Activity recreation does not reset an existing operation.
        assertEquals(setOf("event", "crash"), model.current.options.sources)
        model.pickerResult(null)
        assertFalse(model.current.busy)
        assertEquals(LogExportViewModel.Notice.CANCELLED, model.current.notice)
        assertEquals(2, model.current.files.size)
        assertFalse(saved.get<Boolean>("picker")!!)
        model.beginPicker()
        model.pickerFailed()
        assertEquals(LogExportViewModel.Notice.SAVE_FAILED, model.current.notice)
        assertFalse(model.current.busy)
    }
}
