package app.glancein.kiosk

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import android.util.Log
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
        // Override system tts_default_pitch (e.g. if user slider is high) so male voice stays natural.
        engine.setPitch(DEFAULT_PITCH)
        engine.setSpeechRate(DEFAULT_SPEECH_RATE)
        if (Log.isLoggable(TAG, Log.INFO)) {
            val enInVoices = availableVoices.filter { it.locale.language == "en" && it.locale.country == "IN" }
            Log.i(TAG, "Available en-IN voices: ${enInVoices.map { it.name }}")
            Log.i(TAG, "Selected TTS voice: ${preferred?.name ?: engine.voice?.name}")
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
        const val TAG = "GlanceInAudio"
        const val DEFAULT_PITCH = 1.0f
        const val DEFAULT_SPEECH_RATE = 1.0f
        val PREFERRED_MALE_VOICES = listOf(
            "en-in-x-end-local",
            "en-in-x-ene-local",
            "en-in-x-end-network",
            "en-in-x-ene-network",
        )
    }
}
