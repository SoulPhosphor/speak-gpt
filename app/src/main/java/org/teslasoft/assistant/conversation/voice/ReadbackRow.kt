package org.teslasoft.assistant.conversation.voice

/** The saved reply a readback reads, so its audio and progress belong to that reply. */
object ReadbackRow {
    /**
     * The latest assistant row when [message] is its text. A reply is stored
     * with one trailing line break that the text handed to readback lacks,
     * so that line break is not compared.
     */
    fun of(messages: List<Map<String, Any>>, message: String): Map<String, Any>? =
        messages.lastOrNull { it["isBot"] == true }
            ?.takeIf { it["message"]?.toString()?.removeSuffix("\n") == message.removeSuffix("\n") }
}
