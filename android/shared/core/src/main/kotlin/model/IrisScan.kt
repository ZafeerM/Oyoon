package oyoon.core.model

/**
 * Brightness (luma, 0-255) along a few horizontal rows of image pixels through one iris,
 * so :core can find the visible iris edge (the limbus) without Android.
 *
 * Sample `i` of every row sits at x = [startX] + i image pixels (one sample per pixel,
 * measured at the pixel centre).
 */
data class IrisScan(
    /** x of the first sample in each row, in image pixels. */
    val startX: Double,
    val rows: List<Row>,
) {
    init {
        require(rows.isNotEmpty()) { "iris scan has no rows" }
    }

    /** One row of samples, [dyPx] pixels below the iris centre (negative: above). */
    data class Row(val dyPx: Double, val luma: List<Double>)
}
