package oyoon.core.tryon

import oyoon.core.geometry.Vec3
import kotlin.math.pow

/**
 * The triangles to draw for one frame, already sorted far to near (draw them in order).
 * Positions are image pixels: x, y for each corner, six numbers per triangle.
 * Colours are ARGB, one per corner. On textured triangles the colour is the light (grey) and
 * alpha, to multiply with the texture.
 * [uv]: texture u, v (0 to 1) per corner when the model has a texture, else null; NaN on
 * untextured triangles (draw those with the colour alone).
 */
class DrawnTriangles(val xy: FloatArray, val colors: IntArray, val count: Int, val uv: FloatArray? = null)

/**
 * Draws a [GlassesModel] on a head ([HeadFrame]) the way a simple 3D renderer would, without a
 * GPU library: each triangle is turned with the head, lit, and sorted far to near so near parts
 * cover far ones.
 *
 * - Faces pointing away from the camera are skipped (except see-through parts like lenses).
 * - The arms behind the frame front are hidden on the side of the head turned away from the
 *   camera (the head would cover them) and fade in on the side turned toward it.
 * - Shading: soft light from above the camera plus a highlight, brighter on glossy materials.
 *   With vertex normals each corner is lit on its own, so curved and rounded parts shade
 *   smoothly. Textured parts (photo colours) get the light only: the photo has its own shine.
 *
 * Holds its work arrays, so it is cheap to call every frame. Not thread safe.
 */
class ModelRenderer(private val model: GlassesModel) {

    private val triCount = model.triangleCount
    // Per triangle: corner vertex numbers, part number, model-space normal and centre.
    private val corners = IntArray(triCount * 3)
    private val partOf = IntArray(triCount)
    private val normals = Array(triCount) { Vec3.ZERO }
    private val centres = Array(triCount) { Vec3.ZERO }

    private val keys = LongArray(triCount)
    private val outColors = IntArray(triCount * 3)
    private val projected = FloatArray(model.positions.size)
    private val depth = FloatArray(model.positions.size / 3)
    // Smooth normals per vertex in model space (null where the file has none), and turned ones.
    private val vertexNormals: Array<Vec3?>? = model.normals?.let { n ->
        Array(n.size / 3) { v -> if (n[v * 3].isNaN()) null else Vec3(n[v * 3].toDouble(), n[v * 3 + 1].toDouble(), n[v * 3 + 2].toDouble()) }
    }
    private val turnedNormals = arrayOfNulls<Vec3>(model.positions.size / 3)

    init {
        var t = 0
        model.parts.forEachIndexed { partIndex, part ->
            for (k in part.indices.indices step 3) {
                val a = vertex(part.indices[k]); val b = vertex(part.indices[k + 1]); val c = vertex(part.indices[k + 2])
                corners[t * 3] = part.indices[k]; corners[t * 3 + 1] = part.indices[k + 1]; corners[t * 3 + 2] = part.indices[k + 2]
                partOf[t] = partIndex
                normals[t] = ((b - a) cross (c - a)).normalized()
                centres[t] = (a + b + c) * (1.0 / 3)
                t++
            }
        }
    }

    private fun vertex(i: Int) = Vec3(
        model.positions[i * 3].toDouble(), model.positions[i * 3 + 1].toDouble(), model.positions[i * 3 + 2].toDouble(),
    )

