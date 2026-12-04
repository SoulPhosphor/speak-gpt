/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.conversation.recall.eval

import org.teslasoft.assistant.conversation.recall.RecallTuning

/** Values measured beside the approved starting values, for the baseline record. */
object RecallTuningCandidates {
    val all: List<Pair<String, RecallTuning>> = listOf(
        "approved starting values" to RecallTuning.APPROVED_STARTING,
        "starting values with floor 0.40" to RecallTuning.APPROVED_STARTING.copy(similarityFloor = 0.40),
        "starting values with keyword rarity 10%" to RecallTuning.APPROVED_STARTING.copy(keywordMaxShare = 0.10),
        "working values (floor 0.40, keyword rarity 10%)" to RecallTuning(),
        "working values with certain 0.65" to RecallTuning(certainSimilarity = 0.65),
        "working values with keyword rarity 5%" to RecallTuning(keywordMaxShare = 0.05)
    )

    /** The meaning score's full-strength point beside the minimum score and the relative cutoff it scales. */
    val meaningScale: List<RecallTuning> =
        listOf(0.75, 0.80, 0.85).flatMap { full ->
            listOf(0.14, 0.16, 0.18, 0.20, 0.22, 0.25).flatMap { minimum ->
                listOf(0.70, 0.75, 0.80, 0.85, 0.90).map { drop ->
                    RecallTuning(fullStrengthSimilarity = full, minimumScore = minimum, scoreDropRatio = drop)
                }
            }
        }
}
