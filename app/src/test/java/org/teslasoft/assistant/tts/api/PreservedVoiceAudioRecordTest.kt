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

package org.teslasoft.assistant.tts.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PreservedVoiceAudioRecordTest {

    private val owner = PreservedVoiceAudio.Owner("chat", "message")
    private val record = PreservedVoiceAudio.Record(owner, PreservedVoiceAudio.fingerprint("Hello there."), "speech", "mp3", 1500)

    @Test fun preservedAudioIsReusedOnlyForTheSameReplyTextAndVoiceSettings() {
        assertTrue(record.matches(owner, "Hello there.", "speech"))
        assertFalse(record.matches(owner, "Hello there!", "speech"))
        assertFalse(record.matches(owner, "Hello there.", "another voice"))
        assertFalse(record.matches(PreservedVoiceAudio.Owner("chat", "other"), "Hello there.", "speech"))
        assertFalse(record.matches(PreservedVoiceAudio.Owner("other", "message"), "Hello there.", "speech"))
    }

    @Test fun theRecordSurvivesBeingWrittenAndAnUnreadableOneIsIgnored() {
        assertEquals(record, PreservedVoiceAudio.Record.decode(record.encode()))
        assertNull(PreservedVoiceAudio.Record.decode("{}"))
        assertNull(PreservedVoiceAudio.Record.decode(""))
    }
}
