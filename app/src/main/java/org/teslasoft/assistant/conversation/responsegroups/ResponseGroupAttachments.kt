package org.teslasoft.assistant.conversation.responsegroups

/** Snapshot references protect original bytes even if the source Include has since been reduced/removed. */
object ResponseGroupAttachments {
    /** Null means unknown ownership: cleanup must preserve the existing files. */
    fun retainedHashes(messages: List<Map<String, Any>>, store: String): Set<String>? {
        val result = LinkedHashSet<String>()
        return if (visitRetained(messages) { kind, hash -> if (kind == store) result.add(hash) }) result else null
    }

    /** Discard both sets on an unreadable envelope, even if earlier rows were valid. */
    fun retainedMedia(messages: List<Map<String, Any>>): Pair<Set<String>, Set<String>>? {
        val images = HashSet<String>()
        val pdfs = HashSet<String>()
        val valid = visitRetained(messages) { kind, hash ->
            when (kind) {
                "image" -> images.add(hash)
                "pdf" -> pdfs.add(hash)
            }
        }
        return if (valid) images to pdfs else null
    }

    private inline fun visitRetained(messages: List<Map<String, Any>>, add: (String, String) -> Unit): Boolean {
        for (row in messages) {
            when (val read = ResponseGroupCodec.read(row)) {
                ResponseGroupRead.Absent -> Unit
                is ResponseGroupRead.Valid -> for (part in read.group.input.parts) {
                    val file = part.attachment ?: continue
                    add(file.store, file.fileName.substringBeforeLast('.'))
                }
                else -> return false
            }
        }
        return true
    }

    fun of(message: Map<String, Any>): List<ResponseAttachment> =
        (ResponseGroupCodec.read(message) as? ResponseGroupRead.Valid)?.group?.input?.parts
            ?.mapNotNull { it.attachment }.orEmpty()
}
