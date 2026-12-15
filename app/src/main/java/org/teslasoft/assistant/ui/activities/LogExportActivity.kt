package org.teslasoft.assistant.ui.activities

import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.R
import org.teslasoft.assistant.logexport.*
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.util.ScreenChrome
import org.teslasoft.assistant.ui.widgets.AppDropdown
import java.util.Locale

/** One configuration screen for the cabin, individual logs and clipboard overflow. */
class LogExportActivity : SettingsPageActivity() {
    private lateinit var model: LogExportViewModel
    private var rendering = false
    private var errorDialog: Dialog? = null
    private var readyDialog: Dialog? = null
    private val choices = mutableMapOf<String, MaterialCheckBox>()
    private val units = listOf(R.string.export_minutes, R.string.export_hours, R.string.export_days)
    private val save = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        model.pickerResult(if (result.resultCode == RESULT_OK) result.data?.data else null)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_log_export)
        val root = findViewById<View>(R.id.root)
        val header = findViewById<View>(R.id.action_bar)
        val back = findViewById<ImageButton>(R.id.btn_back)
        ScreenChrome.apply(this, header, back)
        ScreenChrome.fitSystemBarsAndKeyboard(root, header, findViewById(R.id.export_footer))
        back.setOnClickListener { finish() }
        model = ViewModelProvider(this)[LogExportViewModel::class.java]
        val container = findViewById<LinearLayout>(R.id.export_log_choices)
        LogExportSources.all.forEach { source ->
            val box = layoutInflater.inflate(R.layout.view_log_export_choice, container, false) as MaterialCheckBox
            box.id = View.generateViewId()
            box.setText(source.title)
            box.isSaveEnabled = false // The model owns all selections, including dynamic rows.
            box.setOnCheckedChangeListener { _, _ -> if (!rendering) model.update(model.current.options.toggleSource(source.id)) }
            container.addView(box)
            choices[source.id] = box
        }
        findViewById<MaterialButton>(R.id.export_select_all).setOnClickListener {
            model.update(model.current.options.toggleAll(LogExportSources.ids))
        }
        findViewById<RadioGroup>(R.id.export_range_choices).setOnCheckedChangeListener { _, id ->
            if (!rendering) model.update(model.current.options.copy(allRecords = id == R.id.export_all))
        }
        findViewById<RadioGroup>(R.id.export_anchors).setOnCheckedChangeListener { _, id ->
            if (!rendering) {
                val anchor = when (id) {
                    R.id.export_now -> ExportAnchor.CURRENT_TIME
                    R.id.export_shared -> ExportAnchor.LATEST_SELECTED
                    else -> ExportAnchor.PER_LOG
                }
                model.update(model.current.options.copy(anchor = anchor))
            }
        }
        findViewById<EditText>(R.id.export_filter).doAfterTextChanged {
            if (!rendering) model.update(model.current.options.copy(filter = it.toString()))
        }
        findViewById<EditText>(R.id.export_duration).doAfterTextChanged { text ->
            if (!rendering) model.update(model.current.options.copy(duration = text.toString()))
        }
        findViewById<TextView>(R.id.export_unit).setOnClickListener { anchor ->
            AppDropdown.show(anchor as TextView, units.map(::getString), model.current.options.unit.ordinal) { index ->
                model.update(model.current.options.copy(unit = ExportUnit.entries[index]))
            }
        }
        for ((id, format) in listOf(R.id.export_txt to ExportFormat.TXT, R.id.export_json to ExportFormat.JSON)) {
            findViewById<MaterialCheckBox>(id).setOnCheckedChangeListener { _, checked ->
                if (!rendering) model.update(model.current.options.let {
                    it.copy(formats = if (checked) it.formats + format else it.formats - format)
                })
            }
        }
        findViewById<MaterialButton>(R.id.export_action).setOnClickListener { model.export() }
        // Cap the sticky summary so configuration and the focused duration can always scroll.
        root.viewTreeObserver.addOnGlobalLayoutListener {
            val footer = findViewById<ScrollView>(R.id.export_footer_scroll)
            val available = root.height - root.paddingBottom - header.height
            val cap = (available * 0.45f).toInt().coerceAtLeast(1)
            val desired = minOf(findViewById<View>(R.id.export_footer).measuredHeight, cap)
            if (footer.layoutParams.height != desired && desired > 0) {
                footer.layoutParams = footer.layoutParams.apply { height = desired }
            }
        }
        model.initialize(intent.getStringExtra("source"))
        model.state.observe(this, ::render)
    }


    override fun onRestart() {
        super.onRestart()
        if (model.current.notice == null) model.refresh()
    }

    override fun onDestroy() { errorDialog?.dismiss(); readyDialog?.dismiss(); readyDialog = null; super.onDestroy() }

    private fun render(state: LogExportViewModel.State) {
        rendering = true
        val o = state.options
        choices.forEach { (id, box) -> box.isChecked = id in o.sources; box.isEnabled = !state.busy }
        findViewById<RadioGroup>(R.id.export_range_choices).check(if (o.allRecords) R.id.export_all else R.id.export_recent)
        findViewById<View>(R.id.export_period).visibility = if (o.allRecords) View.GONE else View.VISIBLE
        findViewById<View>(R.id.export_anchor_section).visibility = if (o.allRecords) View.GONE else View.VISIBLE
        val (choice, hint, label) = when (o.anchor) {
            ExportAnchor.PER_LOG -> Triple(R.id.export_per_log, R.string.export_per_log_hint, R.string.export_per_log)
            ExportAnchor.CURRENT_TIME -> Triple(R.id.export_now, R.string.export_now_hint, R.string.export_now)
            ExportAnchor.LATEST_SELECTED -> Triple(R.id.export_shared, R.string.export_shared_hint, R.string.export_shared)
        }
        findViewById<RadioGroup>(R.id.export_anchors).check(choice)
        findViewById<TextView>(R.id.export_anchor_hint).setText(hint)
        val filter = findViewById<EditText>(R.id.export_filter)
        if (filter.text.toString() != o.filter) filter.setText(o.filter)
        val duration = findViewById<EditText>(R.id.export_duration)
        if (duration.text.toString() != o.duration) duration.setText(o.duration)
        duration.error = if (!o.allRecords && o.durationMillis() == null) getString(R.string.export_invalid_duration) else null
        findViewById<TextView>(R.id.export_unit).text = getString(units[o.unit.ordinal])
        findViewById<MaterialCheckBox>(R.id.export_txt).isChecked = ExportFormat.TXT in o.formats
        findViewById<MaterialCheckBox>(R.id.export_json).isChecked = ExportFormat.JSON in o.formats
        findViewById<TextView>(R.id.export_selected).text = getString(R.string.export_selected_count, o.sources.size)
        findViewById<MaterialButton>(R.id.export_select_all).setText(
            if (o.sources.containsAll(LogExportSources.ids)) R.string.export_deselect_all else R.string.export_select_all)
        val range = if (o.allRecords) getString(R.string.export_all_records) else getString(R.string.export_summary_recent,
            o.duration, getString(units[o.unit.ordinal]).lowercase(Locale.getDefault())) + " · " + getString(label)
        val formats = o.formats.sortedBy { it.ordinal }.joinToString(" and ") { it.name }
        findViewById<TextView>(R.id.export_summary_text).text = listOf(
            getString(R.string.export_summary_count, o.sources.size, state.count), range,
            when (o.formats.size) {
                0 -> getString(R.string.export_no_files)
                1 -> getString(R.string.export_file, formats)
                else -> getString(R.string.export_summary_files, o.formats.size, formats)
            }).joinToString("\n")
        val reason = LogExport.blockingReason(o, state.count)
        val notice = state.notice?.let { when (it) {
            LogExportViewModel.Notice.EMPTY -> R.string.export_empty
            LogExportViewModel.Notice.READ_FAILED -> R.string.export_read_failed
            LogExportViewModel.Notice.EXPORT_FAILED -> R.string.export_failed
            LogExportViewModel.Notice.SAVE_FAILED -> R.string.export_save_failed
            LogExportViewModel.Notice.SAVED -> R.string.export_saved
            LogExportViewModel.Notice.CANCELLED -> R.string.export_cancelled
            LogExportViewModel.Notice.SHARE_FAILED -> R.string.export_share_failed
        } }
        val status = when {
            state.busy -> getString(R.string.export_working)
            notice != null -> getString(notice)
            state.loading -> getString(R.string.export_reading)
            reason != null -> getString(when (reason) {
                LogExport.Block.NO_LOGS -> R.string.export_no_logs
                LogExport.Block.NO_FORMATS -> R.string.export_choose_format
                LogExport.Block.INVALID_DURATION -> R.string.export_invalid_duration
                LogExport.Block.EMPTY -> R.string.export_empty
            })
            else -> ""
        }
        findViewById<TextView>(R.id.export_status).apply {
            text = listOfNotNull(status.takeIf { it.isNotEmpty() },
                getString(R.string.export_undated, state.undated).takeIf { state.undated > 0 && !o.allRecords }).joinToString("\n")
            visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        }
        setControlsEnabled(findViewById(R.id.export_configuration), !state.busy)
        findViewById<MaterialButton>(R.id.export_action).isEnabled = !state.busy && !state.loading &&
            (reason == null || reason == LogExport.Block.EMPTY) &&
            state.files.isEmpty()
        rendering = false
        if (notice != null && state.detail != null && errorDialog == null && !isFinishing) {
            val builder = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                .setTitle(R.string.export_logs)
                .setMessage(listOf(getString(notice), state.detail).filter { it.isNotBlank() }.joinToString("\n\n"))
                .setPositiveButton(R.string.btn_ok) { _, _ -> model.acknowledge() }
                .setOnCancelListener { model.acknowledge() }
            if (state.notice == LogExportViewModel.Notice.READ_FAILED) {
                builder.setNegativeButton(R.string.export_retry) { _, _ -> model.acknowledge(); model.refresh() }
            }
            errorDialog = builder.show().apply { setOnDismissListener { errorDialog = null } }
            return
        }
        if (state.files.isNotEmpty() && !state.busy && !state.picker && readyDialog == null) showFiles(state)
    }

    private fun setControlsEnabled(view: View, enabled: Boolean) {
        view.isEnabled = enabled
        if (view is ViewGroup) for (i in 0 until view.childCount) setControlsEnabled(view.getChildAt(i), enabled)
    }

    private fun showFiles(state: LogExportViewModel.State) {
        val view = layoutInflater.inflate(R.layout.dialog_log_export_ready, null)
        view.findViewById<TextView>(R.id.export_ready_message).text =
            getString(R.string.export_ready) + "\n" + state.files.joinToString("\n") { it.name }
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.export_logs)
            .setView(view)
            .setOnCancelListener { readyDialog = null; model.clearFiles() }
            .create()
        readyDialog = dialog
        view.findViewById<MaterialButton>(R.id.export_ready_save).setOnClickListener {
            dialog.dismiss()
            readyDialog = null
            model.beginPicker()
            try {
                save.launch(if (state.files.size == 1) Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType(LogExportFiles.mime(state.files.single()))
                    .putExtra(Intent.EXTRA_TITLE, state.files.single().name)
                else Intent(Intent.ACTION_OPEN_DOCUMENT_TREE))
            } catch (e: Exception) { model.pickerFailed(e) }
        }
        view.findViewById<MaterialButton>(R.id.export_ready_share).setOnClickListener {
            dialog.dismiss()
            readyDialog = null
            try {
                startActivity(Intent.createChooser(LogExportFiles.share(this, state.files), getString(R.string.export_share_files)))
                model.clearFiles() // A chooser launch is never reported as a successful delivery.
            } catch (e: Exception) { model.shareFailed(e) }
        }
        view.findViewById<MaterialButton>(R.id.export_ready_cancel).setOnClickListener {
            dialog.dismiss()
            readyDialog = null
            model.clearFiles()
        }
        dialog.show()
    }
}
