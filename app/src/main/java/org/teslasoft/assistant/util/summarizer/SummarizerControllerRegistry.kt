/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.util.summarizer

import android.content.Context

/** Process-wide ownership for conversation summarizer controllers. A chat
 * screen may attach and detach, but leaving that screen never owns or cancels
 * the underlying network work. */
object SummarizerControllerRegistry {
    fun interface AppListener {
        fun onOperationChanged(chatId: String, state: SummarizerController.OperationState)
    }
    private data class Record(
        var chatId: String,
        val controller: SummarizerController,
        var listener: SummarizerController.Listener? = null
    )

    private val records = LinkedHashMap<String, Record>()
    private val appListeners = LinkedHashSet<AppListener>()

    @Synchronized
    fun controller(context: Context, chatId: String): SummarizerController {
        records[chatId]?.let { return it.controller }
        lateinit var record: Record
        val controller = SummarizerController(context.applicationContext) { record.chatId }
        record = Record(chatId, controller)
        controller.listener = forwardingListener(record)
        records[chatId] = record
        return controller
    }

    @Synchronized
    fun attach(chatId: String, listener: SummarizerController.Listener) {
        records[chatId]?.let { record ->
            record.listener = listener
            listener.onSummarizerOperationChanged(record.controller.currentOperationState())
        }
    }

    @Synchronized
    fun detach(chatId: String, listener: SummarizerController.Listener) {
        records[chatId]?.let { if (it.listener === listener) it.listener = null }
    }

    /** Number of chat screens currently attached, for the diagnostic logs. */
    @Synchronized
    fun attachedScreenCount(): Int = records.values.count { it.listener != null }

    @Synchronized
    fun addAppListener(listener: AppListener) { appListeners.add(listener) }

    @Synchronized
    fun removeAppListener(listener: AppListener) { appListeners.remove(listener) }

    /** The chat's current operation, without creating a controller. */
    @Synchronized
    internal fun reviewWorkKind(chatId: String): SummarizerController.OperationKind? =
        records[chatId]?.controller?.reviewWorkKind()

    @Synchronized
    fun operationState(chatId: String): SummarizerController.OperationState =
        records[chatId]?.controller?.currentOperationState() ?: SummarizerController.OperationState.Idle

    @Synchronized
    fun cancel(chatId: String) {
        records[chatId]?.controller?.cancel()
    }

    @Synchronized
    fun keepFinishedCompaction(chatId: String) {
        records[chatId]?.controller?.keepFinishedCompaction()
    }

    @Synchronized
    fun canDiscardFinishedCompaction(chatId: String): Boolean =
        records[chatId]?.controller?.canDiscardFinishedCompaction() == true

    @Synchronized
    fun discardFinishedCompaction(chatId: String): Boolean =
        records[chatId]?.controller?.discardFinishedCompaction() == true

    @Synchronized
    fun dismissFinishedProgress(chatId: String) {
        records[chatId]?.controller?.dismissFinishedProgress()
    }

    @Synchronized
    fun dismissFailedProgress(chatId: String) {
        records[chatId]?.controller?.dismissFailedProgress()
    }

    @Synchronized
    fun rename(oldChatId: String, newChatId: String) {
        if (oldChatId == newChatId) return
        records.remove(oldChatId)?.let {
            it.chatId = newChatId
            records[newChatId] = it
        }
    }

    @Synchronized
    fun activeOperations(): List<SummarizerController.OperationState.Running> =
        records.values.mapNotNull {
            it.controller.currentOperationState() as? SummarizerController.OperationState.Running
        }

    /** Every chat with a non-Idle operation, preserving insertion order. */
    @Synchronized
    fun allOperations(): List<Pair<String, SummarizerController.OperationState>> =
        records.values.mapNotNull { record ->
            val state = record.controller.currentOperationState()
            if (state == SummarizerController.OperationState.Idle) null else record.chatId to state
        }

    private fun forwardingListener(record: Record) = object : SummarizerController.Listener {
        override fun onSummarizerStateChanged() {
            synchronized(this@SummarizerControllerRegistry) {
                record.listener?.onSummarizerStateChanged()
            }
        }

        override fun onSummarizerErrorEpisode() {
            synchronized(this@SummarizerControllerRegistry) {
                record.listener?.onSummarizerErrorEpisode()
            }
        }

        override fun onSummarizerOperationChanged(state: SummarizerController.OperationState) {
            synchronized(this@SummarizerControllerRegistry) {
                record.listener?.onSummarizerOperationChanged(state)
                appListeners.toList().forEach { it.onOperationChanged(record.chatId, state) }
            }
        }
    }
}
