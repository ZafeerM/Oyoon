package oyoon.core.tryon

import oyoon.core.fixtures.SyntheticSnapshot
import oyoon.core.geometry.Mat3
import oyoon.core.geometry.Point2
import oyoon.core.model.SpriteAnchors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SpritePlacementTest {

    private val anchors = SpriteAnchors(
        bridge = Point2(0.5, 0.3),
        lensLeft = Point2(0.24, 0.52),
        lensRight = Point2(0.76, 0.52),
        hingeLeft = Point2(0.0, 0.27),
        hingeRight = Point2(1.0, 0.27),
    )

    // Guide example: 50 px irises, so 11.7 / 50 = 0.234 mm per pixel.
    private val pxPerMm = 1 / 0.234

    private fun head(yawDeg: Double = 0.0, rollDeg: Double = 0.0, opacity: Double = 1.0) = HeadFrame(
        originPx = Point2(640.0, 300.0),
        rotation = Mat3.fromMediaPipe(SyntheticSnapshot.rotationMatrix(yawDeg, 0.0, rollDeg)),
        pxPerMm = pxPerMm,
        distanceMm = null,
        opacity = opacity,
    )

    private fun width(q: SpriteQuad) = hypot(q.corners[1].x - q.corners[0].x, q.corners[1].y - q.corners[0].y)

    @Test
    fun `picture is drawn at the frame's real width`() {
        val q = placeSprite(head(), anchors, totalWidthMm = 135.0, spriteWidthPx = 1200, spriteHeightPx = 444)
        assertEquals(135.0 / 0.234, width(q), 1e-6)
    }

    @Test
    fun `lens centres go between the pupils, a little below`() {
        val q = placeSprite(head(), anchors, 135.0, 1200, 444)
        // Facing the camera the quad is an upright rectangle: interpolate the lens midpoint.
        val (tl, tr, _, bl) = q.corners
        val lensX = tl.x + 0.5 * (tr.x - tl.x)
        val lensY = tl.y + 0.52 * (bl.y - tl.y)
        assertEquals(640.0, lensX, 1e-6)
        assertEquals(300.0 + PUPIL_ABOVE_LENS_CENTRE_MM * pxPerMm, lensY, 1e-6)
    }

    @Test
    fun `turning the head narrows the picture`() {
        val straight = width(placeSprite(head(), anchors, 135.0, 1200, 444))
        val turned = width(placeSprite(head(yawDeg = 30.0), anchors, 135.0, 1200, 444))
        assertEquals(cos(Math.toRadians(30.0)), turned / straight, 1e-6)
    }

    @Test
    fun `head tilt tilts the picture`() {
        val q = placeSprite(head(rollDeg = 10.0), anchors, 135.0, 1200, 444)
        val angle = Math.toDegrees(atan2(q.corners[1].y - q.corners[0].y, q.corners[1].x - q.corners[0].x))
        assertEquals(10.0, abs(angle), 1e-6)
    }

    @Test
    fun `opacity comes from the head`() {
        assertEquals(0.4, placeSprite(head(opacity = 0.4), anchors, 135.0, 1200, 444).opacity)
    }

    @Test
    fun `perspective draws the plate in front of the eyes a little larger`() {
        val near = HeadFrame(Point2(640.0, 300.0), Mat3.IDENTITY, pxPerMm, distanceMm = 300.0, opacity = 1.0)
        val w = width(placeSprite(near, anchors, 135.0, 1200, 444))
        assertTrue(w > 135.0 * pxPerMm)
        assertEquals(135.0 * pxPerMm * 300.0 / (300.0 - EYE_TO_FRAME_MM), w, 1e-6)
    }

    @Test
    fun `bad sizes are refused`() {
        assertFailsWith<IllegalArgumentException> { placeSprite(head(), anchors, 0.0, 1200, 444) }
        assertFailsWith<IllegalArgumentException> { placeSprite(head(), anchors, 135.0, 0, 444) }
    }
}
