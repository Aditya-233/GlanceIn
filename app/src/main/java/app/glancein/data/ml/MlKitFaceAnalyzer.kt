package app.glancein.data.ml

import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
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
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

class MlKitFaceAnalyzer(
    private val embedder: FaceEmbedder,
    private val shouldRunEmbedder: () -> Boolean,
    private val onObservation: (faceCount: Int, observation: FrameObservation?, inferenceMs: Long) -> Unit,
) : ImageAnalysis.Analyzer {
    private val loggedLandmarkOrder = AtomicBoolean(false)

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
                } else {
                    processDetectedFaces(faces, inputImage, imageProxy, nowMs, wallMs)
                }
            }
            .addOnFailureListener {
                onObservation(0, null, 0L)
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    private fun processDetectedFaces(
        faces: List<Face>,
        inputImage: InputImage,
        imageProxy: ImageProxy,
        nowMs: Long,
        wallMs: Long,
    ) {
        val primary = faces.maxByOrNull { it.boundingBox.width() } ?: faces.first()
        val landmarks = extractLandmarks(primary)
        val centerX = primary.boundingBox.exactCenterX()
        val imageWidth = if (inputImage.rotationDegrees == ROTATION_90 ||
            inputImage.rotationDegrees == ROTATION_270
        ) {
            inputImage.height
        } else {
            inputImage.width
        }
        val offsetRatio = abs(centerX - imageWidth / 2f) / (imageWidth / 2f).coerceAtLeast(1f)

        var inferenceMs = 0L
        val embedding = if (landmarks != null && shouldRunEmbedder()) {
            val t0 = SystemClock.elapsedRealtime()
            val uprightBitmap = rotateBitmap(imageProxy.toBitmap(), inputImage.rotationDegrees)
            val rgb = bitmapToRgbBytes(uprightBitmap)
            val aligned = FaceAligner.align(rgb, uprightBitmap.width, uprightBitmap.height, landmarks)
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

    // ML Kit landmarks are relative to the subject (LEFT_EYE = subject's left eye,
    // which sits on the viewer's RIGHT in an unmirrored CameraX ImageAnalysis frame).
    // FaceAligner uses canonical ArcFace 112x112 reference coordinates in image order
    // (leftEye x=38.29, rightEye x=73.53), so subject RIGHT maps to image LEFT and vice versa.
    private fun extractLandmarks(face: Face): FaceLandmarks? {
        val pts = listOf(
            FaceLandmark.RIGHT_EYE,
            FaceLandmark.LEFT_EYE,
            FaceLandmark.NOSE_BASE,
            FaceLandmark.MOUTH_RIGHT,
            FaceLandmark.MOUTH_LEFT,
        ).mapNotNull { face.getLandmark(it)?.position }

        return if (pts.size == LANDMARK_COUNT) {
            val mapped = mapSubjectLandmarksToImageOrder(
                subjectRightEye = PointF2D(pts[0].x, pts[0].y),
                subjectLeftEye = PointF2D(pts[1].x, pts[1].y),
                noseBase = PointF2D(pts[2].x, pts[2].y),
                subjectRightMouth = PointF2D(pts[3].x, pts[3].y),
                subjectLeftMouth = PointF2D(pts[4].x, pts[4].y),
            )
            logLandmarkOrderOnce(subjectLeftEyeX = pts[1].x, subjectRightEyeX = pts[0].x, mapped = mapped)
            mapped
        } else {
            null
        }
    }

    private fun logLandmarkOrderOnce(
        subjectLeftEyeX: Float,
        subjectRightEyeX: Float,
        mapped: FaceLandmarks,
    ) {
        if (Log.isLoggable(TAG, Log.INFO) && loggedLandmarkOrder.compareAndSet(false, true)) {
            Log.i(
                TAG,
                "MLKit subject LEFT_EYE.x=$subjectLeftEyeX RIGHT_EYE.x=$subjectRightEyeX -> " +
                    "ArcFace viewer leftEye.x=${mapped.leftEye.x} rightEye.x=${mapped.rightEye.x}",
            )
        }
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

    private fun rotateBitmap(bitmap: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return bitmap
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    companion object {
        private const val TAG = "GlanceInFace"
        private const val LANDMARK_COUNT = 5
        private const val ROTATION_90 = 90
        private const val ROTATION_270 = 270

        fun mapSubjectLandmarksToImageOrder(
            subjectRightEye: PointF2D,
            subjectLeftEye: PointF2D,
            noseBase: PointF2D,
            subjectRightMouth: PointF2D,
            subjectLeftMouth: PointF2D,
        ): FaceLandmarks = FaceLandmarks(
            leftEye = subjectRightEye,
            rightEye = subjectLeftEye,
            noseTip = noseBase,
            mouthLeft = subjectRightMouth,
            mouthRight = subjectLeftMouth,
        )
    }
}
