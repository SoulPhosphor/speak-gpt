package org.teslasoft.assistant.conversation.index

import org.tartarus.snowball.ext.englishStemmer
import org.teslasoft.assistant.preferences.memory.librarian.KeywordText

/** One policy for passage indexing, query rarity, and continuity; saved-memory search is unchanged. */
object ConversationKeywords {
    const val VERSION = 2
    private val ENGLISH = Regex("[a-z]+(?:'s)?")
    private val QUERY_FRAMING by lazy {
        terms("remember remind recall decide decided choose chose pick picked discuss discussed mention mentioned").toSet()
    }

    fun terms(text: String): List<String> {
        // Snowball is mutable: never share a stemmer between simultaneous sends/indexing.
        val stemmer = englishStemmer()
        return KeywordText.words(text).map { it.removeSuffix("'s") }.map { word ->
            if (!ENGLISH.matches(word)) word else {
                val base = word.removeSuffix("'s")
                // Snowball stems squeaky to squeaki, but squeaking to squeak.
                // Restrict this adjective bridge to -ky/-kier/-kiest (also creaky/leaky),
                // rather than arbitrary prefixes that would match cat with catalog.
                val adjective = listOf("iest", "ier", "y").firstOrNull { suffix ->
                    base.endsWith("k$suffix") && base.length - suffix.length >= 4
                }
                stemmer.current = adjective?.let { base.dropLast(it.length) } ?: base
                stemmer.stem()
                stemmer.current
            }
        }.filter { it.length >= 2 }
    }

    fun queryTerms(text: String, minimumLength: Int): Set<String> =
        terms(text).filter { it.length >= minimumLength && it !in QUERY_FRAMING }.toSet()
}
