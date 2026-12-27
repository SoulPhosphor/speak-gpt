/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/

package org.teslasoft.assistant.ui.chat

import org.teslasoft.assistant.testing.readChatSource

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Resummarize-on-change and the Compact progress dialog (owner rulings,
 *  Oct 4 2026). */
class SummaryResummarizeWiringContractTest {

    private fun source(relative: String): String {
        val candidates = listOf(File(relative), File("app/$relative"), File("../$relative"))
        return candidates.firstOrNull { it.exists() }?.readChatSource()
            ?: throw AssertionError("$relative not found from " + File(".").absolutePath)
    }

    private val activity by lazy {
        source("src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt")
    }

    @Test
    fun editAndRegenerateBothAskBeforeResummarizing() {
        val edit = activity.substring(activity.indexOf("override fun onMessageEdited()"),
            activity.indexOf("private fun askToResummarizeEditedSection"))
        assertTrue(edit.indexOf(".fromJson(") < edit.indexOf("syncChatProjection()"))
        assertTrue(edit.contains("cancelSummarizingAndWait()"))
        assertTrue(edit.contains("askToResummarizeEditedSection(before)"))
        assertTrue(activity.contains("withResummarizeDecision(position) { onRetryClick() }"))
        assertTrue(activity.contains("if (regenerateLockKind(position) != null) return"))
    }

    @Test
    fun alwaysResummarizeIsOnByDefaultAndAChatCanRememberItsChoice() {
        val prefs = source("src/main/java/org/teslasoft/assistant/preferences/Preferences.kt")
        assertTrue(prefs.contains("getGlobalString(\"summarizer_always_resummarize\", \"true\") == \"true\""))
        val perChat = source("src/main/java/org/teslasoft/assistant/preferences/PerChatSettingKeys.kt")
        assertTrue(perChat.contains("\"summary_resummarize_choice\""))
        val layout = source("src/main/res/layout/activity_summarizer_settings.xml")
        assertTrue(layout.indexOf("switch_summarizer_always_resummarize") > layout.indexOf("switch_summarizer_new_chats"))
    }

    @Test
    fun compactCancelSavesPartialForNormalCompactionAndKeepsOldOnRecompact() {
        // Normal additive compaction saves completed chunks on cancel;
        // Recompact from scratch and Redo keep the prior compaction untouched
        // (owner ruling, Dec 26 2026).
        assertFalse(activity.contains("savePartialOnCancel"))
        assertFalse(source("src/main/res/layout/activity_summarizer_settings.xml").contains("compacting_cancel"))
        assertTrue(activity.contains("if (renderCompactionDialog(state)) return"))
        // After "Compaction complete!", Cancel undoes the compaction; Okay keeps it.
        assertTrue(activity.contains("summarizerController?.discardFinishedCompaction()"))
        assertTrue(activity.contains("summarizerController?.keepFinishedCompaction()"))
        val controller = source("src/main/java/org/teslasoft/assistant/util/summarizer/SummarizerController.kt")
        assertTrue(controller.contains("restoreRunLock(prefs, startingLock)"))
        assertTrue(controller.contains("if (!fromScratch && redone == null && folded > operationStartFolded)"))
    }

    @Test
    fun compactFailureStaysInTheShadeUntilAcknowledgedAndLengthIsNeverAFailure() {
        val shade = source("src/main/java/org/teslasoft/assistant/ui/util/BackgroundStatusShade.kt")
        val chatHandler = activity.substringAfter("private fun renderCompactionDialog(")
            .substringBefore("private fun showCompactionFailure(")
        assertFalse(chatHandler.contains("showCompactionFailure(state)"))
        assertFalse(chatHandler.contains("dismissFailedProgress"))
        assertTrue(shade.contains("results.add(ShadeResult(id, state))"))
        assertTrue(shade.contains("summaryFailureText(activity, failed)"))
        assertTrue(shade.contains("message.text = error.message"))
        assertTrue(shade.contains("SummarizerSettingsActivity::class.java"))
        val acknowledge = shade.substringAfter("R.id.status_shade_primary").substringBefore("private fun compactResult")
        assertTrue(acknowledge.contains("results.removeAll(bound.rendered.toSet())"))
        assertTrue(acknowledge.contains("SummarizerControllerRegistry.dismissFailedProgress(id)"))
        // Preserve the separate legacy dialog contract for its remaining caller.
        val actions = source("src/main/res/layout/dialog_compaction_error_actions.xml")
        assertTrue(actions.contains(
            "app:constraint_referenced_ids=\"btn_compaction_error_retry,btn_compaction_error_copy,btn_compaction_error_okay\""
        ))
        assertTrue(actions.contains("style=\"@style/AppButton.Primary.Inline.Centered.BelowDialogRow\""))
        assertTrue(actions.contains("@string/title_summarizer_settings"))
        assertTrue(activity.contains("R.layout.dialog_compaction_error_actions"))
        assertFalse(activity.contains(".setNegativeButton(R.string.btn_msg_retry)"))
        // A reply that reached the length limit is saved as it is (owner
        // ruling, Oct 4 2026): length is never treated as a failure.
        val controller = source("src/main/java/org/teslasoft/assistant/util/summarizer/SummarizerController.kt")
        assertFalse(controller.contains("finishReason?.value == \"length\""))
        // A failed compaction saves nothing (owner ruling, Nov 2 2026).
        assertFalse(controller.contains("prefs.commitManualCompaction(summary, folded, false, folded)"))
        assertFalse(controller.contains("partialSavedMessages"))
    }

