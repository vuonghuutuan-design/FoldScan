package com.foldscan.app.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.camera2.CaptureRequest
import android.os.Handler
import android.os.Looper
import android.util.Size
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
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
import com.foldscan.app.core.model.FocusLockState
import com.foldscan.app.core.model.ScanCaptureMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Lifecycle-aware CameraX controller feeding Compose-native [CameraXViewfinder] via [SurfaceRequest]
 * while preserving the camera stream, AF/AE lock state, and zoom smoothly across Galaxy Z Fold 7
 * fold/unfold transitions.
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

    private val _focusLockState = MutableStateFlow(FocusLockState.IDLE)
    val focusLockState: StateFlow<FocusLockState> = _focusLockState.asStateFlow()

    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val captureExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val focusSequence = AtomicLong(0L)

    val analyzer = DocumentAnalyzer(onQuadDetected)

    private var cameraProvider: ProcessCameraProvider? = null
    private var boundCamera: Camera? = null
    private var previewUseCase: Preview? = null
    private var imageCaptureUseCase: ImageCapture? = null
    private var imageAnalysisUseCase: ImageAnalysis? = null

    @OptIn(ExperimentalCamera2Interop::class)
    suspend fun bindToLifecycle(
        lifecycleOwner: LifecycleOwner,
        targetRotation: Int = Surface.ROTATION_0
    ) {
        val provider = awaitCameraProvider()
        cameraProvider = provider

        val docResolutionSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .build()

        val previewBuilder = Preview.Builder()
            .setResolutionSelector(docResolutionSelector)
            .setTargetRotation(targetRotation)

        Camera2Interop.Extender(previewBuilder)
            .setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
            )
            .setCaptureRequestOption(
                CaptureRequest.CONTROL_AE_MODE,
                CaptureRequest.CONTROL_AE_MODE_ON
            )

        val preview = previewBuilder
            .build()
            .apply {
                setSurfaceProvider { request ->
                    _surfaceRequest.value = request
                }
            }

        val imageCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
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
            if (_zoomRatio.value > 1.01f) {
                camera.cameraControl.setZoomRatio(_zoomRatio.value.coerceIn(1f, _maxZoom.value))
            }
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

    fun setCaptureMode(mode: ScanCaptureMode, previousMode: ScanCaptureMode?) {
        analyzer.captureMode = mode
        analyzer.resetTracker()
        // On Z Fold 7's 200MP main sensor, ~1.8x zoom lets users hold ID cards at ~20cm
        // (cleanly outside minimum focus distance while filling the frame).
        if (mode == ScanCaptureMode.ID_CARD && previousMode != ScanCaptureMode.ID_CARD) {
            if (_zoomRatio.value < 1.3f && _maxZoom.value >= 1.8f) {
                setZoomRatio(1.8f)
            }
        } else if (previousMode == ScanCaptureMode.ID_CARD && mode != ScanCaptureMode.ID_CARD) {
            if (_zoomRatio.value in 1.7f..1.9f) {
                setZoomRatio(1.0f)
            }
        }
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

    /**
     * Focuses and meters using exact buffer coordinates produced by [MutableCoordinateTransformer].
     */
    fun focusAtSurfacePoint(surfaceOffset: Offset, surfaceResolution: Size) {
        val camera = boundCamera ?: return
        if (surfaceResolution.width <= 0 || surfaceResolution.height <= 0) return

        val w = surfaceResolution.width.toFloat()
        val h = surfaceResolution.height.toFloat()
        val x = surfaceOffset.x.coerceIn(0f, w)
        val y = surfaceOffset.y.coerceIn(0f, h)

        val factory = SurfaceOrientedMeteringPointFactory(w, h)
        val afPoint = factory.createPoint(x, y, 0.14f)
        val aePoint = factory.createPoint(x, y, 0.24f)

        val action = FocusMeteringAction.Builder(afPoint, FocusMeteringAction.FLAG_AF)
            .addPoint(aePoint, FocusMeteringAction.FLAG_AE)
            .setAutoCancelDuration(4, TimeUnit.SECONDS)
            .build()

        val seq = focusSequence.incrementAndGet()
        _focusLockState.value = FocusLockState.FOCUSING

        val future = camera.cameraControl.startFocusAndMetering(action)
        future.addListener(
            {
                if (focusSequence.get() != seq) return@addListener
                val focused = runCatching { future.get().isFocusSuccessful }.getOrDefault(false)
                _focusLockState.value = if (focused) FocusLockState.FOCUSED else FocusLockState.FAILED
                mainHandler.postDelayed(
                    {
                        if (focusSequence.get() == seq) {
                            _focusLockState.value = FocusLockState.IDLE
                        }
                    },
                    1700L
                )
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    fun focusAtCenter() {
        val req = _surfaceRequest.value ?: return
        val res = req.resolution
        focusAtSurfacePoint(
            surfaceOffset = Offset(res.width * 0.5f, res.height * 0.5f),
            surfaceResolution = res
        )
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
        mainHandler.removeCallbacksAndMessages(null)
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
