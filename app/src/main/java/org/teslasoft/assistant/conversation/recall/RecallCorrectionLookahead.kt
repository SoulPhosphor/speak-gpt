package org.teslasoft.assistant.conversation.recall

import org.teslasoft.assistant.conversation.index.ConversationKeywords
import org.teslasoft.assistant.conversation.index.IndexSourceMessage

/** Explicit later user corrections, linked by topic or by a short direct correction of the preceding exchange. */
object RecallCorrectionLookahead {
    private val CORRECTION = Regex("\\b(actually|instead|correction|cancel(?:led|ed)?|change of plan|changed? (?:my|our|the) (?:mind|plan)|switch(?:ed)?|replac(?:e|ed|ing)|dropping|final decision|rather than)\\b", RegexOption.IGNORE_CASE)
    private val SUBJECT = Regex("\\bchanged? (?:the |my |our )?([a-z][a-z -]{0,60}?) (?:plan|decision)\\b", RegexOption.IGNORE_CASE)
    private val REPLACEMENT = Regex("\\b(switch|instead|change of plan|replac(?:e|ed|ing)|dropping)\\b", RegexOption.IGNORE_CASE)
    private val DIRECT = Regex("^(?:no[,!:]?\\s+|correction[:!,]?\\s+|actually[, ]+)(?:let's\\s+)?(?:use|choose|make|keep|switch|go with)\\b", RegexOption.IGNORE_CASE)
    private val GENERIC = ConversationKeywords.terms(
        "plan decision change actually instead correction use choose make keep switch replace final earlier later now answer question message conversation chat one two three four five six seven eight nine ten first second third"
    ).toSet()

    fun topics(text: String): Set<String> = ConversationKeywords.queryTerms(text, 3) - GENERIC

    fun matches(earlierTopics: Set<String>, later: IndexSourceMessage, passageText: String, distance: Int): Boolean {
        if (later.isBot || distance <= 0) return false
        val direct = distance <= 2 && later.modelText.split(Regex("\\s+")).size <= 16 &&
            DIRECT.containsMatchIn(later.modelText.trimStart())
        if (direct) return true
        if (!CORRECTION.containsMatchIn(passageText)) return false
        // "Changed the trellis plan ... between bed two and bed three" is not
        // a correction to the material used to build those beds.
        val namedSubject = SUBJECT.find(passageText)?.groupValues?.get(1)?.let(::topics)
        if (!namedSubject.isNullOrEmpty() && namedSubject.none { it in earlierTopics }) return false
        val shared = earlierTopics.intersect(topics(passageText))
        return shared.size >= 2 || (shared.isNotEmpty() &&
            (earlierTopics.size == 1 || REPLACEMENT.containsMatchIn(passageText)))
    }
}
