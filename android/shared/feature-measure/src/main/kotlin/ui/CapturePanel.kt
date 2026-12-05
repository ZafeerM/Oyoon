package oyoon.feature.measure.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import oyoon.core.capture.CaptureState
import oyoon.core.capture.FailReason
import oyoon.feature.measure.R

private val StartGradient = Brush.linearGradient(listOf(Color(0xFF00B4D8), Color(0xFF5E60CE)))
private val LockedGradient = Brush.linearGradient(listOf(Color(0xFF1B9E4B), Color(0xFF0E7C3A)))
private val PanelScrim = Color(0xCC101418)
private val LockedGreen = Color(0xFF2ECC71)
private val SoftWhite = Color(0xCCFFFFFF)
private val MAX_PANEL_WIDTH = 520.dp

/**
 * Bottom panel of the measuring screen: the Start button, then alignment, the hold countdown,
 * and the final locked PD (or a retry message).
 */
@Composable
fun CapturePanel(state: CaptureState, onStart: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    // Phone width at most: on a tablet in landscape a full-width bar is too much.
    AnimatedContent(
        targetState = state,
        contentKey = { it::class },
        transitionSpec = { (fadeIn(tween(250)) + scaleIn(tween(250), initialScale = 0.96f)) togetherWith fadeOut(tween(150)) },
        modifier = modifier.widthIn(max = MAX_PANEL_WIDTH),
        label = "capture",
    ) { s ->
        when (s) {
            CaptureState.Idle -> StartButton(onStart)
            CaptureState.Aligning -> AligningCard(onCancel)
            is CaptureState.Holding -> HoldingCard(s)
            is CaptureState.Locked -> LockedCard(s, onStart)
            is CaptureState.Failed -> FailedCard(s.reason, onStart)
        }
    }
}

@Composable
private fun StartButton(onClick: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 1f,
        targetValue = 1.035f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .scale(pulse)
            .clip(RoundedCornerShape(32.dp))
            .background(StartGradient)
            .clickable(onClick = onClick)
            .padding(vertical = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(R.string.capture_start),
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
            )
            Text(stringResource(R.string.capture_start_hint), color = SoftWhite, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Panel(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(PanelScrim)
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) { content() }
}

@Composable
private fun AligningCard(onCancel: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.capture_aligning), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.capture_aligning_hint), color = SoftWhite, fontSize = 13.sp)
            }
            TextButton(onClick = onCancel) { Text(stringResource(R.string.capture_cancel), color = SoftWhite) }
        }
    }
}

@Composable
private fun HoldingCard(state: CaptureState.Holding) {
    val progress by animateFloatAsState(state.progress.toFloat(), tween(300), label = "progress")
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(76.dp)) {
                    val stroke = 7.dp.toPx()
                    drawArc(Color(0x33FFFFFF), 0f, 360f, false, style = Stroke(stroke))
                    drawArc(
                        Brush.sweepGradient(listOf(Color(0xFF00B4D8), LockedGreen, Color(0xFF00B4D8))),
                        -90f, 360f * progress, false,
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
                Text(
                    if (state.secondsLeft > 0) state.secondsLeft.toString() else "…",
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Column {
                Text(stringResource(R.string.capture_holding), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.capture_holding_hint), color = SoftWhite, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun LockedCard(state: CaptureState.Locked, onAgain: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(LockedGradient)
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            CheckMark(Modifier.size(52.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.capture_locked_label), color = SoftWhite, fontSize = 14.sp)
                Text(
                    stringResource(R.string.pd_value, state.pdMm),
                    color = Color.White,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            TextButton(onClick = onAgain) { Text(stringResource(R.string.capture_again), color = Color.White) }
        }
    }
}

/** A white tick in a soft white circle. */
@Composable
private fun CheckMark(modifier: Modifier) {
    Canvas(modifier) {
        drawCircle(Color(0x33FFFFFF))
        val w = size.width
        val path = Path().apply {
            moveTo(w * 0.28f, w * 0.52f)
            lineTo(w * 0.44f, w * 0.68f)
            lineTo(w * 0.74f, w * 0.36f)
        }
        drawPath(path, Color.White, style = Stroke(w * 0.09f, cap = StrokeCap.Round))
        drawCircle(Color.White, radius = w / 2f - w * 0.03f, center = Offset(w / 2f, w / 2f), style = Stroke(w * 0.04f))
    }
}

@Composable
private fun FailedCard(reason: FailReason, onRetry: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(
                        when (reason) {
                            FailReason.NO_STEADY_FACE -> R.string.capture_failed_no_face
                            FailReason.NOT_STEADY -> R.string.capture_failed_not_steady
                        }
                    ),
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Box(
                Modifier
                    .height(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(StartGradient)
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.capture_retry), color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
