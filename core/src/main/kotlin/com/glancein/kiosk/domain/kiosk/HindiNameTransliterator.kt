package com.glancein.kiosk.domain.kiosk

import java.util.Locale

object HindiNameTransliterator {
    private const val HALANT = '्'
    private val DEVANAGARI_RANGE = '\u0900'..'\u097F'

    private val COMMON_NAME_MAP = mapOf(
        "aditya" to "आदित्य",
        "rahul" to "राहुल",
        "rohan" to "रोहन",
        "rohit" to "रोहित",
        "mohit" to "मोहित",
        "sumit" to "सुमित",
        "amit" to "अमित",
        "ankit" to "अंकित",
        "arjun" to "अर्जुन",
        "karan" to "करण",
        "varun" to "वरुण",
        "tarun" to "तरुण",
        "vikram" to "विक्रम",
        "vivek" to "विवेक",
        "vikas" to "विकास",
        "vishal" to "विशाल",
        "nikhil" to "निखिल",
        "shubham" to "शुभम",
        "subham" to "शुभम",
        "siddharth" to "सिद्धार्थ",
        "abhishek" to "अभिषेक",
        "prashant" to "प्रशांत",
        "raghav" to "राघव",
        "gaurav" to "गौरव",
        "saurabh" to "सौरभ",
        "rishabh" to "ऋषभ",
        "aayush" to "आयुष",
        "ayush" to "आयुष",
        "piyush" to "पीयूष",
        "akash" to "आकाश",
        "aakash" to "आकाश",
        "aarav" to "आरव",
        "ishaan" to "ईशान",
        "deepak" to "दीपक",
        "sandeep" to "संदीप",
        "pradeep" to "प्रदीप",
        "manish" to "मनीष",
        "rajesh" to "राजेश",
        "rakesh" to "राकेश",
        "suresh" to "सुरेश",
        "ramesh" to "रमेश",
        "mahesh" to "महेश",
        "dinesh" to "दिनेश",
        "ganesh" to "गणेश",
        "mukesh" to "मुकेश",
        "pankaj" to "पंकज",
        "neeraj" to "नीरज",
        "dheeraj" to "धीरज",
        "suraj" to "सूरज",
        "ashish" to "आशीष",
        "harsh" to "हर्ष",
        "tushar" to "तुषार",
        "kartik" to "कार्तिक",
        "mayank" to "मयंक",
        "himanshu" to "हिमांशु",
        "sachin" to "सचिन",
        "nitin" to "नितिन",
        "sahil" to "साहिल",
        "kunal" to "कुणाल",
        "yash" to "यश",
        "dev" to "देव",
        "biswajit" to "बिस्वजीत",
        "priya" to "प्रिया",
        "priyanka" to "प्रियंका",
        "ananya" to "अनन्या",
        "aishwarya" to "ऐश्वर्या",
        "shreya" to "श्रेया",
        "neha" to "नेहा",
        "pooja" to "पूजा",
        "divya" to "दिव्या",
        "kavita" to "कविता",
        "aditi" to "अदिति",
        "shruti" to "श्रुति",
        "swati" to "स्वाति",
        "sakshi" to "साक्षी",
        "tanvi" to "तन्वी",
        "nandini" to "नंदिनी",
        "riya" to "रिया",
        "sneha" to "स्नेहा",
        "sharma" to "शर्मा",
        "verma" to "वर्मा",
        "patel" to "पटेल",
        "singh" to "सिंह",
        "kumar" to "कुमार",
        "gupta" to "गुप्ता",
        "joshi" to "जोशी",
        "mishra" to "मिश्रा",
        "tiwari" to "तिवारी",
        "yadav" to "यादव",
        "chauhan" to "चौहान",
        "nair" to "नायर",
        "reddy" to "रेड्डी",
        "rao" to "राव",
        "khan" to "खान",
        "ali" to "अली",
    )

    private val CONSONANT_TOKENS = listOf(
        "ksh" to "क्ष",
        "gya" to "ज्ञ",
        "jny" to "ज्ञ",
        "chh" to "छ",
        "kh" to "ख",
        "gh" to "घ",
        "ch" to "च",
        "jh" to "झ",
        "th" to "थ",
        "dh" to "ध",
        "ph" to "फ",
        "bh" to "भ",
        "sh" to "श",
        "k" to "क",
        "g" to "ग",
        "c" to "च",
        "j" to "ज",
        "z" to "ज़",
        "t" to "त",
        "d" to "द",
        "n" to "न",
        "p" to "प",
        "f" to "फ़",
        "b" to "ब",
        "m" to "म",
        "y" to "य",
        "r" to "र",
        "l" to "ल",
        "v" to "व",
        "w" to "व",
        "s" to "स",
        "h" to "ह",
        "q" to "क",
        "x" to "क्स",
    )

