package org.teslasoft.assistant.conversation.parallel

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.teslasoft.assistant.conversation.responsegroups.ResponseGroup
import org.teslasoft.assistant.conversation.responsegroups.ResponseGroupTarget
import org.teslasoft.assistant.preferences.ChatHistoryWriteOrder
import org.teslasoft.assistant.preferences.ChatPreferences
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The chat screen showing a chat's Parallel Responses. While one is linked,
 * the chat's requests write through it (its rows and its save); otherwise
 * they write to the stored chat.
 */
internal interface ParallelScreenLink {
    val persistence: ParallelGroupPersistence
    val conversationOwner: org.teslasoft.assistant.conversation.voice.SessionOwner?
    suspend fun confirmImage(request: ParallelRequest, prompt: String): Boolean
    /** A closed screen still owns the groups of its deleted messages. */
    fun keepsAfterClose(target: ResponseGroupTarget): Boolean
    fun keepsAnyAfterClose(): Boolean
    /** Puts the latest saved groups into the screen's rows; returns the rows changed. Main thread. */
    fun install(groups: Collection<ResponseGroup>): List<Int>
    fun imageApprovalsChanged(target: ResponseGroupTarget) {}
}

/**
 * Each chat's Parallel Responses requests, owned apart from any chat screen,
 * so leaving the chat neither stops them nor loses what they receive. A
 * reopened chat screen links itself and receives every later write; what was
 * written meanwhile is put into its rows when it links. Deleting the chat or
 * replacing the whole chat set stops the chat's requests and nothing more is
 * written. Every state change is made under [ChatPreferences.CHAT_LIST_LOCK],
 * the lock every chat history write already takes.
 */
internal object ParallelReplyRuns {
    private val lock get() = ChatPreferences.CHAT_LIST_LOCK
    // Membership changes still use the storage lock. Rendering only reads
    // this small registry and must never wait for backup or encrypted I/O.
    private val entries = CopyOnWriteArrayList<Entry>()

    internal class Entry(context: Context, val chat: ParallelChatScope) {
        /** Request lifetime: independent of every screen. */
        val owner = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val imageApprovals = ParallelImageApprovals { target ->
            owner.launch {
                synchronized(lock) { if (!retired) screen?.imageApprovalsChanged(target) }
            }
        }
        private val stored = StoredParallelGroups(context.applicationContext, chat) {}
        internal var screen: ParallelScreenLink? = null
        /** A chat screen shows these requests now. */
        internal var screenOpen = false
        internal val closedScreens = ArrayList<ParallelScreenLink>()
        @Volatile internal var retired = false
        /** Each group's latest saved state, by assistant message ID. */
        internal val lastKnown = HashMap<String, ResponseGroup>()
        /** Groups last written with no screen linked: a screen linking later may hold an older copy. */
        internal val writtenWithoutScreen = HashMap<String, ResponseGroup>()
        lateinit var coordinator: ParallelRequestCoordinator
            internal set

        private fun linkFor(target: ResponseGroupTarget): ParallelScreenLink? =
            closedScreens.firstOrNull { it.keepsAfterClose(target) } ?: screen

        private sealed class Outcome {
            class Done(val group: ResponseGroup) : Outcome()
            object LinkChanged : Outcome()
        }

        /** A retired chat keeps nothing: the change is accepted and not written. */
        private fun discard(target: ResponseGroupTarget, transform: (ResponseGroup?) -> ResponseGroup): ResponseGroup =
            transform(lastKnown[target.assistantMessageId]
                ?: throw ParallelPersistenceException("chat_retired"))

        val persistence: ParallelGroupPersistence = object : ParallelGroupPersistence {
            override fun read(target: ResponseGroupTarget): ResponseGroup {
                val link = synchronized(lock) {
                    if (retired) return lastKnown[target.assistantMessageId]
                        ?: throw ParallelPersistenceException("chat_retired")
                    linkFor(target) ?: return stored.read(target)
                }
                return link.persistence.read(target)
            }

            override fun update(target: ResponseGroupTarget, transform: (ResponseGroup?) -> ResponseGroup): ResponseGroup {
                while (true) {
                    val link = synchronized(lock) {
                        if (retired) return discard(target, transform)
                        linkFor(target) ?: return stored.update(target, transform).also {
                            lastKnown[target.assistantMessageId] = it
                            writtenWithoutScreen[target.assistantMessageId] = it
                        }
                    }
                    // A screen's rows change only on the main thread. The link
                    // is checked again there, under the same lock, so a screen
                    // linking or closing meanwhile never misses this write.
                    val outcome = runBlocking(Dispatchers.Main.immediate) {
                        synchronized(lock) {
                            if (retired) Outcome.Done(discard(target, transform))
                            else if (linkFor(target) !== link) Outcome.LinkChanged
                            else Outcome.Done(link.persistence.update(target, transform).also {
                                // The screen's rows hold it, with any change made there.
                                lastKnown[target.assistantMessageId] = it
                                writtenWithoutScreen.remove(target.assistantMessageId)
                            })
                        }
                    }
                    if (outcome is Outcome.Done) return outcome.group
                }
            }

            override suspend fun awaitSaved(target: ResponseGroupTarget) {
                val link = synchronized(lock) { if (retired) null else linkFor(target) }
                if (link != null) link.persistence.awaitSaved(target)
                else ChatHistoryWriteOrder.shared.awaitSaved(chat.target(target).chatId)
            }
        }

