package oyoon.feature.tryon

import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.core.content.ContextCompat
import oyoon.core.fit.fitFrame
import oyoon.core.fit.rankFrames
import oyoon.core.geometry.HeadPose
import oyoon.core.measure.measureFrame
import oyoon.core.model.CatalogueFrame
import oyoon.core.model.ToleranceBand
import oyoon.core.tryon.FACING_MAX_DEG
import oyoon.core.tryon.HeadFrame
import oyoon.core.tryon.HeadTracker
import oyoon.core.tryon.ModelRenderer
import oyoon.core.tryon.placeSprite
import oyoon.feature.tryon.data.CatalogueRepository
import oyoon.feature.tryon.data.ModelCache
import oyoon.feature.tryon.data.SpriteCache
import oyoon.feature.tryon.data.TryOnPrefs
import oyoon.feature.tryon.ui.CatalogueStatus
import oyoon.feature.tryon.ui.FrameItem
import oyoon.feature.tryon.ui.GlassesDraw
import oyoon.feature.tryon.ui.PdEntryScreen
import oyoon.feature.tryon.ui.Step
import oyoon.feature.tryon.ui.TryOnScreen
import oyoon.feature.tryon.ui.TryOnUiState
import oyoon.tracking.camera.AnalysisResolution
import oyoon.tracking.camera.FrontCamera
import oyoon.tracking.landmarker.FaceLandmarkerHelper
import oyoon.tracking.landmarker.FrameSampler
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max

/**
 * Try-on: asks for the PD, then shows the camera with the picked glasses drawn on the face at
 * their real size, a frame picker and a fit rating for each frame. The glasses follow the head as
 * it turns, fade out between 30 and 45 degrees and are hidden past that. Frames with a 3D model
 * are drawn from it (with arms); others from their flat picture.
 *
 * Wiring only. Head tracking, placement, 3D drawing and ratings are in `:shared:core`; camera and
 * face tracking in `:shared:tracking`; the catalogue, pictures and models in `data/`; the screens
 * in `ui/`.
 * Declared as launcher by `apps/tryon`.
 */
class TryOnActivity : ComponentActivity(), FaceLandmarkerHelper.LandmarkerListener {

    private val isDebugBuild by lazy { applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }

    private lateinit var prefs: TryOnPrefs
    private lateinit var repository: CatalogueRepository
    private lateinit var sprites: SpriteCache
    private lateinit var models: ModelCache
    private lateinit var previewView: PreviewView
    private lateinit var camera: FrontCamera
    private lateinit var landmarker: FaceLandmarkerHelper
    /** Camera frames and face tracking. */
    private lateinit var trackingExecutor: ExecutorService
    /** Network and file work. */
    private lateinit var ioExecutor: ExecutorService

    private var uiState by mutableStateOf(TryOnUiState())

    // Read on the tracking thread.
    @Volatile private var focalPx: Double? = null
    @Volatile private var drawTarget: DrawTarget? = null
    private var catalogueFrames: List<CatalogueFrame> = emptyList()
    private var bands: List<ToleranceBand> = emptyList()
    // Tracking thread only.
    private val headTracker = HeadTracker()
    private val faceWidths = ArrayDeque<Double>()
    private var lastPoseLogMs = 0L
    private var lastFitUpdateMs = 0L
    private var cameraStarted = false

    /** What the tracking thread draws for the picked frame. */
    private sealed interface DrawTarget {
        /** The flat picture, with its decoded size. */
        class Flat(val frame: CatalogueFrame, val spriteWidth: Int, val spriteHeight: Int) : DrawTarget
        /** The 3D model. The renderer is only used on the tracking thread. */
        class Solid(val renderer: ModelRenderer, val texture: Bitmap?) : DrawTarget
    }

