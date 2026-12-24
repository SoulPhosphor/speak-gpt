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

/**
 * Builds the Whisper initial prompt from the user's vocabulary prompt and the
 * "Punctuation guidance" toggle.
 *
 * Whisper conditions its output style on the decoder's initial prompt. With an
 * empty prompt (or a bare comma-separated list like "Phosphor, lorebook,
 * Silero"), Whisper frequently omits periods across long conversational
 * paragraphs. Appending a short, naturally punctuated English sample guides
 * Whisper to emit proper sentences and capitalization while keeping any
 * user-supplied names/terms intact and without hallucinating on silence.
 */
internal object WhisperPromptPolicy {

    /**
     * Short, naturally punctuated English style primer verified on local
     * Whisper models to restore periods on run-on speech while staying silent
     * (`[BLANK_AUDIO]`) on silence and room noise.
     */
    const val PUNCTUATION_STYLE_PROMPT = "Hello, how are you? I'm doing well. Let's get started."

    private val horizontalWhitespace = Regex("[ \\t]+")
    private val trailingSeparators = charArrayOf(',', ';', ':', '-')
    private val closingWrappers = charArrayOf('"', '\'', '”', '’', ')', ']')
    private val sentenceEnders = charArrayOf('.', '?', '!', '…')
    private val lineContinuers = charArrayOf('.', '?', '!', '…', ',', ';', ':')

    /**
     * Returns the exact prompt text to hand to Whisper's `initial_prompt`.
     *
     * When [punctuationGuidance] is false or [language] is non-English, returns
     * [userPrompt] trimmed and untouched so turning the setting off restores
     * baseline Whisper behavior.
     */
    fun effectiveInitialPrompt(
        userPrompt: String,
        punctuationGuidance: Boolean,
        language: String = "en"
    ): String {
        val trimmed = userPrompt.trim()
        if (!punctuationGuidance || !isEnglish(language)) return trimmed
        if (trimmed.isEmpty()) return PUNCTUATION_STYLE_PROMPT

        val formattedUser = formatUserPromptForStyle(trimmed)
        if (formattedUser.isEmpty()) return PUNCTUATION_STYLE_PROMPT
        if (formattedUser.endsWith(PUNCTUATION_STYLE_PROMPT)) return formattedUser
        return "$formattedUser $PUNCTUATION_STYLE_PROMPT"
    }

    private fun isEnglish(language: String): Boolean {
        val code = language.trim()
        return code.isEmpty() ||
            code.equals("en", ignoreCase = true) ||
            code.startsWith("en-", ignoreCase = true) ||
            code.startsWith("en_", ignoreCase = true)
    }

    private fun formatUserPromptForStyle(trimmed: String): String {
        val lines = trimmed.split('\n', '\r')
            .map { horizontalWhitespace.replace(it.trim(), " ") }
            .filter { it.isNotEmpty() }
        if (lines.isEmpty()) return ""

        val joined = StringBuilder()
        for ((index, line) in lines.withIndex()) {
            if (index > 0) {
                val prev = lines[index - 1]
                joined.append(if (prev.last() in lineContinuers) " " else ", ")
            }
            joined.append(line)
        }

        // Drop dangling list separators at the end (e.g. "Phosphor, Silero,")
        // so we can terminate the vocabulary phrase cleanly with a period.
        val cleaned = joined.toString().trimEnd { it.isWhitespace() || it in trailingSeparators }
        if (cleaned.isEmpty()) return ""

        return if (endsWithSentencePunctuation(cleaned)) cleaned else "$cleaned."
    }

    private fun endsWithSentencePunctuation(text: String): Boolean {
        var idx = text.length - 1
        while (idx >= 0 && text[idx] in closingWrappers) idx--
        return idx >= 0 && text[idx] in sentenceEnders
    }
}
