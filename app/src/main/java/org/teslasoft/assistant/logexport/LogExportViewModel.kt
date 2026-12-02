package org.teslasoft.assistant.logexport

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.BuildConfig
import java.io.File
import java.time.Instant
import java.time.ZoneId
import kotlin.coroutines.coroutineContext

class LogExportViewModel @JvmOverloads constructor(
    application: Application,
    private val saved: SavedStateHandle,
    private val sourceReader: (android.content.Context, ZoneId, Set<String>) -> LogExportSources.Capture = LogExportSources::read
) : AndroidViewModel(application) {
    data class State(val options: ExportOptions = ExportOptions(), val loading: Boolean = true,
        val busy: Boolean = false, val count: Int = 0, val undated: Int = 0,
        val files: List<File> = emptyList(), val picker: Boolean = false,
        val notice: Notice? = null)
    enum class Notice { READ_FAILED, EXPORT_FAILED, SAVE_FAILED, SAVED, CANCELLED, SHARE_FAILED }
    private val mutable = MutableLiveData(State())
    val state: LiveData<State> = mutable
    private var records = emptyList<ExportRecord>()
    private var preview: Job? = null
    private var readJob: Job? = null
    private var unavailable = emptySet<String>()
    private var zone = ZoneId.systemDefault()
    val current: State get() = mutable.value!!

    private var initialized = false
    fun initialize(source: String?) {
        if (initialized) return
        initialized = true
        if (saved.get<Boolean>("initialized") == true) {
            val options = ExportOptions(
                sources = saved.get<ArrayList<String>>("sources")?.toSet().orEmpty().intersect(LogExportSources.ids),
                allRecords = saved["all"] ?: false, duration = saved["duration"] ?: "30",
                unit = ExportUnit.entries.firstOrNull { it.name == saved.get<String>("unit") } ?: ExportUnit.MINUTES,
                formats = saved.get<ArrayList<String>>("formats")?.mapNotNull { name ->
                    ExportFormat.entries.firstOrNull { it.name == name }
                }?.toSet() ?: setOf(ExportFormat.TXT))
            val files = saved.get<ArrayList<String>>("files")?.map(::File).orEmpty()
            val picker = saved.get<Boolean>("picker") ?: false
            mutable.value = current.copy(options = options, files = files, picker = picker, busy = picker)
        } else {
            saved["initialized"] = true
            update(LogExportSources.ids.let { ExportOptions.initial(source, it) })
        }
        refresh()
    }

    fun update(options: ExportOptions) {
        if (current.busy) return
        saved["sources"] = ArrayList(options.sources)
        saved["all"] = options.allRecords; saved["duration"] = options.duration
        saved["unit"] = options.unit.name; saved["formats"] = ArrayList(options.formats.map { it.name })
        mutable.value = current.copy(options = options, count = 0, loading = true, notice = null)
        calculate()
    }

    fun refresh() {
        if (readJob?.isActive == true || current.busy) return
        readJob = viewModelScope.launch {
            mutable.value = current.copy(loading = true)
            try {
                zone = ZoneId.systemDefault()
                val capture = withContext(Dispatchers.IO) { sourceReader(getApplication(), zone, LogExportSources.ids) }
                records = capture.records
                unavailable = capture.unavailable
                calculate()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                unavailable = LogExportSources.ids
                mutable.value = current.copy(loading = false, count = 0, notice = Notice.READ_FAILED)
            }
        }
    }

    private fun calculate() {
        preview?.cancel()
        preview = viewModelScope.launch {
            delay(120)
            val options = current.options
            val result = withContext(Dispatchers.Default) {
                LogExport.matching(records, options, Instant.now()) to records.count {
                    it.source in options.sources && it.timestamp == null
                }
            }
            mutable.value = current.copy(loading = readJob?.isActive == true,
                count = result.first.size, undated = result.second,
                notice = if (options.sources.any { it in unavailable }) Notice.READ_FAILED else current.notice?.takeUnless { it == Notice.READ_FAILED })
        }
    }

    fun export() {
        val state = current
        if (state.busy || state.loading || LogExport.blockingReason(state.options, state.count) != null) return
        preview?.cancel()
        mutable.value = state.copy(busy = true, notice = null)
        viewModelScope.launch {
            try {
                val options = state.options
                val names = LogExportSources.all.filter { it.id in options.sources }
                    .associate { it.id to getApplication<Application>().getString(it.title) }
                val files = withContext(Dispatchers.IO) {
                    val reference = Instant.now() // One boundary for all sources and both formats.
                    val exportZone = ZoneId.systemDefault()
                    val redactor = LogExportSources.redactor(getApplication())
                    val capture = sourceReader(getApplication(), exportZone, options.sources)
                    check(capture.unavailable.isEmpty())
                    val selected = LogExport.matching(capture.records, options, reference).map(redactor::record)
                    if (selected.isEmpty()) return@withContext emptyList<java.io.File>()
                    val snapshot = LogExport.Snapshot(reference, options, selected, names, exportZone,
                        BuildConfig.VERSION_NAME, "${BuildConfig.GIT_SHA} (${BuildConfig.BUILD_DATE}) ${BuildConfig.BUILD_TYPE}")
                    val context = coroutineContext
                    LogExportFiles.create(getApplication(), snapshot) { context.ensureActive() }
                }
                if (files.isEmpty()) {
                    mutable.value = current.copy(busy = false, count = 0, notice = null)
                    refresh() // Retention or Clear may have removed every match since the preview.
                    return@launch
                }
                saved["files"] = ArrayList(files.map { it.absolutePath })
                mutable.value = current.copy(busy = false, files = files)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { mutable.value = current.copy(busy = false, notice = Notice.EXPORT_FAILED) }
        }
    }

    fun beginPicker() { saved["picker"] = true; mutable.value = current.copy(picker = true, busy = true) }
    fun pickerResult(uri: Uri?) {
        saved["picker"] = false
        if (uri == null) { mutable.value = current.copy(picker = false, busy = false, notice = Notice.CANCELLED); return }
        val files = current.files
        mutable.value = current.copy(picker = false, busy = true)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val context = coroutineContext
                    LogExportFiles.save(getApplication(), files, uri, files.size > 1) { context.ensureActive() }
                }
                clearFiles(Notice.SAVED)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { mutable.value = current.copy(busy = false, notice = Notice.SAVE_FAILED) }
        }
    }
    fun clearFiles(notice: Notice? = null) {
        saved["picker"] = false
        saved["files"] = arrayListOf<String>()
        mutable.value = current.copy(files = emptyList(), busy = false, picker = false, notice = notice)
        refresh() // A restored picker may have deferred the screen's first retained-record read.
    }
    fun pickerFailed() {
        saved["picker"] = false
        mutable.value = current.copy(picker = false, busy = false, notice = Notice.SAVE_FAILED)
    }
    fun shareFailed() { mutable.value = current.copy(notice = Notice.SHARE_FAILED) }
}
