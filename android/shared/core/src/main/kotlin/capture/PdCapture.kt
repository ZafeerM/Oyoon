package oyoon.core.capture

import oyoon.core.measure.median
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** Limits for one PD capture. Start values; tune with phone tests. */
data class CaptureConfig(
    /** How long the user must hold steady, in ms. */
    val holdMs: Long = 5_000,
    /** Fewest accepted frames in the hold window (low-end phones manage 2–4 accepted per second). */
    val minFrames: Int = 8,
    /** Largest spread (interquartile range, mm) of the window's PDs that can be locked. */
    val maxSpreadMm: Double = 1.5,
    /** A gap without accepted frames longer than this (ms) restarts the hold: the user moved. */
    val maxGapMs: Long = 1_200,
    /** Give up holding after this long (ms) without a steady enough window. */
    val maxHoldMs: Long = 15_000,
    /** Give up if no hold starts within this long (ms) after Start. */
    val maxAlignMs: Long = 60_000,
    /** Final PD is rounded to this step, in mm (prescriptions use 0.5 mm). */
    val roundToMm: Double = 0.5,
) {
    init {
        require(holdMs > 0 && minFrames >= 1 && maxSpreadMm > 0.0 && maxGapMs > 0) { "invalid capture config" }
        require(maxHoldMs >= holdMs) { "maxHoldMs must be at least holdMs" }
    }
}

/** Where a capture is. */
sealed interface CaptureState {
    /** Not started: waiting for the user to press Start. */
    data object Idle : CaptureState

    /** Started; waiting for the first frame the gate accepts. */
    data object Aligning : CaptureState

    /**
     * Holding steady. [progress] is 0–1 of the hold time, [secondsLeft] counts down to 0
     * (it stays 0 while the window is still too short or too spread to lock).
     */
    data class Holding(val progress: Double, val secondsLeft: Int, val frames: Int) : CaptureState

    /** Final PD in mm, from [frames] accepted frames whose PDs spread [spreadMm] (IQR). */
    data class Locked(val pdMm: Double, val frames: Int, val spreadMm: Double) : CaptureState

    data class Failed(val reason: FailReason) : CaptureState
}

enum class FailReason {
    /** No steady face within [CaptureConfig.maxAlignMs] of Start. */
    NO_STEADY_FACE,

    /** Held for [CaptureConfig.maxHoldMs] but the PDs never settled. */
    NOT_STEADY,
}

/**
 * Turns the stream of per-frame PDs into one final, locked PD.
 *
 * After [start], the first accepted frame starts a hold. Every accepted frame's PD is kept
 * with its time; a gap of more than [CaptureConfig.maxGapMs] without one (the user moved, a
 * gate check failed) starts the hold again. Once the hold has run [CaptureConfig.holdMs], the
 * frames of the last holdMs are checked on every new frame:
 *
 * 1. at least [CaptureConfig.minFrames] frames;
 * 2. outliers dropped: PDs more than 3 robust standard deviations (1.4826 × MAD, at least
 *    0.5 mm) from the median;
 * 3. the rest must spread (IQR) no more than [CaptureConfig.maxSpreadMm].
 *
 * The final PD is the median of the kept frames, rounded to [CaptureConfig.roundToMm].
 * Not thread-safe: call from one thread. Times are any monotonic clock in ms.
 */
class PdCapture(private val cfg: CaptureConfig = CaptureConfig()) {

    private class Frame(val timeMs: Long, val pdMm: Double)

    private val frames = ArrayDeque<Frame>()
    private var startedAtMs = 0L
    private var holdStartMs = 0L
    private var lastAcceptedMs = 0L

    var state: CaptureState = CaptureState.Idle
        private set

    fun start(nowMs: Long) {
        frames.clear()
        startedAtMs = nowMs
        state = CaptureState.Aligning
    }

    fun cancel() {
        frames.clear()
        state = CaptureState.Idle
    }

