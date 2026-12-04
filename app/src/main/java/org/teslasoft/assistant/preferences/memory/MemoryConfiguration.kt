package org.teslasoft.assistant.preferences.memory

import org.teslasoft.assistant.conversation.recall.RecallTuning
import org.teslasoft.assistant.preferences.memory.librarian.EmbeddingModels
import org.teslasoft.assistant.preferences.memory.librarian.LiveRetrieval
import org.teslasoft.assistant.preferences.memory.librarian.LongMessageSearch
import org.teslasoft.assistant.preferences.memory.librarian.SearchTuning

/** Model-sensitive gates for saved prose. Never share these with conversation passage gates. */
data class SavedMemoryCalibration(
    val similarityFloor: Double = 0.35,
    val standoutMin: Double = 2.53,
    val keywordMin: Double = 0.5,
    val minSpread: Double = 0.034,
    val smallLibrarySize: Int = 8,
    val smallLibraryFloor: Double = 0.40,
    val fullStrengthSimilarity: Double = 0.55,
    val agreementBonus: Double = 0.1,
    val importanceWeight: Double = 0.1,
    val sectionSimilarityMin: Double = 0.48,
    val topMatchStandout: Double = 2.0,
    val semanticDuplicateThreshold: Float = 0.85f,
    val confidentSubjectStandout: Double = 4.0
)

/** Independently adjustable gates for conversation passages. */
data class RecallCalibration(
    val similarityFloor: Double = 0.40,
    val standoutMin: Double = 2.53,
    val minSpread: Double = 0.034,
    val certainSimilarity: Double = 0.60,
    val smallChatSize: Int = 8,
    val smallChatFloor: Double = 0.40,
    val keywordMin: Double = 0.5,
    val keywordMaxShare: Double = 0.10,
    /** Keywords alone: how much a word the chat never used weighs against a match (RecallEngine). */
    val keywordsOnlyAbsentShare: Double = 0.4,
    val pieceSimilarityMin: Double = 0.48,
    /**
     * The meaning score reaches full strength here. EmbeddingGemma's correct
     * matches on the conversation test chats reach about 0.81, and wrong ones
     * thin out sharply above 0.55, so a lower point flattened strong and
     * mediocre matches together (RecallMeaningScore).
     */
    val fullStrengthSimilarity: Double = 0.80,
    /** Reject barely-passing passages whose blended evidence is still negligible; on the 0.80 scale. */
    val minimumScore: Double = 0.16
)

data class MemoryCalibration(
    val savedMemory: SavedMemoryCalibration = SavedMemoryCalibration(),
    val conversationRecall: RecallCalibration = RecallCalibration(),
    val selfCheckMaxUnrelatedSimilarity: Float = 0.98f,
    val selfCheckMinRelatedAdvantage: Float = 0.05f
)

/** Internal processing choices; a model profile may override any of them. */
data class SavedMemoryProcessing(
    val sectionWords: Int = 80,
    val maxSections: Int = 8,
    val sectionAllowanceMillis: Long = 1_500,
    val sectionOverlapDivisor: Int = 2,
    val sectionBreakWindowDivisor: Int = 4,
    val candidateScanMargin: Int = 64,
    val queryMinTermLength: Int = 3,
    val loreVectorCacheMax: Int = 256,
    val duplicateJaccardThreshold: Double = 0.5,
    val recentContextTurns: Int = 4,
    val recentContextCharsPerTurn: Int = 200,
    val maxPreviousMessages: Int = 3
)

data class RecallProcessing(
    val exchangesPerMethod: Int = 50,
    val retrievalMaximumExchanges: Int = 10,
    val supportingPassages: Int = 3,
    val vectorBatch: Int = 256,
    val maxQueryTerms: Int = 32,
    val maxTermLookups: Int = 96,
    val borderlineSimilarity: Double = 0.03,
    val borderlineStandout: Double = 0.5,
    val borderlineKeyword: Double = 0.1,
    val meaningWeight: Double = 0.7,
    val keywordWeight: Double = 0.3,
    /** Ranking only: retain old facts, prefer recent evidence among similarly relevant matches. */
    val recencyFloor: Double = 0.65,
    val recencyHalfLifeDays: Double = 30.0,
    val recencyHalfLifeMessages: Double = 20.0,
    /** A narrow question's candidate must reach this share of the strongest match; on the 0.80 meaning scale. */
    val scoreDropRatio: Double = 0.80,
    val correctionPassageLimit: Int = 256,
    val timeRangeBonus: Double = 0.10,
    val rankFusionK: Int = 60,
    val extraPassageBonus: Double = 0.05,
    val maxExtraPassages: Int = 3,
    val recentExchangesSentInFull: Int = 3,
    val pieceWords: Int = 80,
    val maxPieces: Int = 8,
    val typedAllowanceMillis: Long = 1_500,
    val handsFreeAllowanceMillis: Long = 750,
    val minOptionalMillis: Long = 300,
    val maxCarriedExchanges: Int = 8,
    val followUpMaxWords: Int = 25,
    val followUpTermShare: Double = 0.5,
    val continuityMaxChats: Int = 64,
    val pieceOverlapDivisor: Int = 2,
    val pieceBreakWindowDivisor: Int = 4,
    val queryMinTermLength: Int = 3,
    val borderlineReported: Int = 20
)

