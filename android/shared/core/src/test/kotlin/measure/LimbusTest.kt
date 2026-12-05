package oyoon.core.measure

import oyoon.core.fixtures.SyntheticIris
import oyoon.core.fixtures.SyntheticSnapshot
import oyoon.core.model.IrisScan
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LimbusTest {

    /** MediaPipe reads the iris about 16% wider than the visible edge. */
    private fun mediaPipeWidth(visibleDiameter: Double) = visibleDiameter * 1.16

    @ParameterizedTest(name = "radius {0} px, blur {1} px, centre {2}")
    @CsvSource(
        "23.0, 1.0, 400.0",
        "23.0, 3.0, 400.3",
        "12.5, 1.0, 211.7",
        "12.5, 2.0, 211.2",
        "40.0, 4.0, 640.5",
    )
    fun `finds the visible iris width`(radius: Double, blur: Double, centreX: Double) {
        val scan = SyntheticIris.scan(centreX, radius, blurPx = blur)
        val width = limbusDiameterPx(scan, centreX, mediaPipeWidth(2 * radius))
        assertNotNull(width)
        assertEquals(2 * radius, width, absoluteTolerance = 0.4)
    }

    @Test
    fun `tolerates pixel noise`() {
        val radius = 20.0
        val scan = SyntheticIris.scan(300.0, radius, blurPx = 2.0, noise = 8.0, seed = 7)
        val width = assertNotNull(limbusDiameterPx(scan, 300.0, mediaPipeWidth(2 * radius)))
        assertEquals(2 * radius, width, absoluteTolerance = 1.0)
    }

    @Test
    fun `iris centre a little off the landmark still works`() {
        val radius = 20.0
        val scan = SyntheticIris.scan(302.0, radius, blurPx = 2.0)
        val width = assertNotNull(limbusDiameterPx(scan, 300.0, mediaPipeWidth(2 * radius)))
        assertEquals(2 * radius, width, absoluteTolerance = 0.4)
    }

    @Test
    fun `flat brightness gives null`() {
        val scan = IrisScan(100.5, List(5) { IrisScan.Row(it - 2.0, List(80) { 120.0 }) })
        assertNull(limbusDiameterPx(scan, 140.0, 46.0))
    }

    @Test
    fun `low contrast edge gives null`() {
        // Sclera barely brighter than the iris (dark room or dark eyes in shadow).
        val scan = SyntheticIris.scan(300.0, 20.0, blurPx = 4.0, sclera = SyntheticIris.IRIS + 5)
        assertNull(limbusDiameterPx(scan, 300.0, mediaPipeWidth(40.0)))
    }

    @Test
    fun `edges far outside MediaPipe width give null`() {
        // Visible edge at 40 px but MediaPipe says 60 px: ratio 0.67, below the 0.70 limit.
        val scan = SyntheticIris.scan(300.0, 20.0, blurPx = 1.0)
        assertNull(limbusDiameterPx(scan, 300.0, 60.0))
    }

    @Test
    fun `scan too narrow for the search window gives null`() {
        val scan = SyntheticIris.scan(300.0, 20.0, halfWidthPx = 15.0)
        assertNull(limbusDiameterPx(scan, 300.0, mediaPipeWidth(40.0)))
    }

    @Test
    fun `no scans falls back to MediaPipe width`() {
        val frame = SyntheticSnapshot.frame()
        assertEquals(IrisWidth(SyntheticSnapshot.IRIS_PX, IrisSource.MEDIAPIPE), irisWidth(frame))
    }

    @Test
    fun `both limbus widths found sets the scale`() {
        // MediaPipe says 50 px; the visible iris is 43 px in both eyes.
        val frame = withScans(SyntheticSnapshot.frame(), radiusA = 21.5, radiusB = 21.5)
        val iris = irisWidth(frame)
        assertEquals(IrisSource.LIMBUS_BOTH, iris.source)
        assertEquals(43.0, iris.px, absoluteTolerance = 0.4)
        // PD = 300 px * 11.7 / 43 = 81.6 mm (MediaPipe's 50 px would give 70.2).
        assertEquals(300.0 * 11.7 / 43.0, measureFrame(frame).pdMm, absoluteTolerance = 0.8)
    }

    @Test
    fun `one limbus width found uses that eye`() {
        val frame = withScans(SyntheticSnapshot.frame(), radiusA = 21.5, radiusB = null)
        val iris = irisWidth(frame)
        assertEquals(IrisSource.LIMBUS_ONE, iris.source)
        assertEquals(43.0, iris.px, absoluteTolerance = 0.4)
    }

    @Test
    fun `limbus widths that disagree fall back to MediaPipe`() {
        val frame = withScans(SyntheticSnapshot.frame(), radiusA = 18.0, radiusB = 22.0)
        assertEquals(IrisWidth(SyntheticSnapshot.IRIS_PX, IrisSource.MEDIAPIPE), irisWidth(frame))
    }

    @Test
    fun `eye contrast is white minus iris`() {
        val scan = SyntheticIris.scan(300.0, 20.0, blurPx = 1.0)
        val contrast = assertNotNull(eyeContrast(scan, 300.0, mediaPipeWidth(40.0)))
        assertEquals(SyntheticIris.SCLERA - SyntheticIris.IRIS, contrast, absoluteTolerance = 1.0)
    }

    /** Adds iris scans to the worked-example frame (centres at x 490 and 790). Null radius: flat row. */
    private fun withScans(frame: oyoon.core.model.FrameSample, radiusA: Double?, radiusB: Double?) =
        frame.copy(
            irisScanA = radiusA?.let { SyntheticIris.scan(490.0, it, halfWidthPx = 33.0) }
                ?: IrisScan(450.5, List(5) { IrisScan.Row(it - 2.0, List(80) { 120.0 }) }),
            irisScanB = radiusB?.let { SyntheticIris.scan(790.0, it, halfWidthPx = 33.0) },
        )
}
