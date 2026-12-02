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
 * The Transcription Failed pop-up for a push-to-talk recording that
 * on-device Whisper could not transcribe. It stays until the user closes it.
 * Standard dialog theme with the shared single-action layout.
 */
object LocalWhisperFailedDialog {

    fun show(activity: Activity, failure: LocalWhisperFailure) {
        if (activity.isFinishing || activity.isDestroyed) return
        val actions = LayoutInflater.from(activity).inflate(R.layout.dialog_single_action, null)
        val dialog = MaterialAlertDialogBuilder(activity, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.local_whisper_transcription_failed_title)
            .setMessage(LocalWhisperFailureReport.messageRes(failure.kind))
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
