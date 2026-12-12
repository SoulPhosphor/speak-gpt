/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/

package org.teslasoft.assistant.preferences.includes

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.pdf.SandboxedPdfLoader
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.coroutineContext
import kotlin.math.max

/** Incremental embedded-text/OCR fallback creation. No page bitmap survives its iteration. */
object PdfFallbackExtractor {
    private const val MIN_MEANINGFUL_CHARS = 12
    private const val MAX_RENDER_EDGE = 2200

    data class Completed(
        val text: String,
        val provenance: PdfFallbackProvenance,
        val pageCount: Int,
        val cacheHit: Boolean
    )

    fun hasCachedText(context: Context, chatId: String, include: ChatInclude): Boolean =
        include.pdfFileHash?.let { readCache(context, chatId, it) } != null

    suspend fun extract(
        context: Context, chatId: String, include: ChatInclude,
        onProgress: suspend (completedPages: Int, totalPages: Int) -> Unit = { _, _ -> }
    ): Completed =
        withContext(Dispatchers.IO) {
            val hash = requireNotNull(include.pdfFileHash) { "PDF bytes are no longer live" }
            readCache(context, chatId, hash)?.let { return@withContext it.copy(cacheHit = true) }
            val file = PdfAttachmentStore.pdfFile(context, chatId, include)
                ?.takeIf { it.isFile } ?: error("The original PDF is unavailable")

            coroutineContext.ensureActive()
            val output = ArrayList<String>(include.pdfPageCount)
            var usedEmbedded = false
            var usedOcr = false
            var recognizer: TextRecognizer? = null
            try {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                    PdfRenderer(descriptor).use { renderer ->
                        onProgress(0, renderer.pageCount)
                        withEmbeddedReader(context, file) { readEmbedded ->
                            for (index in 0 until renderer.pageCount) {
                                coroutineContext.ensureActive()
                                val nativeText = readEmbedded(index).trim()
                                val pageText = if (isMeaningful(nativeText)) {
                                    usedEmbedded = true
                                    nativeText
                                } else {
                                    usedOcr = true
                                    val pageRecognizer = recognizer ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).also { recognizer = it }
                                    renderer.openPage(index).use { page ->
                                        val scale = renderScale(page.width, page.height)
                                        val bitmap = Bitmap.createBitmap(
                                            max(1, (page.width * scale).toInt()),
                                            max(1, (page.height * scale).toInt()),
                                            Bitmap.Config.ARGB_8888
                                        )
                                        try {
                                            // PdfRenderer draws only the page content onto
                                            // the bitmap; an unfilled bitmap is transparent,
                                            // which the recognizer reads as black, hiding
                                            // dark text. Give the page a white background.
                                            bitmap.eraseColor(Color.WHITE)
                                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                            // ML Kit cannot cancel an in-flight page. Keep its bitmap
                                            // alive until that task finishes; the caller can already
                                            // cancel the send and use the composer meanwhile.
                                            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                                                pageRecognizer.process(InputImage.fromBitmap(bitmap, 0)).await().text.trim()
                                            }
                                        } finally {
                                            bitmap.recycle()
                                        }
                                    }
                                }
                                coroutineContext.ensureActive()
                                output += pageBlock(index + 1, pageText)
                                onProgress(index + 1, renderer.pageCount)
                            }
                        }
                    }
                }
            } finally {
                recognizer?.close()
            }
            val provenance = when {
                usedEmbedded && usedOcr -> PdfFallbackProvenance.MIXED
                usedEmbedded -> PdfFallbackProvenance.EMBEDDED_TEXT
                else -> PdfFallbackProvenance.OCR
            }
            if (output.none { block -> block.substringAfter('\n').any { it.isLetterOrDigit() } }) {
                error("No readable text was found in the PDF")
            }
            val completed = Completed(output.joinToString("\n\n"), provenance, output.size, false)
            coroutineContext.ensureActive()
            writeCacheAtomically(context, chatId, hash, completed)
            completed
        }

    /** Stable page markers make mixed embedded/OCR output deterministic and explicit. */
    internal fun pageBlock(pageNumber: Int, text: String): String =
        "--- Page $pageNumber ---\n" + text.trim()

    internal fun isMeaningful(text: String): Boolean =
        text.count { it.isLetterOrDigit() } >= MIN_MEANINGFUL_CHARS

    /**
     * Render small pages at up to 3x for OCR clarity, while bounding oversized
     * pages so the longest bitmap edge never exceeds [MAX_RENDER_EDGE].
     */
    internal fun renderScale(width: Int, height: Int): Float =
        minOf(
            3f,
            MAX_RENDER_EDGE.toFloat() / max(width, height).coerceAtLeast(1)
        )

    /** Keep one sandbox document open, but read only the page currently being processed.
     * This avoids retaining a second whole-document text copy or delaying all OCR/progress
     * until every embedded page has been read. Rendering resolution remains unchanged.
     */
    private suspend fun <T> withEmbeddedReader(
        context: Context, file: File, block: suspend (suspend (Int) -> String) -> T
    ): T {
        val document = try {
            SandboxedPdfLoader(context, Dispatchers.IO).openDocument(Uri.fromFile(file), null)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }
        try {
            return block { index ->
                coroutineContext.ensureActive()
                try {
                    document?.getPageContent(index)?.textContents?.joinToString("\n") { it.text }.orEmpty()
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { "" } // Older platform extensions still use OCR.
            }
        } finally { document?.close() }
    }

    private fun readCache(context: Context, chatId: String, hash: String): Completed? {
        return try {
            val metadataFile = PdfAttachmentStore.fallbackMetadataFile(context, chatId, hash)
            if (!metadataFile.isFile) return null
            val metadata = JSONObject(metadataFile.readText())
            Completed(
                text = metadata.getString("text"),
                provenance = PdfFallbackProvenance.fromKey(metadata.optString("provenance")) ?: return null,
                pageCount = metadata.optInt("pageCount", 0),
                cacheHit = true
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun writeCacheAtomically(context: Context, chatId: String, hash: String, completed: Completed) {
        val metadataFile = PdfAttachmentStore.fallbackMetadataFile(context, chatId, hash)
        val metadataTemp = File.createTempFile("$hash-", ".json.tmp", metadataFile.parentFile)
        try {
            FileOutputStream(metadataTemp).use {
                it.write(JSONObject().put("provenance", completed.provenance.key)
                    .put("pageCount", completed.pageCount)
                    .put("text", completed.text).toString().toByteArray())
                it.fd.sync()
            }
            try {
                Files.move(
                    metadataTemp.toPath(), metadataFile.toPath(),
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: Exception) {
                Files.move(
                    metadataTemp.toPath(), metadataFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        } finally {
            metadataTemp.delete()
        }
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
        addOnFailureListener { if (continuation.isActive) continuation.resumeWithException(it) }
        addOnCanceledListener { continuation.cancel() }
    }
}
