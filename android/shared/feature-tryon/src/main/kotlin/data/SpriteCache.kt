package oyoon.feature.tryon.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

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
        val file = File(dir, sha1(url) + ".png")
        try {
            if (!file.exists()) download(url, file)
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

    private fun download(url: String, file: File) {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        try {
            if (connection.responseCode != 200) throw IOException("GET $url returned ${connection.responseCode}")
            // Write to a temporary file first so a broken download never looks like a cached sprite.
            val part = File(file.path + ".part")
            connection.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
            if (!part.renameTo(file)) throw IOException("could not save $url")
        } finally {
            connection.disconnect()
        }
    }

    private fun sha1(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        const val TAG = "SpriteCache"
        const val MEMORY_BYTES = 24 * 1024 * 1024
        const val TIMEOUT_MS = 8000
    }
}
