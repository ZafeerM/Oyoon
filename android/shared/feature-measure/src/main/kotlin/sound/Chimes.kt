package oyoon.feature.measure.sound

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Soft UI sounds for the PD capture, made in code (no audio files): short sine "bops" with a
 * quick attack and a smooth decay, bell-like overtones and a little echo for the final chime.
 *
 * Built once, played on a background thread. Call [release] when done.
 */
class Chimes {

    enum class Sound {
        /** Start pressed. */
        START,

        /** "Hold still": two soft notes going down. */
        HOLD_STILL,

        /** Steady face found, hold begins: bop bop bop going up. */
        READY,

        /** One countdown second. */
        TICK,

        /** PD locked: a bright three-note chime with a long bell tail. */
        LOCKED,

        /** Capture failed: two low notes going down. */
        FAILED,
    }

    private val player = Executors.newSingleThreadExecutor()
    private val tracks = mutableMapOf<Sound, AudioTrack>()

    init {
        player.execute {
            for (sound in Sound.entries) {
                try {
                    tracks[sound] = build(render(sound))
                } catch (e: Exception) {
                    Log.w(TAG, "could not build $sound", e)
                }
            }
        }
    }

    fun play(sound: Sound) {
        player.execute {
            val track = tracks[sound] ?: return@execute
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
                track.reloadStaticData()
                track.play()
            } catch (e: IllegalStateException) {
                Log.w(TAG, "could not play $sound", e)
            }
        }
    }

    fun release() {
        player.execute {
            tracks.values.forEach { it.release() }
            tracks.clear()
        }
        player.shutdown()
    }

    private fun build(samples: ShortArray): AudioTrack {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val track = AudioTrack(attributes, format, samples.size * 2, AudioTrack.MODE_STATIC, 0)
        track.write(samples, 0, samples.size)
        return track
    }

    /** A note: [freq] Hz starting at [atMs], decaying with time constant [decayMs]. */
    private class Note(
        val freq: Double,
        val atMs: Int,
        val decayMs: Double,
        val gain: Double = 1.0,
        /** Pitch falls by this fraction over the first 60 ms: the "bop". */
        val drop: Double = 0.0,
        /** Overtone gains at 2x and 3x the frequency: bell colour. */
        val overtones: DoubleArray = doubleArrayOf(0.0, 0.0),
    )

    private fun render(sound: Sound): ShortArray = when (sound) {
        Sound.START -> mix(
            listOf(Note(C5, 0, 90.0, drop = 0.08), Note(G5, 90, 140.0, drop = 0.05)),
            peak = 0.32,
        )
        Sound.HOLD_STILL -> mix(
            listOf(Note(G5, 0, 160.0, overtones = doubleArrayOf(0.15, 0.0)), Note(D5, 190, 220.0, overtones = doubleArrayOf(0.15, 0.0))),
            peak = 0.30,
        )
        Sound.READY -> mix(
            listOf(
                Note(C5, 0, 80.0, drop = 0.12),
                Note(E5, 130, 80.0, drop = 0.12),
                Note(G5, 260, 120.0, drop = 0.10),
            ),
            peak = 0.34,
        )
        Sound.TICK -> mix(listOf(Note(A5, 0, 55.0, drop = 0.10)), peak = 0.20)
        Sound.LOCKED -> mix(
            listOf(
                Note(C5, 0, 140.0, overtones = doubleArrayOf(0.25, 0.08)),
                Note(G5, 120, 160.0, overtones = doubleArrayOf(0.25, 0.08)),
                Note(E6, 240, 700.0, overtones = doubleArrayOf(0.30, 0.12)),
                Note(C6, 240, 900.0, gain = 0.6, overtones = doubleArrayOf(0.2, 0.05)),
                Note(G6, 250, 600.0, gain = 0.35, overtones = doubleArrayOf(0.15, 0.0)),
            ),
            peak = 0.38,
            echo = true,
        )
        Sound.FAILED -> mix(
            listOf(Note(A4, 0, 180.0), Note(F4, 200, 260.0)),
            peak = 0.28,
        )
    }

    /** Renders [notes] to 16-bit PCM, normalised to [peak] of full scale. */
    private fun mix(notes: List<Note>, peak: Double, echo: Boolean = false): ShortArray {
        val endMs = notes.maxOf { it.atMs + it.decayMs * 6 } + if (echo) 400 else 20
        val n = (endMs * RATE / 1000).roundToInt()
        val buf = DoubleArray(n)
        for (note in notes) {
            val start = note.atMs * RATE / 1000
            val length = min(n - start, (note.decayMs * 6 * RATE / 1000).roundToInt())
            var phase = 0.0
            for (i in 0 until length) {
                val tMs = i * 1000.0 / RATE
                val glide = 1.0 + note.drop * exp(-tMs / 25.0)
                val f = note.freq * glide
                phase += 2 * PI * f / RATE
                val attack = min(1.0, tMs / ATTACK_MS)
                val env = attack * exp(-tMs / note.decayMs)
                val tone = sin(phase) +
                    note.overtones[0] * sin(2 * phase) * exp(-tMs / (note.decayMs * 0.5)) +
                    note.overtones[1] * sin(3 * phase) * exp(-tMs / (note.decayMs * 0.3))
                buf[start + i] += note.gain * env * tone
            }
        }
        if (echo) {
            // Two soft echoes give the chime a little room.
            for ((delayMs, gain) in listOf(70 to 0.22, 145 to 0.12)) {
                val d = delayMs * RATE / 1000
                for (i in n - 1 downTo d) buf[i] += gain * buf[i - d]
            }
        }
        // Fade the last 10 ms so nothing clicks.
        val fade = 10 * RATE / 1000
        for (i in 0 until min(fade, n)) buf[n - 1 - i] *= i.toDouble() / fade
        val max = max(1e-9, buf.maxOf { kotlin.math.abs(it) })
        return ShortArray(n) { (buf[it] / max * peak * Short.MAX_VALUE).roundToInt().toShort() }
    }

    private companion object {
        const val TAG = "Chimes"
        const val RATE = 44_100
        const val ATTACK_MS = 6.0

        const val F4 = 349.23
        const val A4 = 440.0
        const val C5 = 523.25
        const val D5 = 587.33
        const val E5 = 659.25
        const val G5 = 783.99
        const val A5 = 880.0
        const val C6 = 1046.5
        const val E6 = 1318.5
        const val G6 = 1568.0
    }
}
