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

package org.teslasoft.assistant.ui.fragments.dialogs

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickSettingsDismissalTest {
    @Test fun companionOnlyTargetsTheOriginalChatAndMixedEditsStillReloadOnce() {
        val events = mutableListOf<String>()
        val listener = object : QuickSettingsBottomSheetDialogFragment.OnUpdateListener {
            override fun onForceUpdate() { events.add("reload") }
            override fun onCompanionPicked(sourceChatId: String) { events.add(sourceChatId) }
            override fun onUpdate() { events.add("update") }
        }

        dispatchQuickSettingsDismissal(listener, "idle", false, false)
        dispatchQuickSettingsDismissal(listener, "chat-id", false, true)
        dispatchQuickSettingsDismissal(listener, "mixed", true, true)
        dispatchQuickSettingsDismissal(listener, "other", true, false)
        assertEquals(listOf("chat-id", "reload", "reload"), events)
    }
}
