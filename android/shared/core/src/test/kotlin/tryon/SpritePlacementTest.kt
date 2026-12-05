package oyoon.core.tryon

import oyoon.core.fixtures.SyntheticSnapshot
import oyoon.core.geometry.Point2
import oyoon.core.model.FrameSample
import oyoon.core.model.Landmarks
import oyoon.core.model.SpriteAnchors
import kotlin.math.abs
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

    /** Only the iris centres matter for placement; the scale is passed in. */
    private fun eyes(a: Point2, b: Point2) = FrameSample(
        imageWidth = 1280,
        imageHeight = 720,
        landmarksPx = mapOf(Landmarks.IRIS_A_CENTRE to a, Landmarks.IRIS_B_CENTRE to b),
    )

    @Test
    fun `sprite is drawn at the frame's real width`() {
        // Guide example: 50 px irises, so 11.7 / 50 = 0.234 mm per pixel.
        val p = placeSprite(SyntheticSnapshot.frame(), anchors, totalWidthMm = 135.0, spriteWidthPx = 1200, spriteHeightPx = 444)
        val drawnWidthPx = 1200 * p.scale
        assertEquals(135.0 / 0.234, drawnWidthPx, 1e-6)
    }

    @Test
    fun `lens centres go between the pupils, a little below`() {
        val p = placeSprite(SyntheticSnapshot.frame(), anchors, 135.0, 1200, 444)
        assertEquals(Point2(640.0, 300.0), p.eyeMidImage)
        assertEquals(600.0, p.anchorSprite.x, 1e-9)
        // Lens centre line at 0.52 of the height, raised by 2 mm (1200 px / 135 mm per mm).
        assertEquals(0.52 * 444 - PUPIL_ABOVE_LENS_CENTRE_MM * 1200 / 135.0, p.anchorSprite.y, 1e-9)
    }

    @Test
    fun `level eyes give no tilt`() {
        val p = placeSprite(SyntheticSnapshot.frame(), anchors, 135.0, 1200, 444)
        assertEquals(0.0, p.rotationDeg, 1e-9)
    }

    @Test
    fun `tilt follows the eye line whichever iris is A`() {
        val left = Point2(500.0, 300.0)
        val right = Point2(800.0, 330.0)
        val expected = Math.toDegrees(kotlin.math.atan2(30.0, 300.0))
        assertEquals(expected, placeSprite(eyes(left, right), anchors, 135.0, 1200, 444, mmPerImagePx = 0.2).rotationDeg, 1e-9)
        assertEquals(expected, placeSprite(eyes(right, left), anchors, 135.0, 1200, 444, mmPerImagePx = 0.2).rotationDeg, 1e-9)
    }

    @Test
    fun `scale passed in is used`() {
        val p = placeSprite(eyes(Point2(500.0, 300.0), Point2(800.0, 300.0)), anchors, 140.0, 1400, 500, mmPerImagePx = 0.25)
        assertEquals(140.0 / 0.25 / 1400, p.scale, 1e-12)
    }

    @Test
    fun `bad sizes are refused`() {
        val f = SyntheticSnapshot.frame()
        assertFailsWith<IllegalArgumentException> { placeSprite(f, anchors, 0.0, 1200, 444) }
        assertFailsWith<IllegalArgumentException> { placeSprite(f, anchors, 135.0, 0, 444) }
    }

    @Test
    fun `smoother calms a jittering still face`() {
        val smoother = PlacementSmoother()
        val base = placeSprite(SyntheticSnapshot.frame(), anchors, 135.0, 1200, 444)
        val raw = mutableListOf<Double>()
        val smooth = mutableListOf<Double>()
        for (i in 0 until 90) {
            val jitter = if (i % 2 == 0) 4.0 else -4.0
            val p = base.copy(eyeMidImage = Point2(base.eyeMidImage.x + jitter, base.eyeMidImage.y))
            raw += p.eyeMidImage.x
            smooth += smoother.smooth(p, i / 30.0).eyeMidImage.x
        }
        fun spread(v: List<Double>) = v.takeLast(30).let { it.max() - it.min() }
        assertTrue(spread(smooth) < spread(raw) / 4, "smoothed spread ${spread(smooth)} vs raw ${spread(raw)}")
        assertTrue(abs(smooth.last() - base.eyeMidImage.x) < 1.0)
    }
}
