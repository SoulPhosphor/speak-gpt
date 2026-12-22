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

import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Filter
import androidx.fragment.app.FragmentActivity
import com.google.android.material.chip.ChipGroup
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.memory.ModelRuleTagRecord
import org.teslasoft.assistant.ui.widgets.AppRemovableChip

/**
 * The model-rule tag input (§11 Revision 5): typing ≥3 characters fuzzy-
 * searches the model-rule tag pool in a dropdown; picking a suggestion or
 * confirming the text (IME done) attaches the tag, creating it on save.
 * Selected tags render as removable chips. This is a SEPARATE pool from the
 * roleplay tag realm and from memory tags — it touches only
 * model_rule_tags. The controller only edits its in-memory selection; the
 * hosting editor persists the links on save.
 */
class ModelRuleTagChips(
    private val activity: FragmentActivity,
    private val chipGroup: ChipGroup,
    private val input: AutoCompleteTextView
) {

    /** Selected tags, tagId -> record, in pick order. */
    private val selected = LinkedHashMap<String, ModelRuleTagRecord>()

    private val pending = linkedSetOf<String>()
    @Volatile private var selectedNames = emptySet<String>()
    @Volatile private var pool = emptyList<ModelRuleTagRecord>()

    init {
        input.threshold = 3
        val adapter = FuzzyTagAdapter()
        input.setAdapter(adapter)
        input.setOnItemClickListener { _, _, position, _ ->
            adapter.resultAt(position)?.let { addTag(it) }
            input.setText("")
        }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                confirmText()
                true
            } else false
        }

        Thread {
            try {
                if (MemoryStore.isProvisioned(activity)) {
                    val all = MemoryStore.getInstance(activity).getModelRuleTags()
                    activity.runOnUiThread {
                        pool = all.toList()
                    }
                }
            } catch (_: Exception) { /* tag suggestions just stay empty */ }
        }.start()
    }

    fun setInitial(tags: List<ModelRuleTagRecord>) {
        selected.clear()
        tags.forEach { selected[it.tagId] = it }
        renderChips()
    }

    fun selectedTagIds(): List<String> = selected.keys.toList()

    fun pendingNames() = pending.toList()

    fun restorePending(names: List<String>) {
        pending.clear()
        pending.addAll(names)
        renderChips()
    }

    // Commit new names with the rule. No asynchronous gap between Add and Save.
    fun confirmText() {
        val name = input.text?.toString()?.trim().orEmpty()
        if (name.isEmpty()) return
        input.setText("")
        if (name.lowercase() in selectedNames) return
        val known = pool.firstOrNull { it.name.equals(name, ignoreCase = true) }
        if (known != null) addTag(known) else {
            pending.add(name)
            renderChips()
        }
    }

    private fun addTag(tag: ModelRuleTagRecord) {
        if (tag.name.lowercase() in selectedNames) return
        selected[tag.tagId] = tag
        renderChips()
    }

    private fun renderChips() {
        selectedNames = (selected.values.map { it.name } + pending).mapTo(hashSetOf()) { it.lowercase() }
        chipGroup.removeAllViews()
        fun chip(name: String, remove: () -> Unit) {
            chipGroup.addView(AppRemovableChip.create(activity, chipGroup).apply {
                text = name
                isCloseIconVisible = true
                setOnCloseIconClickListener { remove(); renderChips() }
            })
        }
        for ((id, tag) in selected) chip(tag.name) { selected.remove(id) }
        for (name in pending) chip(name) { pending.remove(name) }
    }

    /** Case-insensitive contains-match over the pool. */
    private inner class FuzzyTagAdapter :
        ArrayAdapter<String>(activity, R.layout.view_dropdown_option) {

        private var results: List<ModelRuleTagRecord> = emptyList()

        fun resultAt(position: Int): ModelRuleTagRecord? = results.getOrNull(position)

        override fun getFilter(): Filter = object : Filter() {
            override fun performFiltering(constraint: CharSequence?): FilterResults {
                val q = constraint?.toString()?.trim().orEmpty()
                val matches = if (q.length < 3) emptyList() else {
                    pool.filter { it.name.contains(q, ignoreCase = true) && it.name.lowercase() !in selectedNames }
                        .sortedBy { it.name.lowercase() }
                }
                return FilterResults().apply { values = matches; count = matches.size }
            }

            @Suppress("UNCHECKED_CAST")
            override fun publishResults(constraint: CharSequence?, filterResults: FilterResults?) {
                results = (filterResults?.values as? List<ModelRuleTagRecord>) ?: emptyList()
                clear()
                addAll(results.map { it.name })
                if (results.isEmpty()) notifyDataSetInvalidated() else notifyDataSetChanged()
            }
        }
    }
}
