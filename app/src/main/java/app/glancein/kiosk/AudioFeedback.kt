package app.glancein.kiosk

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.sqrt

class AudioFeedback(context: Context) {
    private var ttsReady = false
    private var tts: TextToSpeech? = null
    private val applicationContext = context.applicationContext
    private val audioManager = applicationContext.getSystemService(AudioManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val toneGenerator = runCatching {
        ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85)
    }.getOrNull()
    private val utteranceCounter = AtomicInteger(0)

    @Volatile private var activeUtteranceId: String? = null
    private var pendingUtteranceFile: File? = null
    private var mediaPlayer: MediaPlayer? = null

    init {
        tts = TextToSpeech(applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = selectLanguage()
            }
        }
        tts?.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    onSynthesisStarted(utteranceId)
                }

                override fun onDone(utteranceId: String?) {
                    onSynthesisDone(utteranceId)
                }

                @Deprecated("Still abstract in the SDK; superseded by onError(String, int)")
                override fun onError(utteranceId: String?) {
                    onSynthesisFailed(utteranceId)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    onSynthesisFailed(utteranceId)
                }

                override fun onStop(utteranceId: String?, interrupt: Boolean) {
                    onSynthesisFailed(utteranceId)
                }
            },
        )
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
            availableVoices.firstOrNull { name == it.name }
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
        if (!ttsReady) return
        stopCurrentPlayback()
        maximizeMediaStreamVolume()
        val utteranceId = UTTERANCE_ID_PREFIX + utteranceCounter.incrementAndGet()
        val outputFile = File(applicationContext.cacheDir, utteranceId + WAV_EXTENSION)
        activeUtteranceId = utteranceId
        pendingUtteranceFile = outputFile
        val result = tts?.synthesizeToFile(text, null, outputFile, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            Log.w(TAG, "TTS synthesizeToFile failed result=$result")
            clearPendingUtterance()
        }
    }

    internal fun onSynthesisStarted(utteranceId: String?) {
        if (utteranceId != activeUtteranceId) return
        if (Log.isLoggable(TAG, Log.INFO)) {
            Log.i(TAG, "TTS synthesis started $utteranceId")
        }
    }

    internal fun onSynthesisDone(utteranceId: String?) {
        if (utteranceId != activeUtteranceId) return
        val file = pendingUtteranceFile
        if (file == null) {
            activeUtteranceId = null
            return
        }
        mainHandler.post { playBoostedFile(file) }
    }

    internal fun onSynthesisFailed(utteranceId: String?) {
        if (utteranceId != activeUtteranceId) return
        Log.w(TAG, "TTS synthesis failed utterance=$utteranceId")
        clearPendingUtterance()
    }

    // Synthesize to a WAV and amplify the PCM samples in-app before playback.
    // This bypasses the device audio-HAL loudness effect, whose gain was
    // observed to have no audible effect on TTS output on the kiosk phones.
    private fun playBoostedFile(file: File) {
        val boosted = runCatching { amplifyWavInPlace(file, VOICE_AMPLITUDE_GAIN) }.getOrDefault(false)
        if (!boosted) {
            Log.w(TAG, "WAV boost skipped; playing synthesized speech unamplified")
        }
        val player = MediaPlayer()
        mediaPlayer = player
        runCatching {
            player.apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    releaseMediaPlayer()
                    clearPendingUtterance()
                }
                setOnErrorListener { _, _, _ ->
                    Log.w(TAG, "TTS playback failed")
                    releaseMediaPlayer()
                    clearPendingUtterance()
                    true
                }
                prepare()
                start()
            }
        }.onFailure { error ->
            Log.w(TAG, "Failed to play synthesized speech", error)
            releaseMediaPlayer()
            clearPendingUtterance()
        }
    }

    private data class WavInfo(
        val audioFormat: Int,
        val bitsPerSample: Int,
        val sampleRate: Long,
        val channels: Int,
        val dataOffset: Int,
        val dataSize: Int,
    )

    private fun amplifyWavInPlace(file: File, gain: Float): Boolean {
        val bytes = file.readBytes()
        val info = parseWav(bytes) ?: return false
        if (info.audioFormat != WAV_PCM_FORMAT || info.bitsPerSample != WAV_BITS_PER_SAMPLE) return false
        val boundedSize = minOf(info.dataSize, bytes.size - info.dataOffset)
        if (boundedSize < BYTES_PER_SAMPLE) return false
        var peak = 0
        var sumSquares = 0.0
        val sampleCount = boundedSize / BYTES_PER_SAMPLE
        for (index in 0 until sampleCount) {
            val byteIndex = info.dataOffset + index * BYTES_PER_SAMPLE
            val raw = bytes[byteIndex].toInt() and 0xFF or
                (bytes[byteIndex + 1].toInt() and 0xFF shl 8)
            val sample = if (raw >= 32768) raw - 65536 else raw
            val absolute = abs(sample)
            if (absolute > peak) {
                peak = absolute
            }
            sumSquares += sample.toDouble() * sample.toDouble()
            val amplified = (sample.toDouble() * gain.toDouble()).toInt().coerceIn(-32767, 32767)
            bytes[byteIndex] = (amplified and 0xFF).toByte()
            bytes[byteIndex + 1] = (amplified shr 8 and 0xFF).toByte()
        }
        file.writeBytes(bytes)
        if (Log.isLoggable(TAG, Log.INFO)) {
            val rms = sqrt(sumSquares / sampleCount)
            Log.i(
                TAG,
                "TTS WAV amplified gain=$gain peak=$peak rms=${rms.toInt()} " +
                    "sampleRate=${info.sampleRate} channels=${info.channels}",
            )
        }
        return true
    }

    private fun parseWav(bytes: ByteArray): WavInfo? {
        if (bytes.size < WAV_MIN_HEADER_BYTES) return null
        if (!hasAsciiAt(bytes, 0, "RIFF") || !hasAsciiAt(bytes, 8, "WAVE")) return null
        var audioFormat = -1
        var bitsPerSample = -1
        var sampleRate = 0L
        var channels = 0
        var dataOffset = -1
        var dataSize = 0
        var offset = WAV_RIFF_HEADER_BYTES
        while (offset + CHUNK_HEADER_BYTES <= bytes.size) {
            val chunkId = String(bytes, offset, CHUNK_ID_BYTES, Charsets.US_ASCII)
            val chunkSize = readUInt32Le(bytes, offset + 4)
            if (chunkId == "fmt " && chunkSize >= FMT_MIN_BYTES) {
                audioFormat = readUInt16Le(bytes, offset + 8)
                channels = readUInt16Le(bytes, offset + 10)
                sampleRate = readUInt32Le(bytes, offset + 12)
                bitsPerSample = readUInt16Le(bytes, offset + 22)
            }
            if (chunkId == "data") {
                dataOffset = offset + CHUNK_HEADER_BYTES
                dataSize = chunkSize.toInt()
                break
            }
            offset += CHUNK_HEADER_BYTES + chunkSize.toInt() + (chunkSize % 2).toInt()
        }
        return if (dataOffset >= 0) {
            WavInfo(audioFormat, bitsPerSample, sampleRate, channels, dataOffset, dataSize)
        } else {
            null
        }
    }

    private fun hasAsciiAt(bytes: ByteArray, offset: Int, expected: String): Boolean {
        if (offset + expected.length > bytes.size) return false
        for (index in expected.indices) {
            if (bytes[offset + index] != expected[index].code.toByte()) return false
        }
        return true
    }

    private fun readUInt16Le(bytes: ByteArray, offset: Int): Int =
        bytes[offset].toInt() and 0xFF or (bytes[offset + 1].toInt() and 0xFF shl 8)

    private fun readUInt32Le(bytes: ByteArray, offset: Int): Long =
        bytes[offset].toLong() and 0xFF or
            (bytes[offset + 1].toLong() and 0xFF shl 8) or
            (bytes[offset + 2].toLong() and 0xFF shl 16) or
            (bytes[offset + 3].toLong() and 0xFF shl 24)

    private fun maximizeMediaStreamVolume() {
        val manager = audioManager ?: return
        runCatching {
            manager.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                AudioManager.FLAG_REMOVE_SOUND_AND_VIBRATE,
            )
        }.onFailure { error ->
            Log.w(TAG, "Failed to set media stream volume to max", error)
        }
    }

    private fun stopCurrentPlayback() {
        releaseMediaPlayer()
        pendingUtteranceFile?.delete()
        pendingUtteranceFile = null
    }

    private fun releaseMediaPlayer() {
        val player = mediaPlayer ?: return
        mediaPlayer = null
        runCatching { player.release() }.onFailure { error ->
            Log.w(TAG, "Failed to release media player", error)
        }
    }

    private fun clearPendingUtterance() {
        pendingUtteranceFile?.delete()
        pendingUtteranceFile = null
        activeUtteranceId = null
    }

    fun playErrorTone() {
        toneGenerator?.startTone(ToneGenerator.TONE_PROP_NACK, 200)
    }

    fun shutdown() {
        tts?.setOnUtteranceProgressListener(null)
        stopCurrentPlayback()
        activeUtteranceId = null
        tts?.stop()
        tts?.shutdown()
        toneGenerator?.release()
    }

    private companion object {
        const val TAG = "GlanceInAudio"
        const val DEFAULT_PITCH = 1.0f
        const val DEFAULT_SPEECH_RATE = 1.0f

        // 5x amplitude on the synthesized PCM samples before playback.
        const val VOICE_AMPLITUDE_GAIN = 5.0f
        const val UTTERANCE_ID_PREFIX = "glancein_tts_"
        const val WAV_EXTENSION = ".wav"
        const val WAV_MIN_HEADER_BYTES = 44
        const val WAV_RIFF_HEADER_BYTES = 12
        const val CHUNK_HEADER_BYTES = 8
        const val CHUNK_ID_BYTES = 4
        const val FMT_MIN_BYTES = 16
        const val WAV_PCM_FORMAT = 1
        const val WAV_BITS_PER_SAMPLE = 16
        const val BYTES_PER_SAMPLE = 2
        val PREFERRED_MALE_VOICES = listOf(
            "en-in-x-end-local",
            "en-in-x-ene-local",
            "en-in-x-end-network",
            "en-in-x-ene-network",
        )
    }
}
