package oyoon.feature.measure.ui

import oyoon.tracking.camera.AnalysisResolution
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import oyoon.core.capture.CaptureState
import oyoon.core.gate.RejectReason
import oyoon.feature.measure.R
import oyoon.tracking.landmarker.DelegateMode
import oyoon.tracking.ui.DrawTimer
import oyoon.tracking.ui.FaceOverlay
import oyoon.tracking.ui.OverlayMode

private val ChipGreen = Color(0xFF1B9E4B)
private val ChipRed = Color(0xFFC62828)
private val ChipGrey = Color(0xFF424242)
private val Scrim = Color(0x99000000)

/**
 * Live measurement screen (S2-AND-2): camera preview with the face mesh, a bright halo with
 * an oval face guide, a status chip and the live PD. Debug builds also get switches for the
 * debug text (timing, iris, pose, distance; off by default), resolution, landmark labels, the
 * overlay and the MediaPipe delegate.
 */
@Composable
fun MeasureScreen(
    state: MeasureUiState,
    previewView: PreviewView,
    isDebugBuild: Boolean,
    showLabels: Boolean,
    resolution: AnalysisResolution,
    overlayMode: OverlayMode,
    delegateMode: DelegateMode,
    drawTimer: DrawTimer,
    onResolutionSelected: (AnalysisResolution) -> Unit,
    onToggleLabels: () -> Unit,
    onOverlaySelected: (OverlayMode) -> Unit,
    onDelegateSelected: (DelegateMode) -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
) {
    var showDebugInfo by rememberSaveable { mutableStateOf(false) }
    MaterialTheme(colorScheme = darkColorScheme()) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
            val screen = with(LocalDensity.current) { Size(maxWidth.toPx(), maxHeight.toPx()) }
            val oval = FaceGuideGeometry.oval(screen, state.focalLengthPx, state.imageWidth, state.imageHeight)
            val fit = FaceGuideGeometry.fit(
                screen, oval, state.face, state.imageWidth, state.imageHeight, state.distanceMm, state.irisPx,
            )
            val lowLight = (state.status as? ChipStatus.Rejected)?.reason.let {
                it == RejectReason.TOO_DARK || it == RejectReason.NO_IRIS_EDGE
            }

            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            FaceOverlay(
                result = state.face,
                imageWidth = state.imageWidth,
                imageHeight = state.imageHeight,
                showLabels = isDebugBuild && showLabels,
                modifier = Modifier.fillMaxSize(),
                mode = overlayMode,
                drawTimer = drawTimer,
            )
            FaceGuide(
                oval = oval,
                fit = fit,
                accepted = state.status == ChipStatus.Accepted || state.capture is CaptureState.Locked,
                lowLight = lowLight,
                modifier = Modifier.fillMaxSize(),
            )

            Column(
                Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (state.message != null) {
                        StatusChip(state.message, ChipRed)
                    } else if (state.capture is CaptureState.Locked) {
                        StatusChip(stringResource(R.string.chip_locked), ChipGreen)
                    } else {
                        StatusChip(chipText(state.status), chipColour(state.status))
                        fitText(fit)?.let { StatusChip(it, ChipGrey) }
                    }
                    if (isDebugBuild && showDebugInfo && state.debugLines.isNotEmpty()) DebugText(state.debugLines)
                }

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CapturePanel(
                        state.capture, onStart = onStart, onCancel = onCancel,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                    if (isDebugBuild) {
                        DebugBar(
                            showDebugInfo, resolution, showLabels, overlayMode, delegateMode,
                            { showDebugInfo = !showDebugInfo },
                            onResolutionSelected, onToggleLabels, onOverlaySelected, onDelegateSelected,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, colour: Color) {
    Surface(color = colour, shape = RoundedCornerShape(50)) {
        Text(
            text,
            color = Color.White,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun chipText(status: ChipStatus): String = stringResource(
    when (status) {
        ChipStatus.Searching -> R.string.chip_searching
        ChipStatus.Accepted -> R.string.chip_accepted
        is ChipStatus.Rejected -> when (status.reason) {
            RejectReason.YAW -> R.string.chip_yaw
            RejectReason.PITCH -> R.string.chip_pitch
            RejectReason.ROLL -> R.string.chip_roll
            RejectReason.TOO_FAR -> R.string.chip_too_far
            RejectReason.IRIS_MISMATCH -> R.string.chip_iris_mismatch
            RejectReason.UNSTABLE -> R.string.chip_unstable
            RejectReason.TOO_DARK -> R.string.chip_too_dark
            RejectReason.NO_IRIS_EDGE -> R.string.chip_no_iris_edge
        }
    }
)

/** Positioning hint under the chip, or null when the face fits the oval (or there is none). */
@Composable
private fun fitText(fit: FaceFit): String? = when (fit) {
    FaceFit.NO_FACE, FaceFit.FITS -> null
    FaceFit.OFF_CENTRE -> stringResource(R.string.guide_centre)
    FaceFit.TOO_SMALL -> stringResource(R.string.guide_closer)
    FaceFit.TOO_BIG -> stringResource(R.string.guide_back)
}

private fun chipColour(status: ChipStatus): Color = when (status) {
    ChipStatus.Searching -> ChipGrey
    ChipStatus.Accepted -> ChipGreen
    is ChipStatus.Rejected -> ChipRed
}

@Composable
private fun DebugText(lines: List<String>) {
    Text(
        lines.joinToString("\n"),
        color = Color.White,
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        modifier = Modifier.background(Scrim).padding(8.dp),
    )
}

@Composable
private fun DebugBar(
    showDebugInfo: Boolean,
    resolution: AnalysisResolution,
    showLabels: Boolean,
    overlayMode: OverlayMode,
    delegateMode: DelegateMode,
    onToggleDebugInfo: () -> Unit,
    onResolutionSelected: (AnalysisResolution) -> Unit,
    onToggleLabels: () -> Unit,
    onOverlaySelected: (OverlayMode) -> Unit,
    onDelegateSelected: (DelegateMode) -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(Scrim, RoundedCornerShape(12.dp))) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val labels = mapOf(
                AnalysisResolution.VGA to R.string.res_640,
                AnalysisResolution.HD to R.string.res_1280,
                AnalysisResolution.FULL_HD to R.string.res_1920,
            )
            for ((option, label) in labels) {
                DebugButton(stringResource(label), selected = option == resolution) { onResolutionSelected(option) }
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DebugButton(stringResource(R.string.debug_info), selected = showDebugInfo, onClick = onToggleDebugInfo)
            DebugButton(stringResource(R.string.labels), selected = showLabels, onClick = onToggleLabels)
            // Each tap moves to the next mode; the button shows the current one.
            DebugButton(stringResource(overlayLabel(overlayMode)), selected = overlayMode != OverlayMode.OFF) {
                onOverlaySelected(OverlayMode.entries[(overlayMode.ordinal + 1) % OverlayMode.entries.size])
            }
            DebugButton(stringResource(delegateLabel(delegateMode)), selected = true) {
                onDelegateSelected(DelegateMode.entries[(delegateMode.ordinal + 1) % DelegateMode.entries.size])
            }
        }
    }
}

private fun overlayLabel(mode: OverlayMode) = when (mode) {
    OverlayMode.FULL -> R.string.overlay_full
    OverlayMode.IRISES -> R.string.overlay_irises
    OverlayMode.OFF -> R.string.overlay_off
}

private fun delegateLabel(mode: DelegateMode) = when (mode) {
    DelegateMode.AUTO -> R.string.delegate_auto
    DelegateMode.GPU -> R.string.delegate_gpu
    DelegateMode.CPU -> R.string.delegate_cpu
}

@Composable
private fun DebugButton(text: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.alpha(if (selected) 1f else 0.45f)) {
        Text(text, color = Color.White, fontSize = 12.sp)
    }
}
