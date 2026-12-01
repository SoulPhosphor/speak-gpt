package org.teslasoft.assistant.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject

/** The provider facts every reply path writes into its Error Log entry. */
class GenerationLogEntriesTest {
    @Test fun withNoEvidenceEveryProviderFactSaysNotReported() {
        val out = StringBuilder()
        GenerationLogEntries.appendProviderEvidence(out, null, "OpenRouter", null)
        assertEquals(
            "Attempt ID: Not Reported\n" +
                "Configured API Provider: OpenRouter\n" +
                "Actual Serving Model Provider: Not Reported\n" +
                "Outer HTTP Status: Not Reported\n" +
                "Embedded Provider Status: Not Reported\n" +
                "Provider Code: Not Reported\n" +
                "Provider Type: Not Reported\n" +
                "Provider Error Type: Not Reported\n" +
                "Content Filter Side: Not Reported\n" +
                "Finish Reason: Not Reported\n" +
                "Generation ID: Not Reported\n" +
                "Partial Content Characters: 0\n" +
                "Reasoning Characters Received: 0\n" +
                "Prompt Tokens: Not Reported\n" +
                "Completion Tokens: Not Reported\n" +
                "Total Tokens: Not Reported\n" +
                "Malformed Provider Payloads: 0\n" +
                "Outbound Request Fields: Not Reported\n" +
                "Provider Message: Not Reported",
            out.toString()
        )
    }

    @Test fun aRequestedProviderIsNamedOnlyWhenRoutingAskedForOne() {
        val out = StringBuilder()
        GenerationLogEntries.appendProviderEvidence(out, null, null, "Groq")
        assertEquals("Attempt ID: Not Reported\nConfigured API Provider: Not Reported\nRequested/Routed Model Provider: Groq\n",
            out.toString().lines().take(3).joinToString("\n", postfix = "\n"))

        fun favorite(type: String) = FavoriteModelObject("m", "e", routingType = type,
            selectedProvider = " Groq ", providerOrder = listOf("A", "", "B"))
        assertEquals("Groq", GenerationLogEntries.requestedRoutedProvider(favorite(FavoriteModelObject.ROUTING_ONLY)))
        assertEquals("A, B", GenerationLogEntries.requestedRoutedProvider(favorite(FavoriteModelObject.ROUTING_PREFERRED)))
        assertNull(GenerationLogEntries.requestedRoutedProvider(favorite(FavoriteModelObject.ROUTING_AUTOMATIC)))
        assertNull(GenerationLogEntries.requestedRoutedProvider(null))
    }
}
