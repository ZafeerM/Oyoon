package oyoon.core.tryon

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A 3D glasses model ready to draw, in millimetres.
 *
 * Axes: x to the image's right when the glasses face the camera, y up, z toward the camera.
 * Origin: midpoint of the two lens centres, on the back face of the frame front (the side
 * facing the eyes). Arms run toward -z.
 */
class GlassesModel(
    /** x, y, z of every vertex, in mm. */
    val positions: FloatArray,
    val parts: List<ModelPart>,
    /**
     * Unit normal x, y, z of every vertex (smooth shading, rounded edges), or null to shade each
     * triangle flat. Vertices of a part without normals in the file get NaN.
     */
    val normals: FloatArray? = null,
    /**
     * Texture coordinates u, v (0 to 1, v down as in glTF) of every vertex, or null with no
     * texture. Vertices of untextured parts get NaN.
     */
    val uvs: FloatArray? = null,
    /** The texture image as stored in the file (PNG or JPEG bytes), used by every textured part. */
    val texture: ByteArray? = null,
) {
    val triangleCount: Int get() = parts.sumOf { it.indices.size / 3 }

    /** Left-to-right size of the model in mm. */
    val widthMm: Double
        get() {
            var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
            for (i in positions.indices step 3) { lo = minOf(lo, positions[i]); hi = maxOf(hi, positions[i]) }
            return (hi - lo).toDouble()
        }
}

/** Triangles sharing one material. */
class ModelPart(
    /** Three vertex numbers per triangle (counter-clockwise seen from outside). */
    val indices: IntArray,
    /** Base colour as linear red, green, blue, alpha (0 to 1), like glTF's baseColorFactor. */
    val color: FloatArray,
    /** glTF roughness: low is glossy (sharp, bright highlight). */
    val roughness: Float,
    /** See-through (glTF alphaMode BLEND), e.g. lenses: drawn from both sides. */
    val transparent: Boolean,
    /** Coloured by [GlassesModel.texture] times [color] (glTF baseColorTexture). */
    val textured: Boolean = false,
)

/** The file is not a usable glasses model; the message says why. */
class ModelRejected(message: String) : Exception(message)

/** Most triangles a model may have, so it draws smoothly on low-end phones. */
const val MAX_MODEL_TRIANGLES = 20_000

/** Sane width range in mm: catches models exported in the wrong unit. */
val MODEL_WIDTH_RANGE_MM = 80.0..220.0

/**
 * Reads a binary glTF 2.0 file (.glb), the format the catalogue stores models in
 * (`contracts/fixtures/README.md`). Reads triangle meshes with base colours, vertex normals and
 * one base-colour texture (float TEXCOORD_0; the first image a material uses; parts using another
 * image are drawn in their base colour). Node transforms (matrix or translation, rotation, scale)
 * are applied. glTF is in metres; the model is returned in millimetres.
 */
object GlbReader {
    private const val MAGIC = 0x46546C67 // "glTF"
    private const val CHUNK_JSON = 0x4E4F534A
    private const val CHUNK_BIN = 0x004E4942

    fun read(bytes: ByteArray): GlassesModel = try {
        readChecked(bytes)
    } catch (e: ModelRejected) {
        throw e
    } catch (e: RuntimeException) {
        // Offsets or lengths that point outside the file, malformed JSON and the like.
        throw ModelRejected("broken .glb file (${e.javaClass.simpleName}: ${e.message})")
    }

    private fun readChecked(bytes: ByteArray): GlassesModel {
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bytes.size < 20 || buf.getInt(0) != MAGIC) throw ModelRejected("not a .glb file")
        if (buf.getInt(4) != 2) throw ModelRejected("glTF version ${buf.getInt(4)}; only version 2 is read")
        val jsonLength = buf.getInt(12)
        if (buf.getInt(16) != CHUNK_JSON || 20 + jsonLength > bytes.size) throw ModelRejected("first chunk is not JSON")
        val gltf = MiniJson.parse(String(bytes, 20, jsonLength, Charsets.UTF_8)) as? Map<*, *>
            ?: throw ModelRejected("JSON chunk is not an object")
        val binStart = 20 + jsonLength
        val bin: ByteBuffer = if (binStart + 8 <= bytes.size && buf.getInt(binStart + 4) == CHUNK_BIN) {
            val len = buf.getInt(binStart)
            ByteBuffer.wrap(bytes, binStart + 8, len).slice().order(ByteOrder.LITTLE_ENDIAN)
        } else throw ModelRejected("no binary chunk")

