package app.glancein.kiosk

import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.tanh

internal data class WavNormalizationStats(
    val gain: Double,
    val peakBefore: Int,
    val rmsBefore: Int,
    val peakAfter: Int,
    val rmsAfter: Int,
    val sampleRate: Long,
    val channels: Int,
)

internal object WavAudioNormalizer {
    private const val TARGET_RMS = 5500.0
    private const val MAX_MAKEUP_GAIN = 4.0
    private const val SOFT_CLIP_HEADROOM = 1.25
    private const val KNEE_START_RATIO = 0.65
    private const val LIMITER_CEILING = 0.8913
    private const val PCM_FULL_SCALE = 32768.0
    private const val WAV_MIN_HEADER_BYTES = 44
    private const val WAV_RIFF_HEADER_BYTES = 12
    private const val CHUNK_HEADER_BYTES = 8
    private const val CHUNK_ID_BYTES = 4
    private const val FMT_MIN_BYTES = 16
    private const val WAV_PCM_FORMAT = 1
    private const val WAV_BITS_PER_SAMPLE = 16
    private const val BYTES_PER_SAMPLE = 2

    private data class WavInfo(
        val audioFormat: Int,
        val bitsPerSample: Int,
        val sampleRate: Long,
        val channels: Int,
        val dataOffset: Int,
        val dataSize: Int,
    )

    fun normalizeInPlace(file: File): WavNormalizationStats? {
        val bytes = file.readBytes()
        val info = parseWav(bytes)
        val boundedSize = if (info != null) minOf(info.dataSize, bytes.size - info.dataOffset) else 0
        val validPcm = info != null &&
            info.audioFormat == WAV_PCM_FORMAT &&
            info.bitsPerSample == WAV_BITS_PER_SAMPLE &&
            boundedSize >= BYTES_PER_SAMPLE
        if (!validPcm || info == null) return null

        val sampleCount = boundedSize / BYTES_PER_SAMPLE
        val (peakBefore, sumSquaresBefore) = measureLevels(bytes, info.dataOffset, sampleCount)
        val rmsBefore = sqrt(sumSquaresBefore / sampleCount)
        if (rmsBefore <= 1.0) return null

        val gain = computeMakeupGain(peakBefore, rmsBefore)
        val (peakAfter, sumSquaresAfter) = applySoftGain(bytes, info.dataOffset, sampleCount, gain)
        file.writeBytes(bytes)
        return WavNormalizationStats(
            gain = gain,
            peakBefore = peakBefore,
            rmsBefore = rmsBefore.toInt(),
            peakAfter = peakAfter,
            rmsAfter = sqrt(sumSquaresAfter / sampleCount).toInt(),
            sampleRate = info.sampleRate,
            channels = info.channels,
        )
    }

    private fun measureLevels(
        bytes: ByteArray,
        dataOffset: Int,
        sampleCount: Int,
    ): Pair<Int, Double> {
        var peak = 0
        var sumSquares = 0.0
        for (index in 0 until sampleCount) {
            val sample = readSample(bytes, dataOffset + index * BYTES_PER_SAMPLE)
            val absolute = abs(sample)
            if (absolute > peak) peak = absolute
            sumSquares += sample.toDouble() * sample.toDouble()
        }
        return peak to sumSquares
    }

    private fun computeMakeupGain(peakBefore: Int, rmsBefore: Double): Double {
        val desiredGain = (TARGET_RMS / rmsBefore).coerceIn(1.0, MAX_MAKEUP_GAIN)
        val maxSafeGain = if (peakBefore > 0) {
            SOFT_CLIP_HEADROOM * PCM_FULL_SCALE / peakBefore
        } else {
            MAX_MAKEUP_GAIN
        }
        return minOf(desiredGain, maxSafeGain).coerceAtLeast(1.0)
    }

    private fun applySoftGain(
        bytes: ByteArray,
        dataOffset: Int,
        sampleCount: Int,
        gain: Double,
    ): Pair<Int, Double> {
        val kneeStart = KNEE_START_RATIO * PCM_FULL_SCALE
        val ceiling = LIMITER_CEILING * PCM_FULL_SCALE
        val kneeRange = ceiling - kneeStart
        var peakAfter = 0
        var sumSquaresAfter = 0.0
        for (index in 0 until sampleCount) {
            val byteIndex = dataOffset + index * BYTES_PER_SAMPLE
            val scaled = readSample(bytes, byteIndex) * gain
            val magnitude = abs(scaled)
            val limitedMag = if (magnitude <= kneeStart) {
                magnitude
            } else {
                kneeStart + kneeRange * tanh((magnitude - kneeStart) / kneeRange)
            }
            val sampleOut = (if (scaled >= 0.0) limitedMag else -limitedMag)
                .toInt()
                .coerceIn(-Short.MAX_VALUE.toInt(), Short.MAX_VALUE.toInt())
            val absOut = abs(sampleOut)
            if (absOut > peakAfter) peakAfter = absOut
            sumSquaresAfter += sampleOut.toDouble() * sampleOut.toDouble()
            bytes[byteIndex] = (sampleOut and 0xFF).toByte()
            bytes[byteIndex + 1] = (sampleOut shr 8 and 0xFF).toByte()
        }
        return peakAfter to sumSquaresAfter
    }

    private fun readSample(bytes: ByteArray, byteIndex: Int): Int {
        val raw = bytes[byteIndex].toInt() and 0xFF or
            (bytes[byteIndex + 1].toInt() and 0xFF shl 8)
        return if (raw >= 32768) raw - 65536 else raw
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
}
