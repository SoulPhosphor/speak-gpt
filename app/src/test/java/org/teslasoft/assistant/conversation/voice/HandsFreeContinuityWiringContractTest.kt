/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.conversation.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.testing.readChatSource
import java.io.File

/** How the chat screen, its conversation and the services connect for hands-free continuity. */
class HandsFreeContinuityWiringContractTest {

    private fun file(relative: String): File =
        listOf(File("src/main/java/org/teslasoft/assistant/$relative"), File("app/src/main/java/org/teslasoft/assistant/$relative"))
            .first { it.isFile }

    private val chat by lazy { file("ui/activities/ChatActivity.kt").readChatSource() }
    private val sessionFile by lazy { file("ui/activities/ChatSession.kt").readText() }
    private fun source(relative: String) = file(relative).readText()
    private fun body(text: String, start: String) = text.substringAfter(start).substringBefore("\n    }\n")

    @Test fun closingTheScreenLetsARunningHandsFreeConversationGoOnAndReleasesEverythingElse() {
        val destroy = body(chat, "public override fun onDestroy() {")
        assertTrue(destroy.contains("val continuing = session.screen !== this || session.continuesWithoutScreen()"))
        assertTrue(destroy.contains("if (!continuing) session.cancelWork()"))
        assertTrue(destroy.indexOf("session.detachScreen(this, fillOpenChatId)") in 0 until
            destroy.indexOf("session.releaseConversation(\"chat screen destroyed\")"))
        assertTrue(destroy.contains("if (!continuing) session.close()"))
        assertTrue(destroy.contains("if (!continuing && isFinishing && pendingConversation"))
        val continues = body(chat, "fun continuesWithoutScreen(): Boolean =")
        for (rule in listOf("isHandsFreeEngaged()", "HandsFreeService.runningFor(owner)", "!deletingChat", "!holdSavesForDeletion", "!chatStorageUnavailable"))
            assertTrue(rule, continues.contains(rule))
    }

    @Test fun reopeningTheChatAttachesToTheRunningConversationWithoutReadingOrRestartingAnything() {
        assertTrue(chat.contains("val running = ChatSessionRegistry.continuing(intent?.getStringExtra(\"chatId\"))"))
        assertTrue(chat.contains("session.attachScreen(this, alreadyRunning = running != null)"))
        val settings = chat.substringAfter("val live = session.resumedWithoutReload")
        assertTrue(settings.contains("if (!live) messages = historyResult.messages"))
        assertTrue(settings.contains("if (!live) {\n                initSpeechListener()\n            }"))
        // Neither a fresh screen nor reattachment should create an engine.
        val activity = source("ui/activities/ChatActivity.kt")
        assertFalse(activity.contains("initTTS("))
        assertFalse(activity.contains("TextToSpeech("))
        val deviceRead = body(sessionFile, "if (selected.kind == TtsVoiceKind.DEVICE) {")
            .substringBefore("} else {")
        assertTrue(deviceRead.contains("prepareDeviceSpeech(message, session, selected)"))
        assertTrue(settings.contains("if (!live) initAI()"))
        assertTrue(settings.contains("showRunningConversation()"))
        assertTrue(chat.contains("if (!session.resumedWithoutReload) {\n            setHandsFreeEngaged(false)"))
    }

    @Test fun deletionRestoreAndTheServiceEndingReachAConversationWithNoScreen() {
        val deletion = source("preferences/chatdeletion/ChatDeletionCoordinator.kt")
        assertTrue(deletion.contains("ChatSessionRegistry.chatsDeleted(it)"))
        assertTrue(deletion.contains("HandsFreeRecoveryStore.chatsRemoved(app, it)"))
        assertTrue(deletion.contains("PreservedVoiceAudio.chatsDeleted(app, it)"))
        val restore = source("preferences/backup/ChatSetReplacementCoordinator.kt")
        assertTrue(restore.contains("ChatSessionRegistry.chatSetReplaced()"))
        assertTrue(restore.contains("HandsFreeRecoveryStore.chatsRemoved(appContext, null)"))
        assertTrue(source("service/HandsFreeService.kt").contains("ChatSessionRegistry.serviceEnded(it)"))
    }

    @Test fun anotherChatNeverStopsTheRunningConversationsServiceAndUsingTheMicHangsItUp() {
        val stop = body(chat, "fun stopHandsFreeService(reason: String) {")
        assertTrue(stop.contains("HandsFreeService.stop(this, owner)"))
        for (start in listOf("startRecognition(freshTurn: Boolean = true)", "startLocalWhisper()", "startWhisper()")) {
            val method = body(chat, "fun $start {")
            assertTrue(start, method.indexOf("hasRecordAudioPermission()") in 0 until method.indexOf("ChatSessionRegistry.microphoneWanted(this)"))
        }
    }

    @Test fun androidsRestartOfTheServiceOnlyAnnouncesTheInterruptionAndTakesNothing() {
        val service = source("service/HandsFreeService.kt")
        val restart = service.substringAfter("if (commandOwner == null || requestedOwner != commandOwner ||").substringBefore("owner = commandOwner")
        assertTrue(restart.contains("HandsFreeRecoveryNotice.postIfDue(this, conversationRunning = liveOwner ||"))
        for (taken in listOf("startForeground", "WakeLock", "wifiLock", "acquire")) assertFalse(taken, restart.contains(taken))
        assertTrue(service.contains("return START_STICKY"))
    }

