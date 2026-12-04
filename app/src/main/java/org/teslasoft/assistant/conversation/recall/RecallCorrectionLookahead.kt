package org.teslasoft.assistant.conversation.recall

import org.teslasoft.assistant.conversation.index.ConversationKeywords
import org.teslasoft.assistant.conversation.index.IndexSourceMessage

/** Explicit later user corrections, linked by topic or by a short direct correction of the preceding exchange. */
object RecallCorrectionLookahead {
    private val CORRECTION = Regex("\\b(actually|instead|correction|cancel(?:led|ed)?|change of plan|changed? (?:my|our|the) (?:mind|plan)|switch(?:ed)?|replac(?:e|ed|ing)|dropping|final decision|rather than)\\b", RegexOption.IGNORE_CASE)
    private val SUBJECT = Regex("\\bchanged? (?:the |my |our )?([a-z][a-z -]{0,60}?) (?:plan|decision)\\b", RegexOption.IGNORE_CASE)
    private val REPLACEMENT = Regex("\\b(switch|instead|change of plan|replac(?:e|ed|ing)|dropping)\\b", RegexOption.IGNORE_CASE)
    private val DECISION_QUERY = Regex("\\b(decid\\w*|choos\\w*|chose|pick\\w*|plan\\w*|tak(?:e|ing)|us(?:e|ing)|build\\w*|built|agreed|settled)\\b", RegexOption.IGNORE_CASE)
    private val CANCEL_OBJECT = Regex("\\b(dropping|cancel(?:led|ed|ling|ing)?|replac(?:e|ed|ing))\\b", RegexOption.IGNORE_CASE)
    private val OLD_OBJECT = Regex("\\b(?:dropped|dropping|replac(?:e|ed|ing)|cancel(?:led|ed|ling|ing)?)\\s+(?:the |my |our )?([a-z][a-z -]{0,80}?)(?=\\s+(?:from|with|for|in|on|and)\\b|[.,;:!?]|$)", RegexOption.IGNORE_CASE)
    private val EXPLICIT_SUBJECT = Regex("\\b(?:for|about|regarding|on)\\s+(?:the |my |our )?([a-z][a-z '-]{0,80}?)(?=[.,;:!?]|\\s+(?:but|and|instead)\\b|$)", RegexOption.IGNORE_CASE)
    private val TEMPORAL_SUBJECT = Regex("^(?:(?:next|this|last) )?(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday|tomorrow|today|tonight|now|later|weekend|morning|afternoon|evening)$", RegexOption.IGNORE_CASE)
    private val DIRECT = Regex("^(?:no[,!:]?\\s+|correction[:!,]?\\s+|actually[, ]+)(?:let's\\s+)?(?:use|choose|make|keep|switch|go with)\\b", RegexOption.IGNORE_CASE)
    private val GENERIC = ConversationKeywords.terms(
        "plan decision change actually instead correction use choose make keep switch replace final earlier later now answer question message conversation chat one two three four five six seven eight nine ten first second third"
    ).toSet()

    fun topics(text: String): Set<String> = ConversationKeywords.queryTerms(text, 3) - GENERIC

    /** Whether [text] is worded as a correction or a direct short change of plan. */
    fun isCorrection(text: String): Boolean = CORRECTION.containsMatchIn(text) || DIRECT.containsMatchIn(text.trimStart())

    fun matches(earlierTopics: Set<String>, query: String, later: IndexSourceMessage, passageText: String, distance: Int): Boolean {
        if (later.isBot || distance <= 0) return false
        // An explicit new subject beats adjacency: "Actually, use steel for
        // the dishwasher" cannot supersede a gateway-provider decision.
        val explicitSubject = EXPLICIT_SUBJECT.find(passageText)?.groupValues?.get(1)
            ?.takeUnless { TEMPORAL_SUBJECT.matches(it.trim()) }?.let(::topics)
        if (!explicitSubject.isNullOrEmpty() && explicitSubject.none { it in earlierTopics }) return false
        val replacedObject = OLD_OBJECT.find(passageText)?.groupValues?.get(1)?.let(::topics)
        if (!replacedObject.isNullOrEmpty() && replacedObject.none { it in topics(query) }) return false
        val namedSubject = SUBJECT.find(passageText)?.groupValues?.get(1)?.let(::topics)
        if (!namedSubject.isNullOrEmpty() && namedSubject.none { it in earlierTopics }) return false
        val direct = distance <= 2 && later.modelText.split(Regex("\\s+")).size <= 16 &&
            DIRECT.containsMatchIn(later.modelText.trimStart())
        if (direct) return true
        if (!CORRECTION.containsMatchIn(passageText)) return false
        val queryShared = topics(query).intersect(topics(passageText))
        if (queryShared.isEmpty()) return false
        // A shared incidental word in a large retrieved passage does not make
        // every later plan change relevant to the question being asked.
        // "Changed the trellis plan ... between bed two and bed three" is not
        // a correction to the material used to build those beds.
        val shared = earlierTopics.intersect(topics(passageText))
        val labelledCorrection = passageText.trimStart().startsWith("Correction:", ignoreCase = true) && shared.size >= 2
        if (!DECISION_QUERY.containsMatchIn(query) && queryShared.size < 2 &&
            !CANCEL_OBJECT.containsMatchIn(passageText) && !labelledCorrection) return false
        return shared.size >= 2 || (shared.isNotEmpty() &&
            (earlierTopics.size == 1 || REPLACEMENT.containsMatchIn(passageText)))
    }
}
