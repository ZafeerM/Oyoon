package oyoon.feature.tryon.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.util.Log
import android.util.LruCache
import oyoon.core.tryon.GlassesModel
import oyoon.core.tryon.GlbReader
import oyoon.core.tryon.ModelRejected
import java.io.File

/**
 * A model ready to draw: the geometry and, if it has one, its texture.
 *
 * [texture] is the model's image with a white strip of [WHITE_ROWS] rows added at the bottom:
 * untextured triangles are drawn from that strip, so the whole model is one draw call (white
 * times the triangle's colour is the colour). The model's u, v (0 to 1) cover the image above it.
 */
class LoadedModel(val model: GlassesModel, val texture: Bitmap?) {
    /** Height in pixels of the model's own image inside [texture]. */
    val imageHeight: Int get() = (texture?.height ?: WHITE_ROWS) - WHITE_ROWS

    companion object {
        const val WHITE_ROWS = 4
    }
}

/**
 * 3D models (.glb), loaded only when a frame is picked, then kept in memory and on disk. Like
 * sprites, a model URL never changes its file. Blocking: call [load] from a background thread.
 */
class ModelCache(context: Context) {

    private val dir = File(context.cacheDir, "models").apply { mkdirs() }
    private val memory = LruCache<String, LoadedModel>(MEMORY_MODELS)

    /** The model from memory, disk or the network; null if it cannot be loaded or is refused. */
    fun load(url: String): LoadedModel? {
        memory.get(url)?.let { return it }
        val file = File(dir, cacheName(url) + ".glb")
        return try {
            if (!file.exists()) downloadTo(url, file)
            val model = GlbReader.read(file.readBytes())
            LoadedModel(model, model.texture?.let { texture(it, url) }).also { memory.put(url, it) }
        } catch (e: ModelRejected) {
            // A bad file stays bad: delete it so a fixed upload (new URL) is not confused with it.
            file.delete()
            Log.w(TAG, "model $url refused: ${e.message}")
            null
        } catch (e: Exception) {
            Log.w(TAG, "model $url failed", e)
            null
        }
    }

    /** The texture plus the white strip; null (model drawn in plain colours) if it does not decode. */
    private fun texture(bytes: ByteArray, url: String): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_TEXTURE_PX) sample *= 2
        val image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        if (image == null) {
            Log.w(TAG, "model $url: texture does not decode; drawing plain colours")
            return null
        }
        val out = Bitmap.createBitmap(image.width, image.height + LoadedModel.WHITE_ROWS, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(image, null, Rect(0, 0, image.width, image.height), Paint(Paint.FILTER_BITMAP_FLAG))
        image.recycle()
        return out
    }

    private companion object {
        const val TAG = "ModelCache"
        const val MEMORY_MODELS = 6
        const val MAX_TEXTURE_PX = 2048
    }
}