    /** The model drawn on [head]; the returned arrays are copies, safe to hand to the UI thread. */
    fun render(head: HeadFrame): DrawnTriangles {
        val r = head.rotation
        val origin = HeadFrame.GLASSES_ORIGIN
        // Project every vertex once.
        for (v in 0 until model.positions.size / 3) {
            val q = head.toCamera(vertex(v) + origin)
            val p = head.projectCamera(q)
            projected[v * 2] = p.x.toFloat(); projected[v * 2 + 1] = p.y.toFloat()
            depth[v] = q.z.toFloat()
            turnedNormals[v] = vertexNormals?.get(v)?.let { r * it }
        }
        // How much each side of the head faces the camera: z of its outward axis in camera space.
        val rightFacing = r.column(0).z    // the +x side
        val armAlphaRight = sideAlpha(rightFacing)
        val armAlphaLeft = sideAlpha(-rightFacing)
        val camera = head.distanceMm

        var n = 0
        for (t in 0 until triCount) {
            val part = model.parts[partOf[t]]
            val c = centres[t]
            // Arms: anything clearly behind the frame front.
            var alpha = part.color[3].toDouble() * head.opacity
            if (c.z < ARM_START_Z_MM) alpha *= if (c.x >= 0) armAlphaRight else armAlphaLeft
            if (alpha <= 0.01) continue

            val nCam = r * normals[t]
            val qc = head.toCamera(c + origin)
            // Facing test with perspective: from the triangle toward the camera.
            val toCamera = if (camera != null) Vec3(-qc.x, -qc.y, camera - qc.z) else Vec3(0.0, 0.0, 1.0)
            val facing = nCam dot toCamera
            if (facing <= 0 && !part.transparent) continue

            // Seen from behind (lenses), the lit side is the other one.
            val flip = if (facing < 0) -1.0 else 1.0
            for (j in 0 until 3) {
                val vn = turnedNormals[corners[t * 3 + j]]
                outColors[t * 3 + j] = shade(part, if (vn != null) vn * flip else nCam * flip, alpha)
            }
            val i0 = corners[t * 3]; val i1 = corners[t * 3 + 1]; val i2 = corners[t * 3 + 2]
            val d = (depth[i0] + depth[i1] + depth[i2]) / 3f
            // Sort key: depth (far first) in the high bits, triangle number in the low bits.
            keys[n++] = (sortableFloat(d).toLong() shl 32) or t.toLong()
        }
        java.util.Arrays.sort(keys, 0, n)

        val xy = FloatArray(n * 6)
        val colors = IntArray(n * 3)
        val uvIn = model.uvs
        val uv = if (uvIn != null) FloatArray(n * 6) else null
        for (k in 0 until n) {
            val t = (keys[k] and 0xFFFFFFFFL).toInt()
            for (j in 0 until 3) {
                val v = corners[t * 3 + j]
                xy[k * 6 + j * 2] = projected[v * 2]
                xy[k * 6 + j * 2 + 1] = projected[v * 2 + 1]
                colors[k * 3 + j] = outColors[t * 3 + j]
                if (uv != null) {
                    uv[k * 6 + j * 2] = uvIn!![v * 2]
                    uv[k * 6 + j * 2 + 1] = uvIn[v * 2 + 1]
                }
            }
        }
        return DrawnTriangles(xy, colors, n, uv)
    }

    private fun shade(part: ModelPart, n: Vec3, alpha: Double): Int {
        val diffuse = (n dot LIGHT).coerceAtLeast(0.0)
        val light = AMBIENT + (1 - AMBIENT) * diffuse
        if (part.textured) {
            // The photo is already lit: full brightness facing the camera, darker as it turns.
            val k = (light / FRONT_LIGHT).coerceIn(0.0, 1.0)
            fun channel(linear: Float) = ((linear * k).coerceIn(0.0, 1.0).pow(1 / 2.2) * 255 + 0.5).toInt()
            return ((alpha.coerceIn(0.0, 1.0) * 255 + 0.5).toInt() shl 24) or (channel(part.color[0]) shl 16) or
                (channel(part.color[1]) shl 8) or channel(part.color[2])
        }
        val glossy = (1 - part.roughness).coerceIn(0f, 1f).toDouble()
        val shininess = 8 + 72 * glossy
        val highlight = (n dot HALF).coerceAtLeast(0.0).pow(shininess) * (0.15 + 0.6 * glossy)
        fun channel(linear: Float): Int {
            val lit = (linear * light).coerceIn(0.0, 1.0)
            val srgb = lit.pow(1 / 2.2) + highlight
            return (srgb.coerceIn(0.0, 1.0) * 255 + 0.5).toInt()
        }
        // A highlight on a see-through lens shows as a reflection, so it adds opacity too.
        val a = if (part.transparent) (alpha + highlight * 0.5).coerceIn(0.0, 1.0) else alpha.coerceIn(0.0, 1.0)
        return ((a * 255 + 0.5).toInt() shl 24) or (channel(part.color[0]) shl 16) or
            (channel(part.color[1]) shl 8) or channel(part.color[2])
    }

    private companion object {
        /** Model z (mm) behind which a triangle counts as part of an arm. */
        const val ARM_START_Z_MM = -8.0
        const val AMBIENT = 0.35
        /** Light from above and slightly left of the camera, in camera space. */
        val LIGHT = Vec3(-0.3, 0.55, 0.78).normalized()
        val HALF = (LIGHT + Vec3(0.0, 0.0, 1.0)).normalized()
        /** Light on a surface facing the camera: textured parts show their photo as-is there. */
        val FRONT_LIGHT = AMBIENT + (1 - AMBIENT) * LIGHT.z

        /** 0 while that side of the head faces away or edge-on, rising to 1 by about 12 degrees. */
        fun sideAlpha(facingZ: Double) = ((facingZ - 0.03) / 0.18).coerceIn(0.0, 1.0)

        /** An int that sorts (signed) in the same order as the float, for the sort key. */
        fun sortableFloat(f: Float): Int {
            val bits = java.lang.Float.floatToIntBits(f)
            return if (bits < 0) bits xor 0x7FFFFFFF else bits
        }
    }
}
