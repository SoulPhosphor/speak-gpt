package org.teslasoft.assistant.ui.activities

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.preferences.includes.ChatInclude
import org.teslasoft.assistant.preferences.includes.PdfAttachmentStore
import org.teslasoft.assistant.preferences.includes.PdfConversionProgress
import org.teslasoft.assistant.preferences.includes.PdfDeliveryPolicy
import org.teslasoft.assistant.preferences.includes.PdfFallbackExtractor
import org.teslasoft.assistant.preferences.includes.PdfCapability
import org.teslasoft.assistant.ui.util.PdfConversionDialog

/** A request's local conversion, independent of the Activity rendering it. */
internal class PdfSendConversion(
    val files: List<ChatInclude>,
    val job: Job,
    val cancel: (ChatInclude) -> Unit
) {
    val startedAt = SystemClock.elapsedRealtime()
    var progress = PdfConversionProgress(files.map { it.pdfPageCount.coerceAtLeast(1) })
    private var dialog: PdfConversionDialog? = null
    private var activity: ChatActivity? = null
    fun show(screen: ChatActivity?) {
        if (screen == null || screen.isFinishing || screen.isDestroyed ||
            !screen.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            detach()
            return
        }
        if (activity !== screen) {
            detach()
            activity = screen
            dialog = PdfConversionDialog(screen, startedAt) { cancel(files[progress.fileIndex]) }
        }
        dialog?.render(progress)
    }
    fun detach() { dialog?.dismiss(); dialog = null; activity = null }
}

/** Only PDFs requiring actual local work join the progress dialog. */
internal suspend fun ChatSession.preparePdfConversions(
    includes: List<ChatInclude>,
    resolved: ChatActivity.ResolvedPdfCapabilityCheck?
) {
    val files = includes.distinctBy { it.id }.filter { include ->
        include.hasLivePdfBytes() &&
            !PdfDeliveryPolicy.useNative(resolved?.routing?.provider,
                resolved?.capability ?: PdfCapability.UNKNOWN,
                PdfAttachmentStore.pdfFile(this, chatId, include)?.length() ?: 0L, include.pdfPageCount) &&
            !PdfFallbackExtractor.hasCachedText(this, chatId, include)
    }
    if (files.isEmpty()) return
    val conversion = PdfSendConversion(files, requireNotNull(currentCoroutineContext()[Job])) { include ->
        cancelPdfConversion(files, include)
    }
    try {
        withContext(Dispatchers.Main) {
            pdfSendConversion = conversion
            conversion.show(screen)
        }
        files.forEachIndexed { index, include ->
            currentCoroutineContext().ensureActive()
            withContext(Dispatchers.Main) {
                conversion.progress = conversion.progress.update(index, 0, include.pdfPageCount.coerceAtLeast(1))
                conversion.show(screen)
            }
            try {
                val result = PdfFallbackExtractor.extract(this, chatId, include) { done, total ->
                    withContext(Dispatchers.Main) {
                        currentCoroutineContext().ensureActive()
                        conversion.progress = conversion.progress.update(index, done, total)
                        conversion.show(screen)
                    }
                }
                withContext(Dispatchers.Main) {
                    conversion.progress = conversion.progress.update(index, result.pageCount, result.pageCount)
                    conversion.show(screen)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                throw ChatActivity.PdfPreparationException(include.fileName, e)
            }
        }
        currentCoroutineContext().ensureActive()
    } finally {
        withContext(NonCancellable + Dispatchers.Main) {
            conversion.detach()
            if (pdfSendConversion === conversion) pdfSendConversion = null
        }
    }
}

/** Install Stop before any preparation work can suspend, replacing the previous reply's action. */
internal fun ChatSession.beginRequestPreparation(): kotlinx.coroutines.CoroutineScope {
    requestPreparationInProgress = true
    val preparationScope = kotlinx.coroutines.CoroutineScope(Dispatchers.Main + turnFence.element())
    parseMessageScope = preparationScope
    setProgressStop {
        if (parseMessageScope === preparationScope && requestPreparationInProgress) {
            val conversion = pdfSendConversion
            if (conversion != null) {
                conversion.cancel(conversion.files[conversion.progress.fileIndex])
            } else {
                stopReplyFromProgress {
                    preparationScope.coroutineContext[Job]?.cancel()
                    requestPreparationInProgress = false
                    releaseRequestImagePayloads()
                    restoreUIState()
                }
            }
        }
    }
    return preparationScope
}

/** Both the dialog and send-ring Stop use the existing conversation-ending funnel. */
internal fun ChatSession.cancelPdfConversion(files: List<ChatInclude>, include: ChatInclude) {
    val active = pdfSendConversion ?: return
    // An old view never owns an attachment or controls from a later send.
    if (active.files !== files) return
    stopReplyFromProgress {
        userRequestedStop = true
        active.job.cancel()
        killAllProcesses()
        screen?.removePdfAfterCancelledConversion(include.id)
        restoreUIState()
    }
}
