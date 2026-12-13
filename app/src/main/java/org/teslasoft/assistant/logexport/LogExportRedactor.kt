package org.teslasoft.assistant.logexport

import org.json.JSONArray
import org.json.JSONObject

/** Export-specific credential pass. Existing diagnostic sanitizers truncate or remove payloads;
 * exporting needs their credential policy without losing stack traces or native metadata. */
class LogExportRedactor(secrets: Collection<String>) {
    private val exact = secrets.filter { it.isNotBlank() && it != "null" }.distinct().sortedByDescending { it.length }
    private val names = "(?:authorization|proxy-authorization|x-api-key|api[-_ ]?key|access[-_ ]?token|refresh[-_ ]?token|id[-_ ]?token|auth[-_ ]?token|session[-_ ]?token|token|password|passwd|client[-_ ]?secret|secret|credential|cookie|set-cookie)"
    private val field = Regex("""(?i)(["']?\b$names["']?\s*[:=]\s*)("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|[^\s,;&}\]]+)""")
    private val authHeader = Regex("""(?im)\b((?:proxy-)?authorization|cookie|set-cookie)\s*:\s*[^\r\n]+""")
    private val auth = Regex("""(?i)\b(Bearer|Basic)\s+[^\s"',;\]}]+""")
    private val key = Regex("""\b(?:sk-[A-Za-z0-9._-]{8,}|gh[pousr]_[A-Za-z0-9]{16,}|github_pat_[A-Za-z0-9_]{16,})""")
    private val pem = Regex("""(?s)-----BEGIN (?:[A-Z ]*PRIVATE KEY)-----.*?-----END (?:[A-Z ]*PRIVATE KEY)-----""")
    private val userInfo = Regex("""(https?://)[^/\s:@]+:[^/\s@]+@""", RegexOption.IGNORE_CASE)
    private val secretName = Regex("""(?i)^$names$""")

    fun text(value: String): String {
        var out = value
        exact.forEach { out = out.replace(it, "[redacted]") }
        out = pem.replace(out, "[redacted private key]")
        out = auth.replace(out) { it.groupValues[1] + " [redacted]" }
        out = authHeader.replace(out) { it.groupValues[1] + ": [redacted]" }
        out = field.replace(out) { it.groupValues[1] + "\"[redacted]\"" }
        out = key.replace(out, "[redacted]")
        return userInfo.replace(out) { it.groupValues[1] + "[redacted]@" }
    }

    fun json(value: JSONObject): JSONObject = JSONObject().apply {
        value.keys().forEach { name ->
            put(text(name), if (secretName.matches(name)) "[redacted]" else clean(value.get(name)))
        }
    }
    private fun clean(value: Any): Any = when (value) {
        is JSONObject -> json(value)
        is JSONArray -> JSONArray().apply { for (i in 0 until value.length()) put(clean(value.get(i))) }
        is String -> text(value)
        else -> value
    }
    fun record(record: ExportRecord) = record.copy(raw = record.raw?.let(::text),
        originalTimestamp = record.originalTimestamp?.let(::text), tag = record.tag?.let(::text), fields = record.fields?.let(::json))
}
