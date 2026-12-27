/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.ui.util

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import org.teslasoft.assistant.ui.activities.SummarizerSettingsActivity
import org.teslasoft.assistant.util.summarizer.SummaryWorkQueue
import android.graphics.Rect
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.service.MemoryAnalysisForegroundService
import org.teslasoft.assistant.service.MemoryAnalysisState
import org.teslasoft.assistant.service.SuspendedMemoryScan
import org.teslasoft.assistant.ui.activities.ChatActivity
import org.teslasoft.assistant.util.summarizer.SummarizerController
import org.teslasoft.assistant.util.summarizer.SummarizerController.OperationKind
import org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState
import org.teslasoft.assistant.util.summarizer.SummarizerControllerRegistry
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap

/**
 * Summaries and compactions follow the user between chats. Memory scanning
 * retains its separate app-wide section.
 *
 * Non-blocking: the user can open Quick Settings, switch screens, or keep
 * chatting while operations run. New chats start expanded or collapsed from
 * [Preferences.getStatusShadeStartsExpanded]; toggling the chevron remembers
 * the choice per chat without changing the global default.
 */
object BackgroundStatusShade : Application.ActivityLifecycleCallbacks {

    private const val KEY_MEMORY_SCANNER = "memory_scanner"
    private const val CHEVRON_EXPANDED_DEGREES = 0f
    private const val CHEVRON_COLLAPSED_DEGREES = -90f

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Per-chat (and memory-scanner) expand/collapse state for this app session. */
    private val expandedByKey = ConcurrentHashMap<String, Boolean>()

    private var registered = false
    private var resumedActivity: WeakReference<Activity>? = null
    private var attachedActivity: WeakReference<Activity>? = null
    private var shadeRoot: LinearLayout? = null
    private var observedAnchor: WeakReference<View>? = null
    private var anchorLayoutListener: View.OnLayoutChangeListener? = null

    private data class BoundSummarizer(
        val view: View,
        val progressView: SummarizerProgressView,
        var rendered: List<ShadeResult> = emptyList()
    )

    private val summarizerViews = LinkedHashMap<String, BoundSummarizer>()
    private var memoryView: View? = null

    private var memoryState: MemoryAnalysisState? = null
    private var memorySuspended: SuspendedMemoryScan? = null

    // A retry can replace a controller's state before the user reads its failure.
    private class ShadeResult(val chatId: String, val state: OperationState, var expanded: Boolean = false)
    private val results = mutableListOf<ShadeResult>()
    private val summarizerListener = SummarizerControllerRegistry.AppListener { id, state ->
        if (SummarizerController.kindOf(state) != OperationKind.OUTLINING &&
            (state is OperationState.Failed || state is OperationState.Succeeded)
        ) {
            results.add(ShadeResult(id, state))
        }
        main.post { refresh() }
    }

    internal fun drawerChanged(activity: Activity, visible: Boolean) {
        if (attachedActivity?.get() === activity) {
            shadeRoot?.visibility = if (visible) View.GONE else View.VISIBLE
        }
    }

    fun register(app: Application) {
        if (registered) return
        registered = true
        app.registerActivityLifecycleCallbacks(this)
        SummarizerControllerRegistry.addAppListener(summarizerListener)
        scope.launch { SummaryWorkQueue.queued.collect { refresh() } }
        scope.launch {
            MemoryAnalysisForegroundService.state.combine(
                MemoryAnalysisForegroundService.suspended
            ) { state, suspended -> state to suspended }.collect { (state, suspended) ->
                memoryState = state
                memorySuspended = suspended
                refresh()
            }
        }
    }

    /** Returns whether the shade item for [key] is currently expanded. */
    internal fun isExpanded(context: Context, key: String): Boolean =
        expandedByKey[key] ?: try {
            Preferences.getPreferences(context.applicationContext, "").getStatusShadeStartsExpanded()
        } catch (_: Exception) {
            true
        }

    /** Toggles and remembers the expanded state for [key] without changing the global setting. */
    internal fun toggleExpanded(context: Context, key: String): Boolean {
        val next = !isExpanded(context, key)
        expandedByKey[key] = next
        return next
    }

    /** Clears per-chat remembered state (used by tests). */
    internal fun resetStateForTest() {
        expandedByKey.clear()
        results.clear()
    }

