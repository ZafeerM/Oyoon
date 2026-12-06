package oyoon.tracking.camera

import android.content.Context
import android.content.res.Configuration
import android.util.Log
import android.util.Size
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.util.concurrent.Executor

/** Camera analysis image size (sensor orientation, landscape). */
enum class AnalysisResolution(val width: Int, val height: Int, val aspectRatio: Int) {
    VGA(640, 480, AspectRatio.RATIO_4_3),
    HD(1280, 720, AspectRatio.RATIO_16_9),
    FULL_HD(1920, 1080, AspectRatio.RATIO_16_9),
}

/** What the camera actually gave after binding. */
data class BoundCamera(
    /** Analysis buffer size as delivered by the sensor (landscape), e.g. 640x480. */
    val bufferWidth: Int,
    val bufferHeight: Int,
    /** Focal length in pixels of the analysis image, or null if the camera does not say. */
    val focalLengthPx: Double?,
)

/**
 * Front camera with a preview and an analysis stream (RGBA, latest frame only), shared by every
 * screen that tracks a face. Preview and analysis use one aspect ratio, so they show the same field
 * of view and landmarks line up with the preview.
 *
 * Call [start] once the camera permission is granted, and [bind] again to change resolution.
 * The camera follows [lifecycleOwner], so it stops and restarts with the screen.
 */
class FrontCamera(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val previewView: PreviewView,
    private val analyzerExecutor: Executor,
    private val analyzer: (ImageProxy) -> Unit,
    private val onBound: (BoundCamera) -> Unit = {},
    private val onError: (Exception) -> Unit = {},
) {
    private var provider: ProcessCameraProvider? = null
    private var resolution = AnalysisResolution.VGA

    /** Gets the camera provider (once) and binds at [resolution]. */
    fun start(resolution: AnalysisResolution) {
        this.resolution = resolution
        provider?.let { bind(resolution); return }
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            provider = future.get()
            bind(this.resolution)
        }, ContextCompat.getMainExecutor(context))
    }

    /** (Re)binds preview and analysis at [resolution]. Does nothing before [start] has a provider. */
    fun bind(resolution: AnalysisResolution) {
        this.resolution = resolution
        val cameraProvider = provider ?: return
        val aspectRatioStrategy = AspectRatioStrategy(resolution.aspectRatio, AspectRatioStrategy.FALLBACK_RULE_AUTO)

        // The bound size is given in display orientation, so swap it in portrait.
        val portrait = context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        val boundSize = if (portrait) Size(resolution.height, resolution.width) else Size(resolution.width, resolution.height)

        val preview = Preview.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(aspectRatioStrategy).build())
            .build()
            .also { it.surfaceProvider = previewView.surfaceProvider }

        val imageAnalysis = ImageAnalysis.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(aspectRatioStrategy)
                    .setResolutionStrategy(
                        ResolutionStrategy(boundSize, ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                    )
                    .build()
            )
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()
            .also { it.setAnalyzer(analyzerExecutor, analyzer) }

        try {
            cameraProvider.unbindAll()
            val camera = cameraProvider.bindToLifecycle(
                lifecycleOwner, CameraSelector.DEFAULT_FRONT_CAMERA, preview, imageAnalysis
            )
            val buffer = imageAnalysis.resolutionInfo?.resolution
            onBound(
                BoundCamera(
                    bufferWidth = buffer?.width ?: 0,
                    bufferHeight = buffer?.height ?: 0,
                    focalLengthPx = buffer?.let { focalLengthPx(camera.cameraInfo, it.width, it.height) },
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Camera binding failed", e)
            onError(e)
        }
    }

    private companion object {
        const val TAG = "FrontCamera"
    }
}
