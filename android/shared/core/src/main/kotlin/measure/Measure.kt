package oyoon.core.measure

import oyoon.core.geometry.distance
import oyoon.core.model.FrameSample
import oyoon.core.model.Landmarks
import oyoon.core.model.Measurements
import oyoon.core.model.Snapshot
import kotlin.math.abs
import kotlin.math.max

/** Average human visible iris diameter (limbus to limbus) in mm, the real-world scale reference. */
const val DEFAULT_IRIS_MM = 11.7

/** Two limbus widths that differ by more than this fraction are not trusted. */
private const val MAX_LIMBUS_MISMATCH = 0.10

/** Horizontal diameter of iris A in pixels (top/bottom points are skipped: eyelids cover them). */
fun irisDiameterPxA(sample: FrameSample): Double =
    distance(sample.px(Landmarks.IRIS_A_H1), sample.px(Landmarks.IRIS_A_H2))

/** Horizontal diameter of iris B in pixels. */
fun irisDiameterPxB(sample: FrameSample): Double =
    distance(sample.px(Landmarks.IRIS_B_H1), sample.px(Landmarks.IRIS_B_H2))

/** Visible width of iris A in pixels from its brightness edges, or null if not found or not scanned. */
fun limbusDiameterPxA(sample: FrameSample): Double? =
    sample.irisScanA?.let { limbusDiameterPx(it, sample.px(Landmarks.IRIS_A_CENTRE).x, irisDiameterPxA(sample)) }

/** Visible width of iris B in pixels, or null. */
fun limbusDiameterPxB(sample: FrameSample): Double? =
    sample.irisScanB?.let { limbusDiameterPx(it, sample.px(Landmarks.IRIS_B_CENTRE).x, irisDiameterPxB(sample)) }

/** Mean [eyeContrast] of the scanned eyes, or null if neither eye was scanned. For logs. */
fun eyeContrast(sample: FrameSample): Double? {
    val a = sample.irisScanA?.let { eyeContrast(it, sample.px(Landmarks.IRIS_A_CENTRE).x, irisDiameterPxA(sample)) }
    val b = sample.irisScanB?.let { eyeContrast(it, sample.px(Landmarks.IRIS_B_CENTRE).x, irisDiameterPxB(sample)) }
    val both = listOfNotNull(a, b)
    return if (both.isEmpty()) null else both.average()
}

/** Where a frame's iris width in pixels came from. */
enum class IrisSource {
    /** Both visible iris edges found in the image (mean of both eyes). */
    LIMBUS_BOTH,

    /** Visible edges found in one eye only. */
    LIMBUS_ONE,

    /** No usable edges: mean of MediaPipe's iris widths, which read about 15% too wide. */
    MEDIAPIPE,
}

/** Iris width in pixels used as the scale for one frame, and where it came from. */
data class IrisWidth(val px: Double, val source: IrisSource)

/**
 * Iris width used for the scale: the visible (limbus) width when found, else MediaPipe's.
 * Both eyes found: their mean, unless they differ by more than 10% (then MediaPipe's).
 * Worked out once per frame and cached in the sample.
 */
fun irisWidth(sample: FrameSample): IrisWidth = sample.irisWidthCache

internal fun computeIrisWidth(sample: FrameSample): IrisWidth {
    val a = limbusDiameterPxA(sample)
    val b = limbusDiameterPxB(sample)
    return when {
        a != null && b != null ->
            if (abs(a - b) / max(a, b) <= MAX_LIMBUS_MISMATCH) IrisWidth((a + b) / 2.0, IrisSource.LIMBUS_BOTH)
            else mediaPipeWidth(sample)
        a != null -> IrisWidth(a, IrisSource.LIMBUS_ONE)
        b != null -> IrisWidth(b, IrisSource.LIMBUS_ONE)
        else -> mediaPipeWidth(sample)
    }
}

private fun mediaPipeWidth(sample: FrameSample) =
    IrisWidth((irisDiameterPxA(sample) + irisDiameterPxB(sample)) / 2.0, IrisSource.MEDIAPIPE)

/** Millimetres per pixel: irisMm / the frame's [irisWidth] in pixels. */
fun mmPerPx(sample: FrameSample, irisMm: Double = DEFAULT_IRIS_MM): Double {
    require(irisMm > 0.0) { "irisMm must be positive, was $irisMm" }
    val irisPx = irisWidth(sample).px
    require(irisPx > 0.0) { "iris diameter is 0 px, cannot compute scale" }
    return irisMm / irisPx
}

/**
 * PD as seen in the image (near PD: the eyes turned inward towards the camera), in mm,
 * before [nearToFarFactor] is applied.
 */
fun nearPdMm(sample: FrameSample, irisMm: Double = DEFAULT_IRIS_MM): Double =
    distance(sample.px(Landmarks.IRIS_A_CENTRE), sample.px(Landmarks.IRIS_B_CENTRE)) * mmPerPx(sample, irisMm)

/**
 * Measurements of one frame. The PD is the far PD (eyes looking straight ahead, as a
 * pupillometer measures it) when the camera distance is known, else the near PD as seen.
 * Bridge and temple width come in Sprint 3 and are 0.0.
 */
fun measureFrame(sample: FrameSample, irisMm: Double = DEFAULT_IRIS_MM): Measurements {
    val k = mmPerPx(sample, irisMm)
    fun mm(a: Int, b: Int) = distance(sample.px(a), sample.px(b)) * k
    val farFactor = cameraDistanceMm(sample, irisMm)?.let(::nearToFarFactor) ?: 1.0
    return Measurements(
        pdMm = mm(Landmarks.IRIS_A_CENTRE, Landmarks.IRIS_B_CENTRE) * farFactor,
        bridgeMm = 0.0,
        faceWidthMm = mm(Landmarks.FACE_LEFT, Landmarks.FACE_RIGHT),
        templeWidthMm = 0.0,
    )
}

/** Measures every frame of [snapshot] and returns the median of each value. */
fun measure(snapshot: Snapshot, irisMm: Double = DEFAULT_IRIS_MM): Measurements {
    require(snapshot.frames.isNotEmpty()) { "snapshot has no frames" }
    val all = snapshot.frames.map { measureFrame(it, irisMm) }
    return Measurements(
        pdMm = median(all.map { it.pdMm }),
        bridgeMm = median(all.map { it.bridgeMm }),
        faceWidthMm = median(all.map { it.faceWidthMm }),
        templeWidthMm = median(all.map { it.templeWidthMm }),
    )
}

/** Median of a non-empty list; the mean of the two middle values for an even count. */
internal fun median(values: List<Double>): Double {
    require(values.isNotEmpty()) { "median of an empty list" }
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
}