    override fun onActivityResumed(activity: Activity) {
        resumedActivity = WeakReference(activity)
        refresh()
    }

    override fun onActivityPaused(activity: Activity) {
        if (resumedActivity?.get() === activity) {
            resumedActivity = null
            detachFromCurrent()
        }
    }

    override fun onActivityDestroyed(activity: Activity) {
        if (attachedActivity?.get() === activity) {
            detachFromCurrent()
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

    private fun refresh() {
        val activity = resumedActivity?.get()
        if (activity == null || activity.isFinishing || activity.isDestroyed) {
            detachFromCurrent()
            return
        }
        val active = SummarizerControllerRegistry.allOperations().firstOrNull { (_, state) ->
            state is OperationState.Running && state.kind != OperationKind.OUTLINING
        }
        val focus = active ?: (results.lastOrNull { it.state is OperationState.Failed }
            ?: results.lastOrNull())?.let { it.chatId to it.state }
        val summarizerOps = if (activity is ChatActivity) listOfNotNull(focus) else emptyList()
        val runningMemory = memoryState as? MemoryAnalysisState.Running
        val pausedMemory = if (runningMemory == null) memorySuspended?.takeIf { it.paused } else null
        val hasMemory = runningMemory != null || pausedMemory != null

        if (summarizerOps.isEmpty() && !hasMemory) {
            detachFromCurrent()
            return
        }

        val container = ensureAttached(activity) ?: return
        if (activity is ChatActivity) drawerChanged(activity, activity.isChatDrawerVisible())
        val inflater = LayoutInflater.from(activity)

        // Remove stale summarizer sections.
        val activeKeys = summarizerOps.map { (id, state) -> bindingKey(id, state) }.toSet()
        val stale = summarizerViews.keys.filter { it !in activeKeys }
        for (key in stale) {
            summarizerViews.remove(key)?.let { bound ->
                bound.progressView.stop()
                container.removeView(bound.view)
            }
        }

        // Remove stale memory section if no longer active.
        if (!hasMemory) {
            memoryView?.let { container.removeView(it) }
            memoryView = null
        }

        // Remove existing dividers before rebuilding clean order.
        for (i in container.childCount - 1 downTo 0) {
            val child = container.getChildAt(i)
            if (child.tag == "shade_divider") container.removeViewAt(i)
        }

        var sectionCount = 0
        for ((chatId, state) in summarizerOps) {
            val key = bindingKey(chatId, state)
            val bound = summarizerViews.getOrPut(key) {
                val itemView = inflater.inflate(R.layout.view_status_shade_summarizer_item, container, false)
                BoundSummarizer(itemView, SummarizerProgressView(itemView, chatId))
            }
            if (sectionCount > 0) addDivider(activity, container)
            if (bound.view.parent !== container) container.addView(bound.view, 0)
            bindSummarizerItem(activity, "chat:$chatId", chatId, state, bound)
            sectionCount++
        }

        if (hasMemory) {
            val view = memoryView ?: inflater.inflate(R.layout.view_status_shade_memory_item, container, false).also {
                memoryView = it
            }
            if (sectionCount > 0) addDivider(activity, container)
            if (view.parent === container) container.removeView(view)
            container.addView(view)
            bindMemoryItem(activity, view, runningMemory, pausedMemory)
        }

        updateTopOffset(activity, container)
    }

    private fun addDivider(activity: Activity, container: LinearLayout) {
        val divider = View(activity, null, 0, R.style.Widget_App_StatusShade_Divider).apply {
            tag = "shade_divider"
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                activity.resources.getDimensionPixelSize(R.dimen.status_shade_divider_height)
            ).apply {
                val margin = activity.resources.getDimensionPixelSize(R.dimen.status_shade_divider_margin_vertical)
                topMargin = margin
                bottomMargin = margin
            }
        }
        container.addView(divider)
    }

    private fun bindingKey(id: String, state: OperationState): String =
        if (state is OperationState.Running) "running:${state.progress?.operationId}:$id" else "done:$id"

    private fun bindSummarizerItem(
        activity: Activity,
        key: String,
        chatId: String,
        state: OperationState,
        bound: BoundSummarizer
    ) {
        val view = bound.view
        val compact = SummarizerController.kindOf(state) == OperationKind.COMPACTING
        val running = state as? OperationState.Running
        val errors = results.count { it.state is OperationState.Failed }
        val queued = SummaryWorkQueue.queued.value
        view.findViewById<TextView>(R.id.compaction_title).text =
            shadeTitle(activity, compact, running != null, errors, queued)

        val body = view.findViewById<View>(R.id.status_shade_body)
        val chevron = view.findViewById<ImageButton>(R.id.status_shade_chevron)
        fun expand(open: Boolean) {
            body.visibility = if (open) View.VISIBLE else View.GONE
            chevron.rotation = if (open) CHEVRON_EXPANDED_DEGREES else CHEVRON_COLLAPSED_DEGREES
        }
        expand(isExpanded(activity, key))
        val toggle = View.OnClickListener { expand(toggleExpanded(activity, key)) }
        view.findViewById<View>(R.id.status_shade_header).setOnClickListener(toggle)
        chevron.setOnClickListener(toggle)

        view.findViewById<View>(R.id.shade_active).visibility = if (running != null) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.compaction_percent).visibility = if (running != null) View.VISIBLE else View.GONE
        if (running != null) {
            view.findViewById<TextView>(R.id.status_shade_chat_name).apply {
                text = activity.getString(R.string.status_shade_chat_label, running.chatName)
                visibility = View.VISIBLE
            }
            bound.progressView.running(running)
            view.findViewById<View>(R.id.status_shade_destructive).setOnClickListener {
                val current = SummarizerControllerRegistry.operationState(chatId) as? OperationState.Running
                if (current != null && current.progress?.operationId == running.progress?.operationId) {
                    SummarizerControllerRegistry.cancel(chatId)
                }
            }
        }
        if (bound.rendered != results) {
            val rows = view.findViewById<LinearLayout>(R.id.shade_results)
            rows.removeAllViews()
            bound.rendered = results.toList()
            for (result in bound.rendered.sortedBy { it.state is OperationState.Failed }) {
                bindResult(activity, rows, result)
            }
        }
        view.findViewById<View>(R.id.status_shade_actions).visibility =
            if (results.isEmpty()) View.GONE else View.VISIBLE
        view.findViewById<View>(R.id.shade_settings).apply {
            visibility = if (errors > 0) View.VISIBLE else View.GONE
            setOnClickListener { activity.startActivity(Intent(activity, SummarizerSettingsActivity::class.java)) }
        }
        view.findViewById<View>(R.id.status_shade_primary).apply {
            visibility = View.VISIBLE
            setOnClickListener {
                results.removeAll(bound.rendered.toSet())
                for ((id, current) in SummarizerControllerRegistry.allOperations()) {
                    if (bound.rendered.none { it.state === current }) continue
                    when {
                        current is OperationState.Failed -> SummarizerControllerRegistry.dismissFailedProgress(id)
                        compactResult(current) -> SummarizerControllerRegistry.keepFinishedCompaction(id)
                        else -> SummarizerControllerRegistry.dismissFinishedProgress(id)
                    }
                }
                refresh()
            }
        }
    }

