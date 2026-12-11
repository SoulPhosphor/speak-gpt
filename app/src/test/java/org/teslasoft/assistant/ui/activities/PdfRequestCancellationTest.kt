package org.teslasoft.assistant.ui.activities

import android.app.Application
import android.view.View
import kotlinx.coroutines.Job
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class PdfRequestCancellationTest {
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun stopReplacesThePreviousReplyHandlerAndAllowsAnotherSendWithoutRestarting() {
        val session = ChatSession(app)
        try {
            var oldReplyStops = 0
            session.setProgressStop { oldReplyStops++ }
            val first = session.beginRequestPreparation()
            session.heldComposerText = "keep these words"
            session.protectedRequestPdfHashes.add("first-file")
            val oldStop = session.progressStop!!
            oldStop.onClick(View(app))
            assertTrue(first.coroutineContext[Job]!!.isCancelled)
            assertFalse(session.requestPreparationInProgress)
            assertEquals(0, oldReplyStops)
            assertEquals("keep these words", session.heldComposerText)
            assertTrue(session.protectedRequestPdfHashes.isEmpty())
            assertFalse(session.providerRequestDispatched)
            assertTrue(session.messages.isEmpty())

            val next = session.beginRequestPreparation()
            session.protectedRequestPdfHashes.add("next-file")
            oldStop.onClick(View(app))
            assertTrue("old Stop cannot cancel the next send", next.coroutineContext[Job]!!.isActive)
            assertTrue(session.requestPreparationInProgress)
            assertEquals(setOf("next-file"), session.protectedRequestPdfHashes)
            session.progressStop!!.onClick(View(app))
            assertTrue(next.coroutineContext[Job]!!.isCancelled)
            assertFalse(session.requestPreparationInProgress)
        } finally { session.killAllProcesses(); session.close() }
    }

    @Test fun stopDuringConversionUsesTheCurrentJobAndEndsAnyHandsFreeConversation() {
        for (voice in listOf(false, true)) {
            val session = ChatSession(app)
            try {
                session.setHandsFreeEngaged(voice)
                session.beginRequestPreparation()
                val files = listOf(pdf("first"), pdf("second"))
                val job = Job()
                var removed: String? = null
                val conversion = PdfSendConversion(files, job) { include ->
                    removed = include.id
                    session.cancelPdfConversion(files, include)
                }
                conversion.progress = conversion.progress.update(0, 1, 1).update(1, 0, 1)
                session.pdfSendConversion = conversion
                session.progressStop!!.onClick(View(app))
                assertEquals("second", removed)
                assertTrue(job.isCancelled)
                assertNull(session.pdfSendConversion)
                assertFalse(session.requestPreparationInProgress)
                assertFalse(session.isHandsFreeEngaged())
                assertFalse(session.providerRequestDispatched)
            } finally { session.killAllProcesses(); session.close() }
        }
    }

    @Test fun stoppingPreparationBeforeThePdfDialogAlsoEndsHandsFree() {
        val session = ChatSession(app)
        try {
            session.setHandsFreeEngaged(true)
            val preparation = session.beginRequestPreparation()
            session.progressStop!!.onClick(View(app))
            assertTrue(preparation.coroutineContext[Job]!!.isCancelled)
            assertFalse(session.isHandsFreeEngaged())
            assertFalse(session.requestPreparationInProgress)
        } finally { session.killAllProcesses(); session.close() }
    }

    @Test fun closingOrDeletingAConversationCancelsItsConversion() {
        for (delete in listOf(false, true)) {
            val session = ChatSession(app)
            val job = Job()
            session.pdfSendConversion = PdfSendConversion(listOf(pdf("test")), job) { error("not a user Cancel") }
            try {
                if (delete) session.retireRunningWorkForDeletion() else session.close()
                assertTrue(job.isCancelled)
                assertNull(session.pdfSendConversion)
            } finally { session.close() }
        }
    }

    @Test fun cancellingAnUnsentPdfPersistsRemovalAndKeepsTheDraftAndOtherAttachments() {
        val session = ChatSession(app).apply {
            chatId = "pdf-cancel-draft"
            preferences = org.teslasoft.assistant.preferences.Preferences.getPreferences(app, chatId)
            heldComposerText = "keep my typed message"
            pendingIncludes = arrayListOf(pdf("cancel-this"), pdf("keep-this"))
        }
        val activity = org.robolectric.Robolectric.buildActivity(ChatActivity::class.java).get()
        activity.session = session
        try {
            assertTrue(session.savePendingIncludes(synchronous = true))
            activity.removePdfAfterCancelledConversion("cancel-this")
            assertEquals(listOf("keep-this"), session.pendingIncludes.map { it.id })
            assertEquals("keep my typed message", session.heldComposerText)
            assertEquals(listOf("keep-this"), org.teslasoft.assistant.preferences.includes.ChatInclude
                .listFromJson(session.preferences!!.getPendingIncludes()).map { it.id })
            assertTrue(session.messages.isEmpty())
            assertFalse(session.providerRequestDispatched)
        } finally { session.close() }
    }

    @Test fun aConversionWaitsForANewScreensThemeAndWindowBeforeShowing() {
        val activity = org.robolectric.Robolectric.buildActivity(ChatActivity::class.java).get()
        val conversion = PdfSendConversion(listOf(pdf("test")), Job()) { error("not cancelled") }
        try {
            // attachScreen runs before super.onCreate and before palette application.
            // Showing a Material dialog here would use an unprepared window/theme.
            conversion.show(activity)
            assertNull(org.robolectric.shadows.ShadowDialog.getLatestDialog())
        } finally { conversion.detach(); conversion.job.cancel() }
    }

    private fun pdf(id: String) = org.teslasoft.assistant.preferences.includes.ChatInclude(
        id = id, fileName = "$id.pdf", kind = org.teslasoft.assistant.preferences.includes.IncludeKind.PDF,
        form = org.teslasoft.assistant.preferences.includes.IncludeForm.FULL, fullText = "",
        pdfFileHash = id, pdfPageCount = 1
    )
}
