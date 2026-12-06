package oyoon.core.geometry

import kotlin.math.sqrt

/** A 3D point or direction. */
data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Double) = Vec3(x * k, y * k, z * k)
    infix fun dot(o: Vec3) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length: Double get() = sqrt(this dot this)
    fun normalized(): Vec3 = length.let { if (it == 0.0) this else this * (1.0 / it) }

    companion object {
        val ZERO = Vec3(0.0, 0.0, 0.0)
    }
}

/** A 3x3 matrix, row-major: [m] row r, column c is m[r * 3 + c]. Used for rotations. */
class Mat3(val m: DoubleArray) {
    init {
        require(m.size == 9) { "Mat3 needs 9 values, had ${m.size}" }
    }

    operator fun get(row: Int, col: Int) = m[row * 3 + col]

    operator fun times(v: Vec3) = Vec3(
        m[0] * v.x + m[1] * v.y + m[2] * v.z,
        m[3] * v.x + m[4] * v.y + m[5] * v.z,
        m[6] * v.x + m[7] * v.y + m[8] * v.z,
    )

    /** Column [c] as a vector: where the c-th axis of the rotated frame points. */
    fun column(c: Int) = Vec3(m[c], m[3 + c], m[6 + c])

    /**
     * The nearest rotation (columns made unit length and at right angles, Gram-Schmidt). Used after
     * smoothing the nine values one by one, which bends a rotation slightly out of shape.
     */
    fun orthonormalized(): Mat3 {
        val x = column(0).normalized()
        var y = column(1)
        y = (y - x * (x dot y)).normalized()
        val z = x cross y
        return fromColumns(x, y, z)
    }

    companion object {
        val IDENTITY = Mat3(doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0))

        fun fromColumns(x: Vec3, y: Vec3, z: Vec3) =
            Mat3(doubleArrayOf(x.x, y.x, z.x, x.y, y.y, z.y, x.z, y.z, z.z))

        /** Turn about the y (up) axis by [deg]; positive turns +z toward +x. */
        fun rotationY(deg: Double): Mat3 {
            val r = Math.toRadians(deg)
            val c = kotlin.math.cos(r); val s = kotlin.math.sin(r)
            return Mat3(doubleArrayOf(c, 0.0, s, 0.0, 1.0, 0.0, -s, 0.0, c))
        }

        /** Turn about the x axis by [deg]; positive turns +y toward +z. */
        fun rotationX(deg: Double): Mat3 {
            val r = Math.toRadians(deg)
            val c = kotlin.math.cos(r); val s = kotlin.math.sin(r)
            return Mat3(doubleArrayOf(1.0, 0.0, 0.0, 0.0, c, -s, 0.0, s, c))
        }

        /**
         * The rotation part of MediaPipe's facial transformation matrix (16 floats, column-major,
         * so row r, column c is a[c * 4 + r]). It turns face-model axes into camera axes:
         * x right, y up, z toward the camera.
         */
        fun fromMediaPipe(a: FloatArray): Mat3 {
            require(a.size == 16) { "transformation matrix must have 16 values, had ${a.size}" }
            val m = DoubleArray(9) { i -> a[(i % 3) * 4 + i / 3].toDouble() }
            return Mat3(m).orthonormalized()
        }
    }
}
