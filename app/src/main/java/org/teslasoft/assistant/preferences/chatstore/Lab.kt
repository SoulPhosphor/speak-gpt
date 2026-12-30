package org.teslasoft.assistant.preferences.chatstore

import android.os.Debug
import android.os.SystemClock

// Disposable debug APK only. No activity can enable these controls.
internal object Lab {
    @Volatile var file: String? = null
    @Volatile var plain = false
    @Volatile var active = false
    val marks = java.util.concurrent.ConcurrentLinkedQueue<String>()
    var base = 0L
    fun mark(name: String) {
        if (active) marks.add("$name:${(SystemClock.elapsedRealtimeNanos()-base)/1000}:${Debug.threadCpuTimeNanos()/1000}")
    }
}