    private val requestCameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera()
            else uiState = uiState.copy(message = getString(R.string.tryon_camera_needed))
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        prefs = TryOnPrefs(this, getString(R.string.tryon_default_server_url))
        repository = CatalogueRepository(this) { prefs.serverUrl }
        sprites = SpriteCache(this)
        models = ModelCache(this)
        trackingExecutor = Executors.newSingleThreadExecutor()
        ioExecutor = Executors.newFixedThreadPool(2)
        landmarker = FaceLandmarkerHelper(applicationContext, this)
        previewView = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FIT_CENTER }
        camera = FrontCamera(
            context = this,
            lifecycleOwner = this,
            previewView = previewView,
            analyzerExecutor = trackingExecutor,
            analyzer = { image -> landmarker.detectLiveStream(image, isFrontCamera = true) },
            onBound = { focalPx = it.focalLengthPx },
            onError = { e -> uiState = uiState.copy(message = getString(R.string.landmarker_failed, e.message ?: "camera")) },
        )

        val savedPd = prefs.pdMm
        uiState = uiState.copy(
            pdMm = savedPd,
            serverUrl = prefs.serverUrl,
            step = if (savedPd != null && savedInstanceState?.getBoolean(KEY_TRYING_ON) == true) Step.TRY_ON else Step.PD_ENTRY,
        )
        loadCatalogue()
        if (uiState.step == Step.TRY_ON) ensureCamera()

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    when (uiState.step) {
                        Step.PD_ENTRY -> PdEntryScreen(
                            initialPdMm = uiState.pdMm,
                            serverUrl = uiState.serverUrl,
                            showServerField = isDebugBuild,
                            onContinue = ::onPdEntered,
                        )
                        Step.TRY_ON -> {
                            BackHandler { uiState = uiState.copy(step = Step.PD_ENTRY) }
                            TryOnScreen(
                                state = uiState,
                                previewView = previewView,
                                loadThumbnail = sprites::load,
                                onSelect = ::selectFrame,
                                onToggleSort = ::toggleSort,
                                onChangePd = { uiState = uiState.copy(step = Step.PD_ENTRY) },
                                onRetry = ::loadCatalogue,
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_TRYING_ON, uiState.step == Step.TRY_ON)
    }

    override fun onResume() {
        super.onResume()
        trackingExecutor.execute { landmarker.setup() }
    }

    override fun onPause() {
        super.onPause()
        trackingExecutor.execute { landmarker.close() }
    }

    override fun onDestroy() {
        super.onDestroy()
        trackingExecutor.shutdown()
        ioExecutor.shutdown()
    }

    // User actions

    private fun onPdEntered(pdMm: Double, serverUrl: String) {
        val serverChanged = isDebugBuild && serverUrl.isNotBlank() && serverUrl.trim() != prefs.serverUrl
        prefs.pdMm = pdMm
        if (serverChanged) prefs.serverUrl = serverUrl
        uiState = uiState.copy(pdMm = pdMm, serverUrl = prefs.serverUrl, step = Step.TRY_ON)
        if (serverChanged || uiState.catalogue is CatalogueStatus.Failed) loadCatalogue() else refreshFits()
        ensureCamera()
    }

    private fun selectFrame(frameId: String) {
        if (frameId == uiState.selectedId && drawTarget != null) return
        val frame = catalogueFrames.firstOrNull { it.id == frameId } ?: return
        drawTarget = null
        uiState = uiState.copy(
            selectedId = frameId, sprite = null, glasses = null,
            spriteLoading = frame.sprite != null || frame.has3dModel,
        )
        if (frame.sprite == null && !frame.has3dModel) return
        ioExecutor.execute {
            // The model if there is one and it loads; the picture as well, as the fallback.
            val loaded = frame.modelUrl?.let { models.load(it) }
            val renderer = loaded?.let { ModelRenderer(it.model) }
            val bitmap = frame.sprite?.let { sprites.load(it.url) }
            runOnUiThread {
                if (uiState.selectedId != frameId) return@runOnUiThread
                uiState = uiState.copy(sprite = bitmap, spriteLoading = false)
                drawTarget = when {
                    renderer != null -> DrawTarget.Solid(renderer, loaded?.texture)
                    bitmap != null -> DrawTarget.Flat(frame, bitmap.width, bitmap.height)
                    else -> null
                }
            }
        }
    }

    private fun toggleSort() {
        uiState = uiState.copy(sortByFit = !uiState.sortByFit)
        refreshFits()
    }

    // Catalogue and ratings

    private fun loadCatalogue() {
        uiState = uiState.copy(catalogue = CatalogueStatus.Loading)
        ioExecutor.execute {
            val result = runCatching { repository.load() }
            runOnUiThread {
                result.onSuccess { c ->
                    catalogueFrames = c.frames
                    bands = c.bands
                    uiState = uiState.copy(catalogue = CatalogueStatus.Loaded(c.fromCache), ratingsSet = c.bands.any { !it.isPlaceholder })
                    // A picked frame that is no longer in the catalogue is dropped; refreshFits picks another.
                    if (c.frames.none { it.id == uiState.selectedId }) {
                        drawTarget = null
                        uiState = uiState.copy(selectedId = null, sprite = null, glasses = null)
                    }
                    refreshFits()
                }.onFailure { e ->
                    Log.w(TAG, "catalogue failed", e)
                    uiState = uiState.copy(catalogue = CatalogueStatus.Failed(e.message ?: e.javaClass.simpleName))
                }
            }
        }
    }

    /** Re-rates every frame for the current PD and face width, and re-sorts. Main thread. */
    private fun refreshFits() {
        val pd = uiState.pdMm ?: return
        val fits = catalogueFrames.map { FrameItem(it, fitFrame(it, pd, uiState.faceWidthMm, bands)) }
        val ordered = if (uiState.sortByFit) {
            val byId = fits.associateBy { it.frame.id }
            rankFrames(fits.map { it.fit }, bands).map { byId.getValue(it.frameId) }
        } else fits
        uiState = uiState.copy(frames = ordered)
        // Nothing picked yet (the catalogue can arrive before the PD is typed): pick the best fit.
        if (uiState.selectedId == null) ordered.firstOrNull()?.let { selectFrame(it.frame.id) }
    }

    // Camera and tracking

    private fun ensureCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            requestCameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        if (cameraStarted) return
        cameraStarted = true
        camera.start(AnalysisResolution.VGA)
    }

    override fun onResults(resultBundle: FaceLandmarkerHelper.ResultBundle) {
        val sample = FrameSampler.from(resultBundle, focalPx)
        if (sample == null) {
            onEmpty(resultBundle.inputImageWidth, resultBundle.inputImageHeight)
            return
        }
        val nowSec = SystemClock.uptimeMillis() / 1000.0
        // Null when the head cannot be placed or is turned past the fade: nothing is drawn then.
        val head = headTracker.update(sample, nowSec)
        val glasses = head?.let { h -> drawTarget?.let { draw(it, h) } }

        // Face width is only measured while facing the camera: turned, the face looks narrower.
        val turn = sample.transformMatrix?.let { HeadPose.fromMatrix(it) }?.let { max(abs(it.yawDeg), abs(it.pitchDeg)) }
        val facing = turn != null && turn <= FACING_MAX_DEG
        val faceWidth = if (facing) runCatching { measureFrame(sample).faceWidthMm }.getOrNull() else null
        val medianWidth = faceWidth?.let { rememberFaceWidth(it) }
        if (isDebugBuild && head != null) logPose(sample.transformMatrix!!, head)

        runOnUiThread {
            uiState = uiState.copy(
                faceVisible = true,
                imageWidth = resultBundle.inputImageWidth,
                imageHeight = resultBundle.inputImageHeight,
                glasses = glasses,
                faceWidthMm = medianWidth ?: uiState.faceWidthMm,
            )
            maybeRefreshFits()
        }
    }

    /** The picked frame drawn on [head]. Tracking thread. */
    private fun draw(target: DrawTarget, head: HeadFrame): GlassesDraw? = runCatching {
        when (target) {
            is DrawTarget.Solid -> GlassesDraw.Solid(target.renderer.render(head), target.texture)
            is DrawTarget.Flat -> GlassesDraw.Flat(
                placeSprite(head, target.frame.sprite!!.anchors, target.frame.totalWidthMm, target.spriteWidth, target.spriteHeight)
            )
        }
    }.onFailure { Log.w(TAG, "drawing failed", it) }.getOrNull()

    /**
     * Debug builds: once a second, the numbers needed to check the head axes on a phone. Turn your
     * head so your face's right side (the image's left, mirrored preview) comes toward the camera:
     * yaw and xAxisZ should change sign together with what the glasses do on screen.
     */
    private fun logPose(matrix: FloatArray, head: HeadFrame) {
        val now = SystemClock.uptimeMillis()
        if (now - lastPoseLogMs < 1000) return
        lastPoseLogMs = now
        val pose = HeadPose.fromMatrix(matrix)
        Log.d(
            TAG,
            "pose yaw=%.1f pitch=%.1f roll=%.1f xAxisZ=%.2f pxPerMm=%.2f dist=%s opacity=%.2f".format(
                pose.yawDeg, pose.pitchDeg, pose.rollDeg, head.rotation.column(0).z, head.pxPerMm,
                head.distanceMm?.let { "%.0f".format(it) }, head.opacity,
            ),
        )
    }

    override fun onEmpty(inputImageWidth: Int, inputImageHeight: Int) {
        // The next face may be someone else: start fresh, size included.
        headTracker.reset()
        headTracker.forgetSize()
        runOnUiThread {
            uiState = uiState.copy(faceVisible = false, glasses = null, imageWidth = inputImageWidth, imageHeight = inputImageHeight)
        }
    }

    override fun onError(error: String) {
        runOnUiThread { uiState = uiState.copy(message = getString(R.string.landmarker_failed, error)) }
    }

    /** Median of the last face widths: one frame's value is too noisy to rate with. Tracking thread. */
    private fun rememberFaceWidth(mm: Double): Double {
        faceWidths.addLast(mm)
        while (faceWidths.size > FACE_WIDTH_WINDOW) faceWidths.removeFirst()
        val sorted = faceWidths.sorted()
        return sorted[sorted.size / 2]
    }

    /** Ratings follow the face width, but at most once a second so the list does not jump about. */
    private fun maybeRefreshFits() {
        val now = SystemClock.uptimeMillis()
        if (now - lastFitUpdateMs < FIT_REFRESH_MS) return
        lastFitUpdateMs = now
        refreshFits()
    }

    private companion object {
        const val TAG = "TryOnActivity"
        const val KEY_TRYING_ON = "trying_on"
        const val FACE_WIDTH_WINDOW = 45
        const val FIT_REFRESH_MS = 1000L
    }
}
