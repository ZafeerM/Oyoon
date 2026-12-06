package oyoon.core.geometry

import oyoon.core.fixtures.SyntheticSnapshot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals

class Vec3Test {

    @Test
    fun `MediaPipe matrix gives the same rotation it was built from`() {
        val r = Mat3.fromMediaPipe(SyntheticSnapshot.rotationMatrix(25.0, 0.0, 0.0))
        // Row 2, column 0 of Ry(yaw) is -sin(yaw).
        assertEquals(-sin(Math.toRadians(25.0)), r[2, 0], 1e-6)
        assertEquals(HeadPose.fromMatrix(SyntheticSnapshot.rotationMatrix(25.0, 0.0, 0.0)).yawDeg, 25.0, 1e-4)
    }

    @Test
    fun `orthonormalizing repairs a slightly bent rotation`() {
        val bent = Mat3(doubleArrayOf(1.02, 0.01, 0.0, 0.0, 0.98, 0.03, 0.0, 0.0, 1.0)).orthonormalized()
        val x = bent.column(0); val y = bent.column(1); val z = bent.column(2)
        assertEquals(1.0, x.length, 1e-12); assertEquals(1.0, y.length, 1e-12); assertEquals(1.0, z.length, 1e-12)
        assertEquals(0.0, x dot y, 1e-12); assertEquals(0.0, y dot z, 1e-12)
    }

    @Test
    fun `rotation helpers turn the axes the stated way`() {
        val z = Mat3.rotationY(90.0) * Vec3(0.0, 0.0, 1.0)
        assertEquals(1.0, z.x, 1e-12)
        val y = Mat3.rotationX(90.0) * Vec3(0.0, 1.0, 0.0)
        assertEquals(1.0, y.z, 1e-12)
    }
}
