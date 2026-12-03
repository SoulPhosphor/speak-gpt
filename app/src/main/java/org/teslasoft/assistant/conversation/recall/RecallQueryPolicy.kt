package org.teslasoft.assistant.conversation.recall

import org.teslasoft.assistant.conversation.index.ConversationKeywords
import org.teslasoft.assistant.preferences.memory.librarian.KeywordText

/** Breadth affects selection, never whether unrelated text passes the relevance gate. */
object RecallQueryPolicy {
    private val BROAD = Regex("\\b(all|everything|list|overview|summary|summarize|recap|bugs|fixes|decisions|changes|topics|projects|features)\\b", RegexOption.IGNORE_CASE)
    private val LIST_QUESTION = Regex("^\\s*(what|which)\\b", RegexOption.IGNORE_CASE)
    private val FRAMING = ConversationKeywords.terms("ones others ways times things details tell show list remember recall picked chosen fixed designed discussed mentioned far").toSet()
    private val PLURAL_FRAMING = ConversationKeywords.terms("ones others ways times things details").toSet()

    fun isBroad(message: String): Boolean = BROAD.containsMatchIn(message) ||
        (LIST_QUESTION.containsMatchIn(message) && pluralTopics(message).isNotEmpty())

    /** "Which bugs have we fixed so far?" searches for bug, rather than
     * diluting that category with picked/fixed/far framing absent from each item. */
    fun pluralTopics(message: String): Set<String> = KeywordText.words(message)
        .filter { it.length > 3 && it.endsWith('s') && !it.endsWith("ss") }
        .flatMap(ConversationKeywords::terms).filterNot { it in PLURAL_FRAMING }.toSet()

    fun keywordTerms(message: String, minimumLength: Int): Set<String> {
        val all = ConversationKeywords.queryTerms(message, minimumLength)
        if (!isBroad(message)) return all
        // Preserve qualifiers ("restaurants in Lisbon" must still include Lisbon).
        val topical = (all - FRAMING) + pluralTopics(message).intersect(all)
        return topical.ifEmpty { all }
    }
}
