package oyoon.feature.tryon.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import java.io.File
import java.io.IOException

/**
 * Sprite pictures, loaded only when a frame is picked (lazy), then kept in memory and on disk.
 * A sprite URL never changes its picture (a new upload gets a new URL), so a saved file never
 * goes stale. Blocking: call [load] from a background thread.
 */
class SpriteCache(context: Context) {

    private val dir = File(context.cacheDir, "sprites").apply { mkdirs() }
    private val memory = object : LruCache<String, Bitmap>(MEMORY_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** The picture if it is already in memory. */
    fun cached(url: String): Bitmap? = memory.get(url)

    /** The picture from memory, disk or the network; null if it cannot be loaded. */
    fun load(url: String): Bitmap? {
        memory.get(url)?.let { return it }
        val file = File(dir, cacheName(url) + ".png")
        try {
            if (!file.exists()) downloadTo(url, file)
            val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            val bitmap = BitmapFactory.decodeFile(file.path, options) ?: run {
                file.delete()
                throw IOException("not a picture: $url")
            }
            memory.put(url, bitmap)
            return bitmap
        } catch (e: Exception) {
            Log.w(TAG, "sprite $url failed", e)
            return null
        }
    }

    private companion object {
        const val TAG = "SpriteCache"
        const val MEMORY_BYTES = 24 * 1024 * 1024
    }
}
