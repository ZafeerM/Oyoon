package oyoon.core.measure

import oyoon.core.model.IrisScan
import kotlin.math.abs
import kotlin.math.sqrt

/*
 * Visible iris width from image brightness.
 *
 * MediaPipe's iris edge points (469/471, 474/476) sit outside the visible iris: on test photos
 * they gave a diameter about 16% too large, which made the scale and PD about 15% too small.
 * The iris is darker than the white of the eye, so its real edge (the limbus) is where the
 * brightness rises most steeply on each side. 11.7 mm is the diameter of that visible edge.
 */

/** Search each edge between these fractions of MediaPipe's iris radius from the centre. */
private const val EDGE_SEARCH_MIN = 0.6
private const val EDGE_SEARCH_MAX = 1.1

/** Weakest brightness step (luma per pixel, after smoothing) accepted as an edge. */
private const val MIN_EDGE_STRENGTH = 2.0

/** The two edges may be at most this fraction of MediaPipe's diameter off-centre. */
private const val MAX_OFF_CENTRE = 0.15

/** Result accepted only between these fractions of MediaPipe's diameter. */
private const val MIN_RATIO = 0.70
private const val MAX_RATIO = 1.00

/**
 * Visible iris diameter in pixels found in [scan], or null when no clear edge pair is found
 * (then callers fall back to MediaPipe's width).
 *
 * [centreX] is the iris centre landmark's x and [mediaPipeDiameterPx] MediaPipe's iris width,
 * both in image pixels; they set where to look for the edges.
 */
fun limbusDiameterPx(scan: IrisScan, centreX: Double, mediaPipeDiameterPx: Double): Double? {
    if (mediaPipeDiameterPx <= 0.0) return null
    val widths = scan.rows.mapNotNull { row ->
        rowWidthPx(row.luma, scan.startX, centreX, mediaPipeDiameterPx)?.let { chord ->
            // A row dy pixels off-centre crosses a circle on a shorter chord: 2r = sqrt(w^2 + (2dy)^2).
            sqrt(chord * chord + 4.0 * row.dyPx * row.dyPx)
        }
    }
    // Need most rows to agree that there is an edge pair, not one lucky row.
    if (widths.size * 2 <= scan.rows.size) return null
    val width = median(widths)
    val ratio = width / mediaPipeDiameterPx
    return if (ratio in MIN_RATIO..MAX_RATIO) width else null
}

/** Distance between the left (bright to dark) and right (dark to bright) iris edges in one row. */
private fun rowWidthPx(luma: List<Double>, startX: Double, centreX: Double, diameter: Double): Double? {
    if (luma.size < 5) return null
    val smooth = smooth(luma)
    // Central difference: gradient[i] is the brightness change per pixel at sample i.
    val gradient = DoubleArray(smooth.size) { i ->
        if (i == 0 || i == smooth.size - 1) 0.0 else (smooth[i + 1] - smooth[i - 1]) / 2.0
    }
    val r = diameter / 2.0
    fun index(x: Double) = x - startX

    // Left edge: sclera to iris, brightness falls, most negative gradient.
    val left = strongestEdge(
        gradient, index(centreX - EDGE_SEARCH_MAX * r), index(centreX - EDGE_SEARCH_MIN * r), sign = -1.0,
    ) ?: return null
    // Right edge: iris to sclera, brightness rises, most positive gradient.
    val right = strongestEdge(
        gradient, index(centreX + EDGE_SEARCH_MIN * r), index(centreX + EDGE_SEARCH_MAX * r), sign = 1.0,
    ) ?: return null

    val midX = startX + (left + right) / 2.0
    if (abs(midX - centreX) > MAX_OFF_CENTRE * diameter) return null
    return right - left
}

/**
 * Sub-pixel position (in sample units) of the strongest edge of the given [sign] between
 * samples [from] and [to], or null if none is strong enough or the range leaves the row.
 */
private fun strongestEdge(gradient: DoubleArray, from: Double, to: Double, sign: Double): Double? {
    val lo = kotlin.math.ceil(from).toInt()
    val hi = kotlin.math.floor(to).toInt()
    // Index 0 and the last index have no gradient; the parabola needs a neighbour each side.
    if (lo < 1 || hi > gradient.size - 2 || lo > hi) return null
    var best = lo
    for (i in lo..hi) if (sign * gradient[i] > sign * gradient[best]) best = i
    val peak = sign * gradient[best]
    if (peak < MIN_EDGE_STRENGTH) return null
    // Fit a parabola through the peak and its neighbours for a sub-pixel position.
    val a = sign * gradient[best - 1]
    val c = sign * gradient[best + 1]
    val denominator = a - 2.0 * peak + c
    val offset = if (denominator < 0.0) ((a - c) / (2.0 * denominator)).coerceIn(-0.5, 0.5) else 0.0
    return best + offset
}

/** 1-2-1 smoothing, to stop single noisy pixels from looking like edges. Ends are kept as they are. */
private fun smooth(values: List<Double>): DoubleArray =
    DoubleArray(values.size) { i ->
        if (i == 0 || i == values.size - 1) values[i]
        else (values[i - 1] + 2.0 * values[i] + values[i + 1]) / 4.0
    }

/**
 * Brightness difference (luma) between the white of the eye and the iris in [scan], or null if
 * the scan is too short. Logged to explain frames where no edge is found (low light, glare).
 * Uses the rows' middle: iris at 0.45-0.75 and white at 1.0-1.15 MediaPipe radii from the centre.
 */
fun eyeContrast(scan: IrisScan, centreX: Double, mediaPipeDiameterPx: Double): Double? {
    if (mediaPipeDiameterPx <= 0.0) return null
    val r = mediaPipeDiameterPx / 2.0
    val values = scan.rows.mapNotNull { row ->
        fun band(from: Double, to: Double): Double? {
            val samples = row.luma.filterIndexed { i, _ ->
                val d = abs(scan.startX + i - centreX) / r
                d in from..to
            }
            return if (samples.isEmpty()) null else samples.average()
        }
        val iris = band(0.45, 0.75) ?: return@mapNotNull null
        val white = band(1.0, 1.15) ?: return@mapNotNull null
        white - iris
    }
    return if (values.isEmpty()) null else median(values)
}
