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
        val notice: Notice? = null, val detail: String? = null)
    enum class Notice { EMPTY, READ_FAILED, EXPORT_FAILED, SAVE_FAILED, SAVED, CANCELLED, SHARE_FAILED }
    private val mutable = MutableLiveData(State())
    val state: LiveData<State> = mutable
    private var records = emptyList<ExportRecord>()
    private var readJob: Job? = null
    private var loaded: Set<String>? = null
    private var zone = ZoneId.systemDefault()
    val current: State get() = mutable.value!!

    private val preferences by lazy {
        getApplication<Application>().getSharedPreferences("log_export_ui", android.content.Context.MODE_PRIVATE)
    }

    private fun anchor(name: String?) =
        ExportAnchor.entries.firstOrNull { it.name == name } ?: ExportAnchor.PER_LOG

    private var initialized = false
    fun initialize(source: String?) {
        if (initialized) return
        initialized = true
        if (saved.get<Boolean>("initialized") == true) {
            val options = ExportOptions(
                sources = saved.get<ArrayList<String>>("sources")?.toSet().orEmpty().intersect(LogExportSources.ids),
                anchor = anchor(saved.get<String>("anchor")),
                filter = saved["filter"] ?: "",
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
            update(ExportOptions.initial(source, LogExportSources.ids).copy(
                anchor = anchor(preferences.getString("anchor", null))
            ))
            return
        }
        refresh()
    }

    fun update(options: ExportOptions) {
        if (current.busy) return
        if (current.options.anchor != options.anchor) {
            preferences.edit().putString("anchor", options.anchor.name).apply()
        }
        saved["anchor"] = options.anchor.name
        saved["filter"] = options.filter
        saved["sources"] = ArrayList(options.sources)
        saved["all"] = options.allRecords; saved["duration"] = options.duration
        saved["unit"] = options.unit.name; saved["formats"] = ArrayList(options.formats.map { it.name })
        mutable.value = current.copy(options = options, count = 0, undated = 0, notice = null, detail = null)
        calculate()
    }

    fun refresh() {
        if (current.busy || current.files.isNotEmpty()) return
        loaded = null
        calculate()
    }

    private fun sourceNames(ids: Set<String>) = LogExportSources.all.filter { it.id in ids }
        .associate { it.id to getApplication<Application>().getString(it.title) }

    private fun calculate() {
        readJob?.cancel()
        val options = current.options
        mutable.value = current.copy(loading = true)
        readJob = viewModelScope.launch {
            delay(150)
            try {
                if (loaded != options.sources || zone != ZoneId.systemDefault()) {
                    zone = ZoneId.systemDefault()
                    records = emptyList()
                    loaded = null
                    if (options.sources.isNotEmpty()) {
                        val capture = withContext(Dispatchers.IO) { sourceReader(getApplication(), zone, options.sources) }
                        if (capture.unavailable.isNotEmpty()) {
                            fail(Notice.READ_FAILED, sourceNames(capture.unavailable).values.joinToString())
                            return@launch
                        }
                        records = capture.records
                    }
                    loaded = options.sources
                }
                val snapshot = records
                val result = withContext(Dispatchers.Default) {
                    LogExport.matching(snapshot, options, Instant.now(), sort = false).size to
                        snapshot.count { it.source in options.sources && it.timestamp == null }
                }
                mutable.value = current.copy(loading = false, count = result.first, undated = result.second,
                    notice = current.notice?.takeUnless { it == Notice.READ_FAILED })
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { fail(Notice.READ_FAILED, e.javaClass.simpleName) }
        }
    }

    private fun fail(notice: Notice, detail: String) {
        mutable.value = current.copy(busy = false, loading = false, notice = notice, detail = detail)
    }

    fun export() {
        val state = current
        if (state.busy || state.loading) return
        if (state.notice == Notice.READ_FAILED) { refresh(); return }
        when (LogExport.blockingReason(state.options, state.count)) {
            // A record may have arrived since a zero-count preview.
            LogExport.Block.EMPTY, null -> Unit
            else -> return
        }
        // Release the preview before taking a fresh snapshot of the selected logs.
        records = emptyList()
        loaded = null
        mutable.value = state.copy(busy = true, notice = null, detail = null)
        viewModelScope.launch {
            var stage = "Reading selected logs"
            try {
                val options = state.options
                val names = sourceNames(options.sources)
                val exportZone = ZoneId.systemDefault()
                val capture = withContext(Dispatchers.IO) { sourceReader(getApplication(), exportZone, options.sources) }
                if (capture.unavailable.isNotEmpty()) {
                    fail(Notice.READ_FAILED, sourceNames(capture.unavailable).values.joinToString())
                    return@launch
                }
                val files = withContext(Dispatchers.IO) {
                    val reference = Instant.now()
                    val ends = LogExport.windowEnds(capture.records, options, reference)
                    val matches = LogExport.matching(capture.records, options, reference, ends)
                    if (matches.isEmpty()) return@withContext emptyList<File>()
                    stage = "Checking saved credentials for redaction"
                    val redactor = LogExportSources.redactor(getApplication())
                    stage = "Removing private data"
                    val selected = matches.map(redactor::record)
                    stage = "Writing temporary export files"
                    val snapshot = LogExport.Snapshot(reference, options, selected, names, exportZone,
                        BuildConfig.VERSION_NAME, "${BuildConfig.GIT_SHA} (${BuildConfig.BUILD_DATE}) ${BuildConfig.BUILD_TYPE}", ends)
                    val context = coroutineContext
                    LogExportFiles.create(getApplication(), snapshot) { context.ensureActive() }
                }
                if (files.isEmpty()) {
                    records = capture.records
                    loaded = options.sources
                    zone = exportZone
                    mutable.value = current.copy(busy = false, count = 0, notice = Notice.EMPTY, detail = "")
                    calculate()
                    return@launch
                }
                saved["files"] = ArrayList(files.map { it.absolutePath })
                mutable.value = current.copy(busy = false, files = files)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { fail(Notice.EXPORT_FAILED, "$stage — ${failureReason(e)}") }
        }
    }

    fun acknowledge() {
        val failedRead = current.notice == Notice.READ_FAILED
        mutable.value = current.copy(notice = if (failedRead) Notice.READ_FAILED else null, detail = null)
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
            catch (e: Exception) { fail(Notice.SAVE_FAILED, failureReason(e)) }
        }
    }
    fun clearFiles(notice: Notice? = null) {
        saved["picker"] = false
        saved["files"] = arrayListOf<String>()
        mutable.value = current.copy(files = emptyList(), busy = false, picker = false, notice = notice)
        refresh() // A restored picker may have deferred the screen's first retained-record read.
    }
    fun pickerFailed(error: Exception? = null) {
        saved["picker"] = false
        mutable.value = current.copy(picker = false, busy = false, notice = Notice.SAVE_FAILED, detail = error?.let(::failureReason))
    }
    fun shareFailed(error: Exception) { fail(Notice.SHARE_FAILED, failureReason(error)) }

    // Never echo raw exception messages, which can contain keys, paths or log content.
    private fun failureReason(e: Exception): String = when {
        e is LogExportSources.CredentialUnavailable ->
            "Android could not open saved API keys. Export stopped to protect private data."
        e is org.json.JSONException -> "Invalid stored JSON (${e.javaClass.simpleName})"
        e is SecurityException -> "Access denied (${e.javaClass.simpleName})"
        e is android.content.ActivityNotFoundException -> "No compatible app is installed."
        e is java.io.FileNotFoundException -> "File or destination unavailable."
        e.message?.contains("ENOSPC") == true -> "Not enough storage space."
        else -> e.javaClass.simpleName
    }
}
