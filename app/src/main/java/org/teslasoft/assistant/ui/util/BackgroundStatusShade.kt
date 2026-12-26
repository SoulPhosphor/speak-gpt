/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.ui.util

import android.app.Activity
import android.app.Application
import android.content.Context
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
 * App-wide collapsible status shade attached below the top header of the
 * foreground screen while Compaction, Summarizing, or the Memory Scanner is
 * active (or awaiting confirmation after finishing).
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
        var operationId: Long? = null
    )

    private val summarizerViews = LinkedHashMap<String, BoundSummarizer>()
    private var memoryView: View? = null

    private var memoryState: MemoryAnalysisState? = null
    private var memorySuspended: SuspendedMemoryScan? = null

    private val summarizerListener = SummarizerControllerRegistry.AppListener { _, _ ->
        main.post { refresh() }
    }

    fun register(app: Application) {
        if (registered) return
        registered = true
        app.registerActivityLifecycleCallbacks(this)
        SummarizerControllerRegistry.addAppListener(summarizerListener)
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
        val activeChatId = (activity as? ChatActivity)?.activeChatId()
        val summarizerOps = SummarizerControllerRegistry.allOperations().filter { (chatId, state) ->
            val kind = SummarizerController.kindOf(state)
            if (kind != OperationKind.COMPACTING && kind != OperationKind.SUMMARIZING) return@filter false
            when (state) {
                is OperationState.Running, is OperationState.Succeeded -> true
                is OperationState.Failed -> {
                    // On the chat screen itself, ChatActivity shows the full compaction error dialog.
                    !(kind == OperationKind.COMPACTING && chatId == activeChatId)
                }
                else -> false
            }
        }
        val runningMemory = memoryState as? MemoryAnalysisState.Running
        val pausedMemory = if (runningMemory == null) memorySuspended?.takeIf { it.paused } else null
        val hasMemory = runningMemory != null || pausedMemory != null

        if (summarizerOps.isEmpty() && !hasMemory) {
            detachFromCurrent()
            return
        }

        val container = ensureAttached(activity) ?: return
        val inflater = LayoutInflater.from(activity)

        // Remove stale summarizer sections.
        val activeKeys = summarizerOps.map { "chat:${it.first}" }.toSet()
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
            val key = "chat:$chatId"
            val bound = summarizerViews.getOrPut(key) {
                val itemView = inflater.inflate(R.layout.view_status_shade_summarizer_item, container, false)
                BoundSummarizer(itemView, SummarizerProgressView(itemView, chatId))
            }
            if (sectionCount > 0) addDivider(activity, container)
            ensureChildOrder(container, bound.view)
            bindSummarizerItem(activity, key, chatId, activeChatId, state, bound)
            sectionCount++
        }

        if (hasMemory) {
            val view = memoryView ?: inflater.inflate(R.layout.view_status_shade_memory_item, container, false).also {
                memoryView = it
            }
            if (sectionCount > 0) addDivider(activity, container)
            ensureChildOrder(container, view)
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

    private fun ensureChildOrder(container: LinearLayout, child: View) {
        if (child.parent === container) {
            container.removeView(child)
        }
        container.addView(child)
    }

    private fun bindSummarizerItem(
        activity: Activity,
        key: String,
        chatId: String,
        activeChatId: String?,
        state: OperationState,
        bound: BoundSummarizer
    ) {
        val view = bound.view
        val kind = SummarizerController.kindOf(state) ?: return
        val titleView = view.findViewById<TextView>(R.id.compaction_title)
        val percentView = view.findViewById<TextView>(R.id.compaction_percent)
        val statusView = view.findViewById<TextView>(R.id.compaction_status)
        val dotsView = view.findViewById<View>(R.id.compaction_dots)
        val chatNameView = view.findViewById<TextView>(R.id.status_shade_chat_name)
        val header = view.findViewById<View>(R.id.status_shade_header)
        val body = view.findViewById<View>(R.id.status_shade_body)
        val chevron = view.findViewById<ImageButton>(R.id.status_shade_chevron)
        val destructive = view.findViewById<MaterialButton>(R.id.status_shade_destructive)
        val primary = view.findViewById<MaterialButton>(R.id.status_shade_primary)

        titleView.setText(
            if (kind == OperationKind.COMPACTING) R.string.compaction_dialog_title
            else R.string.status_shade_summarizing_title
        )

        val chatName = when (state) {
            is OperationState.Running -> state.chatName
            is OperationState.Succeeded -> state.chatName
            is OperationState.Failed -> state.chatName
            else -> ""
        }
        if (chatId != activeChatId && chatName.isNotBlank()) {
            chatNameView.visibility = View.VISIBLE
            chatNameView.text = activity.getString(R.string.status_shade_chat_label, chatName)
        } else {
            chatNameView.visibility = View.GONE
        }

        val applyExpanded: (Boolean) -> Unit = { expanded ->
            body.visibility = if (expanded) View.VISIBLE else View.GONE
            chevron.rotation = if (expanded) CHEVRON_EXPANDED_DEGREES else CHEVRON_COLLAPSED_DEGREES
        }
        applyExpanded(isExpanded(activity, key))
        val toggleClick = View.OnClickListener {
            applyExpanded(toggleExpanded(activity, key))
        }
        header.setOnClickListener(toggleClick)
        chevron.setOnClickListener(toggleClick)

        when (state) {
            is OperationState.Running -> {
                if (bound.operationId != state.progress?.operationId) {
                    bound.operationId = state.progress?.operationId
                    statusView.setText(R.string.compaction_dialog_processing)
                    dotsView.visibility = View.VISIBLE
                }
                bound.progressView.running(state)
                destructive.visibility = View.VISIBLE
                destructive.setText(R.string.btn_cancel)
                destructive.setOnClickListener {
                    SummarizerControllerRegistry.cancel(chatId)
                }
                primary.visibility = View.GONE
            }
            is OperationState.Succeeded -> {
                val completeRes = if (kind == OperationKind.COMPACTING) {
                    R.string.compaction_dialog_complete
                } else {
                    R.string.status_shade_summarizing_complete
                }
                bound.progressView.complete(state, completeRes)
                if (kind == OperationKind.COMPACTING &&
                    SummarizerControllerRegistry.canDiscardFinishedCompaction(chatId)
                ) {
                    destructive.visibility = View.VISIBLE
                    destructive.setText(R.string.btn_cancel)
                    destructive.setOnClickListener {
                        SummarizerControllerRegistry.discardFinishedCompaction(chatId)
                    }
                    primary.visibility = View.VISIBLE
                    primary.setText(R.string.okay)
                    primary.setOnClickListener {
                        SummarizerControllerRegistry.keepFinishedCompaction(chatId)
                    }
                } else {
                    destructive.visibility = View.GONE
                    primary.visibility = View.VISIBLE
                    primary.setText(R.string.okay)
                    primary.setOnClickListener {
                        if (kind == OperationKind.COMPACTING) {
                            SummarizerControllerRegistry.keepFinishedCompaction(chatId)
                        } else {
                            SummarizerControllerRegistry.dismissFinishedProgress(chatId)
                        }
                    }
                }
            }
            is OperationState.Failed -> {
                bound.progressView.stop()
                percentView.text = ""
                statusView.setText(
                    if (kind == OperationKind.COMPACTING) R.string.status_shade_compaction_failed
                    else R.string.status_shade_summarizing_failed
                )
                dotsView.visibility = View.GONE
                view.findViewById<View>(R.id.progress_dialog_step_row).visibility = View.GONE
                view.findViewById<View>(R.id.progress_dialog_context).visibility = View.GONE
                destructive.visibility = View.GONE
                primary.visibility = View.VISIBLE
                primary.setText(R.string.okay)
                primary.setOnClickListener {
                    SummarizerControllerRegistry.dismissFailedProgress(chatId)
                }
            }
            else -> {}
        }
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
        val marginH = activity.resources.getDimensionPixelSize(R.dimen.status_shade_margin_horizontal)
        val params = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP
        ).apply {
            marginStart = marginH
            marginEnd = marginH
        }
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
