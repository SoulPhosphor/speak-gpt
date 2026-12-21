package org.teslasoft.assistant.preferences.documents

import java.util.UUID
import kotlinx.serialization.json.*

/** The transferable identity is the document ID. A local chat owner never travels. */
internal object DocumentArchive {
    const val KEY = "editable_documents_v1"

    data class Version(val revision: Long, val time: Long, val author: DocumentAuthor, val text: String)
    data class Entry(val id: String, val title: String, val access: DocumentAccess, val versions: List<Version>)

    fun encode(entries: List<Entry>): String = buildJsonArray {
        for (entry in entries) addJsonObject {
            put("id", entry.id)
            put("title", entry.title)
            put("access", entry.access.name)
            putJsonArray("versions") {
                for (version in entry.versions) addJsonObject {
                    put("revision", version.revision)
                    put("time", version.time)
                    put("author", version.author.name)
                    put("text", version.text)
                }
            }
        }
    }.toString()

    private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.also { require(it.isString) }.content

    fun decode(data: String): List<Entry> {
        val seen = mutableSetOf<String>()
        return Json.parseToJsonElement(data).jsonArray.map { element ->
            val obj = element.jsonObject
            val id = obj.string("id")
            require(UUID.fromString(id).toString() == id && seen.add(id))
            val versions = obj.getValue("versions").jsonArray.map {
                val row = it.jsonObject
                Version(row.getValue("revision").jsonPrimitive.long, row.getValue("time").jsonPrimitive.long,
                    DocumentAuthor.valueOf(row.string("author")), row.string("text"))
            }
            require(versions.size in 1..4 && versions.last().revision > 0 &&
                versions.first().revision < Long.MAX_VALUE &&
                versions.zipWithNext().all { (a, b) -> a.revision - 1 == b.revision })
            Entry(id, obj.string("title"), DocumentAccess.valueOf(obj.string("access")), versions)
        }.also { require(it.isNotEmpty()) }
    }
}
