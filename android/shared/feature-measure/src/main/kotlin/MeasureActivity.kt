/*
 * Copyright 2023 The TensorFlow Authors. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *             http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Modified by Oyoon (2026): camera setup adapted from CameraFragment in
 * google-ai-edge/mediapipe-samples examples/face_landmarker/android. Merged
 * into a single Activity; removed navigation, settings sheet, blendshapes
 * list and back camera; uses ResolutionSelector instead of the deprecated
 * target aspect ratio; UI moved to Compose with a validity-gated live PD and
 * debug controls for analysis resolution, landmark labels, FPS and iris width;
 * full screen brightness while measuring; debug overlay and delegate switches
 * and per-stage timing; Start button, hold countdown and locked final PD with
 * sounds and haptics.
 * Later moved from :app (MainActivity) to :shared:feature-measure (MeasureActivity).
 */
package oyoon.feature.measure

import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.os.Build
import android.util.Size
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import oyoon.core.capture.CaptureState
import oyoon.core.capture.PdCapture
import oyoon.core.gate.GateResult
import oyoon.core.gate.RejectReason
import oyoon.core.geometry.HeadPose
import oyoon.core.measure.irisDiameterPxA
import oyoon.core.measure.irisDiameterPxB
import oyoon.core.measure.cameraDistanceMm
import oyoon.core.measure.eyeContrast
import oyoon.core.measure.nearPdMm
import oyoon.core.measure.nearToFarFactor
import oyoon.core.measure.irisWidth
import oyoon.core.measure.measureFrame
import oyoon.core.model.FrameSample
import oyoon.feature.measure.live.LiveMeasurer
import oyoon.feature.measure.sound.Chimes
import oyoon.feature.measure.ui.AnalysisResolution
import oyoon.feature.measure.ui.ChipStatus
import oyoon.feature.measure.ui.MeasureScreen
import oyoon.feature.measure.ui.MeasureUiState
import oyoon.tracking.camera.focalLengthPx
import oyoon.tracking.landmarker.DelegateMode
import oyoon.tracking.landmarker.FaceLandmarkerHelper
import oyoon.tracking.landmarker.FrameSampler
import oyoon.tracking.ui.DrawTimer
import oyoon.tracking.ui.OverlayMode
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * PD measurement screen. Lives in :shared:feature-measure so any app can launch it;
 * the app module that wants it declares it in its own manifest (see apps/pd).
 */
class MeasureActivity : ComponentActivity(), FaceLandmarkerHelper.LandmarkerListener {

    private lateinit var previewView: PreviewView

    /** Single thread that creates, runs and closes the landmarker (needed for GPU). */
    private lateinit var backgroundExecutor: ExecutorService
    private lateinit var faceLandmarkerHelper: FaceLandmarkerHelper
    private var cameraProvider: ProcessCameraProvider? = null

    /** Debug tools (FPS, resolution, iris px, labels) only in debuggable builds. */
    private var isDebugBuild = false

    // Compose state, written on the main thread only.
    private var uiState by mutableStateOf(MeasureUiState())
    private var showLabels by mutableStateOf(false)
    private var resolutionState by mutableStateOf(AnalysisResolution.VGA)
    private var overlayMode by mutableStateOf(OverlayMode.FULL)
    private var delegateMode by mutableStateOf(DelegateMode.AUTO)
    private val drawTimer = DrawTimer()

    // Read on the MediaPipe result thread, written on the main thread.
    @Volatile private var resolution = AnalysisResolution.VGA
    @Volatile private var actualResolution = "?"
    /** Front camera focal length in analysis-image pixels; null if the camera does not say. */
    @Volatile private var focalPx: Double? = null
    private val fpsCounter = FpsCounter()

    /** Gate + live PD. Only touched on the MediaPipe result thread. */
    private val liveMeasurer = LiveMeasurer()
    /** Set on the main thread to ask the result thread to clear [liveMeasurer]. */
    @Volatile private var resetMeasurer = false

    /** Start / final PD. Only touched on the MediaPipe result thread. */
    private val capture = PdCapture()
    /** Set on the main thread; applied by the result thread on the next frame. */
    @Volatile private var captureRequest: CaptureRequest? = null
    private enum class CaptureRequest { START, CANCEL }
    private var lastHoldStillCueMs = 0L

    private lateinit var chimes: Chimes