    @Test
    fun deletingCompactedMessagesAsksToRecompact() {
        assertTrue(activity.contains("askToRecompactAfterDelete(compactedBefore)"))
        assertTrue(activity.contains("askToRecompactAfterDelete(manualBoundaryBefore)"))
        assertTrue(activity.contains(".setNeutralButton(R.string.compaction_edit_summary)"))
        assertTrue(activity.contains("startManualCompaction(snapshot.copy(entries = snapshot.entries.take(boundary)), fromScratch = true)"))
    }
    @Test fun makeCurrentUsesTheEditDecisionPathAndSummaryOnlyLocksDoNotBlockIt() {
        val change = activity.substring(activity.indexOf("override fun onMakeVersionCurrent"),
            activity.indexOf("private fun promoteVersionAt"))
        assertTrue(change.contains("changeCanonicalVersion(position, display"))
        assertTrue(change.contains("finishSummarySourceChange(before)"))
        assertTrue(change.contains("cancelSummarizingAndWait()"))
        assertFalse(change.contains("if (condensedRegenerationLockKind(position) != null)"))
        val adapter = source("src/main/java/org/teslasoft/assistant/ui/adapters/chat/ChatAdapter.kt")
        val promote = adapter.substring(adapter.indexOf("btnVersionPromote?.let"), adapter.indexOf("private fun showVersion"))
        assertTrue(promote.contains("== CondensedRegenerationLock.Kind.COMPACTION"))
    }

    @Test fun branchRegenerateMarksAnAffectedCompactRangeAndAsksWhenTheReplyFinishes() {
        val branch = activity.substring(activity.indexOf("override fun onRegenerate"), activity.indexOf("private fun truncateAfter"))
        assertTrue(branch.contains("if (position < boundary)"))
        assertTrue(branch.contains("setCompactionStale(true)"))
        assertTrue(branch.contains("pendingRecompactBoundary = boundary"))
        assertTrue(activity.contains("askToRecompactAfterDelete(boundary, sourceChanged = true)"))
        assertTrue(activity.contains("realignCondensedBoundaries(index + 1, end)"))
        assertTrue(activity.contains("RegenerationRecovery.foldInto(last, history, pendingRetryMessageId)"))
    }

    @Test fun inFlightGuardStopsInsteadOfRestartingBeforeTheChangeDecision() {
        val controller = source("src/main/java/org/teslasoft/assistant/util/summarizer/SummarizerController.kt")
        // A stale result still stops the run (returns false); it is also counted as discarded so the
        // run is never reported as a success (Owner, 2026-11-25).
        assertTrue(controller.contains("!SummarySections.sourceStillCurrent(owned, context, latest)\n        ) {\n            discardStale()\n            return false"))
        assertTrue(controller.contains("!SummarySections.canCommitReplacement(replacing, target)"))
        assertTrue(activity.contains("if (summarySourceChangePending || pendingRetryMessageId != null) return"))
        val answer = activity.substring(activity.indexOf("private fun saveResummarizeAnswer"), activity.indexOf("private fun showResummarizeDialog"))
        assertTrue(answer.contains("val updated = live.map"))
    }

    @Test fun aPreDispatchFailureAlsoFinishesTheReplyReplacementAndReleasesSummarizing() {
        val terminal = activity.substring(activity.indexOf("private fun showTerminalFailure"),
            activity.indexOf("private fun modelFacingContent"))
        assertTrue(terminal.contains("mergePendingRetryVariants()"))
        val merge = activity.substring(activity.indexOf("private fun mergePendingRetryVariants"),
            activity.indexOf("private suspend fun markLastAssistantDone"))
        assertTrue(merge.contains("pendingRetryMessageId = null"))
        assertTrue(merge.contains("summarizerCycle()"))
    }

    @Test fun imageRetryDoesNotEnterTheTextReplyReplacementHold() {
        val retry = activity.substring(activity.indexOf("override fun onRetryClick"), activity.indexOf("override fun onRegenerate"))
        assertTrue(retry.contains("val imageRetry ="))
        assertTrue(retry.contains("it[\"isBot\"] == true && !imageRetry"))
    }

}
