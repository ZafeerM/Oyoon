package oyoon.core.measure

import oyoon.core.fixtures.SyntheticSnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ConvergenceTest {

    @Test
    fun `far PD factor at 20 cm`() {
        assertEquals(210.5 / 200.0, nearToFarFactor(200.0), absoluteTolerance = 1e-12)
    }

    @Test
    fun `camera distance from focal length and iris width`() {
        // 50 px iris, 11.7 mm, focal 1000 px: 234 mm away.
        val frame = SyntheticSnapshot.frame().copy(focalLengthPx = 1000.0)
        assertEquals(234.0, cameraDistanceMm(frame)!!, absoluteTolerance = 1e-9)
    }

    @Test
    fun `PD is corrected to far PD when the focal length is known`() {
        val frame = SyntheticSnapshot.frame().copy(focalLengthPx = 1000.0)
        // Near PD 70.2 mm at 234 mm: far PD = 70.2 * 244.5 / 234.
        assertEquals(70.2 * 244.5 / 234.0, measureFrame(frame).pdMm, absoluteTolerance = 1e-9)
        assertEquals(70.2, nearPdMm(frame), absoluteTolerance = 1e-9)
    }

    @Test
    fun `no focal length leaves the PD as seen`() {
        assertNull(cameraDistanceMm(SyntheticSnapshot.frame()))
        assertEquals(70.2, measureFrame(SyntheticSnapshot.frame()).pdMm, absoluteTolerance = 1e-9)
    }

    @Test
    fun `implausible distance leaves the PD as seen`() {
        // Focal 10 px gives 2.3 mm: a wrong focal length, not a real distance.
        val frame = SyntheticSnapshot.frame().copy(focalLengthPx = 10.0)
        assertNull(cameraDistanceMm(frame))
        assertEquals(70.2, measureFrame(frame).pdMm, absoluteTolerance = 1e-9)
    }
}
