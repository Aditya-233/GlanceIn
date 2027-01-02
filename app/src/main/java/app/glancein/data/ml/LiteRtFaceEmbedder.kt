package app.glancein.data.ml

import android.content.Context
import com.glancein.kiosk.domain.ml.FaceEmbedder
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import java.io.File

class LiteRtFaceEmbedder(
    private val context: Context,
    override val modelVersion: String = "intel0095-v1",
    override val embeddingDimension: Int = 256,
) : FaceEmbedder {
    private val compiledModel: CompiledModel? by lazy { loadModel() }

    val isModelAvailable: Boolean
        get() = compiledModel != null

    override fun embed(alignedRgbTensor: FloatArray): FloatArray {
        val model = compiledModel ?: return FloatArray(embeddingDimension)
        val inputBuffers = model.createInputBuffers()
        val outputBuffers = model.createOutputBuffers()
        return try {
            inputBuffers[0].writeFloat(alignedRgbTensor)
            model.run(inputBuffers, outputBuffers)
            outputBuffers[0].readFloat()
        } finally {
            inputBuffers.forEach { it.close() }
            outputBuffers.forEach { it.close() }
        }
    }

    fun close() {
        compiledModel?.close()
    }

    private fun loadModel(): CompiledModel? {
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
        return CompiledModel.create(
            targetFile.absolutePath,
            CompiledModel.Options(Accelerator.CPU),
        )
    }

    private companion object {
        const val MODEL_FILE_NAME = "intel0095_float32.tflite"
    }
}
