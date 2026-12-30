package com.glancein.kiosk.domain.kiosk

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class HindiNameTransliteratorTest {
    @Test
    fun resolvesCommonEnglishIndianNamesToDevanagari() {
        assertEquals("राहुल", HindiNameTransliterator.resolveSpokenName("Rahul"))
        assertEquals("आदित्य", HindiNameTransliterator.resolveSpokenName("Aditya"))
        assertEquals("राहुल शर्मा", HindiNameTransliterator.resolveSpokenName("  Rahul   Sharma "))
        assertEquals("प्रियंका", HindiNameTransliterator.resolveSpokenName("Priyanka"))
    }

    @Test
    fun honorsExplicitSpokenNameOverrideAndDevanagariPassthrough() {
        assertEquals("आदित्य जी", HindiNameTransliterator.resolveSpokenName("Aditya", "  आदित्य जी "))
        assertEquals("रमेश", HindiNameTransliterator.resolveSpokenName("रमेश", null))
        assertEquals("राहुल", HindiNameTransliterator.resolveSpokenName("Rahul", "   "))
        assertEquals("", HindiNameTransliterator.transliterate("   "))
    }

    @Test
    fun transliteratesUnseenNamesPhonetically() {
        assertEquals("नव्नीत", HindiNameTransliterator.transliterate("Navneet"))
        assertEquals("करिश्मा", HindiNameTransliterator.transliterate("Karishma"))
        assertEquals("ईशा", HindiNameTransliterator.transliterate("Eesha"))
        assertEquals("प्रनव", HindiNameTransliterator.transliterate("Pranav"))
        assertEquals("शौर्य", HindiNameTransliterator.transliterate("Shaurya"))
        assertEquals("नरेन्द्र", HindiNameTransliterator.transliterate("Narendra"))
        assertEquals("आर्ति-2", HindiNameTransliterator.transliterate("Aarti-2"))
    }
}