    private fun compactResult(state: OperationState) =
        state is OperationState.Succeeded && state.kind == OperationKind.COMPACTING

    internal fun shadeTitle(context: Context, compact: Boolean, running: Boolean, errors: Int, queued: Int): String {
        val title = when {
            !running && errors > 0 -> if (compact) R.string.shade_compacting_failed else R.string.shade_summarizing_failed
            !running -> if (compact) R.string.shade_compacting_complete else R.string.shade_summarizing_complete
            errors + queued == 0 -> if (compact) R.string.compaction_dialog_title else R.string.status_shade_summarizing_title
            compact -> R.string.usage_function_compacting
            else -> R.string.usage_function_summarizing
        }
        var text = context.getString(title)
        if (errors > 0 && (running || errors > 1)) {
            text = context.resources.getQuantityString(R.plurals.shade_errors, errors, text, errors)
        }
        return if (queued > 0) context.getString(R.string.shade_queued, text, queued) else text
    }

    private fun bindResult(activity: Activity, rows: LinearLayout, result: ShadeResult) {
        val item = activity.layoutInflater.inflate(R.layout.view_shade_result, rows, false)
        val failed = result.state as? OperationState.Failed
        val name = failed?.chatName ?: (result.state as OperationState.Succeeded).chatName
        item.findViewById<TextView>(R.id.shade_result_name).text =
            activity.getString(R.string.status_shade_chat_label, name)
        val status = item.findViewById<TextView>(R.id.shade_result_status)
        status.setText(if (failed == null) R.string.shade_success else R.string.shade_failed)
        val arrow = item.findViewById<View>(R.id.shade_result_arrow)
        rows.addView(item)
        if (failed == null) {
            arrow.visibility = View.GONE
            return
        }
        status.setTextColor(com.google.android.material.color.MaterialColors.getColor(status, R.attr.appErrorAccentColor))
        val details = item.findViewById<View>(R.id.shade_result_details)
        val row = item.findViewById<View>(R.id.shade_result_row)
        fun update() {
            arrow.rotation = if (result.expanded) CHEVRON_EXPANDED_DEGREES else CHEVRON_COLLAPSED_DEGREES
            details.visibility = if (result.expanded) View.VISIBLE else View.GONE
            ViewCompat.setStateDescription(row, activity.getString(
                if (result.expanded) R.string.shade_expanded else R.string.shade_collapsed
            ))
            if (!result.expanded || details.tag != null) return
            details.tag = true
            if (failed.model.isNotBlank()) item.findViewById<TextView>(R.id.shade_result_model).apply {
                text = activity.getString(R.string.progress_dialog_summarizer_model, failed.model)
                visibility = View.VISIBLE
            }
            val error = summaryFailureText(activity, failed)
            item.findViewById<TextView>(R.id.shade_result_title).setText(error.title)
            val message = item.findViewById<TextView>(R.id.shade_result_message)
            message.text = error.message
            if (failed.category == org.teslasoft.assistant.util.summarizer.SummarizerErrorCategory.SAVE_FAILED ||
                failed.category == org.teslasoft.assistant.util.summarizer.SummarizerErrorCategory.UNEXPECTED
            ) DialogErrorLogLink.attach(message, activity.getString(R.string.compaction_err_log_link), result.chatId)
        }
        row.setOnClickListener {
            result.expanded = !result.expanded
            update()
        }
        update()
    }

