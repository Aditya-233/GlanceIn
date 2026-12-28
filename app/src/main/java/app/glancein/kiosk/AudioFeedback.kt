package app.glancein.kiosk

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.media.audiofx.LoudnessEnhancer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

class AudioFeedback(context: Context) {
    private var ttsReady = false
    private var tts: TextToSpeech? = null
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val toneGenerator = runCatching {
        ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85)
    }.getOrNull()

    // Android caps stream volume at its max index, so extra loudness must come
    // from DSP gain. TTS renders into the global output mix (session 0) -- the
    // only session a booster can reach -- and the boost is enabled only while
    // an utterance is playing.
    private val loudnessEnhancer = runCatching {
        LoudnessEnhancer(OUTPUT_MIX_SESSION).apply {
            setTargetGain(VOICE_BOOST_MILLIBELS)
            enabled = false
        }
    }.getOrNull()
    private val utteranceCounter = AtomicInteger(0)

    @Volatile private var activeUtteranceId: String? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = selectLanguage()
            }
        }
        tts?.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    setVoiceBoostEnabled(utteranceId, true)
                }

                override fun onDone(utteranceId: String?) {
                    setVoiceBoostEnabled(utteranceId, false)
                }

                @Deprecated("Still abstract in the SDK; superseded by onError(String, int)")
                override fun onError(utteranceId: String?) {
                    setVoiceBoostEnabled(utteranceId, false)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    setVoiceBoostEnabled(utteranceId, false)
                }

                override fun onStop(utteranceId: String?, interrupt: Boolean) {
                    setVoiceBoostEnabled(utteranceId, false)
                }
            },
        )
        if (loudnessEnhancer == null) {
            Log.w(TAG, "LoudnessEnhancer unavailable; voice boost disabled")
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
            maximizeTtsStreamVolume()
            val utteranceId = UTTERANCE_ID_PREFIX + utteranceCounter.incrementAndGet()
            activeUtteranceId = utteranceId
            setVoiceBoostEnabled(utteranceId, true)
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        }
    }

    // STREAM_TTS is a hidden AudioManager constant (9); TTS output uses its own
    // stream, whose volume can sit below max independently of MUSIC. Reset it
    // to max before speaking so the system volume cannot silence the kiosk.
    private fun maximizeTtsStreamVolume() {
        val manager = audioManager ?: return
        runCatching {
            manager.setStreamVolume(
                STREAM_TTS_TYPE,
                manager.getStreamMaxVolume(STREAM_TTS_TYPE),
                AudioManager.FLAG_REMOVE_SOUND_AND_VIBRATE,
            )
        }.onFailure { error ->
            Log.w(TAG, "Failed to set TTS stream volume to max", error)
        }
    }

    internal fun setVoiceBoostEnabled(utteranceId: String?, enabled: Boolean) {
        if (utteranceId != activeUtteranceId) return
        if (!enabled) {
            activeUtteranceId = null
        }
        val effect = loudnessEnhancer ?: return
        runCatching { effect.enabled = enabled }.onFailure { error ->
            Log.w(TAG, "Failed to update voice boost enabled=$enabled", error)
        }
    }

    fun playErrorTone() {
        toneGenerator?.startTone(ToneGenerator.TONE_PROP_NACK, 200)
    }

    fun shutdown() {
        tts?.setOnUtteranceProgressListener(null)
        runCatching {
            loudnessEnhancer?.enabled = false
            loudnessEnhancer?.release()
        }.onFailure { error ->
            Log.w(TAG, "Failed to release loudness enhancer", error)
        }
        tts?.stop()
        tts?.shutdown()
        toneGenerator?.release()
    }

    private companion object {
        const val TAG = "GlanceInAudio"
        const val DEFAULT_PITCH = 1.0f
        const val DEFAULT_SPEECH_RATE = 1.0f

        // 5x amplitude = 20 * log10(5) ~= +14 dB, expressed in millibels.
        const val VOICE_BOOST_MILLIBELS = 1400
        const val OUTPUT_MIX_SESSION = 0
        const val STREAM_TTS_TYPE = 9
        const val UTTERANCE_ID_PREFIX = "glancein_tts_"
        val PREFERRED_MALE_VOICES = listOf(
            "en-in-x-end-local",
            "en-in-x-ene-local",
            "en-in-x-end-network",
            "en-in-x-ene-network",
        )
    }
}
