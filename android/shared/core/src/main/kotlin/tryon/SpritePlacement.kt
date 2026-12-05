package oyoon.core.tryon

import oyoon.core.filter.OneEuroFilter
import oyoon.core.geometry.Point2
import oyoon.core.model.FrameSample
import oyoon.core.model.Landmarks
import oyoon.core.model.SpriteAnchors
import oyoon.core.measure.mmPerPx
import kotlin.math.atan2

/**
 * Where to draw a glasses sprite on one camera image, in image pixels.
 *
 * To draw: move to [eyeMidImage], rotate by [rotationDeg], scale by [scale], then draw the sprite
 * so that its point [anchorSprite] lands there.
 */
data class Placement(
    /** Point between the two pupils, in image pixels. */
    val eyeMidImage: Point2,
    /** Sprite point (in sprite pixels) that goes on [eyeMidImage]. */
    val anchorSprite: Point2,
    /** Image pixels per sprite pixel. */
    val scale: Double,
    /** Head tilt: the eye line's angle, clockwise positive in image coordinates. */
    val rotationDeg: Double,
)

/**
 * Real-size placement: the sprite's full width is drawn as [totalWidthMm] at this frame's iris
 * scale ([mmPerPx]), so the user sees how big the frame really is, not a frame stretched to fit.
 *
 * The midpoint of the two lens centres goes on the midpoint of the pupils, raised by
 * [PUPIL_ABOVE_LENS_CENTRE_MM] because pupils usually sit a little above the lens centre.
 *
 * [spriteWidthPx] and [spriteHeightPx] are the decoded picture's size; anchors are fractions of it.
 */
fun placeSprite(
    sample: FrameSample,
    anchors: SpriteAnchors,
    totalWidthMm: Double,
    spriteWidthPx: Int,
    spriteHeightPx: Int,
    mmPerImagePx: Double = mmPerPx(sample),
): Placement {
    require(totalWidthMm > 0) { "totalWidthMm must be positive, was $totalWidthMm" }
    require(spriteWidthPx > 0 && spriteHeightPx > 0) { "sprite size must be positive" }
    require(mmPerImagePx > 0) { "mmPerImagePx must be positive" }

    val a = sample.px(Landmarks.IRIS_A_CENTRE)
    val b = sample.px(Landmarks.IRIS_B_CENTRE)
    // Order by x so the angle is the same whichever iris MediaPipe calls A.
    val (left, right) = if (a.x <= b.x) a to b else b to a
    val eyeMid = Point2((left.x + right.x) / 2, (left.y + right.y) / 2)
    val rotationDeg = Math.toDegrees(atan2(right.y - left.y, right.x - left.x))

    val spritePxPerMm = spriteWidthPx / totalWidthMm
    val lensMid = Point2(
        (anchors.lensLeft.x + anchors.lensRight.x) / 2 * spriteWidthPx,
        (anchors.lensLeft.y + anchors.lensRight.y) / 2 * spriteHeightPx - PUPIL_ABOVE_LENS_CENTRE_MM * spritePxPerMm,
    )
    val scale = (totalWidthMm / mmPerImagePx) / spriteWidthPx
    return Placement(eyeMid, lensMid, scale, rotationDeg)
}

/** How far the pupils sit above the lens centre, in mm. A starting value, to tune on phones. */
const val PUPIL_ABOVE_LENS_CENTRE_MM = 2.0

/**
 * Smooths [Placement]s from frame to frame (position, scale and tilt each through a
 * [OneEuroFilter]), so the glasses neither jitter on a still face nor lag behind a moving one.
 */
class PlacementSmoother(
    minCutoffHz: Double = 1.2,
    beta: Double = 0.02,
    scaleMinCutoffHz: Double = 0.6,
) {
    private val x = OneEuroFilter(minCutoffHz, beta)
    private val y = OneEuroFilter(minCutoffHz, beta)
    private val rotation = OneEuroFilter(minCutoffHz, beta)
    // The scale comes from the iris width, which is noisy and changes slowly: smooth it harder.
    private val scale = OneEuroFilter(scaleMinCutoffHz, 0.0)

    fun smooth(p: Placement, timeSec: Double): Placement = p.copy(
        eyeMidImage = Point2(x.filter(p.eyeMidImage.x, timeSec), y.filter(p.eyeMidImage.y, timeSec)),
        scale = scale.filter(p.scale, timeSec),
        rotationDeg = rotation.filter(p.rotationDeg, timeSec),
    )

    fun reset() {
        x.reset(); y.reset(); rotation.reset(); scale.reset()
    }
}