    private fun bindMemoryItem(
        activity: Activity,
        view: View,
        running: MemoryAnalysisState.Running?,
        paused: SuspendedMemoryScan?
    ) {
        val titleView = view.findViewById<TextView>(R.id.memory_shade_title)
        val percentView = view.findViewById<TextView>(R.id.memory_shade_percent)
        val bar = view.findViewById<LinearProgressIndicator>(R.id.memory_shade_progress)
        val chatView = view.findViewById<TextView>(R.id.memory_shade_chat)
        val modelView = view.findViewById<TextView>(R.id.memory_shade_model)
        val header = view.findViewById<View>(R.id.status_shade_header)
        val body = view.findViewById<View>(R.id.status_shade_body)
        val chevron = view.findViewById<ImageButton>(R.id.status_shade_chevron)
        val cancelBtn = view.findViewById<MaterialButton>(R.id.memory_shade_cancel)
        val toggleBtn = view.findViewById<MaterialButton>(R.id.memory_shade_toggle)

        val applyExpanded: (Boolean) -> Unit = { expanded ->
            body.visibility = if (expanded) View.VISIBLE else View.GONE
            chevron.rotation = if (expanded) CHEVRON_EXPANDED_DEGREES else CHEVRON_COLLAPSED_DEGREES
        }
        applyExpanded(isExpanded(activity, KEY_MEMORY_SCANNER))
        val toggleClick = View.OnClickListener {
            applyExpanded(toggleExpanded(activity, KEY_MEMORY_SCANNER))
        }
        header.setOnClickListener(toggleClick)
        chevron.setOnClickListener(toggleClick)

        val fallbackModel = try {
            Preferences.getPreferences(activity.applicationContext, "").getArchivistModel()
        } catch (_: Exception) {
            ""
        }

        if (running != null) {
            val progress = running.progress
            titleView.setText(R.string.status_shade_memory_scanner_title)
            if (progress != null && progress.overallCount > 0) {
                val pct = progress.percent()
                percentView.text = activity.getString(R.string.compaction_dialog_percent, pct)
                bar.isIndeterminate = false
                bar.setProgressCompat(pct, true)
            } else {
                percentView.text = ""
                bar.isIndeterminate = true
            }
            val currentChat = progress?.chatName.orEmpty()
            chatView.text = if (currentChat.isNotBlank()) {
                activity.getString(R.string.status_shade_memory_scanner_chat, currentChat)
            } else {
                activity.getString(R.string.status_shade_memory_scanner_preparing)
            }
            val model = progress?.model?.ifBlank { fallbackModel } ?: fallbackModel
            if (model.isNotBlank()) {
                modelView.visibility = View.VISIBLE
                modelView.text = activity.getString(R.string.status_shade_memory_scanner_model, model)
            } else {
                modelView.visibility = View.GONE
            }
            cancelBtn.visibility = View.VISIBLE
            cancelBtn.setOnClickListener { MemoryAnalysisForegroundService.requestCancel(activity) }
            toggleBtn.visibility = View.VISIBLE
            toggleBtn.setText(R.string.memory_scan_pause)
            toggleBtn.setOnClickListener { MemoryAnalysisForegroundService.requestPause(activity) }
        } else if (paused != null) {
            titleView.setText(R.string.status_shade_memory_scanner_paused)
            percentView.text = activity.getString(R.string.compaction_dialog_percent, paused.percent)
            bar.isIndeterminate = false
            bar.setProgressCompat(paused.percent, false)
            chatView.text = activity.getString(R.string.chat_activity_memory_scan_paused)
            val model = paused.model.ifBlank { fallbackModel }
            if (model.isNotBlank()) {
                modelView.visibility = View.VISIBLE
                modelView.text = activity.getString(R.string.status_shade_memory_scanner_model, model)
            } else {
                modelView.visibility = View.GONE
            }
            cancelBtn.visibility = View.VISIBLE
            cancelBtn.setOnClickListener { MemoryAnalysisForegroundService.requestCancel(activity) }
            toggleBtn.visibility = View.VISIBLE
            toggleBtn.setText(R.string.memory_scan_resume)
            toggleBtn.setOnClickListener { MemoryAnalysisForegroundService.requestResume(activity, paused.runId) }
        }
    }

