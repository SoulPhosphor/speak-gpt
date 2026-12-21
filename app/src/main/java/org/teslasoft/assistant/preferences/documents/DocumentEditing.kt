package org.teslasoft.assistant.preferences.documents

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** In-process coordination only. The database revision and access checks remain
 * authoritative. Neither a screen nor any document content lives here. */
internal object DocumentEditing {
    data class Key(val chat: String, val id: String)
    private val readers = mutableMapOf<Key, Any>()
    private val drafts = mutableMapOf<Key, MutableSet<Any>>()
    private val _busy = MutableStateFlow(emptySet<Key>())
    val busy = _busy.asStateFlow()

    @Synchronized fun acquire(key: Key, turn: Any): Boolean {
        if (readers[key]?.let { it !== turn } == true) return false
        readers[key] = turn
        _busy.value = readers.keys.toSet()
        return true
    }

    @Synchronized fun canWrite(key: Key, turn: Any): Boolean =
        readers[key] === turn && drafts[key].isNullOrEmpty()

    @Synchronized fun draft(key: Key, editor: Any, dirty: Boolean) {
        if (dirty) drafts.getOrPut(key) { mutableSetOf() }.add(editor)
        else drafts[key]?.let {
            it.remove(editor)
            if (it.isEmpty()) drafts.remove(key)
        }
    }

    @Synchronized fun release(turn: Any) {
        readers.entries.removeAll { it.value === turn }
        _busy.value = readers.keys.toSet()
    }
}