data class IndexingProcessing(
    val targetTokens: Int = 256,
    val overlapWords: Int = 20,
    val vectorPageSize: Int = 32,
    val rebuiltMessages: Int = 4,
    val changeWaitMillis: Long = 3_000L,
    val catchUpPauseMillis: Long = 250L,
    val staleRetries: Int = 3
)

data class ContextAssistanceProcessing(
    val rebuildMessages: Int = 3,
    val subjectMaxChats: Int = 64,
    val typedAllowanceMillis: Long = 8_000L,
    val handsFreeAllowanceMillis: Long = 3_000L,
    val replyRoomTokens: Int = 512
)

data class PreSendProcessing(
    val typedMillis: Long = 12_000L,
    val handsFreeMillis: Long = 5_000L
)

data class MemoryDiagnosticProcessing(
    val maxContradictionFlags: Int = 50,
    val maxAssemblyRecords: Int = 50,
    val sectionOpeningWords: Int = 6,
    val sectionOpeningCodePoints: Int = 96,
    val notSentMemoriesShown: Int = 10
)

data class MemoryProcessing(
    val savedMemory: SavedMemoryProcessing = SavedMemoryProcessing(),
    val conversationRecall: RecallProcessing = RecallProcessing(),
    val indexing: IndexingProcessing = IndexingProcessing(),
    val contextAssistance: ContextAssistanceProcessing = ContextAssistanceProcessing(),
    val preSend: PreSendProcessing = PreSendProcessing(),
    val diagnostics: MemoryDiagnosticProcessing = MemoryDiagnosticProcessing()
)

/** No persistence here: existing preference keys and policy JSON remain authoritative. */
data class ConversationRecallPreferences(
    val maximumExchanges: Int = 8,
    /** Independent character allowance, including recall framing. Never uses Memory Space. */
    val roomForRecalledText: Int = 6_000,
    /** Prevent one verbose answer from consuming the entire recall allowance. */
    val maximumSnippetCharacters: Int = 1_200,
    val contextWindowCharacters: Int = 120
)

data class ContextHelperPreferences(val enabled: Boolean, val method: String, val pastExchanges: Int)

data class MemoryUserPreferences(
    val savedMemory: SearchTuning,
    val conversationRecall: ConversationRecallPreferences = ConversationRecallPreferences(),
    val useImportanceRatings: Boolean = true,
    val contextHelper: ContextHelperPreferences? = null
)

data class MemoryModelProfile(
    val calibration: MemoryCalibration = MemoryCalibration(),
    val processing: MemoryProcessing = MemoryProcessing()
)

