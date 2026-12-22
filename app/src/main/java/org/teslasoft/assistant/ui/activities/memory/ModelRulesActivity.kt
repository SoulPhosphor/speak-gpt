/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.ui.activities.memory

import android.content.Intent
import android.view.View
import android.widget.TextView
import android.widget.PopupMenu
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONArray
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.memory.RulePolicy
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.models.ModelCleanupReportStore
import org.teslasoft.assistant.preferences.models.ModelIdentity
import org.teslasoft.assistant.preferences.models.ModelIdentityCodec
import org.teslasoft.assistant.ui.adapters.memory.MemoryRow
import org.teslasoft.assistant.preferences.memory.RuleBook
import org.teslasoft.assistant.ui.adapters.memory.MemoryRowAdapter
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts

class ModelRulesActivity : MemoryScreenActivity() {
    private val bookId by lazy { intent.getStringExtra("bookId") }
    private val directory by lazy { intent.getBooleanExtra("books", false) }
    private val picking by lazy { intent.getBooleanExtra("picking", false) }
    private val inside get() = bookId != null && !picking
    private val selection = linkedSetOf<String>()
    private var adapter: MemoryRowAdapter? = null
    private var books = emptyList<RuleBook>()
    private var choices = Bundle()
    @Volatile private var filters = Bundle()
    private var resetOnReturn = false

    private class Results(
        rows: List<MemoryRow>, val books: List<RuleBook>, val choices: Bundle
    ) : List<MemoryRow> by rows

    override fun contentLayoutRes() = R.layout.activity_model_rules
    override fun screenTitle() = when {
        directory -> getString(R.string.rule_books)
        picking -> getString(R.string.rule_pick)
        inside -> books.find { it.id == bookId }?.title ?: getString(R.string.rule_book)
        else -> getString(R.string.row_model_rules_title)
    }

    override fun searchCollapsible() = directory || inside
    override fun showFilterButton() = !searchCollapsible()
    override fun actionIcon() = when {
        inside -> R.drawable.ic_rule_list
        picking -> R.drawable.ic_check_circle
        else -> R.drawable.ic_add
    }
    override fun actionLabel() = getString(when {
        inside -> R.string.model_rule_edit_label_models
        picking -> R.string.rule_pick
        directory -> R.string.new_book
        else -> R.string.model_rules_btn_new
    })
    override fun secondaryActionIcon(): Int? = when {
        directory || picking -> null
        inside -> R.drawable.ic_rule_add
        else -> R.drawable.ic_book
    }
    override fun secondaryActionLabel() = getString(if (inside) R.string.rule_pick else R.string.rule_books)

    private fun navigate(next: Intent) {
        resetOnReturn = true
        startActivity(next.putExtra("chatId", chatId))
    }

    private fun browser() = Intent(this, ModelRulesActivity::class.java)
    private fun editor() = Intent(this, ModelRuleEditorActivity::class.java)
    override fun onSecondaryActionClick() {
        if (inside) navigate(browser().putExtra("bookId", bookId).putExtra("picking", true))
        else navigate(browser().putExtra("books", true))
    }

