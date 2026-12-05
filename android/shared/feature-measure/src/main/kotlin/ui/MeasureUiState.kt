package oyoon.feature.measure.ui

import androidx.camera.core.AspectRatio
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import oyoon.core.capture.CaptureState
import oyoon.core.gate.RejectReason

/** Everything the measurement screen shows. Replaced as a whole on every frame. */
data class MeasureUiState(
    /** Latest landmarks for the overlay, or null when no face is visible. */
    val face: FaceLandmarkerResult? = null,
    val imageWidth: Int = 1,
    val imageHeight: Int = 1,
    val status: ChipStatus = ChipStatus.Searching,
    /** Live PD from accepted frames only (debug text); the user sees [capture]'s final PD. */
    val pdMm: Double? = null,
    /** Start button, hold countdown, final locked PD. */
    val capture: CaptureState = CaptureState.Idle,
    /** Error or permission message, shown instead of the normal status. */
    val message: String? = null,
    /** Camera focal length in analysis-image pixels, or null; sizes the face guide oval. */
    val focalLengthPx: Double? = null,
    /** Camera-to-iris distance of the latest frame in mm, or null; drives the guide hints. */
    val distanceMm: Double? = null,
    /** Mean MediaPipe iris width of the latest frame in pixels, or null. */
    val irisPx: Double? = null,
    /** Debug-build only text lines (timing, resolution, iris, pose). */
    val debugLines: List<String> = emptyList(),
)

sealed interface ChipStatus {
    data object Searching : ChipStatus
    data object Accepted : ChipStatus
    data class Rejected(val reason: RejectReason) : ChipStatus
}

/** Analysis resolutions selectable from the debug bar, in landscape (sensor) terms. */
enum class AnalysisResolution(val width: Int, val height: Int, val aspectRatio: Int) {
    VGA(640, 480, AspectRatio.RATIO_4_3),
    HD(1280, 720, AspectRatio.RATIO_16_9),
    FULL_HD(1920, 1080, AspectRatio.RATIO_16_9),
}
