package oyoon.feature.tryon.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas as NativeCanvas
import android.graphics.Shader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import oyoon.core.tryon.DrawnTriangles
import oyoon.core.tryon.SpriteQuad
import oyoon.feature.tryon.data.LoadedModel
import oyoon.tracking.ui.PreviewMapping

/**
 * Draws the glasses on the face over a FIT_CENTER camera preview. [glasses] is in camera image
 * pixels (worked out in `:shared:core`); this only maps it to the screen and draws:
 * - [GlassesDraw.Flat]: [sprite] warped onto the four corners, so it turns with the head.
 * - [GlassesDraw.Solid]: the 3D model's triangles, already sorted far to near.
 */
@Composable
fun GlassesOverlay(sprite: Bitmap?, glasses: GlassesDraw?, imageWidth: Int, imageHeight: Int, modifier: Modifier = Modifier) {
    val tools = remember { DrawTools() }
    Canvas(modifier) {
        if (glasses == null || imageWidth <= 1 || imageHeight <= 1) return@Canvas
        // FIT_CENTER is a scale plus an offset: view = offset + image px * scale.
        val origin = PreviewMapping(size.width, size.height, imageWidth, imageHeight).map(0f, 0f)
        val scale = PreviewMapping.scale(size.width, size.height, imageWidth, imageHeight)
        drawIntoCanvas { canvas ->
            when (glasses) {
                is GlassesDraw.Flat -> if (sprite != null) tools.drawFlat(canvas.nativeCanvas, sprite, glasses.quad, origin.x, origin.y, scale)
                is GlassesDraw.Solid -> tools.drawSolid(canvas.nativeCanvas, glasses.triangles, glasses.texture, origin.x, origin.y, scale)
            }
        }
    }
}

/** Reused drawing objects, so drawing every camera frame makes no garbage. */
private class DrawTools {
    private val matrix = Matrix()
    private val src = FloatArray(8)
    private val dst = FloatArray(8)
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val vertexPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    // Edges of neighbouring triangles must meet with no gap, so no anti-aliasing per triangle.
    private val trianglePaint = Paint().apply { isAntiAlias = false; style = Paint.Style.FILL }
    private val path = Path()
    private var vertices = FloatArray(0)

    fun drawFlat(canvas: NativeCanvas, sprite: Bitmap, quad: SpriteQuad, ox: Float, oy: Float, scale: Float) {
        val w = sprite.width.toFloat()
        val h = sprite.height.toFloat()
        src[0] = 0f; src[1] = 0f; src[2] = w; src[3] = 0f; src[4] = w; src[5] = h; src[6] = 0f; src[7] = h
        quad.corners.forEachIndexed { i, p ->
            dst[i * 2] = ox + p.x.toFloat() * scale
            dst[i * 2 + 1] = oy + p.y.toFloat() * scale
        }
        if (!matrix.setPolyToPoly(src, 0, dst, 0, 4)) return
        bitmapPaint.alpha = (quad.opacity * 255).toInt().coerceIn(0, 255)
        canvas.drawBitmap(sprite, matrix, bitmapPaint)
    }

    /**
     * [texture] is the model's image plus a white strip at the bottom ([LoadedModel.WHITE_ROWS]
     * rows): untextured triangles take their texture from the strip, so colour times white is
     * the colour and the whole model is one draw call.
     */
    fun drawSolid(canvas: NativeCanvas, t: DrawnTriangles, texture: Bitmap?, ox: Float, oy: Float, scale: Float) {
        val n = t.count * 6
        if (n == 0) return
        if (vertices.size < n) vertices = FloatArray(n)
        for (i in 0 until n step 2) {
            vertices[i] = ox + t.xy[i] * scale
            vertices[i + 1] = oy + t.xy[i + 1] * scale
        }
        val uv = t.uv
        val textured = texture != null && uv != null
        if (textured) fillTexturePixels(uv!!, texture!!, n)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // One call for the whole model, drawn by the GPU from Android 10. With a texture, the
            // vertex colours (light and alpha) are multiplied with it (Android uses MODULATE).
            vertexPaint.shader = if (textured) shaderFor(texture!!) else null
            canvas.drawVertices(
                NativeCanvas.VertexMode.TRIANGLES, n, vertices, 0, if (textured) texPixels else null, 0,
                t.colors, 0, null, 0, 0, vertexPaint,
            )
        } else {
            for (k in 0 until t.count) {
                val b = k * 6
                path.rewind()
                path.moveTo(vertices[b], vertices[b + 1])
                path.lineTo(vertices[b + 2], vertices[b + 3])
                path.lineTo(vertices[b + 4], vertices[b + 5])
                path.close()
                // Older Android: one flat colour per triangle, the texture sampled at its centre.
                var color = t.colors[k * 3]
                if (textured) {
                    val x = ((texPixels[b] + texPixels[b + 2] + texPixels[b + 4]) / 3).toInt().coerceIn(0, texture!!.width - 1)
                    val y = ((texPixels[b + 1] + texPixels[b + 3] + texPixels[b + 5]) / 3).toInt().coerceIn(0, texture.height - 1)
                    color = modulate(color, texture.getPixel(x, y))
                }
                trianglePaint.color = color
                canvas.drawPath(path, trianglePaint)
            }
        }
    }

    private var texPixels = FloatArray(0)
    private var shaderBitmap: Bitmap? = null
    private var shader: BitmapShader? = null

    private fun shaderFor(texture: Bitmap): BitmapShader {
        if (shaderBitmap !== texture) {
            shader = BitmapShader(texture, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            shaderBitmap = texture
        }
        return shader!!
    }

    /** u, v (0 to 1) to texture pixels; NaN (untextured) to the middle of the white strip. */
    private fun fillTexturePixels(uv: FloatArray, texture: Bitmap, n: Int) {
        if (texPixels.size < n) texPixels = FloatArray(n)
        val w = texture.width.toFloat()
        val imageH = (texture.height - LoadedModel.WHITE_ROWS).toFloat()
        val whiteY = imageH + LoadedModel.WHITE_ROWS / 2f
        for (i in 0 until n step 2) {
            val u = uv[i]
            if (u.isNaN()) {
                texPixels[i] = w / 2; texPixels[i + 1] = whiteY
            } else {
                // Keep textured samples off the white strip, even with filtering.
                texPixels[i] = u.coerceIn(0f, 1f) * (w - 1)
                texPixels[i + 1] = uv[i + 1].coerceIn(0f, 1f) * (imageH - 1)
            }
        }
    }

    private fun modulate(a: Int, b: Int): Int {
        fun ch(shift: Int) = (((a ushr shift) and 0xFF) * ((b ushr shift) and 0xFF) + 127) / 255
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
