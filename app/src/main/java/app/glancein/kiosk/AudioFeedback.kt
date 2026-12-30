package app.glancein.kiosk

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

class AudioFeedback(context: Context) {
    private var ttsReady = false
    private var supportsHindiScript = false
    private var tts: TextToSpeech? = null
    private val applicationContext = context.applicationContext
    private val audioManager = applicationContext.getSystemService(AudioManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val toneGenerator = runCatching {
        ToneGenerator(AudioManager.STREAM_NOTIFICATION, TONE_VOLUME)
    }.getOrNull()
    private val utteranceCounter = AtomicInteger(0)

    @Volatile
    private var activeUtteranceId: String? = null

    @Volatile
    private var pendingFallbackText: String? = null

    @Volatile
    private var pendingRetriedFallback = false

    init {
        initializeTts(useGoogleEngine = true)
    }

    private fun initializeTts(useGoogleEngine: Boolean) {
        val listener = TextToSpeech.OnInitListener { status ->
            if (status == TextToSpeech.SUCCESS) {
                attachUtteranceListener()
                val engine = tts
                if (engine != null) {
                    engine.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    val result = TtsVoiceSelector.configureEngine(engine, DEFAULT_PITCH, DEFAULT_SPEECH_RATE)
                    ttsReady = result.ready
                    supportsHindiScript = result.supportsHindiScript
                }
            } else if (useGoogleEngine) {
                Log.w(TAG, "Google TTS engine init failed (status=$status); falling back to default engine")
                mainHandler.post {
                    tts?.shutdown()
                    initializeTts(useGoogleEngine = false)
                }
            }
        }
        tts = if (useGoogleEngine) {
            TextToSpeech(applicationContext, listener, GOOGLE_TTS_ENGINE_PACKAGE)
        } else {
            TextToSpeech(applicationContext, listener)
        }
        attachUtteranceListener()
    }

    private fun attachUtteranceListener() {
        tts?.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    if (utteranceId == activeUtteranceId && Log.isLoggable(TAG, Log.INFO)) {
                        Log.i(TAG, "TTS speech started $utteranceId")
                    }
                }

                override fun onDone(utteranceId: String?) {
                    if (utteranceId == activeUtteranceId) {
                        activeUtteranceId = null
                        pendingFallbackText = null
                    }
                }

                @Deprecated("Still abstract in the SDK; superseded by onError(String, int)")
                override fun onError(utteranceId: String?) {
                    onSynthesisFailed(utteranceId)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    onSynthesisFailed(utteranceId)
                }

                override fun onStop(utteranceId: String?, interrupt: Boolean) {
                    if (utteranceId == activeUtteranceId) {
                        activeUtteranceId = null
                    }
                }
            },
        )
    }

    fun speakConfirmation(text: String, fallbackText: String = text) {
        toneGenerator?.startTone(ToneGenerator.TONE_PROP_ACK, 150)
        if (!ttsReady) return
        val engine = tts ?: return
        if (!supportsHindiScript && TtsVoiceSelector.hasInstalledHindiVoice(engine)) {
            val refreshed = TtsVoiceSelector.configureEngine(engine, DEFAULT_PITCH, DEFAULT_SPEECH_RATE)
            ttsReady = refreshed.ready
            supportsHindiScript = refreshed.supportsHindiScript
        }
        val spokenText = if (supportsHindiScript) text else fallbackText
        pendingFallbackText = fallbackText
        pendingRetriedFallback = !supportsHindiScript
        enqueueSpeak(spokenText)
    }

    private fun enqueueSpeak(spokenText: String) {
        setComfortableSpeakerVolume()
        val utteranceId = UTTERANCE_ID_PREFIX + utteranceCounter.incrementAndGet()
        activeUtteranceId = utteranceId
        val result = tts?.speak(spokenText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            Log.w(TAG, "TTS speak failed result=$result")
            activeUtteranceId = null
            pendingFallbackText = null
        }
    }

    internal fun onSynthesisFailed(utteranceId: String?) {
        if (utteranceId != activeUtteranceId) return
        val fallback = pendingFallbackText
        val engine = tts
        if (!pendingRetriedFallback && fallback != null && engine != null) {
            Log.w(TAG, "TTS speech failed utterance=$utteranceId; retrying with en-IN fallback")
            pendingRetriedFallback = true
            mainHandler.post {
                val res = TtsVoiceSelector.configureEnglishFallback(engine, DEFAULT_PITCH, DEFAULT_SPEECH_RATE)
                ttsReady = res.ready
                supportsHindiScript = res.supportsHindiScript
                if (ttsReady) {
                    enqueueSpeak(fallback)
                } else {
                    activeUtteranceId = null
                    pendingFallbackText = null
                }
            }
            return
        }
        Log.w(TAG, "TTS speech failed utterance=$utteranceId")
        activeUtteranceId = null
        pendingFallbackText = null
    }

    private fun setComfortableSpeakerVolume() {
        val manager = audioManager ?: return
        runCatching {
            val maxVol = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val targetVol = (maxVol * MEDIA_VOLUME_RATIO).roundToInt().coerceIn(1, maxVol)
            manager.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                targetVol,
                AudioManager.FLAG_REMOVE_SOUND_AND_VIBRATE,
            )
        }.onFailure { error ->
            Log.w(TAG, "Failed to set media stream volume", error)
        }
    }

    fun playErrorTone() {
        toneGenerator?.startTone(ToneGenerator.TONE_PROP_NACK, 200)
    }

    fun shutdown() {
        tts?.setOnUtteranceProgressListener(null)
        activeUtteranceId = null
        pendingFallbackText = null
        tts?.stop()
        tts?.shutdown()
        toneGenerator?.release()
    }

    private companion object {
        const val TAG = "GlanceInAudio"
        const val GOOGLE_TTS_ENGINE_PACKAGE = "com.google.android.tts"
        const val DEFAULT_PITCH = 0.96f
        const val DEFAULT_SPEECH_RATE = 0.94f
        const val TONE_VOLUME = 60
        const val MEDIA_VOLUME_RATIO = 0.85f
        const val UTTERANCE_ID_PREFIX = "glancein_tts_"
    }
}
