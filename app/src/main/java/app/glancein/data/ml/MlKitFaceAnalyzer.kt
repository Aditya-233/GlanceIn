package app.glancein.data.ml

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.glancein.kiosk.domain.ml.FaceAligner
import com.glancein.kiosk.domain.ml.FaceEmbedder
import com.glancein.kiosk.domain.model.FaceLandmarks
import com.glancein.kiosk.domain.model.FrameObservation
import com.glancein.kiosk.domain.model.PointF2D
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import java.nio.ByteBuffer
import kotlin.math.abs

class MlKitFaceAnalyzer(
    private val embedder: FaceEmbedder,
    private val shouldRunEmbedder: () -> Boolean,
    private val onObservation: (faceCount: Int, observation: FrameObservation?, inferenceMs: Long) -> Unit,
) : ImageAnalysis.Analyzer {
    private val detector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(0.25f)
            .enableTracking()
            .build(),
    )

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }
        val rotation = imageProxy.imageInfo.rotationDegrees
        val inputImage = InputImage.fromMediaImage(mediaImage, rotation)
        val nowMs = SystemClock.elapsedRealtime()
        val wallMs = java.time.Instant.now().toEpochMilli()

        detector.process(inputImage)
            .addOnSuccessListener { faces ->
                if (faces.isEmpty()) {
                    onObservation(0, null, 0L)
                    return@addOnSuccessListener
                }
                val primary = faces.maxByOrNull { it.boundingBox.width() } ?: faces.first()
                val landmarks = extractLandmarks(primary)
                val centerX = primary.boundingBox.exactCenterX()
                val offsetRatio = abs(centerX - (inputImage.width / 2f)) / (inputImage.width / 2f).coerceAtLeast(1f)

                var inferenceMs = 0L
                val embedding = if (landmarks != null && shouldRunEmbedder()) {
                    val t0 = SystemClock.elapsedRealtime()
                    val bitmap = imageProxy.toBitmap()
                    val rgb = bitmapToRgbBytes(bitmap)
                    val aligned = FaceAligner.align(rgb, bitmap.width, bitmap.height, landmarks)
                    val vec = embedder.embed(aligned)
                    inferenceMs = SystemClock.elapsedRealtime() - t0
                    vec
                } else {
                    null
                }

                val obs = FrameObservation(
                    trackingId = primary.trackingId ?: -1,
                    boundingBoxWidthPx = primary.boundingBox.width(),
                    faceCenterOffsetRatio = offsetRatio,
                    eulerX = primary.headEulerAngleX,
                    eulerY = primary.headEulerAngleY,
                    eulerZ = primary.headEulerAngleZ,
                    leftEyeOpenProb = primary.leftEyeOpenProbability ?: -1f,
                    rightEyeOpenProb = primary.rightEyeOpenProbability ?: -1f,
                    blurScore = 0.85f,
                    lumaScore = 0.5f,
                    embedding = embedding,
                    nowMs = nowMs,
                    wallMs = wallMs,
                )
                onObservation(faces.size, obs, inferenceMs)
            }
            .addOnFailureListener {
                onObservation(0, null, 0L)
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    private fun extractLandmarks(face: Face): FaceLandmarks? {
        val leftEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position ?: return null
        val rightEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position ?: return null
        val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position ?: return null
        val mouthLeft = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position ?: return null
        val mouthRight = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position ?: return null
        return FaceLandmarks(
            leftEye = PointF2D(leftEye.x, leftEye.y),
            rightEye = PointF2D(rightEye.x, rightEye.y),
            noseTip = PointF2D(nose.x, nose.y),
            mouthLeft = PointF2D(mouthLeft.x, mouthLeft.y),
            mouthRight = PointF2D(mouthRight.x, mouthRight.y),
        )
    }

    private fun bitmapToRgbBytes(bitmap: Bitmap): ByteArray {
        val argbBuffer = ByteBuffer.allocate(bitmap.byteCount)
        bitmap.copyPixelsToBuffer(argbBuffer)
        val raw = argbBuffer.array()
        val pixelCount = bitmap.width * bitmap.height
        val rgb = ByteArray(pixelCount * 3)
        for (i in 0 until pixelCount) {
            val base = i * 4
            val out = i * 3
            rgb[out] = raw[base]
            rgb[out + 1] = raw[base + 1]
            rgb[out + 2] = raw[base + 2]
        }
        return rgb
    }
}
