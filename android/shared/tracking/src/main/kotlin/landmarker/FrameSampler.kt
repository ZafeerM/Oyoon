package oyoon.tracking.landmarker

import android.graphics.Bitmap
import android.graphics.Color
import oyoon.core.geometry.Point2
import oyoon.core.geometry.distance
import oyoon.core.model.FrameSample
import oyoon.core.model.IrisScan
import oyoon.core.model.Landmarks
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Turns a MediaPipe result into a :core [FrameSample] (S2-AND-1).
 *
 * The only work done here is what :core cannot do without Android: pixel
 * conversion (inside [FrameSample.fromNormalized]), copying the raw
 * transformation matrix, measuring face brightness, and copying the pixel rows
 * through each iris (for :core's limbus edge finder) from the bitmap.
 * Iris sizes, angles, gating and measuring all happen in :core.
 */
object FrameSampler {

    /** Grid of points sampled across the face box for brightness. */
    private const val BRIGHTNESS_GRID = 32

    /** Rows scanned through each iris: the centre row and this many above and below it. */
    private const val SCAN_ROWS_EACH_SIDE = 2

    /**
     * Half the width of each iris scan, as a fraction of MediaPipe's iris diameter, plus
     * [SCAN_MARGIN_PX]. Must reach past the furthest edge :core looks for (0.55 diameters).
     */
    private const val SCAN_HALF_WIDTH = 0.6
    private const val SCAN_MARGIN_PX = 3

    /**
     * Sample of the first face, or null if the result has no face or no iris points.
     * [focalLengthPx] is the camera's focal length in pixels of this image, if known
     * (see [oyoon.tracking.camera.focalLengthPx]); it lets :core correct near PD to far PD.
     */
    fun from(bundle: FaceLandmarkerHelper.ResultBundle, focalLengthPx: Double? = null): FrameSample? {
        val face = bundle.result.faceLandmarks().firstOrNull() ?: return null
        if (face.size < Landmarks.COUNT) return null
        val matrix = bundle.result.facialTransformationMatrixes()
            .orElse(null)
            ?.firstOrNull()
            ?.copyOf()

        val sample = FrameSample.fromNormalized(
            normalized = face.map { Point2(it.x().toDouble(), it.y().toDouble()) },
            imageWidth = bundle.inputImageWidth,
            imageHeight = bundle.inputImageHeight,
            transformMatrix = matrix,
        ).copy(focalLengthPx = focalLengthPx)
        val bitmap = bundle.inputImage
        return sample.copy(
            brightness = faceBrightness(bitmap, sample),
            irisScanA = irisScan(bitmap, sample, Landmarks.IRIS_A_CENTRE, Landmarks.IRIS_A_H1, Landmarks.IRIS_A_H2),
            irisScanB = irisScan(bitmap, sample, Landmarks.IRIS_B_CENTRE, Landmarks.IRIS_B_H1, Landmarks.IRIS_B_H2),
        )
    }

    /**
     * Luma of a few horizontal pixel rows through one iris centre, wide enough to hold
     * both iris edges and some white of the eye. Null if the scan would leave the image.
     */
    private fun irisScan(bitmap: Bitmap, sample: FrameSample, centre: Int, h1: Int, h2: Int): IrisScan? {
        val c = sample.px(centre)
        val diameter = distance(sample.px(h1), sample.px(h2))
        if (diameter <= 0.0) return null
        val half = SCAN_HALF_WIDTH * diameter + SCAN_MARGIN_PX
        // Pixel x covers [x, x + 1) in landmark units, so its centre is at x + 0.5.
        val firstX = floor(c.x - half).toInt()
        val lastX = ceil(c.x + half).toInt()
        val centreRow = floor(c.y).toInt()
        val firstY = centreRow - SCAN_ROWS_EACH_SIDE
        val lastY = centreRow + SCAN_ROWS_EACH_SIDE
        if (firstX < 0 || lastX >= bitmap.width || firstY < 0 || lastY >= bitmap.height) return null

        val width = lastX - firstX + 1
        val pixels = IntArray(width)
        val rows = (firstY..lastY).map { y ->
            bitmap.getPixels(pixels, 0, width, firstX, y, width, 1)
            IrisScan.Row(
                dyPx = y + 0.5 - c.y,
                luma = pixels.map { p -> luma(p) },
            )
        }
        return IrisScan(startX = firstX + 0.5, rows = rows)
    }

    private fun luma(c: Int): Double =
        0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)

    /**
     * Mean luma (0-255) over the bounding box of the face landmarks, sampled on
     * a [BRIGHTNESS_GRID] x [BRIGHTNESS_GRID] grid to stay cheap.
     */
    private fun faceBrightness(bitmap: Bitmap, sample: FrameSample): Double? {
        val points = sample.landmarksPx.values
        val left = points.minOf { it.x }.toInt().coerceIn(0, bitmap.width - 1)
        val right = points.maxOf { it.x }.toInt().coerceIn(0, bitmap.width - 1)
        val top = points.minOf { it.y }.toInt().coerceIn(0, bitmap.height - 1)
        val bottom = points.maxOf { it.y }.toInt().coerceIn(0, bitmap.height - 1)
        if (right <= left || bottom <= top) return null

        // One getPixels call per grid row is much cheaper than one getPixel call per point.
        val rowWidth = right - left + 1
        val row = IntArray(rowWidth)
        var sum = 0.0
        var count = 0
        for (gy in 0 until BRIGHTNESS_GRID) {
            val y = top + (bottom - top) * gy / (BRIGHTNESS_GRID - 1)
            bitmap.getPixels(row, 0, rowWidth, left, y, rowWidth, 1)
            for (gx in 0 until BRIGHTNESS_GRID) {
                sum += luma(row[(rowWidth - 1) * gx / (BRIGHTNESS_GRID - 1)])
                count++
            }
        }
        return sum / count
    }
}
