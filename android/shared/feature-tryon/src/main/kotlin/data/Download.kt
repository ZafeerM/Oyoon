package oyoon.feature.tryon.data

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

private const val TIMEOUT_MS = 8000

/**
 * Downloads [url] into [file]. Writes a temporary file first, so a broken download never looks
 * like a saved one. Blocking.
 */
internal fun downloadTo(url: String, file: File) {
    val connection = URL(url).openConnection() as HttpURLConnection
    connection.connectTimeout = TIMEOUT_MS
    connection.readTimeout = TIMEOUT_MS
    try {
        if (connection.responseCode != 200) throw IOException("GET $url returned ${connection.responseCode}")
        val part = File(file.path + ".part")
        connection.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
        if (!part.renameTo(file)) throw IOException("could not save $url")
    } finally {
        connection.disconnect()
    }
}

/** File name for a URL in a cache folder. */
internal fun cacheName(url: String): String =
    MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }
