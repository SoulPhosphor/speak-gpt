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
