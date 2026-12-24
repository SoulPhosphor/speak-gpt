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

package org.teslasoft.assistant.stt

import org.junit.Assert.assertEquals
import org.junit.Test

class WhisperPromptPolicyTest {

    @Test fun emptyPromptUsesBuiltInStyleWhenGuidanceIsOn() {
        val effective = WhisperPromptPolicy.effectiveInitialPrompt("", punctuationGuidance = true)
        assertEquals(WhisperPromptPolicy.PUNCTUATION_STYLE_PROMPT, effective)
    }

    @Test fun bareCommaListGetsTerminatedBeforeStylePrompt() {
        val effective = WhisperPromptPolicy.effectiveInitialPrompt(
            "Phosphor, lorebook, Silero",
            punctuationGuidance = true
        )
        assertEquals(
            "Phosphor, lorebook, Silero. ${WhisperPromptPolicy.PUNCTUATION_STYLE_PROMPT}",
            effective
        )
    }

    @Test fun trailingSeparatorsAreCleanedUpBeforePeriod() {
        val effective = WhisperPromptPolicy.effectiveInitialPrompt(
            "  Phosphor, lorebook, Silero,  ",
            punctuationGuidance = true
        )
        assertEquals(
            "Phosphor, lorebook, Silero. ${WhisperPromptPolicy.PUNCTUATION_STYLE_PROMPT}",
            effective
        )
    }

    @Test fun multilineListAndSentencesFormatCleanly() {
        val wordList = WhisperPromptPolicy.effectiveInitialPrompt(
            "Phosphor\nlorebook\n\nSilero",
            punctuationGuidance = true
        )
        assertEquals(
            "Phosphor, lorebook, Silero. ${WhisperPromptPolicy.PUNCTUATION_STYLE_PROMPT}",
            wordList
        )

        val sentences = WhisperPromptPolicy.effectiveInitialPrompt(
            "Use Phosphor.\nWhat about Silero?",
            punctuationGuidance = true
        )
        assertEquals(
            "Use Phosphor. What about Silero? ${WhisperPromptPolicy.PUNCTUATION_STYLE_PROMPT}",
            sentences
        )
    }

    @Test fun existingSentenceEndingAndQuotesAreNotDoublePunctuated() {
        val question = WhisperPromptPolicy.effectiveInitialPrompt(
            "Did you test Silero?",
            punctuationGuidance = true
        )
        assertEquals(
            "Did you test Silero? ${WhisperPromptPolicy.PUNCTUATION_STYLE_PROMPT}",
            question
        )

        val quoted = WhisperPromptPolicy.effectiveInitialPrompt(
            "\"Phosphor.\"",
            punctuationGuidance = true
        )
        assertEquals(
            "\"Phosphor.\" ${WhisperPromptPolicy.PUNCTUATION_STYLE_PROMPT}",
            quoted
        )
    }

    @Test fun punctuationOnlyUserInputFallsBackToBuiltInStyle() {
        val effective = WhisperPromptPolicy.effectiveInitialPrompt(",,, ; ", punctuationGuidance = true)
        assertEquals(WhisperPromptPolicy.PUNCTUATION_STYLE_PROMPT, effective)
    }

    @Test fun guidanceOffReturnsTrimmedUserPrompt() {
        assertEquals("", WhisperPromptPolicy.effectiveInitialPrompt("   ", punctuationGuidance = false))
        val raw = WhisperPromptPolicy.effectiveInitialPrompt(
            "  Phosphor, lorebook, Silero  ",
            punctuationGuidance = false
        )
        assertEquals("Phosphor, lorebook, Silero", raw)
    }

    @Test fun nonEnglishLanguageDoesNotInjectEnglishStylePrompt() {
        assertEquals(
            "",
            WhisperPromptPolicy.effectiveInitialPrompt("", punctuationGuidance = true, language = "es")
        )
        assertEquals(
            "hola, mundo",
            WhisperPromptPolicy.effectiveInitialPrompt("hola, mundo", punctuationGuidance = true, language = "es")
        )
        assertEquals(
            WhisperPromptPolicy.PUNCTUATION_STYLE_PROMPT,
            WhisperPromptPolicy.effectiveInitialPrompt("", punctuationGuidance = true, language = "en-US")
        )
    }
}
