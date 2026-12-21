package org.teslasoft.assistant.preferences.documents

import org.teslasoft.assistant.preferences.includes.GoogleExport

/** Keep the wider ordinary attachment picker independent from editable copies. */
internal object EditableFormats {
    private val markdown = setOf("text/markdown", "text/x-markdown", "text/plain")
    val pickerTypes get() = (markdown + GoogleExport.DOCX_MIME + GoogleExport.NATIVE_DOCUMENT).toTypedArray()

    fun accepts(extension: String, mime: String?): Boolean {
        val type = mime.orEmpty().substringBefore(';').trim().lowercase()
        val unspecified = type.isEmpty() || type == "application/octet-stream"
        return when (extension.lowercase()) {
            "txt" -> unspecified || type == "text/plain"
            "md", "markdown" -> unspecified || type in markdown
            "docx" -> unspecified || type == GoogleExport.DOCX_MIME
            else -> false
        }
    }
}