    @Test fun theNextOpeningGoesToTheInterruptedChatAndItRecoversOnce() {
        assertTrue(source("ui/activities/MainActivity.kt").contains(
            "return interruptedHandsFreeChat() ?: lastUsedChat(preferences) ?: StartupDestination.BlankChat(pending)"))
        val recover = body(chat, "fun recoverInterruptedHandsFree() {")
        assertTrue(recover.indexOf("HandsFreeRecoveryStore.consume(this, state.interruptionId)") in 0 until recover.indexOf("startHandsFree("))
        assertTrue(recover.contains("HandsFreeRecoveryNotice.cancel(this)"))
        // Recovery never sends a message or calls the send path.
        for (send in listOf("prepareTypedTurn(", "parseMessage(", "generateResponse(", "onRetryClick("))
            assertFalse(send, recover.contains(send))
    }

    @Test fun anUnansweredLastMessageOffersRetryAndNothingResendsItByItself() {
        assertTrue(chat.contains("adapter?.setTrailingUserRetry(\n                    messages.lastOrNull()?.get(\"isBot\") == false"))
        val regenerate = body(chat, "override fun onRegenerate(position: Int) {")
        assertTrue(regenerate.contains("if (position == messages.lastIndex && !isAiCurrentlyBusy())"))
        val adapter = source("ui/adapters/chat/ChatAdapter.kt")
        assertTrue(adapter.contains("if (!isBot && isLast && trailingUserRetry)"))
    }

    @Test fun aSpokenTurnWithNoScreenIsCheckedAgainstTheWordsTheConversationHolds() {
        val parse = body(chat, "fun parseMessage(")
        assertTrue(parse.contains("composerText() == preparedTurn.rawMessage"))
        assertFalse(parse.contains("messageInput?.text?.toString() == preparedTurn.rawMessage"))
        assertTrue(body(chat, "fun submitRecognizedText(recognizedText: String) {").contains("setComposerText(recognizedText)"))
        val set = body(chat, "fun setComposerText(text: String) {")
        assertTrue(set.contains("heldComposerText = text"))
        assertTrue(chat.contains("private fun composerText(): String? = messageInput?.text?.toString() ?: heldComposerText"))
    }

    @Test fun closingAnotherChatNeverCancelsTheSharedOnDeviceCaptureOfARunningConversation() {
        val release = body(chat, "fun releaseConversation(serviceStopReason: String) {")
        assertTrue(release.contains("cancelOwnedWhisper()"))
        assertTrue(body(sessionFile, "internal fun cancelOwnedWhisper() {").contains("ChatSessionRegistry.ownsMicrophone(this)"))
        assertFalse(release.contains("ChatSessionRegistry.current()"))
    }

    @Test fun handsFreeEngagementBelongsToItsConversationAndAnotherChatNeverClearsIt() {
        // Behavior never reads the saved setting. Its one reader is the accessor
        // that diagnostic lines use, and nothing else calls that accessor.
        val accessor = "fun savedHandsFreeSetting(): Boolean = preferences?.getHandsFreeMode() == true"
        assertTrue(sessionFile.contains(accessor))
        assertFalse(chat.replace(accessor, "").contains("preferences?.getHandsFreeMode()"))
        val uses = chat.lines().filter { it.contains("savedHandsFreeSetting()") && !it.contains(accessor) }
        assertTrue(uses.isNotEmpty())
        assertTrue("only diagnostic lines report the saved setting", uses.all { it.trim().startsWith("\" handsFreePref=") })
        val engage = body(sessionFile, "internal fun setHandsFreeEngaged(engaged: Boolean) {")
        assertTrue(engage.contains("preferences?.setHandsFreeMode(ChatSessionRegistry.anyHandsFreeEngaged())"))
    }

    @Test fun aTurnThatNeedsTheScreenIsHeldUntilItsOwningChatCanShowTheExistingDialog() {
        val held = body(sessionFile, "private fun holdForScreen(")
        assertTrue(held.contains("heldComposerText = composerText()"))
        assertTrue(held.contains("pendingScreenDialog.hold(keepsSession = isHandsFreeEngaged(), show = show)"))
        assertFalse(held.contains("stopHandsFreeLoop(")); assertFalse(sessionFile.contains("turnNeedsTheScreen("))
        val warning = body(sessionFile, "private fun showRequestWarning(")
        assertTrue(warning.contains("screenVisible(shown)")); assertTrue(warning.contains("stamp == heldInputStamp()"))
        assertTrue(warning.contains("prepareTypedTurn(prepared.rawMessage)"))
    }

    @Test fun aParallelResponsesNotificationHangUpReachesItsChatsConversation() {
        assertTrue(file("ui/activities/ChatActivity.kt").readText().contains("override val conversationOwner get() = session.owner"))
        // The requests' keep-alive asks the linked screen, whose owner is the chat's conversation.
        val controller = file("ui/chat/parallel/ParallelChatController.kt").readText()
        assertTrue(controller.contains("keepAliveOwner = { created.screen?.conversationOwner }"))
        assertTrue(controller.contains("override val conversationOwner get() = host.conversationOwner"))
    }
}
