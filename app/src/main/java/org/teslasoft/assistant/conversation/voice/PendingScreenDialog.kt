package org.teslasoft.assistant.conversation.voice

/** Existing dialogs wait for their owning screen. Waiting never answers or cancels a turn. */
internal class PendingScreenDialog<T> {
    private class Entry<T>(val keepsSession: Boolean, val show: (T, () -> Unit) -> Unit)
    private val actions = ArrayDeque<Entry<T>>()
    private var displayedOn: T? = null
    val waiting: Boolean get() = actions.isNotEmpty()
    val keepsSession: Boolean get() = actions.any { it.keepsSession }
    fun hold(keepsSession: Boolean = false, show: (T, () -> Unit) -> Unit) { actions.addLast(Entry(keepsSession, show)) }
    fun show(host: T) {
        val current = actions.firstOrNull() ?: return
        if (displayedOn === host) return
        displayedOn = host
        current.show(host) {
            if (actions.firstOrNull() === current && displayedOn === host) {
                actions.removeFirst()
                displayedOn = null
                if (waiting) show(host)
            }
        }
    }
    fun detached(host: T) { if (displayedOn === host) displayedOn = null }
    fun clear() { actions.clear(); displayedOn = null }
}
