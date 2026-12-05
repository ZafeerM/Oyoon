package oyoon.core.filter

import kotlin.math.PI
import kotlin.math.abs

/**
 * One-Euro filter (Casiez, Roussel and Vogel, CHI 2012): smooths a noisy value strongly while it
 * is still, and follows it quickly when it moves, so drawn glasses neither jitter nor lag.
 *
 * - [minCutoffHz]: smoothing while still. Lower is smoother.
 * - [beta]: how fast the smoothing opens up with speed. Higher follows quick moves sooner.
 * - [derivativeCutoffHz]: smoothing of the speed estimate.
 */
class OneEuroFilter(
    private val minCutoffHz: Double = 1.0,
    private val beta: Double = 0.0,
    private val derivativeCutoffHz: Double = 1.0,
) {
    init {
        require(minCutoffHz > 0 && derivativeCutoffHz > 0) { "cutoffs must be positive" }
        require(beta >= 0) { "beta must not be negative" }
    }

    private var lastTimeSec = 0.0
    private var lastValue = 0.0
    private var lastDerivative = 0.0
    private var started = false

    /** Filtered value of [value] seen at [timeSec] (seconds, increasing). */
    fun filter(value: Double, timeSec: Double): Double {
        if (!started || timeSec <= lastTimeSec) {
            // First value, or time did not move forward: take it as is.
            if (!started) {
                started = true
                lastValue = value
                lastDerivative = 0.0
            }
            lastTimeSec = maxOf(lastTimeSec, timeSec)
            return lastValue
        }
        val dt = timeSec - lastTimeSec
        val derivative = (value - lastValue) / dt
        lastDerivative = lowPass(derivative, lastDerivative, alpha(derivativeCutoffHz, dt))
        val cutoff = minCutoffHz + beta * abs(lastDerivative)
        lastValue = lowPass(value, lastValue, alpha(cutoff, dt))
        lastTimeSec = timeSec
        return lastValue
    }

    /** Forget the past, for example when the face was lost. */
    fun reset() {
        started = false
        lastTimeSec = 0.0
    }

    private fun alpha(cutoffHz: Double, dt: Double): Double {
        val tau = 1.0 / (2 * PI * cutoffHz)
        return 1.0 / (1.0 + tau / dt)
    }

    private fun lowPass(x: Double, previous: Double, a: Double) = a * x + (1 - a) * previous
}
