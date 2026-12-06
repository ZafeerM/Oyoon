package oyoon.core.tryon

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GlbReaderTest {

    /**
     * A .glb with one flat rectangle [widthM] metres wide (two triangles) and the given material
     * and node JSON, written the way exporters write it.
     */
    private fun glb(widthM: Double = 0.14, material: String = """{"pbrMetallicRoughness":{"baseColorFactor":[0.1,0.2,0.3,1.0],"roughnessFactor":0.2}}""", node: String = """{"mesh":0}"""): ByteArray {
        val w = (widthM / 2).toFloat()
        val pos = floatArrayOf(-w, -0.02f, 0f, w, -0.02f, 0f, w, 0.02f, 0f, -w, 0.02f, 0f)
        val idx = shortArrayOf(0, 1, 2, 0, 2, 3)
        val bin = ByteBuffer.allocate(48 + 12).order(ByteOrder.LITTLE_ENDIAN)
        pos.forEach { bin.putFloat(it) }
        idx.forEach { bin.putShort(it) }
        val json = """{"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[$node],
            "meshes":[{"primitives":[{"attributes":{"POSITION":0},"indices":1,"material":0}]}],
            "materials":[$material],
            "accessors":[{"bufferView":0,"componentType":5126,"count":4,"type":"VEC3"},
                         {"bufferView":1,"componentType":5123,"count":6,"type":"SCALAR"}],
            "bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":48},{"buffer":0,"byteOffset":48,"byteLength":12}],
            "buffers":[{"byteLength":60}]}""".toByteArray()
        val jsonPadded = json + ByteArray((4 - json.size % 4) % 4) { ' '.code.toByte() }
        val out = ByteBuffer.allocate(12 + 8 + jsonPadded.size + 8 + 60).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(0x46546C67).putInt(2).putInt(out.capacity())
        out.putInt(jsonPadded.size).putInt(0x4E4F534A).put(jsonPadded)
        out.putInt(60).putInt(0x004E4942).put(bin.array())
        return out.array()
    }

    /**
     * The same rectangle with normals, texture coordinates and an image (any bytes: the reader
     * does not decode it). With [texturedMaterial] false the material has no texture.
     */
    private fun texturedGlb(texturedMaterial: Boolean = true): ByteArray {
        val pos = floatArrayOf(-0.07f, -0.02f, 0f, 0.07f, -0.02f, 0f, 0.07f, 0.02f, 0f, -0.07f, 0.02f, 0f)
        val nrm = floatArrayOf(0f, 0f, 2f, 0f, 0f, 2f, 0f, 0f, 2f, 0f, 0f, 2f) // not unit: the reader normalises
        val uv = floatArrayOf(0f, 1f, 1f, 1f, 1f, 0f, 0f, 0f)
        val idx = shortArrayOf(0, 1, 2, 0, 2, 3)
        val image = byteArrayOf(1, 2, 3, 4)
        val bin = ByteBuffer.allocate(48 + 48 + 32 + 12 + 4).order(ByteOrder.LITTLE_ENDIAN)
        pos.forEach { bin.putFloat(it) }; nrm.forEach { bin.putFloat(it) }; uv.forEach { bin.putFloat(it) }
        idx.forEach { bin.putShort(it) }; bin.put(image)
        val texture = if (texturedMaterial) ""","baseColorTexture":{"index":0}""" else ""
        val json = """{"asset":{"version":"2.0"},"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],
            "meshes":[{"primitives":[{"attributes":{"POSITION":0,"NORMAL":1,"TEXCOORD_0":2},"indices":3,"material":0}]}],
            "materials":[{"pbrMetallicRoughness":{"baseColorFactor":[1,1,1,1]$texture}}],
            "textures":[{"source":0}],"images":[{"bufferView":4,"mimeType":"image/png"}],
            "accessors":[{"bufferView":0,"componentType":5126,"count":4,"type":"VEC3"},
                         {"bufferView":1,"componentType":5126,"count":4,"type":"VEC3"},
                         {"bufferView":2,"componentType":5126,"count":4,"type":"VEC2"},
                         {"bufferView":3,"componentType":5123,"count":6,"type":"SCALAR"}],
            "bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":48},{"buffer":0,"byteOffset":48,"byteLength":48},
                           {"buffer":0,"byteOffset":96,"byteLength":32},{"buffer":0,"byteOffset":128,"byteLength":12},
                           {"buffer":0,"byteOffset":140,"byteLength":4}],
            "buffers":[{"byteLength":144}]}""".toByteArray()
        val jsonPadded = json + ByteArray((4 - json.size % 4) % 4) { ' '.code.toByte() }
        val out = ByteBuffer.allocate(12 + 8 + jsonPadded.size + 8 + 144).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(0x46546C67).putInt(2).putInt(out.capacity())
        out.putInt(jsonPadded.size).putInt(0x4E4F534A).put(jsonPadded)
        out.putInt(144).putInt(0x004E4942).put(bin.array())
        return out.array()
    }

    @Test
    fun `reads normals, texture coordinates and the texture image`() {
        val m = GlbReader.read(texturedGlb())
        assertTrue(m.parts.single().textured)
        assertEquals(listOf(1, 2, 3, 4), m.texture!!.map { it.toInt() })
        assertEquals(listOf(0f, 1f, 1f, 1f, 1f, 0f, 0f, 0f), m.uvs!!.toList())
        assertEquals(listOf(0f, 0f, 1f), m.normals!!.take(3))
    }

    @Test
    fun `a material without a texture is drawn in its colour`() {
        val m = GlbReader.read(texturedGlb(texturedMaterial = false))
        assertFalse(m.parts.single().textured)
        assertEquals(null, m.texture)
        assertEquals(null, m.uvs)
        assertTrue(m.normals != null)
    }

    @Test
    fun `reads triangles, size in mm and material`() {
        val m = GlbReader.read(glb())
        assertEquals(2, m.triangleCount)
        assertEquals(140.0, m.widthMm, 1e-3)
        val part = m.parts.single()
        assertEquals(listOf(0.1f, 0.2f, 0.3f, 1.0f), part.color.toList())
        assertEquals(0.2f, part.roughness)
        assertFalse(part.transparent)
    }

    @Test
    fun `blend materials are see-through`() {
        val m = GlbReader.read(glb(material = """{"alphaMode":"BLEND","pbrMetallicRoughness":{"baseColorFactor":[1,1,1,0.1]}}"""))
        assertTrue(m.parts.single().transparent)
    }

    @Test
    fun `node translation and scale are applied`() {
        val m = GlbReader.read(glb(widthM = 0.07, node = """{"mesh":0,"translation":[0.01,0,0],"scale":[2,1,1]}"""))
        assertEquals(140.0, m.widthMm, 1e-3)
        // Left edge: (-0.035 * 2 + 0.01) m = -60 mm.
        assertEquals(-60.0, m.positions[0].toDouble(), 1e-3)
    }

    @Test
    fun `a model exported in the wrong unit is refused`() {
        // 140 "metres" wide: the file was written in millimetres.
        val e = assertFailsWith<ModelRejected> { GlbReader.read(glb(widthM = 140.0)) }
        assertContains(e.message!!, "mm wide")
    }

    @Test
    fun `files that are not glb are refused`() {
        assertFailsWith<ModelRejected> { GlbReader.read("hello world, not a model".toByteArray()) }
        val cut = glb().copyOf(40)
        assertFailsWith<ModelRejected> { GlbReader.read(cut) }
    }

    @Test
    fun `json reader handles the usual values`() {
        val v = MiniJson.parse("""{"a":[1,-2.5e1,true,false,null],"b":"x\"yA"}""") as Map<*, *>
        assertEquals(listOf(1.0, -25.0, true, false, null), v["a"])
        assertEquals("x\"yA", v["b"])
    }
}
