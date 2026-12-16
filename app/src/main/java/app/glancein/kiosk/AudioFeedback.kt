package app.glancein.kiosk

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import java.util.Locale

class AudioFeedback(context: Context) {
    private var ttsReady = false
    private var tts: TextToSpeech? = null
    private val toneGenerator = runCatching {
        ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85)
    }.getOrNull()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = selectLanguage()
            }
        }
    }

    // Prefer Indian English (en-IN): its phoneme rules pronounce Latin-spelled
    // Odia/Hindi names (Aditya, Biswajit, Priyanka) with Indian vowels instead of
    // Americanizing them. Falls back to en-US, then English, so speech never goes
    // silent on a device without the en-IN voice data installed.
    private fun selectLanguage(): Boolean {
        val engine = tts ?: return false
        val candidates = listOf(
            Locale.forLanguageTag("en-IN"),
            Locale.US,
            Locale.ENGLISH,
        )
        val languageSet = candidates.any { locale ->
            engine.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE &&
                engine.setLanguage(locale) >= TextToSpeech.LANG_AVAILABLE
        }
        if (languageSet) {
            selectPreferredMaleVoice(engine)
        }
        return languageSet
    }

    private fun selectPreferredMaleVoice(engine: TextToSpeech) {
        val availableVoices = runCatching { engine.voices }.getOrNull().orEmpty()
        val preferred = PREFERRED_MALE_VOICES.firstNotNullOfOrNull { name ->
            availableVoices.firstOrNull { it.name == name }
        }
        if (preferred != null) {
            engine.voice = preferred
        }
    }

    fun speakConfirmation(text: String) {
        toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 150)
        if (ttsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "glancein_tts")
        }
    }

    fun playErrorTone() {
        toneGenerator?.startTone(ToneGenerator.TONE_PROP_NACK, 200)
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        toneGenerator?.release()
    }

    private companion object {
        val PREFERRED_MALE_VOICES = listOf(
            "en-in-x-end-local",
            "en-in-x-ene-local",
            "en-in-x-end-network",
            "en-in-x-ene-network",
        )
    }
}
