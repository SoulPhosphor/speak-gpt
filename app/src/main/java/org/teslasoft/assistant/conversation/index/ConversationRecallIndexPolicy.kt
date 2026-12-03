package org.teslasoft.assistant.conversation.index

/** Recovery may pause work, but user controls must not detach an active RAG path from indexing. */
object ConversationRecallIndexPolicy {
    fun requiresIndex(engine: String, recallEnabled: Boolean): Boolean =
        engine in setOf("associative", "both", "full") || recallEnabled
}
