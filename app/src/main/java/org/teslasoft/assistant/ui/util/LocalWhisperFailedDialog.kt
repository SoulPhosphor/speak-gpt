/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.ui.util

import android.app.Activity
import android.view.LayoutInflater
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.teslasoft.assistant.R
import org.teslasoft.assistant.stt.LocalWhisperFailure
import org.teslasoft.assistant.ui.chat.LocalWhisperFailureReport

/**
 * Keep the recovery choice open until the owner retries or discards.
 * Without retained audio only the original acknowledgment is available.
 */
object LocalWhisperFailedDialog {

    internal fun showRetry(
        activity: Activity,
        failure: LocalWhisperFailure,
        choose: (retry: Boolean) -> Boolean
    ): androidx.appcompat.app.AlertDialog {
        val actions = LayoutInflater.from(activity).inflate(R.layout.dialog_whisper_retry_actions, null)
        val dialog = MaterialAlertDialogBuilder(activity, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.local_whisper_transcription_failed_title)
            .setMessage(LocalWhisperFailureReport.retryMessageRes(failure))
            .setView(actions)
            .setCancelable(false)
            .create()
        fun select(retry: Boolean) {
            if (dialog.isShowing && choose(retry)) dialog.dismiss()
        }
        actions.findViewById<MaterialButton>(R.id.btn_whisper_discard).setOnClickListener { select(false) }
        actions.findViewById<MaterialButton>(R.id.btn_whisper_retry).setOnClickListener { select(true) }
        dialog.show()
        return dialog
    }

    fun show(activity: Activity, failure: LocalWhisperFailure) {
        if (activity.isFinishing || activity.isDestroyed) return
        val actions = LayoutInflater.from(activity).inflate(R.layout.dialog_single_action, null)
        val dialog = MaterialAlertDialogBuilder(activity, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.local_whisper_transcription_failed_title)
            .setMessage(LocalWhisperFailureReport.messageRes(failure))
            .setView(actions)
            .setCancelable(false)
            .create()
        actions.findViewById<MaterialButton>(R.id.btn_dialog_action).apply {
            setText(R.string.okay)
            setOnClickListener { dialog.dismiss() }
        }
        dialog.show()
    }
}
