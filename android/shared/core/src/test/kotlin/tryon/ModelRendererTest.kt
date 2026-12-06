package oyoon.core.tryon

import oyoon.core.fixtures.SyntheticSnapshot
import oyoon.core.geometry.Mat3
import oyoon.core.geometry.Point2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ModelRendererTest {

    private val black = floatArrayOf(0.02f, 0.02f, 0.02f, 1f)
    private val red = floatArrayOf(0.6f, 0.05f, 0.04f, 1f)

    /**
     * A front plate (facing the camera, 140 mm wide) and two arm plates 50 mm behind it, each
     * facing outward: the right arm (+x) faces +x, the left arm faces -x.
     */
    private val model = GlassesModel(
        positions = floatArrayOf(
            // front: 0..3
            -70f, -20f, 0f, 70f, -20f, 0f, 70f, 20f, 0f, -70f, 20f, 0f,
            // right arm: 4..7
            65f, 0f, -30f, 65f, 0f, -70f, 65f, 10f, -70f, 65f, 10f, -30f,
            // left arm: 8..11
            -65f, 0f, -30f, -65f, 0f, -70f, -65f, 10f, -70f, -65f, 10f, -30f,
        ),
        parts = listOf(
            ModelPart(intArrayOf(0, 1, 2, 0, 2, 3), black, 0.2f, false),
            ModelPart(intArrayOf(4, 5, 6, 4, 6, 7), red, 0.4f, false),
            ModelPart(intArrayOf(8, 10, 9, 8, 11, 10), red, 0.4f, false),
        ),
    )

    private fun head(yawDeg: Double, opacity: Double = 1.0) = HeadFrame(
        originPx = Point2(640.0, 300.0),
        rotation = Mat3.fromMediaPipe(SyntheticSnapshot.rotationMatrix(yawDeg, 0.0, 0.0)),
        pxPerMm = 4.0,
        distanceMm = 400.0,
        opacity = opacity,
    )

    private fun alphas(d: DrawnTriangles) = (0 until d.count).map { (d.colors[it * 3] ushr 24) and 0xFF }

    @Test
    fun `facing the camera only the front shows`() {
        val d = ModelRenderer(model).render(head(0.0))
        assertEquals(2, d.count)
    }

    @Test
    fun `turning shows the arm on the side facing the camera only`() {
        // In the fixture, a negative yaw turns the +x side toward the camera.
        val d = ModelRenderer(model).render(head(-30.0))
        assertEquals(4, d.count)
        // Arm points are drawn right of the face centre (x > 640).
        val armXs = (0 until d.count).flatMap { t -> (0 until 3).map { d.xy[t * 6 + it * 2] } }
        assertTrue(armXs.any { it > 640f + 65 * 4 * 0.8f })
        val other = ModelRenderer(model).render(head(30.0))
        assertEquals(4, other.count)
    }

    @Test
    fun `far parts are drawn first so near parts cover them`() {
        // A red plate 6 mm behind a smaller black one, both facing the camera.
        val stacked = GlassesModel(
            positions = floatArrayOf(
                -70f, -20f, -6f, 70f, -20f, -6f, 70f, 20f, -6f, -70f, 20f, -6f,
                -30f, -10f, 5f, 30f, -10f, 5f, 30f, 10f, 5f, -30f, 10f, 5f,
            ),
            parts = listOf(
                ModelPart(intArrayOf(4, 5, 6, 4, 6, 7), black, 0.2f, false),
                ModelPart(intArrayOf(0, 1, 2, 0, 2, 3), red, 0.4f, false),
            ),
        )
        val d = ModelRenderer(stacked).render(head(0.0))
        val reds = (0 until d.count).map { (d.colors[it * 3] shr 16) and 0xFF }
        assertEquals(4, d.count)
        assertTrue(reds.take(2).all { it > 100 }, "red plate first: $reds")
        assertTrue(reds.takeLast(2).all { it < 60 }, "black plate last: $reds")
    }

    @Test
    fun `opacity fades every triangle`() {
        val d = ModelRenderer(model).render(head(0.0, opacity = 0.5))
        assertTrue(alphas(d).all { it in 126..129 })
    }

    @Test
    fun `textured parts carry their uvs and untextured ones NaN`() {
        // The front plate is textured; a small untextured plate sits in front of it.
        val positions = floatArrayOf(
            -70f, -20f, 0f, 70f, -20f, 0f, 70f, 20f, 0f, -70f, 20f, 0f,
            -10f, -5f, 5f, 10f, -5f, 5f, 10f, 5f, 5f, -10f, 5f, 5f,
        )
        val uvs = floatArrayOf(0f, 1f, 1f, 1f, 1f, 0f, 0f, 0f) + FloatArray(8) { Float.NaN }
        val textured = GlassesModel(
            positions = positions,
            parts = listOf(
                ModelPart(intArrayOf(0, 1, 2, 0, 2, 3), floatArrayOf(1f, 1f, 1f, 1f), 0.2f, false, textured = true),
                ModelPart(intArrayOf(4, 5, 6, 4, 6, 7), red, 0.4f, false),
            ),
            uvs = uvs,
            texture = byteArrayOf(0),
        )
        val d = ModelRenderer(textured).render(head(0.0))
        val uv = d.uv!!
        assertEquals(4, d.count)
        // Far (textured) plate first: real uvs, and grey light (r = g = b) for the texture to multiply.
        assertTrue((0 until 12).all { !uv[it].isNaN() })
        val c = d.colors[0]
        assertEquals((c shr 16) and 0xFF, c and 0xFF)
        assertTrue(((c shr 16) and 0xFF) > 230, "facing the camera, the photo is shown at full brightness")
        assertTrue((12 until 24).all { uv[it].isNaN() })
    }

    @Test
    fun `vertex normals shade each corner on its own`() {
        // One triangle facing the camera, with corner normals tilted up, straight and down.
        val m = GlassesModel(
            positions = floatArrayOf(-50f, 0f, 0f, 50f, 0f, 0f, 0f, 20f, 0f),
            parts = listOf(ModelPart(intArrayOf(0, 1, 2), floatArrayOf(0.5f, 0.5f, 0.5f, 1f), 1f, false)),
            normals = floatArrayOf(0f, 0.7071f, 0.7071f, 0f, 0f, 1f, 0f, -0.7071f, 0.7071f),
        )
        val d = ModelRenderer(m).render(head(0.0))
        val greys = (0 until 3).map { (d.colors[it] shr 8) and 0xFF }
        // The light comes from above, so the down-tilted corner is clearly darkest.
        assertTrue(greys[0] > greys[2] + 40 && greys[1] > greys[2] + 40, "corner greys $greys")
    }
}
