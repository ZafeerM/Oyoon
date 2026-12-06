package oyoon.feature.tryon.data

import android.content.Context
import android.util.Log
import oyoon.core.model.CatalogueFrame
import oyoon.core.model.ToleranceBand
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Frames and rating bands, and whether they came from the phone's copy instead of the server. */
data class Catalogue(val frames: List<CatalogueFrame>, val bands: List<ToleranceBand>, val fromCache: Boolean)

/**
 * Loads the catalogue from the server (`GET /frames`, page by page, and `GET /tolerance-bands`)
 * and keeps the last good copy on the phone, so the app still opens without a connection.
 * Blocking: call from a background thread.
 */
class CatalogueRepository(context: Context, private val serverUrl: () -> String) {

    private val framesFile = File(context.filesDir, "catalogue-frames.json")
    private val bandsFile = File(context.filesDir, "catalogue-bands.json")

    /** Server first, then the saved copy. Throws [IOException] only when neither is available. */
    fun load(): Catalogue {
        return try {
            val framesJson = fetchAllFrames()
            val bandsJson = get("/tolerance-bands")
            val catalogue = Catalogue(CatalogueJson.frames(framesJson), CatalogueJson.bands(bandsJson), fromCache = false)
            framesFile.writeText(framesJson)
            bandsFile.writeText(bandsJson)
            catalogue
        } catch (e: Exception) {
            Log.w(TAG, "catalogue from ${serverUrl()} failed, trying the saved copy", e)
            if (!framesFile.exists() || !bandsFile.exists()) throw IOException("no connection and no saved catalogue", e)
            Catalogue(CatalogueJson.frames(framesFile.readText()), CatalogueJson.bands(bandsFile.readText()), fromCache = true)
        }
    }

    /** All pages of `GET /frames`, joined into one JSON array. */
    private fun fetchAllFrames(): String {
        val all = JSONArray()
        var offset = 0
        while (true) {
            val page = JSONArray(get("/frames?limit=$PAGE&offset=$offset"))
            for (i in 0 until page.length()) all.put(page.get(i))
            if (page.length() < PAGE) break
            offset += PAGE
        }
        return all.toString()
    }

    private fun get(path: String): String {
        val connection = URL(serverUrl().trimEnd('/') + path).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        try {
            val code = connection.responseCode
            if (code != 200) throw IOException("GET $path returned $code")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val TAG = "CatalogueRepository"
        const val PAGE = 200
        const val TIMEOUT_MS = 6000
    }
}
