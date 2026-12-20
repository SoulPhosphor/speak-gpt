package org.teslasoft.assistant.ui.activities.memory

import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal class TransferDialogs(private val host: FragmentActivity, private val reload: () -> Unit = {}) {
    private fun dialog() = MaterialAlertDialogBuilder(host,R.style.App_MaterialAlertDialog)
    private fun notice(message: String) = Toast.makeText(host,message,Toast.LENGTH_LONG).show()
    private var exporting: TransferReport? = null
    private val output = host.registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { save(it,true) }
    private val text = host.registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { save(it,false) }
    private val picker = host.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work("Checking Archive", { MemoryTransfer.preview(host,uri,store()) }, ::preview)
    }

    fun choose() = picker.launch(arrayOf("application/json","text/plain","application/octet-stream"))
    private fun store(): MemoryStore {
        check(MemoryStore.isProvisioned(host))
        return MemoryStore.getInstance(host)
    }

    private fun <T> work(title: String, run: () -> T, done: (T) -> Unit) {
        val progress = dialog().setTitle(title).setView(android.widget.ProgressBar(host)).setCancelable(false).show()
        Thread {
            val result = runCatching(run)
            host.runOnUiThread {
                if (host.isFinishing || host.isDestroyed) return@runOnUiThread
                progress.dismiss()
                result.onSuccess(done).onFailure {
                    notice(if (title == "Checking Archive")
                        "Unable to read this archive. Choose a version 1 memory transfer file with 1–10,000 entries and at most 8 million characters."
                    else "Operation failed. Check the file and memory library, then try again.")
                }
            }
        }.start()
    }

    private fun preview(plan: ImportPlan) {
        val report = plan.report
        val prompt = dialog().setTitle("Import Summary").setMessage(report.summary(true))
            .setNegativeButton("Cancel",null)
        if (report.errors.isNotEmpty()) prompt.setNeutralButton("View Import Report",null)
        if (report.count > 0) prompt.setPositiveButton("Import ${report.count}") { _,_ ->
            work("Importing Memories",{ MemoryTransfer.save(store(),plan) }) {
                reload()
                notice("${report.count} memories added to pending.")
            }
        }
        val shown = prompt.show()
        shown.getButton(android.content.DialogInterface.BUTTON_NEUTRAL)?.setOnClickListener { details(report,true) }
    }

    fun bindHistory(row: View) {
        row.visibility = View.GONE
        Thread {
            val exists = runCatching { store().getMeta("transfer_report") != null }.getOrDefault(false)
            host.runOnUiThread {
                if (exists && !host.isDestroyed && !host.isFinishing) {
                    row.visibility = View.VISIBLE
                    row.setOnClickListener {
                        work("Loading Report",{ MemoryTransfer.report(store()) }) { report ->
                            if (report != null) details(report,false,row) else row.visibility = View.GONE
                        }
                    }
                }
            }
        }.start()
    }

    private fun details(report: TransferReport, preview: Boolean, row: View? = null) {
        val date = Instant.parse(report.date).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a"))
        val actions = mutableListOf<Pair<String,()->Unit>>()
        report.groups.forEach { (reason, entries) ->
            actions.add("$reason (${entries.size})" to { showEntries(reason,entries,report.date) })
        }
        if (report.errors.isNotEmpty()) actions.add("Export Invalid Entries" to {
            exporting = report
            output.launch("Invalid_Memories.json")
        })
        if (!preview) {
            actions.add("Export Import Report" to {
                exporting = report
                text.launch("Memory_Import_Report.txt")
            })
        }
        val header = android.widget.TextView(host,null,0,R.style.Widget_App_Row_Subtitle)
        header.text = "$date\n" + report.summary(preview)
        val panel = android.widget.LinearLayout(host).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            val gap = (20 * resources.displayMetrics.density).toInt()
            setPadding(gap,0,gap,0)
            addView(header)
            val list = android.widget.ListView(host)
            list.adapter = android.widget.ArrayAdapter(host,android.R.layout.simple_list_item_1,actions.map { it.first })
            list.setOnItemClickListener { _,_,index,_ -> actions[index].second() }
            addView(list)
        }
        dialog().setTitle(if (preview) "Import Report" else "Imported Memory History")
            .setView(panel)
            .setNegativeButton("Close",null).apply {
                if (!preview) setPositiveButton("Clear Report") { _,_ ->
                    dialog().setTitle("Clear Import Report?").setMessage("This removes the report and its invalid entries. Imported memories stay in your library.")
                        .setNegativeButton("Cancel",null).setPositiveButton("Clear") { _,_ ->
                            work("Clearing Report",{ MemoryTransfer.clear(store(),report.date) }) {
                                if (row != null) bindHistory(row)
                            }
                        }.show()
                }
            }.show()
    }

    private fun showEntries(reason: String, entries: List<TransferProblem>, date: String) {
        val list = android.widget.ListView(host)
        list.adapter = object : android.widget.BaseAdapter() {
            override fun getCount() = entries.size
            override fun getItem(position: Int) = entries[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, recycled: View?, parent: android.view.ViewGroup): View {
                val label = recycled as? android.widget.TextView ?: host.layoutInflater.inflate(
                    android.R.layout.simple_list_item_1,parent,false) as android.widget.TextView
                label.text = "Entry ${entries[position].index}"
                return label
            }
        }
        list.setOnItemClickListener { _,_,i,_ ->
            val entry = entries[i]
            fun showRaw(raw: String) {
                dialog().setTitle("Entry ${entry.index}").setMessage(raw).setPositiveButton("Close",null).show()
            }
            if (entry.raw.isNotEmpty()) showRaw(entry.raw)
            else work("Loading Entry",{ MemoryTransfer.original(store(),date,entry.index) },::showRaw)
        }
        dialog().setTitle(reason).setView(list).setPositiveButton("Close",null).show()
    }

    private fun save(uri: android.net.Uri?, json: Boolean) {
        val report = exporting
        exporting = null
        if (uri == null) return
        if (report == null) { notice("Reopen the report and export again."); return }
        work("Saving File",{
            requireNotNull(host.contentResolver.openOutputStream(uri,"wt")).bufferedWriter().use {
                if (json && report.errors.firstOrNull()?.raw == "") MemoryTransfer.exportInvalid(store(),report,it)
                else report.export(it,json)
            }
        }) { notice("File saved.") }
    }
}
