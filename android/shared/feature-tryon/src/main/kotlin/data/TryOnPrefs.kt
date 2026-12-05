package oyoon.feature.tryon.data

import android.content.Context

/**
 * What the try-on app remembers on the phone: the user's PD (typed in until the PD app hands it
 * over) and, in debug builds, the server address. Nothing is sent to the server.
 */
class TryOnPrefs(context: Context, private val defaultServerUrl: String) {
    private val prefs = context.getSharedPreferences("oyoon_tryon", Context.MODE_PRIVATE)

    var pdMm: Double?
        get() = if (prefs.contains(KEY_PD)) prefs.getFloat(KEY_PD, 0f).toDouble() else null
        set(value) {
            prefs.edit().apply { if (value == null) remove(KEY_PD) else putFloat(KEY_PD, value.toFloat()) }.apply()
        }

    var serverUrl: String
        get() = prefs.getString(KEY_SERVER, null)?.takeIf { it.isNotBlank() } ?: defaultServerUrl
        set(value) {
            prefs.edit().putString(KEY_SERVER, value.trim()).apply()
        }

    private companion object {
        const val KEY_PD = "pd_mm"
        const val KEY_SERVER = "server_url"
    }
}
