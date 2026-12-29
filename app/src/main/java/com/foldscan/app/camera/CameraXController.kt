package com.foldscan.app.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.Surface
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.foldscan.app.core.imaging.BitmapUtils
import com.foldscan.app.core.model.DetectedQuadResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Lifecycle-aware CameraX controller feeding Compose-native [CameraXViewfinder] via [SurfaceRequest]
 * while preserving the camera stream smoothly across Galaxy Z Fold 7 fold/unfold transitions.
 */
@Stable
class CameraXController(
    private val context: Context,
    onQuadDetected: (DetectedQuadResult) -> Unit
) {
    private val _surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)
    val surfaceRequest: StateFlow<SurfaceRequest?> = _surfaceRequest.asStateFlow()

    private val _torchEnabled = MutableStateFlow(false)
    val torchEnabled: StateFlow<Boolean> = _torchEnabled.asStateFlow()

    private val _zoomRatio = MutableStateFlow(1f)
    val zoomRatio: StateFlow<Float> = _zoomRatio.asStateFlow()

    private val _maxZoom = MutableStateFlow(4f)
    val maxZoom: StateFlow<Float> = _maxZoom.asStateFlow()

    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val captureExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    val analyzer = DocumentAnalyzer(onQuadDetected)

    private var cameraProvider: ProcessCameraProvider? = null
    private var boundCamera: Camera? = null
    private var previewUseCase: Preview? = null
    private var imageCaptureUseCase: ImageCapture? = null
    private var imageAnalysisUseCase: ImageAnalysis? = null

    suspend fun bindToLifecycle(
        lifecycleOwner: LifecycleOwner,
        targetRotation: Int = Surface.ROTATION_0
    ) {
        val provider = awaitCameraProvider()
        cameraProvider = provider

        val docResolutionSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .build()

        val preview = Preview.Builder()
            .setResolutionSelector(docResolutionSelector)
            .setTargetRotation(targetRotation)
            .build()
            .apply {
                setSurfaceProvider { request ->
                    _surfaceRequest.value = request
                }
            }

        val imageCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(docResolutionSelector)
            .setTargetRotation(targetRotation)
            .build()

        val imageAnalysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(docResolutionSelector)
            .setTargetRotation(targetRotation)
            .build()
            .apply {
                setAnalyzer(analysisExecutor, analyzer)
            }

        previewUseCase = preview
        imageCaptureUseCase = imageCapture
        imageAnalysisUseCase = imageAnalysis

        provider.unbindAll()
        val camera = provider.bindToLifecycle(
            lifecycleOwner,
            CameraSelector.DEFAULT_BACK_CAMERA,
            preview,
            imageCapture,
            imageAnalysis
        )
        boundCamera = camera
        camera.cameraInfo.zoomState.value?.let { zoomState ->
            _maxZoom.value = zoomState.maxZoomRatio.coerceAtMost(8f)
        }
        if (_torchEnabled.value) {
            camera.cameraControl.enableTorch(true)
        }
    }

    fun updateTargetRotation(rotation: Int) {
        previewUseCase?.targetRotation = rotation
        imageCaptureUseCase?.targetRotation = rotation
        imageAnalysisUseCase?.targetRotation = rotation
    }

    fun toggleTorch() {
        val next = !_torchEnabled.value
        _torchEnabled.value = next
        boundCamera?.cameraControl?.enableTorch(next)
    }

    fun setZoomRatio(ratio: Float) {
        val clamped = ratio.coerceIn(1f, _maxZoom.value)
        _zoomRatio.value = clamped
        boundCamera?.cameraControl?.setZoomRatio(clamped)
    }

    fun focusAtNormalizedPoint(normX: Float, normY: Float) {
        val camera = boundCamera ?: return
        val factory = SurfaceOrientedMeteringPointFactory(1f, 1f)
        val point = factory.createPoint(normX.coerceIn(0f, 1f), normY.coerceIn(0f, 1f))
        val action = FocusMeteringAction.Builder(
            point,
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        )
            .setAutoCancelDuration(3, TimeUnit.SECONDS)
            .build()
        camera.cameraControl.startFocusAndMetering(action)
    }

    fun captureDocumentPhoto(
        onCaptured: (Bitmap) -> Unit,
        onError: (Throwable) -> Unit
    ) {
        val capture = imageCaptureUseCase ?: run {
            onError(IllegalStateException("Camera not bound"))
            return
        }
        analyzer.markCaptured()
        capture.takePicture(
            captureExecutor,
            object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val bitmap = decodeOrientedBitmap(image)
                        if (bitmap != null) {
                            onCaptured(bitmap)
                        } else {
                            onError(IllegalStateException("Failed to decode captured frame"))
                        }
                    } catch (t: Throwable) {
                        onError(t)
                    } finally {
                        image.close()
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    onError(exception)
                }
            }
        )
    }

    fun release() {
        runCatching { cameraProvider?.unbindAll() }
        analysisExecutor.shutdown()
        captureExecutor.shutdown()
    }

    private fun decodeOrientedBitmap(image: ImageProxy): Bitmap? {
        val buffer = image.planes.firstOrNull()?.buffer ?: return null
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val maxDim = 2600
        var sample = 1
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        while (longest / sample > maxDim * 1.4f) {
            sample *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
        val rot = image.imageInfo.rotationDegrees
        val finalBmp = BitmapUtils.rotateAndScaleBitmap(decoded, rot, maxDim)
        if (finalBmp !== decoded) decoded.recycle()
        return finalBmp
    }

    private suspend fun awaitCameraProvider(): ProcessCameraProvider =
        suspendCancellableCoroutine { cont ->
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener(
                {
                    try {
                        cont.resume(future.get())
                    } catch (t: Throwable) {
                        cont.resumeWithException(t)
                    }
                },
                ContextCompat.getMainExecutor(context)
            )
        }
}
