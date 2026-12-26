package org.teslasoft.assistant.ui.activities
import android.app.Application
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class ChatSessionOwnershipTest {
    private val app get() = RuntimeEnvironment.getApplication()
    @Test fun attachingAScreenAndClosingAnotherChatNeverTransfersMicrophoneOwnership() {
        val a = ChatSession(app).apply { chatId = "a"; setHandsFreeEngaged(true) }; val b = ChatSession(app).apply { chatId = "b" }
        try {
            ChatSessionRegistry.microphoneWanted(a); a.attachScreen(Robolectric.buildActivity(ChatActivity::class.java).get(), alreadyRunning = true)
            b.cancelAllAiActivity("fixture stop in B"); b.releaseConversation("fixture close B"); b.close()
            assertTrue(ChatSessionRegistry.ownsMicrophone(a)); assertTrue(a.isHandsFreeEngaged()); assertFalse(a.closed)
        } finally { a.close(); b.close() }
    }
    private fun heldSession() = ChatSession(app).apply {
        chatId = "held-turn"; preferences = org.teslasoft.assistant.preferences.Preferences.getPreferences(app, chatId); setHandsFreeEngaged(true)
    }
    @Test fun aScreenlessSpokenTurnNeedingTheLengthDialogKeepsEveryWordWithoutSendingOrStopping() {
        val session = heldSession(); val words = "x".repeat(org.teslasoft.assistant.util.MessageLengthLimit.MAX_CHARACTERS + 1)
        try {
            session.submitRecognizedText(words); assertEquals(words, session.heldComposerText); assertTrue(session.pendingScreenDialog.waiting)
            assertTrue(session.isHandsFreeEngaged()); assertFalse(session.closed); assertFalse(session.providerRequestDispatched); assertTrue(session.messages.isEmpty())
        } finally { session.close() }
    }
    @Test fun hangUpPreservesTheHeldSpokenTurnEvenAfterAnotherChatTakesTheMicrophone() {
        val session = heldSession(); val next = ChatSession(app).apply { chatId = "next" }
        val words = "x".repeat(org.teslasoft.assistant.util.MessageLengthLimit.MAX_CHARACTERS + 1)
        try {
            ChatSessionRegistry.microphoneWanted(session); session.submitRecognizedText(words); session.cancelAllAiActivity("notification Hang Up", keepHeldWords = true)
            ChatSessionRegistry.microphoneWanted(next); session.endWithoutScreen("late service callback")
            assertEquals(words, session.heldComposerText); assertTrue(session.pendingScreenDialog.waiting); assertFalse(session.isHandsFreeEngaged()); assertFalse(session.closed)
            assertSame(session, ChatSessionRegistry.continuing(session.chatId)); assertTrue(ChatSessionRegistry.ownsMicrophone(next))
            assertFalse(session.providerRequestDispatched); assertTrue(session.messages.isEmpty())
        } finally { session.close(); next.close() }
    }
    @Test fun aHeldTurnsChangedWordsOrSettingsCannotCommitContextOrSendTheOldRequest() {
        val mutations: List<(ChatSession) -> Unit> = listOf({ it.heldComposerText = "edited words" }, { it.prefix = "changed prefix" }, { it.model = "changed-model" })
        for (change in mutations) {
            val session = heldSession()
            try {
                session.heldComposerText = "held words"; var contextCommits = 0
                val prepared = ChatActivity.PreparedRegularTurn(
                    rawMessage = "held words", storedMessage = session.prefix + "held words" + session.endSeparator,
                    modelFacingMessage = "held words", pendingIncludes = emptyList(), manualMemoryIds = emptyList(),
                    selectedModel = session.model, selectedEndpointId = session.preferences!!.getApiEndpointId().orEmpty(),
                    request = com.aallam.openai.api.chat.ChatCompletionRequest(com.aallam.openai.api.model.ModelId("model"), emptyList()),
                    payload = org.teslasoft.assistant.util.FrozenChatPayload("model", emptyList(), 100, null, null, null, null, null, null),
                    activeMemoryReferences = emptyList(), contextDecision = org.teslasoft.assistant.util.ModelContextDecision.Send,
                    nativePdfs = emptyList(), commitContext = { contextCommits++ })
                change(session); session.commitPreparedTurn(prepared)
                assertEquals(0, contextCommits); assertFalse(session.providerRequestDispatched); assertTrue(session.messages.isEmpty())
            } finally { session.close() }
        }
    }
    @Test fun aNotificationTapDeliveredToAnotherChatOpensTheExplicitDestinationWithoutClosingThatChat() {
        val other = ChatSession(app).apply { chatId = "other" }
        val controller = Robolectric.buildActivity(ChatActivity::class.java)
        val activity = controller.get().apply { session = other }
        try {
            controller.newIntent(Intent(app, ChatActivity::class.java).putExtra("chatId", "owning-chat").setFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP))
            val routed = org.robolectric.Shadows.shadowOf(activity).nextStartedActivity
            assertEquals("owning-chat", routed.getStringExtra("chatId")); assertEquals(0, routed.flags)
            assertFalse(other.closed); assertFalse(activity.isFinishing)
            controller.newIntent(Intent().putExtra("chatId", "other")); assertNull(org.robolectric.Shadows.shadowOf(activity).nextStartedActivity)
        } finally { other.close() }
    }
    @Test fun aReplacementViewKeepsTheHeldWordsAndOwnerAndRetiresOnlyItsOldView() {
        val owner = ChatSession(app).apply { chatId = "same"; heldComposerText = "all my words" }
        val first = Robolectric.buildActivity(ChatActivity::class.java).get().apply { session = owner }
        val replacement = Robolectric.buildActivity(ChatActivity::class.java).get().apply { session = owner }
        try {
            ChatSessionRegistry.microphoneWanted(owner); owner.attachScreen(first, false); owner.attachScreen(replacement, true)
            assertTrue(first.isFinishing); assertFalse(replacement.isFinishing); assertEquals("all my words", owner.heldComposerText)
            assertSame(replacement, owner.screen); assertTrue(ChatSessionRegistry.ownsMicrophone(owner)); assertFalse(owner.closed)
        } finally { owner.close() }
    }
    @Test fun aQueuedActionFromAClosedSessionCannotCancelLaterWorkForItsChat() {
        val old = ChatSession(app).apply { chatId = "same" }; val action = old.owner.putInto(Intent(ChatActivity.ACTION_HANG_UP)); old.close()
        val queuedWork = SupervisorJob(); old.parseMessageScope = CoroutineScope(queuedWork + Dispatchers.Main)
        try { old.hangUpReceiver.onReceive(app, action); assertTrue(queuedWork.isActive); assertFalse(old.cancelState) }
        finally { queuedWork.cancel() }
    }
    @Test fun transientImageCardsAreOwnedByTheSessionEvenWithNoScreen() {
        val session = heldSession()
        try {
            session.showImageProgressCard(); session.showImageProgressCard()
            assertEquals(1, session.messages.count { it[org.teslasoft.assistant.ui.adapters.chat.ChatAdapter.KEY_IMAGE_PROGRESS] == true })
            session.removeImageProgressCard(); assertTrue(session.messages.isEmpty())
            session.showImageConfirmationCard("a red fox"); session.showImageConfirmationCard("a red fox")
            assertEquals(1, session.messages.count { it[org.teslasoft.assistant.ui.adapters.chat.ChatAdapter.KEY_IMAGE_CONFIRMATION] == true })
            session.removeImageConfirmationCard(); assertTrue(session.messages.isEmpty())
        } finally { session.close() }
    }
    @Test fun aScreenlessCancelledReplyRetainsItsPartialWordsAndTerminalStatus() {
        val session = heldSession()
        val state = org.teslasoft.assistant.preferences.MessageCompletionState
        session.messages.add(hashMapOf("isBot" to true, "message" to "partial reply", state.KEY_STATE to state.STREAMING))
        try {
            session.applyCancelledReplyPlan(org.teslasoft.assistant.ui.chat.CancelledReplyTerminal.plan(
                userStop = true, destroying = false, replyStarted = true, requestDispatched = true, screenClosedReason = "fixture"))
            assertEquals("partial reply", session.messages.single()["message"])
            assertEquals(state.STOPPED, session.messages.single()[state.KEY_STATE])
        } finally { session.close() }
    }
    @Test fun aScreenlessImageFailureKeepsItsCauseAndProviderDetail() {
        val session = heldSession()
        val metadata = org.teslasoft.assistant.imagegen.GeneratedImageMetadata(
            imageId = "image", fileHash = null, mimeType = null, width = null, height = null,
            endpointId = "endpoint", modelId = "model", prompt = "a red fox", description = null,
            createdAt = 1L, status = "failed", failureCode = "PROVIDER_ERROR")
        try {
            session.appendImageGenerationFailure(org.teslasoft.assistant.imagegen.ImageGenerationJobRegistry.Terminal.Failed(
                org.teslasoft.assistant.imagegen.ImageErrorCause.PROVIDER_ERROR, metadata, "fixture provider error"))
            val row = session.messages.single()
            assertEquals(org.teslasoft.assistant.preferences.MessageCompletionState.FAILED, row[org.teslasoft.assistant.preferences.MessageCompletionState.KEY_STATE])
            assertTrue(row[org.teslasoft.assistant.preferences.MessageCompletionState.KEY_ERROR_TEXT].toString().contains("fixture provider error"))
            assertTrue(row.containsKey(org.teslasoft.assistant.imagegen.GeneratedImageMetadata.KEY))
        } finally { session.close() }
    }

    @Test fun anotherChatsNotificationCannotCancelThisChatsPreparationOrReadback() {
        val owner = ChatSession(app).apply { chatId = "a" }; val other = ChatSession(app).apply { chatId = "b" }; val preparation = SupervisorJob()
        try {
            other.parseMessageScope = CoroutineScope(preparation + Dispatchers.Main); other.handsFreeReadbackExpected = true
            val action = owner.owner.putInto(Intent(ChatActivity.ACTION_HANG_UP)); other.hangUpReceiver.onReceive(app, action)
            assertTrue(preparation.isActive); assertTrue(other.handsFreeReadbackExpected); assertFalse(other.closed)
            val reopened = ChatSession(app).apply { chatId = "a" }
            try { reopened.handsFreeReadbackExpected = true; reopened.hangUpReceiver.onReceive(app, action); assertTrue(reopened.handsFreeReadbackExpected) }
            finally { reopened.close() }
        } finally { preparation.cancel(); owner.close(); other.close() }
    }

    /** Through Android's delivery, not by calling the receiver: the notification's Hang Up must reach its conversation. */
    @Test fun theNotificationsHangUpBroadcastIsDeliveredToItsOwnConversationOnly() {
        val session = ChatSession(app).apply { chatId = "hang-up-delivery" }; val other = ChatSession(app).apply { chatId = "another-chat" }
        try {
            session.listenForHangUp(); other.listenForHangUp()
            session.handsFreeReadbackExpected = true; other.handsFreeReadbackExpected = true
            val hangUp = session.owner.putInto(Intent(ChatActivity.ACTION_HANG_UP).setPackage(app.packageName))
            assertTrue("the receiver's filter accepts the owner's intent",
                org.teslasoft.assistant.conversation.voice.SessionOwner.filterFor(ChatActivity.ACTION_HANG_UP)
                    .match(app.contentResolver, hangUp, false, "test") >= 0)
            app.sendBroadcast(hangUp)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertFalse("Hang Up reached its conversation", session.handsFreeReadbackExpected)
            assertTrue("with no screen, Hang Up ends the conversation", session.closed)
            assertTrue("another chat's conversation is untouched", other.handsFreeReadbackExpected); assertFalse(other.closed)
        } finally { session.close(); other.close() }
    }

    /** With no screen there is no progress view: a turn being prepared or received still counts as busy. */
    @Test fun aQueuedSpokenTurnWaitsForAScreenlessRequestToFinish() {
        val session = ChatSession(app).apply { chatId = "screenless-busy" }
        val reply = SupervisorJob()
        try {
            assertFalse("idle with nothing running", session.isAiCurrentlyBusy())
            session.requestPreparationInProgress = true
            assertTrue("a request being prepared", session.isAiCurrentlyBusy())
            session.requestPreparationInProgress = false
            session.replyJob = reply
            assertTrue("a reply being received", session.isAiCurrentlyBusy())
            session.submitRecognizedTextWhenIdle("the next thing I said")
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3))
            assertTrue("the queued turn waits", session.messages.isEmpty()); assertFalse(session.providerRequestDispatched)
            reply.cancel()
            assertFalse("idle once the reply ends", session.isAiCurrentlyBusy())
        } finally { reply.cancel(); session.close() }
    }

    @Test fun aScreenlessReplyWithoutAContextHelperFailureDoesNotInventAWaitingDialog() {
        val session = heldSession()
        try {
            ChatSession::class.java.getDeclaredMethod("showPendingContextHelperFailure").apply {
                isAccessible = true
                invoke(session)
            }
            assertFalse(session.pendingScreenDialog.waiting)
        } finally { session.close() }
    }

    /** A reply read when it arrives, from its speaker button and by recovery is the same spoken text. */
    @Test fun theSpokenTextOfAStoredReplyMatchesTheReplyAsItArrived() {
        val session = ChatSession(app)
        val global = org.teslasoft.assistant.preferences.GlobalPreferences.getPreferences(app)
        val before = global.getReadFormattingLanguage()
        try {
            for (readFormatting in listOf(true, false)) {
                global.setReadFormattingLanguage(readFormatting)
                assertEquals("read formatting=$readFormatting", session.toSpokenText("The answer."), session.toSpokenText("The answer.\n"))
            }
        } finally { global.setReadFormattingLanguage(before); session.close() }
    }

    @Test fun hangUpDuringPostWarningMemoryRevalidationCancelsBeforeCommitOrDispatch() {
        val session = heldSession()
        try {
            session.heldComposerText = "Where is the cabin key?"
            var contextCommits = 0
            val delivery = org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery(
                prompt = "Saved memories:\n- Cabin key under the flowerpot.",
                chatId = session.chatId,
                selectionQueries = listOf("Where is the cabin key?")
            )
            val prepared = ChatActivity.PreparedRegularTurn(
                rawMessage = "Where is the cabin key?",
                storedMessage = session.prefix + "Where is the cabin key?" + session.endSeparator,
                modelFacingMessage = "Where is the cabin key?",
                pendingIncludes = emptyList(),
                manualMemoryIds = emptyList(),
                selectedModel = session.model,
                selectedEndpointId = session.preferences!!.getApiEndpointId().orEmpty(),
                request = com.aallam.openai.api.chat.ChatCompletionRequest(
                    com.aallam.openai.api.model.ModelId("model"),
                    listOf(
                        com.aallam.openai.api.chat.ChatMessage(com.aallam.openai.api.chat.ChatRole.System, delivery.prompt!!),
                        com.aallam.openai.api.chat.ChatMessage(com.aallam.openai.api.chat.ChatRole.User, "Where is the cabin key?")
                    )
                ),
                payload = org.teslasoft.assistant.util.FrozenChatPayload("model", emptyList(), 100, null, null, null, null, null, null),
                activeMemoryReferences = emptyList(),
                contextDecision = org.teslasoft.assistant.util.ModelContextDecision.Send,
                nativePdfs = emptyList(),
                commitContext = { contextCommits++ },
                savedMemoryDelivery = delivery
            )

            session.revalidatePreparedTurnAfterWarning(prepared, hasFullImages = false, continueToVision = false)
            assertTrue("revalidation enters preparation state", session.requestPreparationInProgress)
            assertNotNull("revalidation uses parseMessageScope", session.parseMessageScope)
            // Hanging up cancels parseMessageScope immediately before commitPreparedTurn can run.
            session.killAllProcesses()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

            assertFalse("preparation cleared on hang-up", session.requestPreparationInProgress)
            assertEquals("no side effects committed", 0, contextCommits)
            assertFalse("nothing dispatched to provider", session.providerRequestDispatched)
            assertTrue("no message committed to chat", session.messages.isEmpty())
        } finally { session.close() }
    }
}