/** Four groups for one resolved search. Engine parameter records are views, not new defaults. */
data class ResolvedMemoryConfiguration(
    val model: EmbeddingModels.Model,
    val calibration: MemoryCalibration,
    val preferences: MemoryUserPreferences,
    val processing: MemoryProcessing
) {
    val savedMemorySections: LongMessageSearch.Settings get() = LongMessageSearch.Settings(
        sectionWords = processing.savedMemory.sectionWords,
        maxSections = processing.savedMemory.maxSections,
        timeAllowanceMillis = processing.savedMemory.sectionAllowanceMillis,
        sectionSimilarityMin = calibration.savedMemory.sectionSimilarityMin,
        overlapDivisor = processing.savedMemory.sectionOverlapDivisor,
        breakWindowDivisor = processing.savedMemory.sectionBreakWindowDivisor
    )

    val recallTuning: RecallTuning get() = RecallTuning(
        exchangesPerMethod = processing.conversationRecall.exchangesPerMethod,
        supportingPassages = processing.conversationRecall.supportingPassages,
        vectorBatch = processing.conversationRecall.vectorBatch,
        maxQueryTerms = processing.conversationRecall.maxQueryTerms,
        maxTermLookups = processing.conversationRecall.maxTermLookups,
        similarityFloor = calibration.conversationRecall.similarityFloor,
        standoutMin = calibration.conversationRecall.standoutMin,
        minSpread = calibration.conversationRecall.minSpread,
        certainSimilarity = calibration.conversationRecall.certainSimilarity,
        smallChatSize = calibration.conversationRecall.smallChatSize,
        smallChatFloor = calibration.conversationRecall.smallChatFloor,
        keywordMin = calibration.conversationRecall.keywordMin,
        keywordMaxShare = calibration.conversationRecall.keywordMaxShare,
        keywordsOnlyAbsentShare = calibration.conversationRecall.keywordsOnlyAbsentShare,
        pieceSimilarityMin = calibration.conversationRecall.pieceSimilarityMin,
        borderlineSimilarity = processing.conversationRecall.borderlineSimilarity,
        borderlineStandout = processing.conversationRecall.borderlineStandout,
        borderlineKeyword = processing.conversationRecall.borderlineKeyword,
        fullStrengthSimilarity = calibration.conversationRecall.fullStrengthSimilarity,
        minimumScore = calibration.conversationRecall.minimumScore,
        meaningWeight = processing.conversationRecall.meaningWeight,
        keywordWeight = processing.conversationRecall.keywordWeight,
        recencyFloor = processing.conversationRecall.recencyFloor,
        recencyHalfLifeDays = processing.conversationRecall.recencyHalfLifeDays,
        recencyHalfLifeMessages = processing.conversationRecall.recencyHalfLifeMessages,
        scoreDropRatio = processing.conversationRecall.scoreDropRatio,
        correctionPassageLimit = processing.conversationRecall.correctionPassageLimit,
        timeRangeBonus = processing.conversationRecall.timeRangeBonus,
        rankFusionK = processing.conversationRecall.rankFusionK,
        extraPassageBonus = processing.conversationRecall.extraPassageBonus,
        maxExtraPassages = processing.conversationRecall.maxExtraPassages,
        recentExchangesSentInFull = processing.conversationRecall.recentExchangesSentInFull,
        maxExchanges = processing.conversationRecall.retrievalMaximumExchanges,
        pieceWords = processing.conversationRecall.pieceWords,
        maxPieces = processing.conversationRecall.maxPieces,
        typedAllowanceMillis = processing.conversationRecall.typedAllowanceMillis,
        handsFreeAllowanceMillis = processing.conversationRecall.handsFreeAllowanceMillis,
        minOptionalMillis = processing.conversationRecall.minOptionalMillis,
        maxCarriedExchanges = processing.conversationRecall.maxCarriedExchanges,
        followUpMaxWords = processing.conversationRecall.followUpMaxWords,
        followUpTermShare = processing.conversationRecall.followUpTermShare,
        pieceOverlapDivisor = processing.conversationRecall.pieceOverlapDivisor,
        pieceBreakWindowDivisor = processing.conversationRecall.pieceBreakWindowDivisor,
        queryMinTermLength = processing.conversationRecall.queryMinTermLength,
        borderlineReported = processing.conversationRecall.borderlineReported
    )
}

/**
 * The organized entry point. No model loading, I/O, mutable global tuning, or new integration.
 * Add a model's calibrationProfile to profiles when adding it to EmbeddingModels; its local
 * or API runtime will consume these same resolved records. Unknown profiles fail explicitly.
 */
object MemoryConfiguration {
    val EMBEDDING_GEMMA = MemoryModelProfile()
    private val profiles = mapOf(EmbeddingModels.GEMMA_CALIBRATION to EMBEDDING_GEMMA)

    fun profile(model: EmbeddingModels.Model): MemoryModelProfile =
        requireNotNull(profiles[model.calibrationProfile]) { "No memory calibration for ${model.id}" }

    fun profileForTag(tag: String?): MemoryModelProfile =
        profile(tag?.let(EmbeddingModels::byTag) ?: EmbeddingModels.DEFAULT)

    fun forTag(tag: String?): ResolvedMemoryConfiguration =
        resolve(tag?.let(EmbeddingModels::byTag) ?: EmbeddingModels.DEFAULT)

    fun resolve(
        model: EmbeddingModels.Model = EmbeddingModels.DEFAULT,
        policyJson: String? = null,
        temporarySearchTuning: SearchTuning? = null,
        profile: MemoryModelProfile = MemoryConfiguration.profile(model),
        recallPreferences: ConversationRecallPreferences = ConversationRecallPreferences(),
        useImportanceRatings: Boolean = true,
        contextHelper: ContextHelperPreferences? = null,
        notes: MutableList<String>? = null
    ): ResolvedMemoryConfiguration {
        val c = profile.calibration.savedMemory
        val defaults = LiveRetrieval.Params(
            similarityFloor = c.similarityFloor,
            standoutMin = c.standoutMin,
            keywordMin = c.keywordMin,
            minSpread = c.minSpread,
            smallLibrarySize = c.smallLibrarySize,
            smallLibraryFloor = c.smallLibraryFloor,
            fullStrengthSimilarity = c.fullStrengthSimilarity,
            agreementBonus = c.agreementBonus,
            importanceWeight = c.importanceWeight,
            topMatchStandout = c.topMatchStandout
        )
        val saved = temporarySearchTuning?.normalized()
            ?: SearchTuning.fromPolicyJson(policyJson, defaults, notes)
        return ResolvedMemoryConfiguration(model, profile.calibration,
            MemoryUserPreferences(saved, recallPreferences, useImportanceRatings, contextHelper), profile.processing)
    }
}
