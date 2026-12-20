package org.teslasoft.assistant.ui.drawer

/** Keeps list/layout updates off the drawer's opening and closing frames.
 * All calls are made on the UI thread. */
internal class DrawerUpdateDispatcher {
    private var moving = false
    private val pending = ArrayDeque<() -> Unit>()

    // ListAdapter may discard a commit callback when a later diff wins.
    // Reveal belongs to the next displayed list, whichever submission wins.
    private val awaitingRows = ArrayDeque<() -> Unit>()

    fun afterRowsShown(action: () -> Unit) {
        awaitingRows.addLast(action)
    }

    fun rowsShown() {
        val ready = awaitingRows.toList()
        awaitingRows.clear()
        ready.forEach { it() }
    }

    fun dispatch(update: () -> Unit) {
        if (moving) pending.addLast(update) else update()
    }

    fun setMoving(value: Boolean) {
        moving = value
        while (!moving && pending.isNotEmpty()) pending.removeFirst().invoke()
    }
}
