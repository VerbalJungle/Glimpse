package org.glimpse.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class AiPayloadFormatterTest {

    @Test
    fun formatTextHandlesEmptyAndTrimmedPrefix() {
        assertEquals("Hello world", AiPayloadFormatter.formatText("", "  Hello world  "))
        assertEquals("Hello world", AiPayloadFormatter.formatText("   ", "Hello world"))
        assertEquals(
            "Explain concisely:\n\nHello world",
            AiPayloadFormatter.formatText("  Explain concisely: ", "  Hello world "),
        )
        assertEquals("", AiPayloadFormatter.formatText("Explain concisely:", "   "))
        assertEquals("", AiPayloadFormatter.formatText("", "   "))
    }
}
