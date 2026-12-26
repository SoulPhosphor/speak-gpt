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

import android.app.Activity
import android.widget.LinearLayout
import android.widget.ScrollView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.MemoryRecord
import org.teslasoft.assistant.preferences.memory.MemoryStore

object MemoryInfoDialog {
    fun show(activity: Activity, memory: MemoryRecord, beforeOpen: ((() -> Unit) -> Unit)? = null) {
        Thread {
            val groups = runCatching {
                MemorySourceLines.load(activity, MemoryStore.getInstance(activity), memory.memoryId)
            }.getOrElse {
                listOf(listOf(MemorySourceLines.Line.Labeled(MemorySourceLines.Label.SOURCE, null)))
            }
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                val content = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    val padding = (24 * resources.displayMetrics.density).toInt()
                    setPadding(padding, 0, padding, padding)
                }
                MemorySourceLines.render(activity, content, groups, includeHeading = false, beforeOpen = beforeOpen)
                MaterialAlertDialogBuilder(activity, R.style.App_MaterialAlertDialog)
                    .setTitle(R.string.memory_source_origin)
                    .setView(ScrollView(activity).apply { addView(content) })
                    .apply {
                        if (memory.status == "draft" && activity is MemoryBrowserActivity) {
                            setNeutralButton(R.string.md_date) { _, _ ->
                                val open = { activity.openEditor(memory.memoryId) }
                                if (beforeOpen == null) open() else beforeOpen(open)
                            }
                        }
                    }
                    .setPositiveButton(R.string.btn_ok, null).show()
            }
        }.start()
    }
}
