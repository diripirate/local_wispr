package com.diripirate.localwispr.service

import com.diripirate.localwispr.data.WisprSettings
import com.diripirate.localwispr.data.WritingStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class WritingStyleFormatterTest {

    @Test
    fun normalStylePreservesAllPunctuation() {
        val input = "¡Hola! ¿Cómo estás? Nos vemos mañana."
        assertEquals(input, WritingStyleFormatter.format(input, WritingStyle.NORMAL))
    }

    @Test
    fun informalStyleStripsOpeningMarksAndOnlyFinalPeriod() {
        assertEquals(
            "Hola! Cómo estás? Nos vemos mañana",
            WritingStyleFormatter.format("¡Hola! ¿Cómo estás? Nos vemos mañana.", WritingStyle.INFORMAL),
        )
        assertEquals(
            "Primera frase. Segunda frase",
            WritingStyleFormatter.format("Primera frase. Segunda frase.", WritingStyle.INFORMAL),
        )
    }

    @Test
    fun informalStylePreservesClosingQuestionExclamationAndEllipsis() {
        assertEquals("Vienes hoy?", WritingStyleFormatter.format("¿Vienes hoy?", WritingStyle.INFORMAL))
        assertEquals("Qué bien!", WritingStyleFormatter.format("¡Qué bien!", WritingStyle.INFORMAL))
        assertEquals("Bueno, ya veremos...", WritingStyleFormatter.format("Bueno, ya veremos...", WritingStyle.INFORMAL))
    }

    @Test
    fun perAppRulesResolveKnownPackagesAndFallbackToDefault() {
        val settings = WisprSettings(
            defaultWritingStyle = WritingStyle.NORMAL,
            appWritingStyleOverrides = mapOf(
                "whatsapp" to WritingStyle.INFORMAL,
                "telegram" to WritingStyle.INFORMAL,
                "gmail" to WritingStyle.NORMAL,
                "protonmail" to WritingStyle.NORMAL,
            ),
        )

        assertEquals(WritingStyle.INFORMAL, settings.writingStyleForPackage("com.whatsapp"))
        assertEquals(WritingStyle.INFORMAL, settings.writingStyleForPackage("com.whatsapp.w4b"))
        assertEquals(WritingStyle.INFORMAL, settings.writingStyleForPackage("org.telegram.messenger"))
        assertEquals(WritingStyle.NORMAL, settings.writingStyleForPackage("com.google.android.gm"))
        assertEquals(WritingStyle.NORMAL, settings.writingStyleForPackage("ch.protonmail.android"))
        assertEquals(WritingStyle.NORMAL, settings.writingStyleForPackage("com.example.otherapp"))
    }

    @Test
    fun appStyleOverridesRoundTripJson() {
        val original = mapOf(
            "whatsapp" to WritingStyle.INFORMAL,
            "outlook" to WritingStyle.NORMAL,
            "threema" to WritingStyle.INFORMAL,
        )
        val encoded = WisprSettings.encodeAppStyles(original)
        val decoded = WisprSettings.decodeAppStyles(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun formatterCapitalizesSentencesAndCleansStraySpacesInBothStyles() {
        assertEquals(
            "Hola, cómo estás? Todo bien! Nos vemos en google.com a las 3.5 horas.",
            WritingStyleFormatter.format(
                "hola , cómo estás ? todo bien ! nos vemos en google.com a las 3.5 horas .",
                WritingStyle.NORMAL,
            ),
        )
        assertEquals(
            "¿Cómo estás? ¡Qué bien!\nSegunda línea aquí.",
            WritingStyleFormatter.format(
                "¿cómo estás? ¡qué bien!\nsegunda línea aquí.",
                WritingStyle.NORMAL,
            ),
        )
        assertEquals(
            "Cómo estás? Qué bien!\nSegunda línea aquí",
            WritingStyleFormatter.format(
                "¿cómo estás? ¡qué bien!\nsegunda línea aquí.",
                WritingStyle.INFORMAL,
            ),
        )
    }
}
