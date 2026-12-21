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

package org.teslasoft.assistant.preferences.includes

import org.json.JSONArray
import org.json.JSONObject

/**
 * One attached item ("include") in a chat — a document or an image. See
 * `document-includes-plan.md` for the current design.
 *
 * The ladder (heaviest to lightest) is FULL -> CONDENSED -> ARTIFACT, and it
 * a condensed text document can be explicitly reattached. Nothing automatic changes
 * an include's form.
 *
 * One record carries two views of the same item, deliberately:
 *  - the MUTABLE side ([form], [condensedText], [artifactLine]) is what gets
 *    sent to the model today, and it changes as the user condenses/removes;
 *  - the SNAPSHOT side ([sentTokens]) records what this item weighed when the
 *    message carrying it was sent, so the transcript's own record of that
 *    turn never rewrites itself under the user.
 *
 * Documents keep their extracted text in [fullText]. Images carry no text in
 * FULL form; their bytes live on disk (referenced by [imageFileHash]) and are
 * loaded at Send time as a separate content part. When an image is Reduced,
 * the model-written description replaces the bytes in future turns and the
 * file on disk is deleted.
 */
data class ChatInclude(
    val id: String,
    val fileName: String,
    val kind: IncludeKind,
    val form: IncludeForm,
    /**
     * Extracted text for documents. Empty for images in FULL form; a Reduced
     * image's description lives in [condensedText] like any other condensed
     * include.
     */
    val fullText: String,
    /** User-visible/editable condensed text; null until the user condenses. */
    val condensedText: String? = null,
    /** Very short bookmark; null until the user removes the item. */
    val artifactLine: String? = null,
    /** Which size notice (if any) this item must display. */
    val notice: IncludeNotice = IncludeNotice.None,
    /** Token estimate recorded when this item was first sent (0 if unsent). */
    val sentTokens: Int = 0,
    /**
     * Opaque hash of the document-provider URI, used only to prevent selecting
     * the exact same source twice for one pending message. Cleared on Send so
     * chat history retains no source-location evidence.
     */
    val sourceFingerprint: String? = null,
    /** Hash-based file name (without extension) of the on-disk image, or null
     *  for a document, or null once the image has been reduced/removed and its
     *  bytes deleted. */
    val imageFileHash: String? = null,
    /** MIME type of the on-disk image ("image/jpeg" or "image/png"), or null
     *  for a document. Recorded so the outbound data-URL wrapper does not have
     *  to guess from the extension every turn. */
    val imageMimeType: String? = null,
    /** Pixel width of the transmitted (post-downsample) image, or 0 for a
     *  document. Drives the ~N tokens estimate; also displayed in Details. */
    val imageWidth: Int = 0,
    /** Pixel height of the transmitted (post-downsample) image, or 0. */
    val imageHeight: Int = 0,
    /** Content hash of an app-owned PDF copy. Deliberately separate from image storage. */
    val pdfFileHash: String? = null,
    /** Always application/pdf while [pdfFileHash] is live. */
    val pdfMimeType: String? = null,
    /** Size of the original app-owned PDF bytes. */
    val pdfByteSize: Long = 0L,
    /** Number of pages discovered while validating the PDF, or zero when unavailable. */
    val pdfPageCount: Int = 0,
    /** Completed local text fallback, cached by content hash and mirrored here for portability. */
    val pdfFallbackText: String? = null,
    /** How [pdfFallbackText] was produced. */
    val pdfFallbackProvenance: PdfFallbackProvenance? = null
) {
    /** Estimated tokens of what would be SENT for this include right now. */
    fun currentTokens(): Int = when {
        // A FULL image is sent as bytes, not text; the estimate is dimension-based.
        form == IncludeForm.FULL && kind.isImage() ->
            IncludeTextPolicy.estimateImageTokens(imageWidth, imageHeight)
        else -> IncludeTextPolicy.estimateTokens(modelText())
    }

    /**
     * Exactly the text the model should receive INLINE for this include.
     *
     * A FULL image has no inline text — the caller emits an image content part
     * for it separately. A CONDENSED image (Reduced) delivers its description
     * as text like any other condensed include. An ARTIFACT delivers only the
     * bookmark line.
     */
    fun modelText(): String = when {
        form == IncludeForm.FULL && (kind.isImage() || kind == IncludeKind.PDF) -> ""
        form == IncludeForm.FULL -> fullText
        form == IncludeForm.CONDENSED -> condensedText ?: fullText
        else -> artifactLine ?: IncludeTextPolicy.fallbackArtifactLine(fileName)
    }

    /** Whether this form is eligible for the pending composer strip. */
    fun showsInStrip(): Boolean = form != IncludeForm.ARTIFACT

    /** True while the include's bytes-on-disk still need to accompany a send. */
    fun hasLiveImageBytes(): Boolean =
        kind.isImage() && form == IncludeForm.FULL && !imageFileHash.isNullOrEmpty()

    /** True while the original PDF is the canonical payload for this include. */
    fun hasLivePdfBytes(): Boolean =
        kind == IncludeKind.PDF && form == IncludeForm.FULL && !pdfFileHash.isNullOrEmpty()

    /** Snapshot this pending include into sent history without its source key. */
    fun forSentMessage(): ChatInclude =
        copy(sentTokens = currentTokens(), sourceFingerprint = null)

    /**
     * The include after its image bytes are gone (Reduce or Remove has run).
     * Clears the on-disk reference so a stale hash can never resurface as an
     * unreachable image part on a later turn.
     */
    fun withoutImageBytes(): ChatInclude = copy(
        imageFileHash = null,
        imageMimeType = null,
        imageWidth = 0,
        imageHeight = 0
    )

    /** Clear only the original PDF representation after a successful state transition. */
    fun withoutPdfBytes(): ChatInclude = copy(
        pdfFileHash = null,
        pdfMimeType = null,
        pdfByteSize = 0L,
        pdfPageCount = 0,
        pdfFallbackText = null,
        pdfFallbackProvenance = null
    )

    fun canReattach() = form == IncludeForm.CONDENSED && !kind.isImage() &&
        kind != IncludeKind.PDF && fullText.isNotBlank()

    fun reattached(): ChatInclude {
        require(canReattach())
        return copy(form = IncludeForm.FULL, condensedText = null, artifactLine = null)
    }

    fun reminder(line: String?): ChatInclude = copy(
        form = IncludeForm.ARTIFACT, artifactLine = line, fullText = "",
        condensedText = null, sourceFingerprint = null, notice = IncludeNotice.None
    ).withoutPdfBytes().withoutImageBytes()

    private fun sanitized(): ChatInclude = if (form == IncludeForm.ARTIFACT && !kind.isImage() &&
        kind != IncludeKind.PDF) reminder(artifactLine) else this

    fun toJson(): JSONObject = sanitized().serialize()

    private fun serialize(): JSONObject = JSONObject().apply {
        put(KEY_ID, id)
        put(KEY_NAME, fileName)
        put(KEY_KIND, kind.key)
        put(KEY_FORM, form.key)
        put(KEY_FULL, fullText)
        if (condensedText != null) put(KEY_CONDENSED, condensedText)
        if (artifactLine != null) put(KEY_ARTIFACT, artifactLine)
        if (notice != IncludeNotice.None) put(KEY_NOTICE, notice.encode())
        if (sentTokens > 0) put(KEY_SENT_TOKENS, sentTokens)
        if (sourceFingerprint != null) put(KEY_SOURCE_FINGERPRINT, sourceFingerprint)
        if (imageFileHash != null) put(KEY_IMAGE_FILE_HASH, imageFileHash)
        if (imageMimeType != null) put(KEY_IMAGE_MIME_TYPE, imageMimeType)
        if (imageWidth > 0) put(KEY_IMAGE_WIDTH, imageWidth)
        if (imageHeight > 0) put(KEY_IMAGE_HEIGHT, imageHeight)
        if (pdfFileHash != null) put(KEY_PDF_FILE_HASH, pdfFileHash)
        if (pdfMimeType != null) put(KEY_PDF_MIME_TYPE, pdfMimeType)
        if (pdfByteSize > 0L) put(KEY_PDF_BYTE_SIZE, pdfByteSize)
        if (pdfPageCount > 0) put(KEY_PDF_PAGE_COUNT, pdfPageCount)
        if (pdfFallbackText != null) put(KEY_PDF_FALLBACK_TEXT, pdfFallbackText)
        if (pdfFallbackProvenance != null) put(KEY_PDF_FALLBACK_PROVENANCE, pdfFallbackProvenance.key)
    }

    companion object {
        private const val KEY_ID = "id"
        private const val KEY_NAME = "name"
        private const val KEY_KIND = "kind"
        private const val KEY_FORM = "form"
        private const val KEY_FULL = "full"
        private const val KEY_CONDENSED = "condensed"
        private const val KEY_ARTIFACT = "artifact"
        private const val KEY_NOTICE = "notice"
        private const val KEY_SENT_TOKENS = "sentTokens"
        private const val KEY_SOURCE_FINGERPRINT = "sourceFingerprint"
        private const val KEY_IMAGE_FILE_HASH = "imageFileHash"
        private const val KEY_IMAGE_MIME_TYPE = "imageMimeType"
        private const val KEY_IMAGE_WIDTH = "imageWidth"
        private const val KEY_IMAGE_HEIGHT = "imageHeight"
        private const val KEY_PDF_FILE_HASH = "pdfFileHash"
        private const val KEY_PDF_MIME_TYPE = "pdfMimeType"
        private const val KEY_PDF_BYTE_SIZE = "pdfByteSize"
        private const val KEY_PDF_PAGE_COUNT = "pdfPageCount"
        private const val KEY_PDF_FALLBACK_TEXT = "pdfFallbackText"
        private const val KEY_PDF_FALLBACK_PROVENANCE = "pdfFallbackProvenance"

        fun fromJson(o: JSONObject): ChatInclude? {
            val id = o.optString(KEY_ID).takeIf { it.isNotEmpty() } ?: return null
            return ChatInclude(
                id = id,
                fileName = o.optString(KEY_NAME),
                kind = IncludeKind.fromKey(o.optString(KEY_KIND)),
                form = IncludeForm.fromKey(o.optString(KEY_FORM)),
                fullText = o.optString(KEY_FULL),
                condensedText = if (o.has(KEY_CONDENSED)) o.optString(KEY_CONDENSED) else null,
                artifactLine = if (o.has(KEY_ARTIFACT)) o.optString(KEY_ARTIFACT) else null,
                notice = IncludeNotice.decode(o.optString(KEY_NOTICE)),
                sentTokens = o.optInt(KEY_SENT_TOKENS, 0),
                sourceFingerprint = if (o.has(KEY_SOURCE_FINGERPRINT)) {
                    o.optString(KEY_SOURCE_FINGERPRINT).takeIf { it.isNotEmpty() }
                } else {
                    null
                },
                imageFileHash = if (o.has(KEY_IMAGE_FILE_HASH)) {
                    o.optString(KEY_IMAGE_FILE_HASH).takeIf { it.isNotEmpty() }
                } else null,
                imageMimeType = if (o.has(KEY_IMAGE_MIME_TYPE)) {
                    o.optString(KEY_IMAGE_MIME_TYPE).takeIf { it.isNotEmpty() }
                } else null,
                imageWidth = o.optInt(KEY_IMAGE_WIDTH, 0),
                imageHeight = o.optInt(KEY_IMAGE_HEIGHT, 0),
                pdfFileHash = o.optString(KEY_PDF_FILE_HASH).takeIf { it.isNotEmpty() },
                pdfMimeType = o.optString(KEY_PDF_MIME_TYPE).takeIf { it.isNotEmpty() },
                pdfByteSize = o.optLong(KEY_PDF_BYTE_SIZE, 0L),
                pdfPageCount = o.optInt(KEY_PDF_PAGE_COUNT, 0),
                pdfFallbackText = if (o.has(KEY_PDF_FALLBACK_TEXT)) {
                    o.optString(KEY_PDF_FALLBACK_TEXT)
                } else null,
                pdfFallbackProvenance = PdfFallbackProvenance.fromKey(
                    o.optString(KEY_PDF_FALLBACK_PROVENANCE)
                )
            ).sanitized()
        }

        fun listToJson(items: List<ChatInclude>): String {
            val arr = JSONArray()
            for (i in items) arr.put(i.toJson())
            return arr.toString()
        }

        /** Tolerant of anything malformed — a bad record is skipped, never
         *  allowed to take the whole list (or the chat) down with it. */
        fun listFromJson(raw: String?): List<ChatInclude> {
            if (raw.isNullOrBlank()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                val out = ArrayList<ChatInclude>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    fromJson(o)?.let { out.add(it) }
                }
                out
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
}

/** File type of an include — drives which icon its row shows and how the
 *  format label ("TXT", "JPEG", …) appears in transcript rows. */
enum class IncludeKind(val key: String) {
    TXT("txt"),
    JSON("json"),
    MARKDOWN("md"),
    CSV("csv"),
    DOCX("docx"),
    XLSX("xlsx"),
    PDF("pdf"),
    JPEG("jpeg"),
    PNG("png");

    /** True when this kind is a picture rather than a text document. Callers
     *  branch on this instead of naming each image kind. */
    fun isImage(): Boolean = this == JPEG || this == PNG

    companion object {
        fun fromKey(key: String?): IncludeKind =
            entries.firstOrNull { it.key == key } ?: TXT

        /** Maps a file name's extension to a kind, or null if unsupported.
         *  Image extensions map to the format we actually store on disk after
         *  import (HEIC is converted to JPEG at import time, so no HEIC kind). */
        fun fromFileName(fileName: String): IncludeKind? =
            when (fileName.substringAfterLast('.', "").lowercase()) {
                "txt" -> TXT
                "json" -> JSON
                "md", "markdown" -> MARKDOWN
                "csv" -> CSV
                "docx" -> DOCX
                "xlsx" -> XLSX
                "pdf" -> PDF
                "jpg", "jpeg" -> JPEG
                "png" -> PNG
                else -> null
            }
    }
}

/** Provenance of a complete, page-ordered local PDF text fallback. */
enum class PdfFallbackProvenance(val key: String) {
    EMBEDDED_TEXT("embedded_text"),
    OCR("ocr"),
    MIXED("mixed");

    companion object {
        fun fromKey(key: String?): PdfFallbackProvenance? =
            entries.firstOrNull { it.key == key }
    }
}

/** Which rung of the ladder an include currently sits on. */
enum class IncludeForm(val key: String) {
    FULL("full"),
    CONDENSED("condensed"),
    ARTIFACT("artifact");

    companion object {
        fun fromKey(key: String?): IncludeForm =
            entries.firstOrNull { it.key == key } ?: FULL
    }
}

/**
 * A size notice attached to an include, shown as persistent inline text under
 * its row (never a toast). Carries the numbers needed to format the current
 * wording without recomputing anything.
 */
sealed class IncludeNotice {
    data object None : IncludeNotice()

    /** Too large — only the beginning was included. */
    data class Truncated(val tokens: Int) : IncludeNotice()

    /** Oversized spreadsheet — header + [sentRows] of [totalRows]. */
    data class CsvTrimmed(val sentRows: Int, val totalRows: Int) : IncludeNotice()

    /**
     * Oversized multi-worksheet workbook. Carries the worksheet count as
     * well as the row counts, because "500 of 47,000 rows" alone would not
     * tell the user that the workbook had more than one worksheet in it.
     */
    data class WorkbookTrimmed(
        val sheets: Int,
        val sentRows: Int,
        val totalRows: Int
    ) : IncludeNotice()

    fun encode(): String = when (this) {
        is None -> ""
        is Truncated -> "trunc:$tokens"
        is CsvTrimmed -> "csv:$sentRows:$totalRows"
        is WorkbookTrimmed -> "wb:$sheets:$sentRows:$totalRows"
    }

    companion object {
        fun decode(raw: String?): IncludeNotice {
            if (raw.isNullOrEmpty()) return None
            val parts = raw.split(":")
            return try {
                when (parts[0]) {
                    // Older prereleases persisted this redundant warning.
                    // The visible token estimate already states the size.
                    "large" -> None
                    "trunc" -> Truncated(parts[1].toInt())
                    "csv" -> CsvTrimmed(parts[1].toInt(), parts[2].toInt())
                    "wb" -> WorkbookTrimmed(
                        parts[1].toInt(), parts[2].toInt(), parts[3].toInt()
                    )
                    else -> None
                }
            } catch (_: Exception) {
                None
            }
        }
    }
}
