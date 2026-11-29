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

package org.teslasoft.assistant.testing

import java.io.File

/**
 * The chat screen's code as the source contracts check it.
 *
 * The chat screen (ChatActivity) shows a conversation whose turns, requests
 * and voice loop live in ChatSession. A contract about "the chat screen's
 * code" is a contract about both files, so they are read together. Their
 * one-line forwarders (a screen member that only calls the session, or a
 * session member that only calls the screen) are left out, so a search for
 * a member finds its real body; and whether a member is private or internal
 * is not what these contracts check, so member declarations read as private.
 */
object ChatScreenSource {

    fun of(activity: File): String {
        val session = File(activity.parentFile, "ChatSession.kt")
        val screenText = withoutForwarders(activity.readText().lines(), "this.session.")
        val sessionText = if (session.isFile) withoutForwarders(session.readText().lines(), "screen?.") else ""
        return normalizeVisibility(screenText + "\n" + sessionText)
    }

    private fun withoutForwarders(lines: List<String>, target: String): String {
        val out = ArrayList<String>(lines.size)
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val isMemberLine = line.startsWith("    ") && !line.startsWith("     ")
            val oneLineForwarder = isMemberLine && (line.trimStart().startsWith("/* screen */") ||
                (Regex("""^    (private|internal) (suspend )?fun .*\)(: [^=]+)? (\{ |= )""" + Regex.escape(target)).containsMatchIn(line)))
            val propertyForwarder = isMemberLine &&
                Regex("""^    (private|internal) va[lr] \w+(: .+)?$""").matches(line) &&
                i + 1 < lines.size && lines[i + 1].trimStart().startsWith("get() = $target")
            if (oneLineForwarder || propertyForwarder) {
                i++
                while (i < lines.size && (lines[i].trimStart().startsWith("get() = ") ||
                        lines[i].trimStart().startsWith("set(value) "))) i++
                continue
            }
            out.add(line)
            i++
        }
        return out.joinToString("\n")
    }

    private fun normalizeVisibility(text: String): String =
        text.replace(Regex("""(?m)^(    (?:@\w+(?:\([^)]*\))? )*)internal (?=(?:lateinit |suspend |const |data |enum |sealed )*(?:fun|val|var|class) )"""), "$1private ")
}

/** The file's text; the chat screen's code (see [ChatScreenSource]) for ChatActivity.kt. */
fun File.readChatSource(): String = if (name == "ChatActivity.kt") ChatScreenSource.of(this) else readText()
