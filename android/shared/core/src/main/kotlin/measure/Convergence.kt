package oyoon.core.measure

import oyoon.core.model.FrameSample

/*
 * Near-to-far PD correction.
 *
 * The user looks at the phone, about 15-30 cm away, so both eyes turn inward and the pupils
 * move towards the nose. A pupillometer (and a glasses prescription) gives the far PD, measured
 * with the eyes looking straight ahead.
 *
 * Geometry: each eye turns about its centre of rotation, about 10.5 mm behind the pupil
 * (13.5 mm behind the cornea, pupil about 3 mm behind it). When the eye looks at a point near the
 * camera, the pupil moves along the line from that centre towards the camera, so in the image it
 * stays where the centre of rotation would appear. The rotation centres are the far PD apart but
 * sit 10.5 mm deeper than the iris, which sets the scale. So
 *
 *     measured PD = far PD * D / (D + 10.5)      far PD = measured PD * (D + 10.5) / D
 *
 * where D is the camera-to-iris distance in mm: D = focal length in px * iris mm / iris px.
 * At 20 cm this is +5% (about 3 mm on a 63 mm PD).
 */

/** Distance from the pupil to the eye's centre of rotation, in mm (adult average). */
const val PUPIL_TO_ROTATION_CENTRE_MM = 10.5

/** Distances outside this range (mm) are not trusted, and the PD is left uncorrected. */
private val PLAUSIBLE_DISTANCE_MM = 80.0..1000.0

/**
 * Camera-to-iris distance in mm, from the camera's focal length in image pixels and the frame's
 * scale iris width. Null when the focal length is not known or the result is implausible.
 */
fun cameraDistanceMm(sample: FrameSample, irisMm: Double = DEFAULT_IRIS_MM): Double? {
    val focalPx = sample.focalLengthPx ?: return null
    val irisPx = irisWidth(sample).px
    if (focalPx <= 0.0 || irisPx <= 0.0) return null
    return (focalPx * irisMm / irisPx).takeIf { it in PLAUSIBLE_DISTANCE_MM }
}

/** Factor from the measured (near) PD to the far PD for an eye [distanceMm] from the camera. */
fun nearToFarFactor(distanceMm: Double): Double = (distanceMm + PUPIL_TO_ROTATION_CENTRE_MM) / distanceMm
