/*
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 */

package org.teslasoft.assistant.ui.activities

import org.teslasoft.assistant.testing.readChatSource

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guards the response-version and final-selection wiring around the Android UI. */
class ActiveMemoriesSourceContractTest {

    @Test
    fun adapterMakesAttributionVersionSpecificAndUsesDisplayedVersion() {
        val source = source("ui/adapters/chat/ChatAdapter.kt")
        assertTrue(source.contains("KEY_ACTIVE_MEMORY_ATTRIBUTION,"))
        assertTrue(source.contains("updateActiveMemories(display)"))
        assertFalse(source.contains("updateActiveMemories(chatMessage)"))
    }

    @Test
    fun frozenRequestAttributesTheExactListRenderedIntoItsPrompt() {
        val source = source("ui/activities/ChatActivity.kt")
        assertTrue(source.contains("for (match in injectedLoreMatches)"))
        assertTrue(source.contains("injectedLoreMatches.map { it.entry.id }"))
        assertFalse(source.contains("dedupedLoreMatches.map { it.entry.id }"))
        assertFalse(source.contains("allLoreMatches.map { it.entry.id }"))
    }

    @Test
    fun voiceAndResendAttributeTheExactLorebookListTheySend() {
        // Lorebook entries are their own request layer on every way of
        // sending; the enforcer only compares memories with them.
        val chat = source("ui/activities/ChatActivity.kt")
        val enforcer = source("preferences/memory/enforcer/Enforcer.kt")
        assertTrue(chat.contains("for (match in loreBudget.kept)"))
        assertTrue(chat.contains("val lorebookIds = loreBudget.injectedEntryIds"))
        assertFalse(enforcer.contains("lorebookEntryIds"))
    }

    @Test
    fun everyWayOfSendingChecksMemoriesAgainstTheLorebookEntriesItSends() {
        // Typed sending, and voice and resending, hand the enforcer exactly
        // the lorebook entries they send, so a memory repeating one is dropped
        // on all of them (owner decision, Stage 2).
        val chat = source("ui/activities/ChatActivity.kt")
        assertTrue(chat.contains("sentLore = injectedLoreMatches"))
        assertTrue(chat.contains("sentLore = loreBudget.kept"))
        assertEquals(2, Regex("LorebookLimits\\.select\\(").findAll(chat).count())
    }

    @Test
    fun contextAssistanceSkipsExperimentalModeAndTypedDraftsUntilSent() {
        val chat = source("ui/activities/ChatActivity.kt")
        assertTrue(chat.contains("useContextAssistance = !experimentalModeOn()"))
        assertTrue(chat.contains("useContextAssistance = !legacyExperimental"))
        // Both typed and voice/retry sends defer topic tracking, injection records,
        // and debug logs until actual dispatch (after wait-time revalidation).
        assertTrue(chat.contains("deferContextCommit = { commitContext = it }"))
        assertTrue(chat.contains("deferContextCommit = { commitLegacyMemoryContext = it }"))
        val commit = chat.substringAfter("fun commitPreparedTurn(").substringBefore("\n    }")
        assertFalse(commit.contains("prepared.commitContext()"))
        val dispatch = chat.substringAfter("suspend fun regularGPTResponse(")
        assertTrue(dispatch.contains("var commitTurnSideEffects: () -> Unit = preparedTurn?.commitContext ?: {}"))
        assertTrue(dispatch.contains("savedMemoryDelivery.revalidate(this@ChatSession)"))
        assertEquals(2, Regex("withContext\\(Dispatchers\\.IO\\) \\{ commitTurnSideEffects\\(\\) \\}").findAll(dispatch).count())
    }

    @Test
    fun viewerDistinguishesDeletionFromReadErrorsAndPreservesBlankLabelContent() {
        val viewer = source("ui/activities/ActiveMemoriesActivity.kt")
        assertTrue(viewer.contains("data object Deleted"))
        assertTrue(viewer.contains("data object ReadError"))
        assertTrue(viewer.contains("logReadError(\"Memory\""))
        assertTrue(viewer.contains("logReadError(\"Lorebook Entry\""))
        assertTrue(
            viewer.contains(
                "entry.label.ifBlank { getString(R.string.active_memories_unnamed_lorebook_entry) }"
            )
        )
        assertFalse(viewer.contains("active_memories_not_available"))
    }

    @Test
    fun waitRevalidationBlocksInvalidManualOnToolContinuationsAndRechecksCapacity() {
        val chat = source("ui/activities/ChatActivity.kt")
        val replyRun = source("conversation/reply/ReplyRun.kt")
        // Post-warning dialogs revalidate saved memory inside the cancellable
        // preparation scope (parseMessageScope + turnFence) rather than lifecycleScope.
        assertTrue(chat.contains("revalidatePreparedTurnAfterWarning(prepared"))
        val postWarning = chat.substringAfter("fun revalidatePreparedTurnAfterWarning(")
            .substringBefore("suspend fun awaitVisionCapabilityCheck(")
        assertTrue(postWarning.contains("val preparationScope = beginRequestPreparation()"))
        assertTrue(postWarning.contains("preparationScope.launch"))
        assertFalse(postWarning.contains("lifecycleScope.launch"))
        assertTrue(postWarning.contains("currentCoroutineContext().ensureActive()"))
        // Primary dispatch re-checks capacity after Revalidation.Updated.
        val dispatch = chat.substringAfter("suspend fun regularGPTResponse(")
        assertTrue(dispatch.contains("val dispatchDecision = ModelContextCapacity.decide("))
        assertTrue(dispatch.contains("replyRun.toolTurnSavedMemoryDelivery = savedMemoryDelivery.takeIf { it.hasContent || it.manualMemoryIds.isNotEmpty() }"))
        // Tool continuations in both ChatSession and ReplyRun throw on InvalidManual rather than stripping.
        val streamContinuation = chat.substringAfter("suspend fun streamAssistantTextResponse(")
            .substringBefore("fun prepareTypedTurn(")
        val streamInvalid = streamContinuation.substringAfter("Revalidation.InvalidManual ->")
            .substringBefore("\n            }")
        assertTrue(streamInvalid.contains("throw IllegalStateException(revalidation.reason)"))
        assertFalse(streamInvalid.contains("applyTo("))

        val docInvalid = replyRun.substringAfter("Revalidation.InvalidManual ->")
            .substringBefore("\n                }")
        assertTrue(docInvalid.contains("throw IllegalStateException(revalidation.reason)"))
        assertFalse(docInvalid.contains("applyTo("))

        // Both typed and legacy Lorebook windows read unfolded canonical turns, not folded memoryContext.
        assertTrue(chat.contains("LoreBookTurnWindow.priorTurns(canonical)"))
        assertTrue(chat.contains("conversationProjection.lorePriorTurns"))
        assertTrue(chat.contains("legacyConversationProjection?.lorePriorTurns.orEmpty()"))
    }

    private fun source(relative: String): String {
        val path = "src/main/java/org/teslasoft/assistant/$relative"
        val candidates = listOf(
            File(path),
            File("app/$path"),
            File(System.getProperty("user.dir"), path),
            File(System.getProperty("user.dir"), "app/$path")
        )
        return candidates.firstOrNull(File::isFile)?.readChatSource()
            ?: error("Could not locate $relative")
    }
}
