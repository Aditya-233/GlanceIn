package app.glancein.kiosk

import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.util.Log
import java.util.Locale

internal data class VoiceSelectionResult(
    val ready: Boolean,
    val supportsHindiScript: Boolean,
)

internal object TtsVoiceSelector {
    private const val TAG = "GlanceInAudio"
    val HI_IN_LOCALE: Locale = Locale.forLanguageTag("hi-IN")
    val EN_IN_LOCALE: Locale = Locale.forLanguageTag("en-IN")

    val PREFERRED_HI_IN_MALE_VOICES = listOf(
        "hi-in-x-hie-local",
        "hi-in-x-hid-local",
        "hi-in-x-hie-network",
        "hi-in-x-hid-network",
    )

    val PREFERRED_EN_IN_MALE_VOICES = listOf(
        "en-in-x-end-local",
        "en-in-x-ene-local",
        "en-in-x-end-network",
        "en-in-x-ene-network",
    )

    fun configureEngine(
        engine: TextToSpeech,
        pitch: Float,
        speechRate: Float,
    ): VoiceSelectionResult {
        val availableVoices = runCatching { engine.voices }.getOrNull().orEmpty()
        val chosenVoice = pickPreferredVoice(availableVoices)
        return applySelection(engine, availableVoices, chosenVoice, pitch, speechRate, allowHindiLocale = true)
    }

    fun configureEnglishFallback(
        engine: TextToSpeech,
        pitch: Float,
        speechRate: Float,
    ): VoiceSelectionResult {
        val availableVoices = runCatching { engine.voices }.getOrNull().orEmpty()
        val chosenVoice = pickPreferredEnglishVoice(availableVoices)
        return applySelection(engine, availableVoices, chosenVoice, pitch, speechRate, allowHindiLocale = false)
    }

    fun hasInstalledHindiVoice(engine: TextToSpeech): Boolean {
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        return voices.any {
            it.locale.language == HI_IN_LOCALE.language &&
                it.locale.country == "IN" &&
                isInstalled(it) &&
                !it.isNetworkConnectionRequired
        }
    }

    private fun applySelection(
        engine: TextToSpeech,
        availableVoices: Set<Voice>,
        chosenVoice: Voice?,
        pitch: Float,
        speechRate: Float,
        allowHindiLocale: Boolean,
    ): VoiceSelectionResult {
        var selectedLocale: Locale? = null
        if (chosenVoice != null && engine.setVoice(chosenVoice) == TextToSpeech.SUCCESS) {
            selectedLocale = chosenVoice.locale
        }
        if (selectedLocale == null) {
            val candidates = if (allowHindiLocale) {
                listOf(HI_IN_LOCALE, EN_IN_LOCALE, Locale.ENGLISH, Locale.US)
            } else {
                listOf(EN_IN_LOCALE, Locale.ENGLISH, Locale.US)
            }
            selectedLocale = candidates.firstOrNull { locale ->
                engine.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE &&
                    engine.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE
            }
        }
        val activeLocale = engine.voice?.locale ?: selectedLocale
        val supportsHindi = activeLocale?.language == HI_IN_LOCALE.language
        engine.setPitch(pitch)
        engine.setSpeechRate(speechRate)
        if (Log.isLoggable(TAG, Log.INFO)) {
            val indianVoices = availableVoices.filter { it.locale.country == "IN" }
            Log.i(TAG, "Available IN voices: ${indianVoices.map { "${it.name}(${it.locale})" }}")
            Log.i(TAG, "Selected TTS voice=${engine.voice?.name} locale=$activeLocale hi=$supportsHindi")
        }
        return VoiceSelectionResult(
            ready = selectedLocale != null,
            supportsHindiScript = supportsHindi,
        )
    }

    fun pickPreferredVoice(availableVoices: Set<Voice>): Voice? {
        val installedHindi = pickMatchingVoice(availableVoices, PREFERRED_HI_IN_MALE_VOICES, requireInstalled = true)
            ?: availableVoices
                .filter { it.locale.language == HI_IN_LOCALE.language && it.locale.country == "IN" && isInstalled(it) }
                .minByOrNull { voiceSortScore(it) }
        val installedEnglish = pickPreferredEnglishVoice(availableVoices)
        val uninstalledHindi = pickMatchingVoice(availableVoices, PREFERRED_HI_IN_MALE_VOICES, requireInstalled = false)
        return installedHindi ?: installedEnglish ?: uninstalledHindi
    }

    private fun pickPreferredEnglishVoice(availableVoices: Set<Voice>): Voice? {
        val preferred = pickMatchingVoice(availableVoices, PREFERRED_EN_IN_MALE_VOICES, requireInstalled = true)
            ?: pickMatchingVoice(availableVoices, PREFERRED_EN_IN_MALE_VOICES, requireInstalled = false)
        val anyEnIn = availableVoices
            .filter { it.locale.language == EN_IN_LOCALE.language && it.locale.country == "IN" }
            .minByOrNull { voiceSortScore(it) }
        return preferred ?: anyEnIn
    }

    private fun pickMatchingVoice(
        availableVoices: Set<Voice>,
        preferredNames: List<String>,
        requireInstalled: Boolean,
    ): Voice? = preferredNames.firstNotNullOfOrNull { name ->
        availableVoices.firstOrNull {
            it.name == name && (!requireInstalled || isInstalled(it))
        }
    }

    private fun isInstalled(voice: Voice): Boolean =
        !voice.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)

    private fun voiceSortScore(voice: Voice): Int {
        val installedPenalty = if (isInstalled(voice)) 0 else 4
        val networkPenalty = if (voice.isNetworkConnectionRequired) 2 else 0
        val isMale = isMaleLabel(voice.name) || voice.features.any(::isMaleLabel)
        return installedPenalty + networkPenalty + if (isMale) 0 else 1
    }

    private fun isMaleLabel(label: String): Boolean =
        label.contains("male", ignoreCase = true) && !label.contains("female", ignoreCase = true)
}
