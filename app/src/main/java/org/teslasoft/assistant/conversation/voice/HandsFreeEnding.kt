package org.teslasoft.assistant.conversation.voice

/** The voice log's words for what ended a hands-free conversation. */
object HandsFreeEnding {

    const val HANG_UP_NOTIFICATION = "hang up notification"

    /** The cause when a stop button was pressed while the conversation was in [phase]. */
    fun stopPressedDuring(phase: HandsFreePhase): String = "stop button pressed during " + when (phase) {
        HandsFreePhase.LISTENING -> "listening"
        HandsFreePhase.TRANSCRIBING -> "transcription"
        HandsFreePhase.GENERATING -> "reply"
        HandsFreePhase.READING -> "readback"
    }

    fun logLine(cause: String): String = "Hands-free conversation ended through $cause."
}