    /**
     * One frame at [nowMs]: [pdMm] is its PD if the gate accepted it, else null (rejected or
     * no face). Returns the new state. Ignored unless aligning or holding.
     */
    fun onFrame(nowMs: Long, pdMm: Double?): CaptureState {
        when (state) {
            CaptureState.Aligning -> {
                if (pdMm != null) {
                    beginHold(nowMs, pdMm)
                } else if (nowMs - startedAtMs > cfg.maxAlignMs) {
                    state = CaptureState.Failed(FailReason.NO_STEADY_FACE)
                }
            }
            is CaptureState.Holding -> hold(nowMs, pdMm)
            else -> Unit
        }
        return state
    }

    private fun beginHold(nowMs: Long, pdMm: Double) {
        frames.clear()
        frames.addLast(Frame(nowMs, pdMm))
        holdStartMs = nowMs
        lastAcceptedMs = nowMs
        state = holding(nowMs)
    }

    private fun hold(nowMs: Long, pdMm: Double?) {
        if (pdMm == null) {
            if (nowMs - lastAcceptedMs > cfg.maxGapMs) {
                frames.clear()
                state = CaptureState.Aligning
                startedAtMs = nowMs
            } else {
                state = holding(nowMs)
            }
            return
        }
        frames.addLast(Frame(nowMs, pdMm))
        lastAcceptedMs = nowMs
        // Only the last holdMs counts: older frames may be from before the user settled.
        while (frames.isNotEmpty() && nowMs - frames.first().timeMs > cfg.holdMs) frames.removeFirst()

        if (nowMs - holdStartMs >= cfg.holdMs) {
            lockOrNull()?.let {
                state = it
                return
            }
            if (nowMs - holdStartMs > cfg.maxHoldMs) {
                state = CaptureState.Failed(FailReason.NOT_STEADY)
                return
            }
        }
        state = holding(nowMs)
    }

    private fun holding(nowMs: Long): CaptureState.Holding {
        val elapsed = nowMs - holdStartMs
        val left = max(0L, cfg.holdMs - elapsed)
        return CaptureState.Holding(
            progress = (elapsed.toDouble() / cfg.holdMs).coerceIn(0.0, 1.0),
            secondsLeft = ceil(left / 1000.0).toInt(),
            frames = frames.size,
        )
    }

    private fun lockOrNull(): CaptureState.Locked? {
        val result = finalPd(frames.map { it.pdMm }, cfg) ?: return null
        return CaptureState.Locked(result.pdMm, result.frames, result.spreadMm)
    }
}

/** Result of [finalPd]. */
data class FinalPd(val pdMm: Double, val frames: Int, val spreadMm: Double)

/**
 * Final PD from one hold window's per-frame PDs (see [PdCapture]), or null if there are too
 * few frames or they spread too much.
 */
fun finalPd(pds: List<Double>, cfg: CaptureConfig = CaptureConfig()): FinalPd? {
    if (pds.size < cfg.minFrames) return null
    val mid = median(pds)
    val mad = median(pds.map { abs(it - mid) })
    val limit = max(3.0 * 1.4826 * mad, 0.5)
    val kept = pds.filter { abs(it - mid) <= limit }
    if (kept.size < cfg.minFrames) return null
    val spread = iqr(kept)
    if (spread > cfg.maxSpreadMm) return null
    val rounded = (median(kept) / cfg.roundToMm).roundToInt() * cfg.roundToMm
    return FinalPd(rounded, kept.size, spread)
}

/** Interquartile range (Q3 − Q1) with linear interpolation. */
internal fun iqr(values: List<Double>): Double {
    val s = values.sorted()
    fun q(p: Double): Double {
        val pos = p * (s.size - 1)
        val lo = pos.toInt()
        val hi = minOf(lo + 1, s.size - 1)
        return s[lo] + (s[hi] - s[lo]) * (pos - lo)
    }
    return q(0.75) - q(0.25)
}
