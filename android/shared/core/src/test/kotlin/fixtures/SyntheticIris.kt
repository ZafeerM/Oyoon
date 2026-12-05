package oyoon.core.fixtures

import oyoon.core.model.IrisScan
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Synthetic pixel rows through an eye: white of the eye, a darker iris disc of radius
 * [radiusPx] centred at [centreX], and a dark pupil. Edges ramp linearly over [blurPx] pixels.
 */
object SyntheticIris {
    const val SCLERA = 200.0
    const val IRIS = 90.0
    const val PUPIL = 25.0

    fun scan(
        centreX: Double,
        radiusPx: Double,
        halfWidthPx: Double = radiusPx * 1.6 + 3,
        blurPx: Double = 1.0,
        noise: Double = 0.0,
        seed: Int = 1,
        rowOffsets: List<Double> = listOf(-2.0, -1.0, 0.0, 1.0, 2.0),
        sclera: Double = SCLERA,
    ): IrisScan {
        val random = Random(seed)
        val firstX = floor(centreX - halfWidthPx).toInt()
        val count = (2 * halfWidthPx).toInt() + 2
        val startX = firstX + 0.5
        val rows = rowOffsets.map { dy ->
            val chordHalf = sqrt(maxOf(0.0, radiusPx * radiusPx - dy * dy))
            val luma = List(count) { i ->
                val d = abs(startX + i - centreX)
                val value = when {
                    d < 0.35 * radiusPx -> PUPIL
                    else -> ramp(d - chordHalf, blurPx, inside = IRIS, outside = sclera)
                }
                value + noise * (random.nextDouble() * 2 - 1)
            }
            IrisScan.Row(dy, luma)
        }
        return IrisScan(startX, rows)
    }

    private fun ramp(d: Double, blur: Double, inside: Double, outside: Double): Double {
        if (blur <= 0.0) return if (d < 0) inside else outside
        val t = ((d + blur / 2) / blur).coerceIn(0.0, 1.0)
        return inside + (outside - inside) * t
    }
}
