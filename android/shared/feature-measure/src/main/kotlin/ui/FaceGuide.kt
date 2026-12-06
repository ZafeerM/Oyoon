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
 * Oval face guide (where to put the head) inside a bright halo. The gate in :shared:core
 * still decides which frames are measured; the guide only steers the user there.
 *
 * Accuracy depends on how many camera pixels cover the iris, so the guide aims for a camera
 * distance, not a share of the screen: the same share of the screen is 21 cm on one phone and
 * 44 cm on another, because lenses and preview crops differ. With the camera's focal length the
 * oval is drawn the size a face has at [TARGET_DISTANCE_MM] on this phone.
 */
object FaceGuideGeometry {
    /**
     * Distance the oval is sized for. At about 21 cm the SM-T870 gave 27 px irises at 640×480
     * and a PD within 1 mm; much closer, fixed-focus cameras blur and the near-to-far PD
     * correction grows.
     */
    const val TARGET_DISTANCE_MM = 210.0

    /** "Move back" below this camera distance. */
    const val MIN_DISTANCE_MM = 170.0

    /** "Move closer" above this camera distance. */
    const val MAX_DISTANCE_MM = 260.0

    /** "Move closer" below this mean iris width; same as the gate's TOO_FAR limit. */
    const val MIN_IRIS_PX = 24.0

    /** Adult cheek-to-cheek width (landmarks 234 to 454), in mm. Only sizes the oval. */
    const val FACE_WIDTH_MM = 130.0

    /** Face width / oval width when the face is at the target distance. */
    const val FACE_FILL = 0.92f

    /** Oval width limits and default (no focal length known), as fractions of the screen width. */
    const val MIN_OVAL_FRACTION = 0.45f
    const val MAX_OVAL_FRACTION = 0.92f
    const val DEFAULT_OVAL_FRACTION = 0.75f

    /** Oval height / width, about a face's proportions. */
    const val OVAL_ASPECT = 1.3f

    /** Tallest oval, as a fraction of the screen height. */
    const val MAX_OVAL_HEIGHT_FRACTION = 0.86f

    /** Oval centre height as a fraction of the screen height (a little above the middle). */
    const val OVAL_CENTRE_Y_FRACTION = 0.42f

    /** Eye line inside the oval, as a fraction of the oval height from its top. */
    const val EYE_LINE_FRACTION = 0.42f

    /** Without a focal length: face width / oval width accepted as "fits". */
    const val MIN_FIT = 0.80f
    const val MAX_FIT = 1.10f

    /** Largest distance of the nose bridge from the oval's eye-line centre, as a fraction of the oval width. */
    const val MAX_OFF_CENTRE = 0.15f

    /**
     * Oval for this screen. [focalLengthPx] is the camera focal length in pixels of the
     * [imageWidth] x [imageHeight] analysis image; null gives the default size.
     */
    fun oval(screen: Size, focalLengthPx: Double?, imageWidth: Int, imageHeight: Int): Rect {
        val fraction = if (focalLengthPx == null || focalLengthPx <= 0.0 || imageWidth <= 1) {
            DEFAULT_OVAL_FRACTION
        } else {
            val faceImagePx = focalLengthPx * FACE_WIDTH_MM / TARGET_DISTANCE_MM
            val faceScreenPx = faceImagePx * PreviewMapping.scale(screen.width, screen.height, imageWidth, imageHeight)
            (faceScreenPx / FACE_FILL / screen.width).toFloat().coerceIn(MIN_OVAL_FRACTION, MAX_OVAL_FRACTION)
        }
        var width = screen.width * fraction
        var height = width * OVAL_ASPECT
        // Landscape screens: keep the face shape and shrink both sides to fit the height.
        val maxHeight = screen.height * MAX_OVAL_HEIGHT_FRACTION
        if (height > maxHeight) {
            height = maxHeight
            width = height / OVAL_ASPECT
        }
        val centreY = maxOf(screen.height * OVAL_CENTRE_Y_FRACTION, height / 2f + screen.height * 0.03f)
        val centre = Offset(screen.width / 2f, centreY)
        return Rect(centre.x - width / 2f, centre.y - height / 2f, centre.x + width / 2f, centre.y + height / 2f)
    }

    /**
     * Where the face is relative to the guide. Uses the camera distance and iris width when
     * known (they are what accuracy depends on), else the face width against the oval.
     */
    fun fit(
        screen: Size,
        oval: Rect,
        face: FaceLandmarkerResult?,
        imageWidth: Int,
        imageHeight: Int,
        distanceMm: Double?,
        irisPx: Double?,
    ): FaceFit {
        val points = face?.faceLandmarks()?.firstOrNull() ?: return FaceFit.NO_FACE
        if (points.size < Landmarks.COUNT) return FaceFit.NO_FACE
        val mapping = PreviewMapping(screen.width, screen.height, imageWidth, imageHeight)
        fun at(i: Int) = mapping.map(points[i].x(), points[i].y())
        val bridge = at(Landmarks.NOSE_BRIDGE)
        val eyeLine = Offset(oval.center.x, oval.top + oval.height * EYE_LINE_FRACTION)
        if (abs(bridge.x - eyeLine.x) > MAX_OFF_CENTRE * oval.width ||
            abs(bridge.y - eyeLine.y) > MAX_OFF_CENTRE * oval.width
        ) {
            return FaceFit.OFF_CENTRE
        }
        if (distanceMm != null) {
            return when {
                distanceMm < MIN_DISTANCE_MM -> FaceFit.TOO_BIG
                distanceMm > MAX_DISTANCE_MM -> FaceFit.TOO_SMALL
                irisPx != null && irisPx < MIN_IRIS_PX -> FaceFit.TOO_SMALL
                else -> FaceFit.FITS
            }
        }
        if (irisPx != null && irisPx < MIN_IRIS_PX) return FaceFit.TOO_SMALL
        val faceWidth = (at(Landmarks.FACE_RIGHT) - at(Landmarks.FACE_LEFT)).let { hypot(it.x, it.y) }
        val ratio = faceWidth / oval.width
        return when {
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
 * Bright halo with the [oval] cut out over the face. The halo turns most of the screen into
 * a soft light that lights the face (screen brightness is also raised by the activity);
 * [lowLight] makes it brighter still. The oval outline is green when the face [fit]s and
 * the frame is [accepted], amber when the face fits but the frame is rejected, white otherwise.
 */
@Composable
fun FaceGuide(oval: Rect, fit: FaceFit, accepted: Boolean, lowLight: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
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
