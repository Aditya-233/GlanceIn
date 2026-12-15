package app.glancein.kiosk

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import java.util.Locale

class AudioFeedback(
    context: Context,
) {
    private var ttsReady = false
    private var tts: TextToSpeech? = null
    private val toneGenerator = runCatching {
        ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85)
    }.getOrNull()

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val langStatus = tts?.isLanguageAvailable(Locale.US) ?: TextToSpeech.LANG_NOT_SUPPORTED
                if (langStatus >= TextToSpeech.LANG_AVAILABLE) {
                    tts?.language = Locale.US
                    ttsReady = true
                }
            }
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
}