    private val requestCameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera()
            else uiState = uiState.copy(message = getString(R.string.camera_permission_needed))
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        isDebugBuild = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        // Show the whole camera frame: a face close enough to measure accurately must fit on screen.
        previewView = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FIT_CENTER }

        savedInstanceState?.let {
            resolution = AnalysisResolution.entries[it.getInt(KEY_RESOLUTION, 0)]
            resolutionState = resolution
            showLabels = it.getBoolean(KEY_LABELS, false)
            overlayMode = OverlayMode.entries[it.getInt(KEY_OVERLAY, 0)]
            delegateMode = DelegateMode.entries[it.getInt(KEY_DELEGATE, 0)]
        }
        // The screen is the light for the face (the halo around the face guide).
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            MeasureScreen(
                state = uiState,
                previewView = previewView,
                isDebugBuild = isDebugBuild,
                showLabels = showLabels,
                resolution = resolutionState,
                overlayMode = overlayMode,
                delegateMode = delegateMode,
                drawTimer = drawTimer,
                onResolutionSelected = ::selectResolution,
                onToggleLabels = { showLabels = !showLabels },
                onOverlaySelected = { overlayMode = it },
                onDelegateSelected = ::selectDelegate,
                onStart = ::startCapture,
                onCancel = ::cancelCapture,
            )
        }

        chimes = Chimes()
        backgroundExecutor = Executors.newSingleThreadExecutor()
        faceLandmarkerHelper = FaceLandmarkerHelper(applicationContext, this, delegateMode)

        if (hasCameraPermission()) {
            startCamera()
        } else {
            requestCameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_RESOLUTION, resolution.ordinal)
        outState.putBoolean(KEY_LABELS, showLabels)
        outState.putInt(KEY_OVERLAY, overlayMode.ordinal)
        outState.putInt(KEY_DELEGATE, delegateMode.ordinal)
    }

    override fun onResume() {
        super.onResume()
        setFullBrightness(true)
        backgroundExecutor.execute { faceLandmarkerHelper.setup() }
    }

    override fun onPause() {
        super.onPause()
        setFullBrightness(false)
        backgroundExecutor.execute { faceLandmarkerHelper.close() }
        resetMeasurer = true
        cancelCapture()
        uiState = uiState.copy(face = null, status = ChipStatus.Searching)
    }

    override fun onDestroy() {
        super.onDestroy()
        chimes.release()
        backgroundExecutor.shutdown()
    }

    private fun selectResolution(option: AnalysisResolution) {
        if (option == resolution) return
        resolution = option
        resolutionState = option
        fpsCounter.reset()
        // Iris sizes change with resolution, so old history and PD frames no longer apply.
        resetMeasurer = true
        cancelCapture()
        uiState = uiState.copy(face = null, status = ChipStatus.Searching, pdMm = null)
        cameraProvider?.let { bindCameraUseCases(it) }
    }

    /** Full screen brightness while measuring, so the halo lights the face; system brightness otherwise. */
    private fun setFullBrightness(on: Boolean) {
        window.attributes = window.attributes.apply {
            screenBrightness =
                if (on) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL
                else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
    }

    private fun startCapture() {
        captureRequest = CaptureRequest.START
        uiState = uiState.copy(capture = CaptureState.Aligning)
        chimes.play(Chimes.Sound.START)
    }

    private fun cancelCapture() {
        captureRequest = CaptureRequest.CANCEL
        uiState = uiState.copy(capture = CaptureState.Idle)
    }

    /**
     * Applies a pending Start/Cancel, feeds this frame's PD (null unless the gate accepted it)
     * to [capture], and plays the sounds for what changed. Result thread only.
     */
    private fun stepCapture(sample: FrameSample?, gate: GateResult?): CaptureState {
        val now = SystemClock.elapsedRealtime()
        when (captureRequest) {
            CaptureRequest.START -> capture.start(now)
            CaptureRequest.CANCEL -> capture.cancel()
            null -> Unit
        }
        captureRequest = null
        val before = capture.state
        val framePd = if (gate == GateResult.Accepted && sample != null) measureFrame(sample).pdMm else null
        val after = capture.onFrame(now, framePd)
        playCues(before, after, gate, now)
        return after
    }

    private fun playCues(before: CaptureState, after: CaptureState, gate: GateResult?, now: Long) {
        when {
            after is CaptureState.Locked && before !is CaptureState.Locked -> {
                chimes.play(Chimes.Sound.LOCKED)
                runOnUiThread { hapticConfirm() }
            }
            after is CaptureState.Failed && before !is CaptureState.Failed -> chimes.play(Chimes.Sound.FAILED)
            after is CaptureState.Holding && before !is CaptureState.Holding -> chimes.play(Chimes.Sound.READY)
            after is CaptureState.Holding && before is CaptureState.Holding &&
                after.secondsLeft in 1 until before.secondsLeft -> chimes.play(Chimes.Sound.TICK)
            after == CaptureState.Aligning && before is CaptureState.Holding -> holdStillCue(now, force = true)
            (after == CaptureState.Aligning || after is CaptureState.Holding) &&
                (gate as? GateResult.Rejected)?.reason == RejectReason.UNSTABLE -> holdStillCue(now, force = false)
        }
    }

    /** "Hold still" sound, at most every [HOLD_STILL_CUE_MS] unless [force]d (the hold restarted). */
    private fun holdStillCue(now: Long, force: Boolean) {
        if (!force && now - lastHoldStillCueMs < HOLD_STILL_CUE_MS) return
        lastHoldStillCueMs = now
        chimes.play(Chimes.Sound.HOLD_STILL)
    }

    private fun hapticConfirm() {
        val effect =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.LONG_PRESS
        window.decorView.performHapticFeedback(effect)
    }

    /** Debug: restarts the landmarker with [mode] (AUTO times GPU and CPU again). */
    private fun selectDelegate(mode: DelegateMode) {
        delegateMode = mode
        fpsCounter.reset()
        resetMeasurer = true
        cancelCapture()
        backgroundExecutor.execute { faceLandmarkerHelper.changeDelegateMode(mode) }
    }

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun startCamera() {
        if (cameraProvider != null) return
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val provider = providerFuture.get()
            cameraProvider = provider
            bindCameraUseCases(provider)
        }, ContextCompat.getMainExecutor(this))
    }

    /** (Re)binds preview + analysis for the current [resolution]. */
    private fun bindCameraUseCases(cameraProvider: ProcessCameraProvider) {
        // Preview and analysis share one aspect ratio so they show the same field
        // of view; otherwise the overlay would not line up with the preview.
        val aspectRatioStrategy =
            AspectRatioStrategy(resolution.aspectRatio, AspectRatioStrategy.FALLBACK_RULE_AUTO)

        // The bound size is given in display orientation, so swap it in portrait.
        val portrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        val boundSize =
            if (portrait) Size(resolution.height, resolution.width)
            else Size(resolution.width, resolution.height)

        val preview = Preview.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder().setAspectRatioStrategy(aspectRatioStrategy).build()
            )
            .build()
            .also { it.surfaceProvider = previewView.surfaceProvider }

        val imageAnalysis = ImageAnalysis.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(aspectRatioStrategy)
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            boundSize,
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                        )
                    )
                    .build()
            )
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()
            .also {
                it.setAnalyzer(backgroundExecutor) { image ->
                    faceLandmarkerHelper.detectLiveStream(image, isFrontCamera = true)
                }
            }

        try {
            cameraProvider.unbindAll()
            val camera = cameraProvider.bindToLifecycle(
                this, CameraSelector.DEFAULT_FRONT_CAMERA, preview, imageAnalysis
            )
            // Buffer size as delivered by the sensor (landscape), e.g. 640x480.
            val bufferSize = imageAnalysis.resolutionInfo?.resolution
            actualResolution = bufferSize?.let { "${it.width}×${it.height}" } ?: "?"
            focalPx = bufferSize?.let { focalLengthPx(camera.cameraInfo, it.width, it.height) }
        } catch (e: Exception) {
            Log.e(TAG, "Camera binding failed", e)
            uiState = uiState.copy(
                message = getString(R.string.landmarker_failed, e.message ?: "camera unavailable")
            )
        }
    }

    override fun onResults(resultBundle: FaceLandmarkerHelper.ResultBundle) {
        if (resetMeasurer) {
            liveMeasurer.reset()
            resetMeasurer = false
        }
        val resultStart = SystemClock.uptimeMillis()
        val sample = FrameSampler.from(resultBundle, focalPx)?.takeIf { it.transformMatrix != null }
        val update = sample?.let(liveMeasurer::process)
        val captureState = stepCapture(sample, update?.gate)
        val resultMs = SystemClock.uptimeMillis() - resultStart
        val fps = fpsCounter.tick()
        val debugLines = if (isDebugBuild) debugLines(resultBundle, sample, fps, resultMs) else emptyList()
        if (isDebugBuild) logTiming(resultBundle, resultMs, fps)
        val status = when (val gate = update?.gate) {
            null -> ChipStatus.Searching
            GateResult.Accepted -> ChipStatus.Accepted
            is GateResult.Rejected -> ChipStatus.Rejected(gate.reason)
        }
        val distanceMm = sample?.let(::cameraDistanceMm)
        val irisPx = sample?.let { (irisDiameterPxA(it) + irisDiameterPxB(it)) / 2.0 }
        val focal = focalPx
        runOnUiThread {
            uiState = uiState.copy(
                face = resultBundle.result,
                imageWidth = resultBundle.inputImageWidth,
                imageHeight = resultBundle.inputImageHeight,
                focalLengthPx = focal,
                distanceMm = distanceMm,
                irisPx = irisPx,
                capture = captureState,
                status = status,
                // Only accepted frames change the PD; otherwise keep the last value.
                pdMm = update?.pdMm ?: uiState.pdMm,
                debugLines = debugLines,
            )
        }
    }

    override fun onEmpty(inputImageWidth: Int, inputImageHeight: Int) {
        val captureState = stepCapture(null, null)
        val fps = fpsCounter.tick()
        val debugLines = if (isDebugBuild) debugLines(null, null, fps, 0L) else emptyList()
        runOnUiThread {
            uiState = uiState.copy(
                face = null, status = ChipStatus.Searching, debugLines = debugLines, capture = captureState,
                imageWidth = inputImageWidth, imageHeight = inputImageHeight, focalLengthPx = focalPx,
                distanceMm = null, irisPx = null,
            )
        }
    }

    override fun onError(error: String) {
        Log.e(TAG, error)
        runOnUiThread { uiState = uiState.copy(message = getString(R.string.landmarker_failed, error)) }
    }

    /** Debug text: timing per stage, delegate, resolution, iris width, head pose and brightness. */
    private fun debugLines(
        bundle: FaceLandmarkerHelper.ResultBundle?,
        sample: FrameSample?,
        fps: Float,
        resultMs: Long,
    ): List<String> {
        val delegate = faceLandmarkerHelper.delegate?.name ?: "?"
        val lines = mutableListOf(
            getString(R.string.debug_timing, delegate, bundle?.inferenceTimeMs ?: 0L, fps),
            getString(
                R.string.debug_stages,
                bundle?.convertMs ?: 0L, bundle?.mediapipeMs ?: 0L, resultMs, drawTimer.lastMicros / 1000.0,
            ),
            getString(R.string.debug_resolution, resolution.width, resolution.height, actualResolution),
        )
        lines += getString(
            R.string.debug_live_pd,
            uiState.pdMm?.let { String.format(Locale.US, "%.1f mm", it) } ?: "-",
            capture.state.toString(),
        )
        faceLandmarkerHelper.delegateReport.takeIf { it.isNotEmpty() }?.let {
            lines += getString(R.string.debug_delegate, it)
        }
        if (sample == null) {
            lines += getString(R.string.debug_no_face)
        } else {
            val a = irisDiameterPxA(sample)
            val b = irisDiameterPxB(sample)
            lines += getString(R.string.debug_iris, a, b, (a + b) / 2.0)
            val scaleIris = irisWidth(sample)
            lines += getString(
                R.string.debug_eye_contrast,
                eyeContrast(sample)?.let { String.format(Locale.US, "%.0f", it) } ?: "-",
                scaleIris.px, scaleIris.source.name,
            )
            val distance = cameraDistanceMm(sample)
            lines += getString(
                R.string.debug_distance,
                distance?.let { String.format(Locale.US, "%.0f", it / 10.0) } ?: "-",
                focalPx?.let { String.format(Locale.US, "%.0f", it) } ?: "-",
                nearPdMm(sample),
                distance?.let { String.format(Locale.US, "×%.3f", nearToFarFactor(it)) } ?: "none",
            )
            sample.transformMatrix?.let(HeadPose::fromMatrix)?.let { pose ->
                lines += getString(
                    R.string.debug_pose, pose.yawDeg, pose.pitchDeg, pose.rollDeg, sample.brightness ?: Double.NaN
                )
            }
        }
        return lines
    }

    /** Debug builds: one Logcat line per frame with the time each stage took. */
    private fun logTiming(bundle: FaceLandmarkerHelper.ResultBundle, resultMs: Long, fps: Float) {
        Log.d(
            LiveMeasurer.TAG,
            String.format(
                Locale.US,
                "timing delegate=%s convert=%dms mediapipe=%dms result=%dms draw=%.1fms total=%dms fps=%.1f overlay=%s",
                faceLandmarkerHelper.delegate?.name ?: "?",
                bundle.convertMs, bundle.mediapipeMs, resultMs, drawTimer.lastMicros / 1000.0,
                bundle.inferenceTimeMs, fps, overlayMode,
            ),
        )
    }

    /** Processed frames per second, averaged over roughly one-second windows. */
    private class FpsCounter {
        private var windowStart = 0L
        private var frames = 0
        private var fps = 0f

        @Synchronized
        fun tick(): Float {
            val now = SystemClock.elapsedRealtime()
            if (windowStart == 0L) windowStart = now
            frames++
            val elapsed = now - windowStart
            if (elapsed >= 1000) {
                fps = frames * 1000f / elapsed
                frames = 0
                windowStart = now
            }
            return fps
        }

        @Synchronized
        fun reset() {
            windowStart = 0L
            frames = 0
            fps = 0f
        }
    }

    companion object {
        private const val TAG = "MeasureActivity"
        private const val KEY_RESOLUTION = "analysis_resolution"
        private const val KEY_LABELS = "show_labels"
        private const val KEY_OVERLAY = "overlay_mode"
        private const val KEY_DELEGATE = "delegate_mode"
        private const val HOLD_STILL_CUE_MS = 4_000L
    }
}
