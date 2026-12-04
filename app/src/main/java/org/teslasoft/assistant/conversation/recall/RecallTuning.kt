/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.conversation.recall

import org.teslasoft.assistant.preferences.memory.MemoryConfiguration
import org.teslasoft.assistant.preferences.memory.ConversationRecallPreferences

/**
 * Every number conversation recall uses (memory development plan G.6 and
 * G36, approved by the owner on 2026-11-25 as starting values). They are
 * engineering values for EmbeddingGemma, measured against the conversation
 * test chats in Steps 14 and 15 and adjusted from those measurements; none
 * is a fixed requirement.
 *
 * Two values differ from the approved starting values after Step 14's first
 * measurement, because on the test chats they removed wrong additions without
 * losing a correct exchange (conversation_recall_baseline.md):
 * [similarityFloor] 0.35 → 0.40, and [keywordMaxShare] off → 0.10. Both were
 * chosen on the same chats they were measured on, so Step 15 measures them
 * again. [APPROVED_STARTING] keeps the approved values for comparison.
 */
data class RecallTuning(
    // Retrieval stage 3: candidates.
    /** Distinct exchanges each method (keywords, meaning) keeps. */
    val exchangesPerMethod: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.exchangesPerMethod,
    /** Supporting passages kept per exchange besides its strongest one. */
    val supportingPassages: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.supportingPassages,
    /** Passage vectors compared per batch. */
    val vectorBatch: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.vectorBatch,
    /** Most informative words of one search looked up in the keyword index, rarest first. */
    val maxQueryTerms: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.maxQueryTerms,
    /** Most distinct words of the message (and its pieces) looked up in the keyword index; the helper's query adds up to [maxQueryTerms] of its own. */
    val maxTermLookups: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.maxTermLookups,

    // Retrieval stage 4: the relevance gate.
    /** Meaning: the similarity a passage must reach. */
    val similarityFloor: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.conversationRecall.similarityFloor,
    /** Meaning: how far above the chat's typical similarity it must stand, in robust spreads. */
    val standoutMin: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.conversationRecall.standoutMin,
    /** Smallest spread used for stand-out. */
    val minSpread: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.conversationRecall.minSpread,
    /** A certain match: passes without standing out. */
    val certainSimilarity: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.conversationRecall.certainSimilarity,
    /** Below this many passages with vectors, stand-out is not meaningful. */
    val smallChatSize: Int = MemoryConfiguration.EMBEDDING_GEMMA.calibration.conversationRecall.smallChatSize,
    /** The similarity used alone in a small chat. */
    val smallChatFloor: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.conversationRecall.smallChatFloor,
    /** Keywords: rarity-weighted share of the message's informative words a passage must contain. */
    val keywordMin: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.conversationRecall.keywordMin,
    /**
     * Keywords: the words a passage shares must also be rare in this chat,
     * together at least as rare as one word found in this share of the chat's
     * passages, so a short message's one common word ("two") is not enough on
     * its own (G.6: one accidental shared word does not pass). 1.0 turns it off.
     */
    val keywordMaxShare: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.conversationRecall.keywordMaxShare,
    /**
     * Keywords alone (no meaning vector for the message): the share of a
     * rarest word's weight that a word the chat never used adds to the
     * message's total. 1.0 counts it in full, as when meaning is available.
     */
    val keywordsOnlyAbsentShare: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.conversationRecall.keywordsOnlyAbsentShare,
    /** A piece's match also needs this similarity and one shared informative word (G.10). */
    val pieceSimilarityMin: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.conversationRecall.pieceSimilarityMin,
    /** A failed candidate within these margins is recorded as borderline (reported, never offered). */
    val borderlineSimilarity: Double = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.borderlineSimilarity,
    val borderlineStandout: Double = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.borderlineStandout,
    val borderlineKeyword: Double = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.borderlineKeyword,

    // Retrieval stage 5: one score.
    /** The meaning score is 0 at [similarityFloor] and 1 here. */
    val fullStrengthSimilarity: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.conversationRecall.fullStrengthSimilarity,
    val meaningWeight: Double = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.meaningWeight,
    val keywordWeight: Double = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.keywordWeight,
    val minimumScore: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.conversationRecall.minimumScore,
    val recencyFloor: Double = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.recencyFloor,
    val recencyHalfLifeDays: Double = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.recencyHalfLifeDays,
    val recencyHalfLifeMessages: Double = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.recencyHalfLifeMessages,
    val scoreDropRatio: Double = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.scoreDropRatio,
    val correctionPassageLimit: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.correctionPassageLimit,
    /** Added to a passage written inside a recognised time range (stage 2); ranking only. */
    val timeRangeBonus: Double = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.timeRangeBonus,
    /** Rank fusion's constant, computed alongside only for comparison. */
    val rankFusionK: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.rankFusionK,

    // Retrieval stage 6: exchanges.
    /** Added for each further matching passage of an exchange. */
    val extraPassageBonus: Double = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.extraPassageBonus,
    /** At most this many further passages add to an exchange's score. */
    val maxExtraPassages: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.maxExtraPassages,

    // Retrieval stage 7, for callers that send the whole chat.
    /** Exchanges at the end of the chat the AI is already reading when the whole chat is sent. */
    val recentExchangesSentInFull: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.recentExchangesSentInFull,

    /** Most exchanges retrieval hands on. */
    val maxExchanges: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.retrievalMaximumExchanges,

    // Pieces of a long message (G.10).
    val pieceWords: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.pieceWords,
    val maxPieces: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.maxPieces,

    // Time (G36).
    val typedAllowanceMillis: Long = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.typedAllowanceMillis,
    val handsFreeAllowanceMillis: Long = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.handsFreeAllowanceMillis,
    /** Optional work does not start with less than this left. */
    val minOptionalMillis: Long = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.minOptionalMillis,

    // Code-based follow-ups (G36, Owner 2026-11-25).
    /** Exchanges remembered per chat as delivered. */
    val maxCarriedExchanges: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.maxCarriedExchanges,
    /** A message longer than this is never treated as a follow-up. */
    val followUpMaxWords: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.followUpMaxWords,
    /** Share of the message's own informative words that a carried exchange must contain. */
    val followUpTermShare: Double = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.followUpTermShare,
    val pieceOverlapDivisor: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.pieceOverlapDivisor,
    val pieceBreakWindowDivisor: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.pieceBreakWindowDivisor,
    val queryMinTermLength: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.queryMinTermLength,
    val borderlineReported: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.conversationRecall.borderlineReported
) {
    companion object {
        /** The values the owner approved as starting values on 2026-11-25, before any measurement. */
        val APPROVED_STARTING = RecallTuning(similarityFloor = 0.35, keywordMaxShare = 1.0)
    }
}
