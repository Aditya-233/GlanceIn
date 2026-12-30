package app.glancein

import app.glancein.kiosk.WavAudioNormalizer
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WavAudioNormalizerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun avoidsHardClippingOnLoudSignalAndBoostsQuietSignal() {
        val loudFile = writeSineWav(tempFolder.newFile("loud.wav"), amplitude = 23_000, samples = 2400)
        assertNotNull(WavAudioNormalizer.normalizeInPlace(loudFile))
        val loudAfter = readPcmSamples(loudFile)
        val loudPeak = loudAfter.maxOf { abs(it) }
        val loudRms = sqrt(loudAfter.sumOf { it.toDouble() * it.toDouble() } / loudAfter.size)
        assertTrue("Expected soft-limited peak under 29300, got $loudPeak", loudPeak < 29_300)
        assertTrue("Expected moderate RMS without squashing, got $loudRms", loudRms in 4_500.0..20_000.0)

        val quietFile = writeSineWav(tempFolder.newFile("quiet.wav"), amplitude = 1_500, samples = 2400)
        assertNotNull(WavAudioNormalizer.normalizeInPlace(quietFile))
        val quietAfter = readPcmSamples(quietFile)
        val quietPeak = quietAfter.maxOf { abs(it) }
        assertTrue("Expected quiet signal boosted above 4000, got $quietPeak", quietPeak > 4_000)
    }

    private fun writeSineWav(file: File, amplitude: Int, samples: Int): File {
        val pcmBytes = ByteBuffer.allocate(samples * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until samples) {
            val s = (amplitude * sin(2.0 * Math.PI * 440.0 * i / 24_000.0)).toInt().toShort()
            pcmBytes.putShort(s)
        }
        val data = pcmBytes.array()
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + data.size)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(1)
            putInt(24_000)
            putInt(48_000)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(data.size)
        }.array()
        val out = ByteArrayOutputStream().apply {
            write(header)
            write(data)
        }
        file.writeBytes(out.toByteArray())
        return file
    }

    private fun readPcmSamples(file: File): List<Int> {
        val bytes = file.readBytes()
        val buf = ByteBuffer.wrap(bytes, 44, bytes.size - 44).order(ByteOrder.LITTLE_ENDIAN)
        return List((bytes.size - 44) / 2) { buf.short.toInt() }
    }
}
