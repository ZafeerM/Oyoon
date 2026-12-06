package oyoon.core.tryon

import oyoon.core.fixtures.SyntheticSnapshot
import oyoon.core.geometry.Mat3
import oyoon.core.geometry.Vec3
import oyoon.core.model.FrameSample
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class HeadTrackerTest {

    /** A worked-example frame whose head is [depthCm] from the camera (MediaPipe's z points at the viewer). */
    private fun frame(yawDeg: Double = 0.0, irisPx: Double = 50.0, depthCm: Double? = null): FrameSample {
        val f = SyntheticSnapshot.frame(irisPx = irisPx, yawDeg = yawDeg)
        val m = f.transformMatrix!!.copyOf()
        if (depthCm != null) m[14] = (-depthCm).toFloat()
        return f.copy(transformMatrix = m)
    }

    @Test
    fun `facing the camera the head sits between the pupils at the iris scale`() {
        val h = assertNotNull(HeadTracker().update(frame(), 0.0))
        assertEquals(640.0, h.originPx.x, 1e-9)
        assertEquals(300.0, h.originPx.y, 1e-9)
        assertEquals(50.0 / 11.7, h.pxPerMm, 1e-9)
        assertEquals(1.0, h.opacity)
        val o = h.project(Vec3.ZERO)
        assertEquals(640.0, o.x, 1e-9)
        assertEquals(300.0, o.y, 1e-9)
    }

    @Test
    fun `glasses fade out between 30 and 45 degrees and are hidden past that`() {
        assertEquals(1.0, glassesOpacity(30.0))
        assertEquals(0.5, glassesOpacity(37.5), 1e-9)
        assertEquals(0.0, glassesOpacity(45.0))
        // The head matrix is stored as 32-bit floats, so the angle is not exact.
        assertEquals(0.5, assertNotNull(HeadTracker().update(frame(yawDeg = 37.5), 0.0)).opacity, 1e-6)
        assertNull(HeadTracker().update(frame(yawDeg = 50.0), 0.0))
    }

    @Test
    fun `a turned head keeps the size seen while facing`() {
        val t = HeadTracker()
        t.update(frame(depthCm = 50.0), 0.0)
        // Turned 35 degrees: the iris looks narrower (30 px), which must not shrink the glasses.
        val turned = assertNotNull(t.update(frame(yawDeg = 35.0, irisPx = 30.0, depthCm = 50.0), 10.0))
        assertEquals(50.0 / 11.7, turned.pxPerMm, 1e-6)
    }

    @Test
    fun `a turned head moving closer gets bigger glasses`() {
        val t = HeadTracker()
        t.update(frame(depthCm = 50.0), 0.0)
        val closer = assertNotNull(t.update(frame(yawDeg = 35.0, irisPx = 30.0, depthCm = 25.0), 10.0))
        // Smoothed, so close to (not exactly) twice the kept scale after a long gap.
        assertEquals(2 * 50.0 / 11.7, closer.pxPerMm, 0.03 * 2 * 50.0 / 11.7)
    }

    @Test
    fun `rotation comes from MediaPipe's matrix`() {
        val h = assertNotNull(HeadTracker().update(frame(yawDeg = 20.0), 0.0))
        val expected = Mat3.fromMediaPipe(SyntheticSnapshot.rotationMatrix(20.0, 0.0, 0.0))
        for (i in 0 until 9) assertEquals(expected.m[i], h.rotation.m[i], 1e-6)
    }

    @Test
    fun `no head matrix means no placement`() {
        assertNull(HeadTracker().update(frame().copy(transformMatrix = null), 0.0))
    }
}
