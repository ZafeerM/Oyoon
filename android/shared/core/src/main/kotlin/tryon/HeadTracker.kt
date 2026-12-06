package oyoon.core.tryon

import oyoon.core.filter.OneEuroFilter
import oyoon.core.geometry.HeadPose
import oyoon.core.geometry.Mat3
import oyoon.core.geometry.Point2
import oyoon.core.geometry.Vec3
import oyoon.core.measure.mmPerPx
import oyoon.core.model.FrameSample
import oyoon.core.model.Landmarks
import kotlin.math.abs
import kotlin.math.max

/** How far the pupils sit above the lens centre, in mm. A starting value, to tune on phones. */
const val PUPIL_ABOVE_LENS_CENTRE_MM = 2.0

/** Gap from the eye (cornea) to the back of the frame front, in mm (typical vertex distance). */
const val EYE_TO_FRAME_MM = 12.0

/** The glasses are fully shown up to this head turn (yaw or nod), in degrees... */
const val FADE_START_DEG = 30.0

/** ...fade out from there, and are hidden past this turn. */
const val FADE_END_DEG = 45.0

/** Turns up to this many degrees count as facing the camera: the iris scale is trusted there. */
const val FACING_MAX_DEG = 15.0

/**
 * Where the head is in one camera image, for drawing glasses on it.
 *
 * Head space is in millimetres with its origin between the pupils: x to the image's right when
 * the face looks at the camera, y up, z out of the face toward the camera. [project] turns a
 * head-space point into image pixels.
 */
class HeadFrame(
    /** Point between the pupils, in image pixels. */
    val originPx: Point2,
    /** Head axes to camera axes (x right, y up, z toward the camera). */
    val rotation: Mat3,
    /** Image pixels per millimetre at the eyes. */
    val pxPerMm: Double,
    /** Camera to eyes in mm, for perspective; null draws without perspective. */
    val distanceMm: Double?,
    /** 1 = fully shown, 0 = hidden (head turned too far). */
    val opacity: Double,
) {
    /** Head-space point (mm) to camera-space mm relative to the eyes (x right, y up, z toward camera). */
    fun toCamera(p: Vec3): Vec3 = rotation * p

    /**
     * Head-space point (mm) to image pixels. Also returns the point's depth (camera z in mm, larger
     * is nearer the camera) as [Vec3.z], for drawing near parts over far ones.
     */
    fun project(p: Vec3): Vec3 = projectCamera(toCamera(p))

    /** Camera-space point (mm, relative to the eyes) to image pixels; z is kept as depth. */
    fun projectCamera(q: Vec3): Vec3 {
        val k = distanceMm?.let { d -> d / (d - q.z).coerceAtLeast(d * 0.2) } ?: 1.0
        return Vec3(originPx.x + q.x * pxPerMm * k, originPx.y - q.y * pxPerMm * k, q.z)
    }

    companion object {
        /**
         * Where the glasses' own origin (midpoint of the lens centres, back face of the front) sits
         * in head space: in front of the eyes, a little below the pupils.
         */
        val GLASSES_ORIGIN = Vec3(0.0, -PUPIL_ABOVE_LENS_CENTRE_MM, EYE_TO_FRAME_MM)
    }
}

/** 1 up to [FADE_START_DEG], 0 from [FADE_END_DEG], straight line in between. */
fun glassesOpacity(turnDeg: Double): Double = when {
    turnDeg <= FADE_START_DEG -> 1.0
    turnDeg >= FADE_END_DEG -> 0.0
    else -> (FADE_END_DEG - turnDeg) / (FADE_END_DEG - FADE_START_DEG)
}

/**
 * Follows the head from frame to frame so glasses stay on the face while it turns.
 *
 * Size: the iris scale is only trusted while the face looks at the camera. It is then kept, and
 * while the head is turned it is adjusted by how far the face moved toward or away from the
 * camera (MediaPipe's head depth), so turning does not change the glasses' size.
 * Position comes from the pupils, rotation from MediaPipe's head matrix; all are smoothed.
 * Not thread safe: call from one thread.
 */
class HeadTracker {
    private var keptPxPerMm: Double? = null
    private var keptDepth: Double? = null

    private val x = OneEuroFilter(1.2, 0.02)
    private val y = OneEuroFilter(1.2, 0.02)
    // The scale comes from the iris width, which is noisy and changes slowly: smooth it harder.
    private val scale = OneEuroFilter(0.6, 0.0)
    private val rotation = Array(9) { OneEuroFilter(1.0, 0.3) }

    /** The head in this frame, or null when it cannot be placed or is turned past [FADE_END_DEG]. */
    fun update(sample: FrameSample, timeSec: Double): HeadFrame? {
        val matrix = sample.transformMatrix ?: return null
        val pose = HeadPose.fromMatrix(matrix)
        val turn = max(abs(pose.yawDeg), abs(pose.pitchDeg))
        val opacity = glassesOpacity(turn)
        if (opacity <= 0.0) return null

        val a = sample.landmarksPx[Landmarks.IRIS_A_CENTRE] ?: return null
        val b = sample.landmarksPx[Landmarks.IRIS_B_CENTRE] ?: return null
        // MediaPipe's head depth: centimetres in front of the camera (its z points at the viewer).
        val depth = (-matrix[14].toDouble()).takeIf { it > 0.0 }

        val facing = turn <= FACING_MAX_DEG
        val irisPxPerMm = runCatching { 1.0 / mmPerPx(sample) }.getOrNull()?.takeIf { it.isFinite() && it > 0.0 }
        if (facing && irisPxPerMm != null) {
            keptPxPerMm = irisPxPerMm
            keptDepth = depth
        }
        val kept = keptPxPerMm
        val keptD = keptDepth
        val pxPerMm = when {
            facing && irisPxPerMm != null -> irisPxPerMm
            kept != null && keptD != null && depth != null -> kept * keptD / depth
            kept != null -> kept
            else -> irisPxPerMm
        } ?: return null

        val raw = Mat3.fromMediaPipe(matrix)
        val smoothed = Mat3(DoubleArray(9) { rotation[it].filter(raw.m[it], timeSec) }).orthonormalized()
        val ppm = scale.filter(pxPerMm, timeSec)
        return HeadFrame(
            originPx = Point2(x.filter((a.x + b.x) / 2, timeSec), y.filter((a.y + b.y) / 2, timeSec)),
            rotation = smoothed,
            pxPerMm = ppm,
            distanceMm = sample.focalLengthPx?.let { it / ppm }?.takeIf { it in 80.0..2000.0 },
            opacity = opacity,
        )
    }

    /** Call when the face is lost: the next face starts fresh (the kept size is kept). */
    fun reset() {
        x.reset(); y.reset(); scale.reset()
        rotation.forEach { it.reset() }
    }

    /** Call when the person may have changed: forget the kept size too. */
    fun forgetSize() {
        keptPxPerMm = null
        keptDepth = null
    }
}
