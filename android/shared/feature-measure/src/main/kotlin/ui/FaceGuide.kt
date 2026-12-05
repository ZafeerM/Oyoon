package oyoon.feature.measure.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import oyoon.core.model.Landmarks
import oyoon.tracking.ui.PreviewMapping
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Oval face guide (where to put the head) inside a bright halo. Pure screen geometry: the
 * gate in :shared:core still decides which frames are measured.
 */
object FaceGuideGeometry {
    /**
     * Oval width as a fraction of the screen width. Filling it puts the face at roughly
     * 30–40 cm from a typical front camera: far enough to limit the eyes turning inward
     * (which lowers PD close up), near enough for usable iris pixels. Tune with phone tests.
     */
    const val OVAL_WIDTH_FRACTION = 0.5f

    /** Oval height / width, about a face's proportions. */
    const val OVAL_ASPECT = 1.35f

    /** Oval centre height as a fraction of the screen height (a little above the middle). */
    const val OVAL_CENTRE_Y_FRACTION = 0.42f

    /** Eye line inside the oval, as a fraction of the oval height from its top. */
    const val EYE_LINE_FRACTION = 0.42f

    /** Face width (cheek to cheek) accepted as "fits", as a fraction of the oval width. */
    const val MIN_FIT = 0.80f
    const val MAX_FIT = 1.10f

    /** Largest distance of the nose bridge from the oval's eye-line centre, as a fraction of the oval width. */
    const val MAX_OFF_CENTRE = 0.15f

    fun oval(screen: Size): Rect {
        val width = screen.width * OVAL_WIDTH_FRACTION
        val height = width * OVAL_ASPECT
        val centre = Offset(screen.width / 2f, screen.height * OVAL_CENTRE_Y_FRACTION)
        return Rect(centre.x - width / 2f, centre.y - height / 2f, centre.x + width / 2f, centre.y + height / 2f)
    }

    /** Where the face is relative to the oval. */
    fun fit(screen: Size, face: FaceLandmarkerResult?, imageWidth: Int, imageHeight: Int): FaceFit {
        val points = face?.faceLandmarks()?.firstOrNull() ?: return FaceFit.NO_FACE
        if (points.size < Landmarks.COUNT) return FaceFit.NO_FACE
        val mapping = PreviewMapping(screen.width, screen.height, imageWidth, imageHeight)
        fun at(i: Int) = mapping.map(points[i].x(), points[i].y())
        val oval = oval(screen)
        val faceWidth = (at(Landmarks.FACE_RIGHT) - at(Landmarks.FACE_LEFT)).let { hypot(it.x, it.y) }
        val bridge = at(Landmarks.NOSE_BRIDGE)
        val eyeLine = Offset(oval.center.x, oval.top + oval.height * EYE_LINE_FRACTION)
        val ratio = faceWidth / oval.width
        return when {
            abs(bridge.x - eyeLine.x) > MAX_OFF_CENTRE * oval.width ||
                abs(bridge.y - eyeLine.y) > MAX_OFF_CENTRE * oval.width -> FaceFit.OFF_CENTRE
            ratio < MIN_FIT -> FaceFit.TOO_SMALL
            ratio > MAX_FIT -> FaceFit.TOO_BIG
            else -> FaceFit.FITS
        }
    }
}

enum class FaceFit { NO_FACE, OFF_CENTRE, TOO_SMALL, TOO_BIG, FITS }

private val GuideWhite = Color.White
private val GuideGreen = Color(0xFF43A047)
private val GuideAmber = Color(0xFFFFB300)
private val GuideEyeLine = Color(0x99FFFFFF)

/**
 * Bright halo with an oval cut out over the face. The halo turns most of the screen into
 * a soft light that lights the face (screen brightness is also raised by the activity);
 * [lowLight] makes it brighter still. The oval outline is green when the face [fit]s and
 * the frame is [accepted], amber when the face fits but the frame is rejected, white otherwise.
 */
@Composable
fun FaceGuide(fit: FaceFit, accepted: Boolean, lowLight: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val oval = FaceGuideGeometry.oval(size)
        val ovalPath = Path().apply { addOval(oval) }

        // Halo: everything outside the oval.
        clipPath(ovalPath, clipOp = ClipOp.Difference) {
            drawRect(Color.White.copy(alpha = if (lowLight) 0.97f else 0.85f))
        }

        val outline = when {
            fit == FaceFit.FITS && accepted -> GuideGreen
            fit == FaceFit.FITS -> GuideAmber
            else -> GuideWhite
        }
        val stroke = 4f * density
        // A dark edge first so the outline also shows against the white halo.
        drawOval(Color(0x66000000), oval.topLeft, oval.size, style = Stroke(stroke * 2.5f))
        drawOval(outline, oval.topLeft, oval.size, style = Stroke(stroke))

        val eyeY = oval.top + oval.height * FaceGuideGeometry.EYE_LINE_FRACTION
        val inset = oval.width * 0.18f
        drawLine(
            GuideEyeLine,
            Offset(oval.left + inset, eyeY),
            Offset(oval.right - inset, eyeY),
            strokeWidth = 1.5f * density,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f * density, 6f * density)),
        )
    }
}