    private val VOWEL_INDEPENDENT = listOf(
        "aa" to "आ",
        "ee" to "ई",
        "ii" to "ई",
        "oo" to "ऊ",
        "uu" to "ऊ",
        "ai" to "ऐ",
        "au" to "औ",
        "ou" to "औ",
        "a" to "अ",
        "i" to "इ",
        "u" to "उ",
        "e" to "ए",
        "o" to "ओ",
    )

    private val VOWEL_MATRAS = listOf(
        "aa" to "ा",
        "ee" to "ी",
        "ii" to "ी",
        "oo" to "ू",
        "uu" to "ू",
        "ai" to "ै",
        "au" to "ौ",
        "ou" to "ौ",
        "a" to "",
        "i" to "ि",
        "u" to "ु",
        "e" to "े",
        "o" to "ो",
    )

    private val CONJUNCT_A_ENDINGS = listOf("tya", "dra", "tra", "shwa", "rya", "nya")

    fun resolveSpokenName(
        displayName: String,
        spokenNameOverride: String? = null,
    ): String {
        val override = spokenNameOverride?.trim()
        val source = if (!override.isNullOrEmpty()) override else displayName.trim()
        return transliterate(source)
    }

    fun transliterate(input: String): String {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || containsDevanagari(trimmed)) {
            return trimmed
        }
        return trimmed
            .split(Regex("\\s+"))
            .joinToString(" ") { word -> transliterateWord(word) }
    }

    private fun containsDevanagari(text: String): Boolean =
        text.any { it in DEVANAGARI_RANGE }

    private fun transliterateWord(word: String): String {
        val lower = word.lowercase(Locale.ROOT)
        COMMON_NAME_MAP[lower]?.let { return it }
        return transliteratePhonetic(lower, word)
    }

    private data class PhoneticStep(
        val consumed: Int,
        val text: String,
        val endsWithConsonant: Boolean,
    )

    private fun transliteratePhonetic(lower: String, original: String): String {
        val out = StringBuilder()
        var index = 0
        var afterConsonant = false

        while (index < lower.length) {
            val step = nextPhoneticStep(lower, original, index, afterConsonant)
            out.append(step.text)
            index += step.consumed
            afterConsonant = step.endsWithConsonant
        }
        return out.toString()
    }

    private fun nextPhoneticStep(
        lower: String,
        original: String,
        index: Int,
        afterConsonant: Boolean,
    ): PhoneticStep {
        val vowelTable = if (afterConsonant) VOWEL_MATRAS else VOWEL_INDEPENDENT
        val vowelMatch = matchToken(lower, index, vowelTable)
        val consMatch = if (vowelMatch == null) matchToken(lower, index, CONSONANT_TOKENS) else null
        return when {
            vowelMatch != null -> PhoneticStep(
                consumed = vowelMatch.first,
                text = resolveVowelText(lower, index, afterConsonant, vowelMatch),
                endsWithConsonant = false,
            )
            consMatch != null -> PhoneticStep(
                consumed = consMatch.first,
                text = if (afterConsonant) "$HALANT${consMatch.second}" else consMatch.second,
                endsWithConsonant = true,
            )
            else -> PhoneticStep(
                consumed = 1,
                text = original[index].toString(),
                endsWithConsonant = false,
            )
        }
    }

    private fun resolveVowelText(
        lower: String,
        index: Int,
        afterConsonant: Boolean,
        vowelMatch: Pair<Int, String>,
    ): String {
        val (tokenLen, mapped) = vowelMatch
        val isFinalShortA = afterConsonant &&
            tokenLen == 1 &&
            lower[index] == 'a' &&
            index + 1 == lower.length &&
            CONJUNCT_A_ENDINGS.none { lower.endsWith(it) }
        return if (isFinalShortA) "ा" else mapped
    }

    private fun matchToken(
        text: String,
        start: Int,
        table: List<Pair<String, String>>,
    ): Pair<Int, String>? {
        for ((roman, devanagari) in table) {
            if (text.startsWith(roman, startIndex = start)) {
                return roman.length to devanagari
            }
        }
        return null
    }
}
