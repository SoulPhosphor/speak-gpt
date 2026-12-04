/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.conversation.recall

/**
 * The meaning part of a passage's score: 0 at the similarity floor, rising in
 * a straight line to 1 at the full-strength similarity.
 *
 * The full-strength point sits near the top of the similarities the model
 * actually gives correct matches (about 0.81 for EmbeddingGemma on the
 * conversation test chats), so a strong match scores clearly above a
 * mediocre one. With full strength at 0.55, every similarity above it scored
 * the same, and the relative cutoff could not tell a 0.56 match from a 0.80
 * one. A similarity above the full-strength point still scores 1.
 */
object RecallMeaningScore {
    fun of(similarity: Double, floor: Double, fullStrength: Double): Double {
        val range = (fullStrength - floor).coerceAtLeast(1e-6)
        return ((similarity - floor) / range).coerceIn(0.0, 1.0)
    }
}