        val reader = Reader(gltf, bin)
        val model = reader.model()
        if (model.triangleCount == 0) throw ModelRejected("model has no triangles")
        if (model.triangleCount > MAX_MODEL_TRIANGLES) {
            throw ModelRejected("model has ${model.triangleCount} triangles; the limit is $MAX_MODEL_TRIANGLES")
        }
        val w = model.widthMm
        if (w !in MODEL_WIDTH_RANGE_MM) {
            throw ModelRejected("model is ${"%.1f".format(w)} mm wide; expected ${MODEL_WIDTH_RANGE_MM.start.toInt()}-${MODEL_WIDTH_RANGE_MM.endInclusive.toInt()} mm (export in metres)")
        }
        return model
    }

    private class Reader(val gltf: Map<*, *>, val bin: ByteBuffer) {
        val positions = ArrayList<Float>()
        val normals = ArrayList<Float>()
        val uvs = ArrayList<Float>()
        val parts = ArrayList<ModelPart>()
        var anyNormals = false
        var imageIndex: Int? = null

        fun model(): GlassesModel {
            val scenes = list(gltf["scenes"])
            val sceneIndex = (gltf["scene"] as? Double)?.toInt() ?: 0
            val roots = if (scenes.isNotEmpty()) list(obj(scenes[sceneIndex])["nodes"]).map { int(it) }
            else list(gltf["nodes"]).indices.toList()
            val nodes = list(gltf["nodes"])
            fun visit(i: Int, parent: DoubleArray) {
                val node = obj(nodes[i])
                val m = mul(parent, localMatrix(node))
                node["mesh"]?.let { addMesh(int(it), m) }
                list(node["children"]).forEach { visit(int(it), m) }
            }
            roots.forEach { visit(it, identity()) }
            val texture = imageIndex?.let { imageBytes(it) }
            return GlassesModel(
                positions = positions.toFloatArray(),
                parts = if (texture != null) parts else parts.map { if (it.textured) untextured(it) else it },
                normals = if (anyNormals) normals.toFloatArray() else null,
                uvs = if (texture != null) uvs.toFloatArray() else null,
                texture = texture,
            )
        }

        private fun untextured(p: ModelPart) = ModelPart(p.indices, p.color, p.roughness, p.transparent, textured = false)

        /** The image's bytes; null (drawn untextured) if it is not stored in the file. */
        private fun imageBytes(i: Int): ByteArray? {
            val image = obj(list(gltf["images"]).getOrNull(i) ?: return null)
            val view = obj(list(gltf["bufferViews"])[int(image["bufferView"] ?: return null)])
            val offset = ((view["byteOffset"] as? Double) ?: 0.0).toInt()
            val b = bin.duplicate()
            b.position(offset)
            return ByteArray(int(view["byteLength"])).also { b.get(it) }
        }

        /** The image index of a material's base-colour texture, if it has one. */
        private fun textureImage(pbr: Map<*, *>): Int? {
            val info = pbr["baseColorTexture"] as? Map<*, *> ?: return null
            val texture = list(gltf["textures"]).getOrNull(int(info["index"])) as? Map<*, *> ?: return null
            return (texture["source"] as? Double)?.toInt()
        }

        private fun addMesh(meshIndex: Int, m: DoubleArray) {
            val mesh = obj(list(gltf["meshes"])[meshIndex])
            for (p in list(mesh["primitives"])) {
                val prim = obj(p)
                val mode = (prim["mode"] as? Double)?.toInt() ?: 4
                if (mode != 4) continue // triangles only
                val attributes = obj(prim["attributes"])
                val pos = floats(int(attributes["POSITION"] ?: throw ModelRejected("primitive has no POSITION")), "VEC3")
                val count = pos.size / 3
                val base = positions.size / 3
                for (v in 0 until count) {
                    val x = pos[v * 3].toDouble(); val y = pos[v * 3 + 1].toDouble(); val z = pos[v * 3 + 2].toDouble()
                    // Apply the node transform, then metres to millimetres.
                    positions += ((m[0] * x + m[4] * y + m[8] * z + m[12]) * 1000).toFloat()
                    positions += ((m[1] * x + m[5] * y + m[9] * z + m[13]) * 1000).toFloat()
                    positions += ((m[2] * x + m[6] * y + m[10] * z + m[14]) * 1000).toFloat()
                }
                // Normals turn with the node (no translation), then are made unit length again.
                val nrm = attributes["NORMAL"]?.let { optionalFloats(int(it), "VEC3") }?.takeIf { it.size == count * 3 }
                if (nrm != null) anyNormals = true
                for (v in 0 until count) {
                    if (nrm == null) { repeat(3) { normals += Float.NaN }; continue }
                    val x = nrm[v * 3].toDouble(); val y = nrm[v * 3 + 1].toDouble(); val z = nrm[v * 3 + 2].toDouble()
                    val nx = m[0] * x + m[4] * y + m[8] * z
                    val ny = m[1] * x + m[5] * y + m[9] * z
                    val nz = m[2] * x + m[6] * y + m[10] * z
                    val len = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).takeIf { it > 1e-12 } ?: 1.0
                    normals += (nx / len).toFloat(); normals += (ny / len).toFloat(); normals += (nz / len).toFloat()
                }
                val indices = prim["indices"]?.let { ints(int(it)) } ?: IntArray(count) { it }
                val material = prim["material"]?.let { obj(list(gltf["materials"])[int(it)]) } ?: emptyMap<Any, Any>()
                val pbr = material["pbrMetallicRoughness"]?.let { obj(it) } ?: emptyMap<Any, Any>()
                val color = list(pbr["baseColorFactor"]).map { (it as Double).toFloat() }.takeIf { it.size == 4 }?.toFloatArray()
                    ?: floatArrayOf(1f, 1f, 1f, 1f)
                // Textured only with float UVs and the model's one image (the first one used).
                val image = textureImage(pbr)
                val uv = attributes["TEXCOORD_0"]?.let { optionalFloats(int(it), "VEC2") }?.takeIf { it.size == count * 2 }
                if (image != null && uv != null && imageIndex == null) imageIndex = image
                val textured = image != null && uv != null && image == imageIndex
                for (k in 0 until count * 2) uvs += if (textured) uv!![k] else Float.NaN
                parts += ModelPart(
                    indices = IntArray(indices.size) { indices[it] + base },
                    color = color,
                    roughness = (pbr["roughnessFactor"] as? Double)?.toFloat() ?: 1f,
                    transparent = material["alphaMode"] == "BLEND",
                    textured = textured,
                )
            }
        }

        private fun accessor(i: Int): Triple<Map<*, *>, ByteBuffer, Int> {
            val acc = obj(list(gltf["accessors"])[i])
            val view = obj(list(gltf["bufferViews"])[int(acc["bufferView"] ?: throw ModelRejected("sparse accessors are not read"))])
            val offset = ((view["byteOffset"] as? Double) ?: 0.0).toInt() + ((acc["byteOffset"] as? Double) ?: 0.0).toInt()
            val stride = (view["byteStride"] as? Double)?.toInt() ?: 0
            val b = bin.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            b.position(offset)
            return Triple(acc, b.slice().order(ByteOrder.LITTLE_ENDIAN), stride)
        }

        private fun floats(i: Int, type: String): FloatArray =
            optionalFloats(i, type) ?: throw ModelRejected("POSITION must be float $type")

        /** A float accessor of [type] (VEC2 or VEC3); null if it is stored another way. */
        private fun optionalFloats(i: Int, type: String): FloatArray? {
            val (acc, b, stride) = accessor(i)
            if (acc["componentType"] != 5126.0 || acc["type"] != type) return null
            val n = if (type == "VEC2") 2 else 3
            val count = int(acc["count"])
            val step = if (stride > 0) stride else n * 4
            return FloatArray(count * n) { k -> b.getFloat((k / n) * step + (k % n) * 4) }
        }

        private fun ints(i: Int): IntArray {
            val (acc, b, _) = accessor(i)
            val count = int(acc["count"])
            return when (acc["componentType"]) {
                5125.0 -> IntArray(count) { b.getInt(it * 4) }
                5123.0 -> IntArray(count) { b.getShort(it * 2).toInt() and 0xFFFF }
                5121.0 -> IntArray(count) { b.get(it).toInt() and 0xFF }
                else -> throw ModelRejected("indices must be unsigned byte, short or int")
            }
        }

        private fun localMatrix(node: Map<*, *>): DoubleArray {
            list(node["matrix"]).takeIf { it.size == 16 }?.let { return DoubleArray(16) { i -> it[i] as Double } }
            val t = list(node["translation"]).map { it as Double }.takeIf { it.size == 3 } ?: listOf(0.0, 0.0, 0.0)
            val r = list(node["rotation"]).map { it as Double }.takeIf { it.size == 4 } ?: listOf(0.0, 0.0, 0.0, 1.0)
            val s = list(node["scale"]).map { it as Double }.takeIf { it.size == 3 } ?: listOf(1.0, 1.0, 1.0)
            val (qx, qy, qz, qw) = r
            // Column-major rotation from the quaternion, scaled per axis, then translated.
            val rot = doubleArrayOf(
                1 - 2 * (qy * qy + qz * qz), 2 * (qx * qy + qz * qw), 2 * (qx * qz - qy * qw),
                2 * (qx * qy - qz * qw), 1 - 2 * (qx * qx + qz * qz), 2 * (qy * qz + qx * qw),
                2 * (qx * qz + qy * qw), 2 * (qy * qz - qx * qw), 1 - 2 * (qx * qx + qy * qy),
            )
            return doubleArrayOf(
                rot[0] * s[0], rot[1] * s[0], rot[2] * s[0], 0.0,
                rot[3] * s[1], rot[4] * s[1], rot[5] * s[1], 0.0,
                rot[6] * s[2], rot[7] * s[2], rot[8] * s[2], 0.0,
                t[0], t[1], t[2], 1.0,
            )
        }

        private fun identity() = DoubleArray(16) { if (it % 5 == 0) 1.0 else 0.0 }

        /** a x b, both 4x4 column-major. */
        private fun mul(a: DoubleArray, b: DoubleArray) = DoubleArray(16) { i ->
            val col = i / 4; val row = i % 4
            (0 until 4).sumOf { k -> a[k * 4 + row] * b[col * 4 + k] }
        }

        private fun obj(v: Any?): Map<*, *> = v as? Map<*, *> ?: throw ModelRejected("expected a JSON object")
        private fun list(v: Any?): List<*> = v as? List<*> ?: emptyList<Any>()
        private fun int(v: Any?): Int = (v as? Double)?.toInt() ?: throw ModelRejected("expected a number")
    }
}