    override fun onActionClick() {
        when {
            directory -> navigate(editor().putExtra("metadata", true))
            inside -> navigate(editor().putExtra("assignments", true).putExtra("bookId", bookId))
            picking -> {
                val ids = selection.toList()
                if (ids.isEmpty()) return
                runOffThread {
                    MemoryStore.getInstance(this).ruleBooks.add(requireNotNull(bookId), ids)
                    runOnUiThread { finish() }
                }
            }
            else -> navigate(editor())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        filters = savedInstanceState?.getBundle("appliedFilters") ?: Bundle()
        resetOnReturn = savedInstanceState?.getBoolean("resetOnReturn") == true
        selection.addAll(savedInstanceState?.getStringArrayList("selected").orEmpty())
        super.onCreate(savedInstanceState)
        if (searchCollapsible()) findViewById<View>(R.id.btn_search_toggle).visibility = View.VISIBLE
        if (directory) findViewById<TextView>(R.id.field_search).setHint(R.string.book_search)
        if (inside) findViewById<View>(R.id.rule_create).apply {
            visibility = View.VISIBLE
            setOnClickListener { navigate(editor().putExtra("bookId", bookId)) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBundle("appliedFilters", filters)
        outState.putBoolean("resetOnReturn", resetOnReturn)
        outState.putStringArrayList("selected", ArrayList(selection))
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        if (resetOnReturn) {
            resetOnReturn = false
            filters = Bundle()
            searchQuery = ""
            findViewById<TextView>(R.id.field_search).text = ""
        }
        super.onResume()
    }

    private val drawer = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) {
            filters = it.data?.extras ?: Bundle()
            if (lifecycle.currentState == androidx.lifecycle.Lifecycle.State.RESUMED) reload()
        }
    }

    @Suppress("DEPRECATION")
    override fun onFilterButtonClick() {
        drawer.launch(Intent(this, MemoryFilterPanelActivity::class.java)
            .putExtra("rules", true).putExtras(choices).putExtras(filters))
        if (!usesSettingsPageMotion) overridePendingTransition(R.anim.slide_in_right, R.anim.anim_hold)
    }

    override fun buildListAdapter(rows: List<MemoryRow>): android.widget.ListAdapter {
        val result = rows as? Results
        books = result?.books.orEmpty()
        choices = result?.choices ?: Bundle()
        findViewById<TextView>(R.id.activity_title).text = screenTitle()
        setFilteredMarker(filters.getString("status", "all") != "all" ||
            listOf("models", "tags").any { !filters.getStringArrayList(it).isNullOrEmpty() })
        return MemoryRowAdapter(rows, this, R.layout.view_model_rule_row).also {
            adapter = it
            it.setOnRowListener(this)
            if (picking) it.setSelectedMemoryIds(selection.toList())
        }
    }

    override fun loadRows(query: String): List<MemoryRow> {
        if (!MemoryStore.isProvisioned(this)) return emptyList()
        val store = MemoryStore.getInstance(this)
        store.migrateUnambiguousLegacyModelTargets()
        val all = store.getModelRules()
        val library = store.ruleBooks.all()
        val q = query.trim()
        if (directory) {
            val matches = all.filter { it.text.contains(q, true) }.mapTo(hashSetOf()) { it.ruleId }
            val rows = library.filter { book ->
                book.title.contains(q, true) || book.tags.any { it.contains(q, true) } || book.members.any { it in matches }
            }.map { book ->
                MemoryRow(book.id, book.title, getString(R.string.book_summary, book.members.size, book.models.size),
                    hasAction = true, tagsLine = book.tags.joinToString(" · "))
            }
            return Results(rows, library, Bundle())
        }
        val state = filters
        val selectedModels = state.getStringArrayList("models").orEmpty().toSet()
        val selectedTags = state.getStringArrayList("tags").orEmpty().toSet()
        val selectedStatus = state.getString("status", "all")
        val members = library.find { it.id == bookId }?.members.orEmpty()
        val memberships = library.flatMap { b -> b.members.map { it to b } }.groupBy({ it.first }, { it.second })
        val modelOptions = linkedMapOf<String, String>()
        val labels = mutableMapOf<ModelIdentity, String>()
        val unavailable = ModelCleanupReportStore.get(this).load().unavailable
        val ordered = if (state.getString("sort") == "oldest") all else all.asReversed()
        val tags = store.ruleTagsById()
        val rows = ordered.mapNotNull { rule ->
            val id = rule.ruleId
            if (bookId != null && (id in members) == picking) return@mapNotNull null
            val parents = memberships[id].orEmpty()
            val models = (ModelIdentityCodec.decode(rule.modelTargetsJson).toList() + parents.flatMap { it.models }).distinct()
            val targets = linkedMapOf<String, String>()
            for (model in models) targets[exactFilterKey(model)] = labels.getOrPut(model) { targetLabel(model) }
            for (legacy in parseModels(rule.modelStringsJson)) {
                targets["legacy\u0000$legacy"] = getString(R.string.model_rule_legacy_target_label, legacy)
            }
            modelOptions.putAll(targets)
            val empty = RulePolicy.empty(parents.isNotEmpty(), targets.isNotEmpty())
            val ruleTags = tags[id].orEmpty()
            if (!rule.text.contains(q, true) || !RulePolicy.matches(
                    selectedStatus, empty, targets.keys, ruleTags.mapTo(hashSetOf()) { it.tagId },
                    selectedModels, selectedTags
                )) return@mapNotNull null
            val icon = when {
                picking -> R.drawable.ic_rule_unchecked
                parents.isNotEmpty() -> R.drawable.ic_book
                empty -> R.drawable.ic_rule_ghost
                else -> R.drawable.ic_check_circle
            }
            MemoryRow(id, rule.text.substringBefore('\n').trim(),
                (targets.values + parents.map { it.title }).joinToString(" · "),
                badge = if (models.any { it in unavailable }) getString(R.string.model_cleanup_unavailable) else null,
                hasAction = true, selectable = picking, tagsLine = ruleTags.joinToString(" · ") { it.name }, iconRes = icon)
        }
        val options = Bundle()
        fun choices(name: String, values: Map<String, String>) {
            val sorted = values.entries.sortedBy { it.value.lowercase() }
            options.putStringArrayList(name + "Keys", ArrayList(sorted.map { it.key }))
            options.putStringArrayList(name + "Labels", ArrayList(sorted.map { it.value }))
        }
        choices("models", modelOptions)
        choices("tags", tags.values.flatten().associate { it.tagId to it.name })
        return Results(rows, library, options)
    }

    private fun parseModels(json: String?): List<String> = try {
        if (json.isNullOrBlank()) emptyList() else {
            val arr = JSONArray(json)
            (0 until arr.length()).map { arr.getString(it) }
        }
    } catch (_: Exception) { emptyList() }

    private fun exactFilterKey(target: ModelIdentity): String =
        "exact\u0000${target.endpointId}\u0000${target.modelId}"

    private fun targetLabel(target: ModelIdentity): String = getString(
        R.string.model_rule_target_label,
        endpointLabel(target.endpointId),
        target.modelId
    )

    private fun endpointLabel(endpointId: String): String = try {
        val endpoint = ApiEndpointPreferences.getApiEndpointPreferences(this)
            .getApiEndpoint(this, endpointId)
        when {
            endpoint.provider.isNotBlank() &&
                !endpoint.provider.equals(endpoint.label, ignoreCase = true) ->
                "${endpoint.provider} — ${endpoint.label}"
            endpoint.label.isNotBlank() -> endpoint.label
            endpoint.provider.isNotBlank() -> endpoint.provider
            else -> getString(R.string.model_rule_missing_endpoint)
        }
    } catch (_: Exception) {
        getString(R.string.model_rule_missing_endpoint)
    }

    override fun onClick(row: MemoryRow) {
        when {
            directory -> navigate(browser().putExtra("bookId", row.id))
            picking -> {
                if (!selection.add(row.id)) selection.remove(row.id)
                adapter?.setSelectedMemoryIds(selection.toList())
            }
            else -> navigate(editor().putExtra("ruleId", row.id))
        }
    }

    override fun onRuleIcon(row: MemoryRow) {
        if (picking) return onClick(row)
        when (row.iconRes) {
            R.drawable.ic_rule_ghost -> confirmDelete(row)
            R.drawable.ic_book -> {
                val containing = books.filter { row.id in it.members }
                fun open(book: RuleBook) {
                    if (book.id != bookId) navigate(browser().putExtra("bookId", book.id))
                }
                if (containing.size == 1) open(containing.first())
                else MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                    .setTitle(R.string.rule_books)
                    .setItems(containing.map { it.title }.toTypedArray()) { _, index -> open(containing[index]) }
                    .setNegativeButton(R.string.btn_cancel, null).show()
            }
            else -> onClick(row)
        }
    }

    override fun onAction(row: MemoryRow, anchor: View) {
        if (picking) return onClick(row)
        val menu = PopupMenu(this, anchor)
        if (inside) menu.menu.add(0, 1, 0, R.string.rule_remove)
        menu.menu.add(0, 2, 1, if (directory) R.string.book_delete else R.string.rule_delete)
        menu.menu.add(0, 3, 2, R.string.action_edit)
        menu.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> runOffThread {
                    MemoryStore.getInstance(this).ruleBooks.remove(requireNotNull(bookId), row.id)
                    runOnUiThread { reload() }
                }
                2 -> confirmDelete(row)
                3 -> if (directory) navigate(editor().putExtra("metadata", true).putExtra("bookId", row.id))
                    else onClick(row)
            }
            true
        }
        menu.show()
    }

    private fun confirmDelete(row: MemoryRow) {
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(if (directory) R.string.book_delete else R.string.model_rules_delete_confirm_title)
            .setMessage(getString(if (directory) R.string.book_confirm else R.string.rule_confirm, row.title))
            .setPositiveButton(R.string.btn_delete) { _, _ ->
                runOffThread {
                    val store = MemoryStore.getInstance(this)
                    if (directory) store.ruleBooks.delete(row.id) else store.deleteModelRule(row.id)
                    runOnUiThread { reload() }
                }
            }
            .setNegativeButton(R.string.btn_cancel, null).show()
    }
}
