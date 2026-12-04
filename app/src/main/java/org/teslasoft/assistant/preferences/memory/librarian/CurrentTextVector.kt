/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.preferences.memory.librarian

/**
 * Makes a saved memory's vector from its current text and writes it only
 * while the memory still has that text. A memory edited during the read is
 * read again with its newer text, so a slower earlier read never replaces a
 * newer edit's vector and the memory is not left without one. Pure Kotlin.
 */
internal object CurrentTextVector {
    enum class Write { WRITTEN, CHANGED, GONE }

    /**
     * [currentText]: the memory's text now, or null when it is not active.
     * [writeIfCurrent]: writes the vector in one transaction that checks the
     * memory is active with the given text. Returns true when written; false
     * when the memory is not active or changed [maxReads] times. A failed read throws.
     */
    fun write(
        maxReads: Int,
        currentText: () -> String?,
        read: (String) -> FloatArray,
        writeIfCurrent: (String, FloatArray) -> Write
    ): Boolean {
        repeat(maxReads) {
            val text = currentText() ?: return false
            when (writeIfCurrent(text, read(text))) {
                Write.WRITTEN -> return true
                Write.GONE -> return false
                Write.CHANGED -> Unit
            }
        }
        return false
    }
}