        val running: Boolean get() = coordinator.runningTargets().isNotEmpty()
        /** What a request received that no save has kept yet: its only copy is here. */
        val unsaved: Boolean get() = coordinator.unsavedRequestIds().isNotEmpty()
        internal var retryingSaves = false
    }

    /** [chatId]'s requests, made with [create] when there are none. Main thread. */
    fun obtain(
        context: Context,
        chatId: String,
        create: (Entry) -> ParallelRequestCoordinator
    ): Entry = synchronized(lock) {
        find(chatId) ?: Entry(context, ParallelChatScope(chatId)).also { entry ->
            entry.coordinator = create(entry)
            entry.coordinator.onIdle = { idle(entry) }
            entries.add(entry)
        }
    }

    /** [chatId]'s requests, or null when it has none. */
    fun find(chatId: String): Entry? =
        entries.firstOrNull { !it.retired && it.chat.currentId == chatId }

    /**
     * Links [screen] to [chatId]'s requests, after it read the chat. Main
     * thread. Returns null when [readIsCurrent] says the read is out of date
     * (the screen reads the chat again); otherwise the assistant message IDs
     * whose requests are still running or hold a reply not yet saved.
     */
    fun link(chatId: String, screen: ParallelScreenLink, readIsCurrent: () -> Boolean): Set<String>? =
        synchronized(lock) {
            if (!readIsCurrent()) return null
            val entry = find(chatId) ?: return emptySet()
            screen.install(entry.writtenWithoutScreen.values)
            entry.writtenWithoutScreen.clear()
            entry.screen = screen
            entry.screenOpen = true
            // A finished reply whose save has not landed yet is still owned
            // here: its save goes on through this screen, so it is not reconciled.
            (entry.coordinator.runningTargets() + entry.coordinator.unsavedTargets())
                .mapTo(HashSet()) { it.assistantMessageId }
        }

    /** The screen [screen] sent from: it holds the rows already. Main thread. */
    fun linkSending(entry: Entry, screen: ParallelScreenLink): List<Int> = synchronized(lock) {
        val changed = if (entry.screen !== screen) screen.install(entry.writtenWithoutScreen.values) else emptyList()
        entry.writtenWithoutScreen.clear()
        entry.screen = screen
        entry.screenOpen = true
        changed
    }

    /**
     * [screen] closed. With [keepsWriting], the chat's hands-free conversation
     * still holds its rows, so the requests go on writing through it until a
     * reopened screen links itself. Main thread.
     */
    fun unlink(chatId: String, screen: ParallelScreenLink, keepsWriting: Boolean) {
        val mine = synchronized(lock) {
            entries.filter { it.screen === screen || it.chat.currentId == chatId }.onEach { entry ->
                if (entry.screen === screen) {
                    entry.screenOpen = false
                    if (!keepsWriting) entry.screen = null
                }
                // Its deleted messages' groups still settle through it.
                if (entry.screen !== screen && screen.keepsAnyAfterClose() &&
                    entry.closedScreens.none { it === screen }) entry.closedScreens.add(screen)
            }
        }
        mine.forEach(::idle)
    }

    internal fun idle(entry: Entry) {
        var retry = false
        val removed = synchronized(lock) {
            if (entry.screenOpen || entry.running || entry !in entries) false
            else if (entry.unsaved) {
                // With no screen to offer Retry, the save is retried until it
                // lands, as a regular reply's is; the requests stay reachable.
                if (!entry.retryingSaves) { entry.retryingSaves = true; retry = true }
                false
            } else {
                entries.remove(entry)
                // A chat screen that read the chat while these requests wrote
                // to it reads it again.
                org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.noteStoredChange(entry.chat.currentId)
                true
            }
        }
        if (removed) entry.owner.cancel()
        if (retry) entry.owner.launch {
            var waitMs = 250L
            try {
                while (synchronized(lock) { entry in entries && !entry.retired } && entry.unsaved) {
                    delay(waitMs)
                    // Saves only what was received; never sends anything again.
                    entry.coordinator.flush()
                    waitMs = (waitMs * 2).coerceAtMost(30_000L)
                }
            } finally {
                synchronized(lock) { entry.retryingSaves = false }
            }
            idle(entry)
        }
    }

    /** The chats were deleted: their requests stop and write nothing more. */
    fun markChatsDeleted(chatIds: Set<String>) = retire { it.chat.currentId in chatIds }

    /** The whole chat set was replaced (a restore): every request stops and writes nothing more. */
    fun discardAll() = retire { true }

    private fun retire(which: (Entry) -> Boolean) {
        val stopped = synchronized(lock) {
            entries.filter(which).onEach { it.retired = true }.also { entries.removeAll(it.toSet()) }
        }
        stopped.forEach { it.coordinator.signalCancelAll() }
    }
}