    private fun ensureAttached(activity: Activity): LinearLayout? {
        if (attachedActivity?.get() === activity && shadeRoot?.isAttachedToWindow == true) {
            return shadeRoot
        }
        detachFromCurrent()
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return null
        val root = LayoutInflater.from(activity)
            .inflate(R.layout.view_background_status_shade, content, false) as LinearLayout
        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP
        )
        content.addView(root, params)
        attachedActivity = WeakReference(activity)
        shadeRoot = root

        val anchor = activity.findViewById<View>(R.id.action_bar) ?: content
        val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val currentActivity = attachedActivity?.get() ?: return@OnLayoutChangeListener
            val currentRoot = shadeRoot ?: return@OnLayoutChangeListener
            updateTopOffset(currentActivity, currentRoot)
        }
        anchor.addOnLayoutChangeListener(listener)
        observedAnchor = WeakReference(anchor)
        anchorLayoutListener = listener

        updateTopOffset(activity, root)
        return root
    }

    private fun updateTopOffset(activity: Activity, root: View) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val actionBar = activity.findViewById<View>(R.id.action_bar)
        val topOffset = if (actionBar != null && actionBar.visibility == View.VISIBLE && actionBar.height > 0) {
            val rect = Rect()
            actionBar.getDrawingRect(rect)
            try {
                content.offsetDescendantRectToMyCoords(actionBar, rect)
                rect.bottom
            } catch (_: IllegalArgumentException) {
                actionBar.bottom
            }
        } else {
            ViewCompat.getRootWindowInsets(content)
                ?.getInsets(WindowInsetsCompat.Type.statusBars())?.top ?: 0
        }
        val params = root.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (params.topMargin != topOffset) {
            params.topMargin = topOffset
            root.layoutParams = params
        }
    }

    private fun detachFromCurrent() {
        anchorLayoutListener?.let { listener ->
            observedAnchor?.get()?.removeOnLayoutChangeListener(listener)
        }
        anchorLayoutListener = null
        observedAnchor = null
        for (bound in summarizerViews.values) {
            bound.progressView.stop()
        }
        summarizerViews.clear()
        memoryView = null
        shadeRoot?.let { root ->
            (root.parent as? ViewGroup)?.removeView(root)
        }
        shadeRoot = null
        attachedActivity = null
    }
}
