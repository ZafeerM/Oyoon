package oyoon.tracking.landmarker

import android.content.Context
import com.google.mediapipe.tasks.core.Delegate

/** How [FaceLandmarkerHelper] picks MediaPipe's delegate. */
enum class DelegateMode {
    /** Use the choice saved for this phone; with none saved, time GPU and CPU and save the faster. */
    AUTO,

    /** GPU, falling back to CPU if the GPU delegate cannot start. */
    GPU,

    /** CPU only. Tests on an emulator use this: its GPU delegate fails at the first inference. */
    CPU,
}

/**
 * Times GPU and CPU on live frames and remembers the faster one for this phone. On weak phone
 * GPUs, MediaPipe's CPU delegate is often faster. Used only from [FaceLandmarkerHelper].
 *
 * Frame times are added from MediaPipe's result thread and read from the landmarker thread.
 */
internal class DelegateChooser(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val times = mutableMapOf<Delegate, MutableList<Long>>()

    /** Median frame time in ms of each delegate timed so far. */
    val medians = mutableMapOf<Delegate, Long>()

    /** True while a timing run is going on. */
    @Volatile var timing = false
        private set

    /** The delegate saved for this phone by an earlier timing run, or null. */
    fun saved(): Delegate? = prefs.getString(KEY, null)?.let { name -> Delegate.values().firstOrNull { it.name == name } }

    fun clearSaved() {
        prefs.edit().remove(KEY).apply()
        medians.clear()
    }

    fun startTiming() {
        synchronized(times) { times.clear() }
        medians.clear()
        timing = true
    }

    /** Adds one frame's time (sent to result) for [delegate]. Called on MediaPipe's result thread. */
    fun add(delegate: Delegate, ms: Long) {
        if (!timing) return
        synchronized(times) { times.getOrPut(delegate) { mutableListOf() }.add(ms) }
    }

    /** True once [delegate] has enough timed frames (after the warm-up frames). */
    fun done(delegate: Delegate): Boolean =
        synchronized(times) { (times[delegate]?.size ?: 0) >= WARMUP_FRAMES + TIMED_FRAMES }

    /** Stores the median of [delegate]'s timed frames. */
    fun finish(delegate: Delegate) {
        val timed = synchronized(times) { times[delegate].orEmpty().drop(WARMUP_FRAMES).sorted() }
        if (timed.isNotEmpty()) medians[delegate] = timed[timed.size / 2]
    }

    /** Ends the run: saves and returns the faster delegate timed (or [fallback] if none was). */
    fun choose(fallback: Delegate): Delegate {
        timing = false
        val best = medians.minByOrNull { it.value }?.key ?: fallback
        prefs.edit().putString(KEY, best.name).apply()
        return best
    }

    /** Short text for debug builds, e.g. "GPU 85 ms · CPU 61 ms". */
    fun report(): String = medians.entries.joinToString(" · ") { "${it.key} ${it.value} ms" }

    companion object {
        private const val PREFS = "oyoon_landmarker"
        private const val KEY = "delegate_choice_v1"

        /** First frames on a new delegate are slow (shader compile, caches); not timed. */
        const val WARMUP_FRAMES = 5
        const val TIMED_FRAMES = 15
    }
}