/**
 * A small JSON reader (objects to Map, arrays to List, numbers to Double), enough for the glTF
 * header. :shared:core has no JSON library and a .glb's JSON is small and machine-written.
 */
internal object MiniJson {
    fun parse(text: String): Any? {
        val p = Parser(text)
        val v = p.value()
        p.skipSpace()
        if (p.i != text.length) throw ModelRejected("unexpected text after JSON at ${p.i}")
        return v
    }

    private class Parser(val s: String) {
        var i = 0

        fun skipSpace() { while (i < s.length && s[i].isWhitespace()) i++ }

        fun value(): Any? {
            skipSpace()
            if (i >= s.length) throw ModelRejected("JSON ends early")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> word("true", true)
                'f' -> word("false", false)
                'n' -> word("null", null)
                else -> if (c == '-' || c.isDigit()) num() else throw ModelRejected("bad JSON at $i")
            }
        }

        private fun word(w: String, v: Any?): Any? {
            if (!s.startsWith(w, i)) throw ModelRejected("bad JSON at $i")
            i += w.length
            return v
        }

        private fun num(): Double {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            return s.substring(start, i).toDoubleOrNull() ?: throw ModelRejected("bad number at $start")
        }

        private fun str(): String {
            val sb = StringBuilder()
            i++ // opening quote
            while (true) {
                if (i >= s.length) throw ModelRejected("unterminated string")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        when (val e = s[i++]) {
                            'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                            'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> sb.append(e)
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun arr(): List<Any?> {
            val out = ArrayList<Any?>()
            i++
            skipSpace()
            if (s[i] == ']') { i++; return out }
            while (true) {
                out += value()
                skipSpace()
                when (s[i++]) {
                    ',' -> continue
                    ']' -> return out
                    else -> throw ModelRejected("bad JSON array at ${i - 1}")
                }
            }
        }

        private fun obj(): Map<String, Any?> {
            val out = LinkedHashMap<String, Any?>()
            i++
            skipSpace()
            if (s[i] == '}') { i++; return out }
            while (true) {
                skipSpace()
                val key = str()
                skipSpace()
                if (s[i++] != ':') throw ModelRejected("bad JSON object at ${i - 1}")
                out[key] = value()
                skipSpace()
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return out
                    else -> throw ModelRejected("bad JSON object at ${i - 1}")
                }
            }
        }
    }
}
