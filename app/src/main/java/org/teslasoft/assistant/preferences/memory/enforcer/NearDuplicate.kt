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

package org.teslasoft.assistant.preferences.memory.enforcer

/**
 * Search scores measure relatedness, never agreement. Index only the lore bodies
 * actually sent by ChatSession. No extra inference or index reads on this path.
 */
internal class NearDuplicate(notes: List<LoreNote>) {
    private val byFact = buildMap<String, LoreNote> {
        for (note in notes) {
            val key = fact(note.content)
            if (key.isNotEmpty() && key !in this) put(key, note)
            // A pronoun in lore adds information. Never erase one in memory.
            relative.matchEntire(key)?.let {
                val shorter = it.groupValues[1] + " who " + it.groupValues[2]
                if (shorter !in this) put(shorter, note)
            }
        }
    }

    fun duplicateOf(memory: AssembledMemory): LoreNote? {
        // Lore has no matching target IDs, speaker attribution or handling metadata.
        if (byFact.isEmpty() || memory.scope !in plainScopes || memory.isProtected ||
            memory.isInstruction || memory.isInsideJoke || memory.vibe.isNotBlank()
        ) return null
        return byFact[fact(memory.content)]
    }

    companion object {
        private val plainScopes = setOf("global", "real_life")
        private val spaces = Regex("[ \\t]+")
        private val relative = Regex("""([A-Z][a-z]+ is the user's [a-z]+ [a-z]+) and (?:she|he|it) ((?:hates|loves|likes) the [a-z]+)""")
        private val named = Regex("""(the user's (?:sister|brother|mother|father)) (?:is (?:named|called) )?([A-Z][a-z]+)""")
        private val appointment = Regex("""(the (?:[a-z]+ )?appointment) (?:is on|is scheduled for|is set for) (Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday)( at [0-9]{1,2}(?::[0-9]{2})?)?""")

        // Preserve order, case-sensitive names and units, signs, speakers, clauses
        // and questions. Only rewrite complete, affirmative sentence forms.
        private fun fact(body: String): String {
            var text = body.trim().replace(spaces, " ").replace('’', '\'')
            if (text.endsWith('.') && !text.endsWith("..")) text = text.dropLast(1)
            if (text.startsWith("The ")) text = text.replaceFirst("The ", "the ")
            named.matchEntire(text)?.let { return it.groupValues[1] + " is named " + it.groupValues[2] }
            appointment.matchEntire(text)?.let { return it.groupValues[1] + " is on " + it.groupValues[2] + it.groupValues[3] }
            return text
        }
    }
}
