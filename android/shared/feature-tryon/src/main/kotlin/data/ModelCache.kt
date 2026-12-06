package oyoon.feature.tryon.data

import android.content.Context
import android.util.Log
import android.util.LruCache
import oyoon.core.tryon.GlassesModel
import oyoon.core.tryon.GlbReader
import oyoon.core.tryon.ModelRejected
import java.io.File

/**
 * 3D models (.glb), loaded only when a frame is picked, then kept in memory and on disk. Like
 * sprites, a model URL never changes its file. Blocking: call [load] from a background thread.
 */
class ModelCache(context: Context) {

    private val dir = File(context.cacheDir, "models").apply { mkdirs() }
    private val memory = LruCache<String, GlassesModel>(MEMORY_MODELS)

    /** The model from memory, disk or the network; null if it cannot be loaded or is refused. */
    fun load(url: String): GlassesModel? {
        memory.get(url)?.let { return it }
        val file = File(dir, cacheName(url) + ".glb")
        return try {
            if (!file.exists()) downloadTo(url, file)
            GlbReader.read(file.readBytes()).also { memory.put(url, it) }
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

    private companion object {
        const val TAG = "ModelCache"
        const val MEMORY_MODELS = 6
    }
}
