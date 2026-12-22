package org.teslasoft.assistant.ui.activities.memory

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel

/** One write survives configuration changes. Only a started editor handles its result. */
class RuleEditorSave : ViewModel() {
    data class Completion(val id: String? = null, val error: String? = null)

    private val result = MutableLiveData<Completion?>()
    val completion: LiveData<Completion?> = result
    var pending = false
        private set

    fun submit(write: () -> String) {
        if (pending) return
        pending = true
        Thread {
            val outcome = try {
                Completion(id = write())
            } catch (error: Exception) {
                Completion(error = error.message ?: error.javaClass.simpleName)
            }
            result.postValue(outcome)
        }.start()
    }

    fun allowRetry() {
        pending = false
        result.value = null
    }
}
