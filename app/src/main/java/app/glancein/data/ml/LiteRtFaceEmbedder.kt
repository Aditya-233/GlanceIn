@file:Suppress("DEPRECATION")

package app.glancein.data.ml

import android.content.Context
import android.util.Log
import com.glancein.kiosk.domain.ml.FaceAligner
import com.glancein.kiosk.domain.ml.FaceEmbedder
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.sqrt
import org.tensorflow.lite.Interpreter

private data class EmbedderRuntime(
    val compiledModel: CompiledModel?,
    val interpreter: Interpreter?,
    val useInterpreter: Boolean,
    val diagnosticSummary: String,
)

class LiteRtFaceEmbedder(
    private val context: Context,
    override val modelVersion: String = "intel0095-v1",
    override val embeddingDimension: Int = 256,
) : FaceEmbedder {
    private val runtime: EmbedderRuntime? by lazy { loadRuntime() }

    val isModelAvailable: Boolean
        get() = runtime != null

    val diagnosticSummary: String
        get() = runtime?.diagnosticSummary ?: "Model missing"

    override fun embed(alignedRgbTensor: FloatArray): FloatArray = synchronized(this) {
        val rt = runtime
        when {
            rt == null -> FloatArray(embeddingDimension)
            rt.useInterpreter && rt.interpreter != null -> runInterpreter(rt.interpreter, alignedRgbTensor)
            rt.compiledModel != null -> runCompiled(rt.compiledModel, alignedRgbTensor)
            else -> FloatArray(embeddingDimension)
        }
    }

    fun close() {
        runtime?.compiledModel?.close()
        runtime?.interpreter?.close()
    }

    private fun loadRuntime(): EmbedderRuntime? {
        val targetFile = ensureModelFile() ?: return null
        val compiled = runCatching {
            CompiledModel.create(targetFile.absolutePath, CompiledModel.Options(Accelerator.CPU))
        }.onFailure { err ->
            Log.e(TAG, "CompiledModel.create failed: ${err.message}", err)
        }.getOrNull()

        val interpreter = runCatching {
            Interpreter(targetFile, Interpreter.Options().apply { setNumThreads(INTERPRETER_THREADS) })
        }.onFailure { err ->
            Log.e(TAG, "TFLite Interpreter init failed: ${err.message}", err)
        }.getOrNull()

        if (compiled == null && interpreter == null) {
            return null
        }

        val (useIntp, summary) = evaluateSelfTest(compiled, interpreter)
        if (Log.isLoggable(TAG, Log.INFO)) {
            Log.i(TAG, "Embedder initialized: $summary")
        }
        return EmbedderRuntime(compiled, interpreter, useIntp, summary)
    }

    private fun ensureModelFile(): File? {
        val targetFile = File(context.noBackupFilesDir, "models/$MODEL_FILE_NAME")
        if (!targetFile.exists()) {
            val assetList = runCatching { context.assets.list("models")?.toList().orEmpty() }.getOrDefault(emptyList())
            if (!assetList.contains(MODEL_FILE_NAME)) {
                return null
            }
            targetFile.parentFile?.mkdirs()
            context.assets.open("models/$MODEL_FILE_NAME").use { input ->
                targetFile.outputStream().use { output -> input.copyTo(output) }
            }
        }
        return targetFile
    }

    private fun evaluateSelfTest(
        compiled: CompiledModel?,
        interpreter: Interpreter?,
    ): Pair<Boolean, String> {
        val patternA = buildTestPattern(vertical = true)
        val patternB = buildTestPattern(vertical = false)
        val compA = compiled?.let { runCatching { runCompiled(it, patternA) }.getOrNull() }
        val compB = compiled?.let { runCatching { runCompiled(it, patternB) }.getOrNull() }
        val intpA = interpreter?.let { runCatching { runInterpreter(it, patternA) }.getOrNull() }
        val intpB = interpreter?.let { runCatching { runInterpreter(it, patternB) }.getOrNull() }

        val compAb = safeCosine(compA, compB)
        val intpAb = safeCosine(intpA, intpB)
        val crossCos = safeCosine(compA, intpA)
        val compCollapsed = compA == null || vectorNorm(compA) < 1e-3f || compAb > COLLAPSE_COS_THRESHOLD
        val intpHealthy = intpA != null && vectorNorm(intpA) >= 1e-3f && intpAb <= COLLAPSE_COS_THRESHOLD
        val useIntp = intpHealthy && (compCollapsed || crossCos < CROSS_RUNTIME_MIN_COS)
        val backend = if (useIntp) "TFLiteIntp" else "LiteRT"
        val summary = String.format(
            Locale.US,
            "%s ab=%.2f intpAb=%.2f x=%.3f",
            backend,
            compAb,
            intpAb,
            crossCos,
        )
        return useIntp to summary
    }

    private fun runCompiled(
        model: CompiledModel,
        input: FloatArray,
    ): FloatArray {
        val inputBuffers = model.createInputBuffers()
        val outputBuffers = model.createOutputBuffers()
        return try {
            inputBuffers[0].writeFloat(input)
            model.run(inputBuffers, outputBuffers)
            outputBuffers[0].readFloat()
        } finally {
            inputBuffers.forEach { it.close() }
            outputBuffers.forEach { it.close() }
        }
    }

    private fun runInterpreter(
        interpreter: Interpreter,
        input: FloatArray,
    ): FloatArray {
        val byteBuf = ByteBuffer.allocateDirect(input.size * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
        byteBuf.asFloatBuffer().put(input)
        byteBuf.rewind()
        val output = Array(1) { FloatArray(embeddingDimension) }
        interpreter.run(byteBuf, output)
        return output[0]
    }

    private fun buildTestPattern(vertical: Boolean): FloatArray {
        val side = FaceAligner.OUTPUT_SIZE
        val ch = FaceAligner.CHANNELS
        return FloatArray(side * side * ch) { idx ->
            val pix = idx / ch
            val x = pix % side
            val y = pix / side
            val c = idx % ch
            val bright = if (vertical) x < side / 2 else y < side / 2
            val signed = if (bright) 0.7f else -0.7f
            if (c == 0) signed else -signed
        }
    }

    private fun vectorNorm(v: FloatArray): Float {
        var sq = 0.0
        for (x in v) {
            sq += x.toDouble() * x.toDouble()
        }
        return sqrt(sq).toFloat()
    }

    private fun safeCosine(
        a: FloatArray?,
        b: FloatArray?,
    ): Float {
        if (a == null || b == null || a.size != b.size) return Float.NaN
        val na = vectorNorm(a)
        val nb = vectorNorm(b)
        if (na < 1e-6f || nb < 1e-6f) return 0f
        var dot = 0.0
        for (i in a.indices) {
            dot += a[i].toDouble() * b[i].toDouble()
        }
        return (dot / (na.toDouble() * nb.toDouble())).toFloat()
    }

    private companion object {
        const val TAG = "GlanceInFace"
        const val MODEL_FILE_NAME = "intel0095_float32.tflite"
        const val INTERPRETER_THREADS = 4
        const val COLLAPSE_COS_THRESHOLD = 0.85f
        const val CROSS_RUNTIME_MIN_COS = 0.99f
    }
}
