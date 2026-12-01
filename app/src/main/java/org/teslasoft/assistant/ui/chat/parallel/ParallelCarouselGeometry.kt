package org.teslasoft.assistant.ui.chat.parallel

internal object ParallelCarouselGeometry {
    /** The carousel clears both the identity and the portrait without moving either. */
    fun clearance(anchorBottom: Int, nameBottom: Int, portraitBottom: Int, gap: Int): Int =
        (maxOf(nameBottom, portraitBottom) + gap - anchorBottom).coerceAtLeast(0)
}
