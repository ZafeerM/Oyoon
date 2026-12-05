package oyoon.feature.measure

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import oyoon.core.gate.GateConfig
import oyoon.core.geometry.HeadPose
import oyoon.core.measure.DEFAULT_IRIS_MM
import oyoon.core.measure.cameraDistanceMm
import oyoon.core.measure.nearPdMm
import oyoon.core.measure.irisDiameterPxA
import oyoon.core.measure.irisDiameterPxB
import oyoon.core.measure.irisWidth
import oyoon.core.measure.limbusDiameterPxA
import oyoon.core.measure.limbusDiameterPxB
import oyoon.core.measure.measureFrame
import oyoon.core.measure.mmPerPx
import oyoon.core.model.FrameSample
import oyoon.core.model.Landmarks
import oyoon.feature.measure.live.LiveMeasurer
import oyoon.tracking.landmarker.DelegateMode
import oyoon.tracking.landmarker.FaceLandmarkerHelper
import oyoon.tracking.landmarker.FrameSampler
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Debug test: runs one JPEG face photo through the whole PD pipeline, the same
 * code path a live front-camera frame takes in [MeasureActivity]:
 *
 * 1. JPEG -> Bitmap, plus the EXIF rotation (phone photos are often stored sideways).
 * 2. [FaceLandmarkerHelper.detectBitmap]: rotate upright, mirror like the front camera,
 *    run MediaPipe Face Landmarker (LIVE_STREAM, same options as the app).
 * 3. [FrameSampler.from]: MediaPipe result -> :shared:core FrameSample (pixels, matrix, brightness).
 * 4. :shared:core maths on that sample: iris sizes, scale, head pose, per-frame PD.
 * 5. [LiveMeasurer.process]: gate + live PD, exactly as the app does it.
 *
 * Needs a phone or emulator: MediaPipe does not run on the laptop JVM.
 * Put the photo at `src/androidTest/assets/<FramePath>` (that folder is gitignored),
 * then in Android Studio click the gutter arrow next to [runFrameThroughPipeline] and pick Debug.
 * Every step logs under the Logcat tag [TAG]; the gate also logs under `OyoonFrame`.
 *
 * Only one frame is fed, so the gate's stability check (15 frames of history) always
 * rejects it as UNSTABLE, unless an earlier check (YAW, PITCH, ROLL, TOO_FAR,
 * IRIS_MISMATCH) fails first. The per-frame PD from step 4 is still printed.
 */
@RunWith(AndroidJUnit4::class)
class PdPipelineTest {

    /** The face photo to test, relative to `src/androidTest/assets/`. Change it to your file. */
    private val FramePath = "frames/zafeer1.jpeg"

    /** Same as the live app: the JPEG is treated as a front-camera frame and mirrored. */
    private val isFrontCamera = true

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    /** One thread creates, runs and closes the landmarker, like MeasureActivity (needed for GPU). */
    private lateinit var landmarkerThread: ExecutorService
    private lateinit var helper: FaceLandmarkerHelper

    // Filled by the listener on MediaPipe's result thread; read after [resultReady].
    private val resultReady = CountDownLatch(1)
    @Volatile private var bundle: FaceLandmarkerHelper.ResultBundle? = null
    @Volatile private var noFace = false
    @Volatile private var landmarkerError: String? = null

    /**
     * Every frame's sample, made inside onResults (the frame bitmap is reused, so it is only
     * valid there), or an error text. For tests that feed more than one frame.
     */
    private val outcomes = LinkedBlockingQueue<Any>()

    private val listener = object : FaceLandmarkerHelper.LandmarkerListener {
        override fun onResults(resultBundle: FaceLandmarkerHelper.ResultBundle) {
            bundle = resultBundle
            outcomes.offer(FrameSampler.from(resultBundle) ?: "no sample")
            resultReady.countDown()
        }

        override fun onEmpty(inputImageWidth: Int, inputImageHeight: Int) {
            noFace = true
            outcomes.offer("no face")
            resultReady.countDown()
        }

        override fun onError(error: String) {
            landmarkerError = error
            outcomes.offer("error: $error")
            resultReady.countDown()
        }
    }

    @Before
    fun setUp() {
        landmarkerThread = Executors.newSingleThreadExecutor()
        // The emulator's GL translator starts MediaPipe's GPU delegate but then fails at the
        // first inference (GL_INVALID_ENUM), so use CPU there. A real phone tries GPU first,
        // like the app.
        // GPU mode still falls back to CPU if the GPU delegate cannot start. (AUTO would time
        // GPU and CPU on live frames, which a single-photo test does not need.)
        val mode = if (isEmulator()) DelegateMode.CPU else DelegateMode.GPU
        helper = FaceLandmarkerHelper(instrumentation.targetContext, listener, mode)
        landmarkerThread.submit { helper.setup() }.get()
        log("Step 0  emulator=${isEmulator()}, landmarker delegate=${helper.delegate}")
    }

    @After
    fun tearDown() {
        // Log a close failure instead of throwing it, so it never hides the test's own failure.
        try {
            landmarkerThread.submit { helper.close() }.get()
        } catch (e: Exception) {
            Log.w(TAG, "landmarker close failed", e)
        }
        landmarkerThread.shutdown()
    }

    private fun isEmulator(): Boolean =
        Build.HARDWARE in setOf("ranchu", "goldfish") || Build.FINGERPRINT.contains("generic")

    @Test
    fun runFrameThroughPipeline() {
        // Step 1: JPEG -> Bitmap. ARGB_8888 is what MediaPipe's BitmapImageBuilder needs.
        val jpegBytes = instrumentation.context.assets.open(FramePath).use { it.readBytes() }
        val photo: Bitmap = BitmapFactory.decodeByteArray(
            jpegBytes, 0, jpegBytes.size,
            BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 },
        ) ?: error("could not decode $FramePath as an image")
        val rotationDegrees = exifRotationDegrees(jpegBytes)
        log("Step 1  $FramePath: ${photo.width}x${photo.height}, EXIF rotation=$rotationDegrees deg")

        // Step 2: rotate + mirror + MediaPipe, through the same helper method live frames use.
        landmarkerThread.submit { helper.detectBitmap(photo, rotationDegrees, isFrontCamera) }.get()
        if (!resultReady.await(RESULT_TIMEOUT_S, TimeUnit.SECONDS)) {
            fail("MediaPipe gave no result within $RESULT_TIMEOUT_S s")
        }
        landmarkerError?.let { fail("MediaPipe error: $it") }
        if (noFace) fail("MediaPipe found no face in $FramePath")
        val result = bundle!!
        log(
            "Step 2  MediaPipe: input ${result.inputImageWidth}x${result.inputImageHeight}, " +
                "${result.result.faceLandmarks().first().size} landmarks, " +
                "convert ${result.convertMs} ms, MediaPipe ${result.mediapipeMs} ms, " +
                "total ${result.inferenceTimeMs} ms",
        )

        // Step 3: MediaPipe result -> FrameSample (normalized -> pixels, matrix, brightness).
        // The live app gets the focal length from the camera; for a photo, from its EXIF.
        val focalPx = exifFocalLengthPx(jpegBytes, result.inputImageWidth, result.inputImageHeight)
        val sample = FrameSampler.from(result, focalPx)
        assertNotNull("FrameSampler returned no sample (fewer than ${Landmarks.COUNT} landmarks?)", sample)
        sample!!
        assertNotNull("no facial transformation matrix; the gate needs it", sample.transformMatrix)
        log(
            "Step 3  FrameSample ${sample.imageWidth}x${sample.imageHeight}: " +
                "iris A centre=${sample.px(Landmarks.IRIS_A_CENTRE)}, " +
                "iris B centre=${sample.px(Landmarks.IRIS_B_CENTRE)}, " +
                "brightness=${fmt(sample.brightness ?: Double.NaN)}",
        )

        // Step 4: :shared:core maths on this one frame.
        val irisA = irisDiameterPxA(sample)
        val irisB = irisDiameterPxB(sample)
        val limbusA = limbusDiameterPxA(sample)
        val limbusB = limbusDiameterPxB(sample)
        val scaleIris = irisWidth(sample)
        val scale = mmPerPx(sample)
        val pose = HeadPose.fromMatrix(sample.transformMatrix!!)
        val frame = measureFrame(sample)
        val limits = GateConfig()
        log(
            "Step 4  iris A=${fmt(irisA)} px, B=${fmt(irisB)} px (min mean ${limits.minIrisPx}), " +
                "mismatch=${fmt(kotlin.math.abs(irisA - irisB) / maxOf(irisA, irisB))} " +
                "(max ${limits.maxIrisMismatch}) [MediaPipe edge points, used by the gate]",
        )
        log(
            "Step 4  limbus (visible iris edge) A=${limbusA?.let { fmt(it) } ?: "not found"} px, " +
                "B=${limbusB?.let { fmt(it) } ?: "not found"} px; scale uses ${fmt(scaleIris.px)} px " +
                "from ${scaleIris.source}, mmPerPx=${fmt(scale, 4)}",
        )
        val centresPx = kotlin.math.hypot(
            sample.px(Landmarks.IRIS_B_CENTRE).x - sample.px(Landmarks.IRIS_A_CENTRE).x,
            sample.px(Landmarks.IRIS_B_CENTRE).y - sample.px(Landmarks.IRIS_A_CENTRE).y,
        )
        log(
            "Step 4  iris centres ${fmt(centresPx)} px apart; PD with MediaPipe width would be " +
                "${fmt(centresPx * DEFAULT_IRIS_MM / ((irisA + irisB) / 2))} mm",
        )
        log(
            "Step 4  yaw=${fmt(pose.yawDeg)} (max ${limits.maxYawDeg}), " +
                "pitch=${fmt(pose.pitchDeg)} (max ${limits.maxPitchDeg}), " +
                "roll=${fmt(pose.rollDeg)} (max ${limits.maxRollDeg})",
        )
        val distance = cameraDistanceMm(sample)
        log(
            "Step 4  focal=${focalPx?.let { fmt(it, 0) } ?: "not in EXIF"} px, camera distance=" +
                "${distance?.let { fmt(it / 10.0) + " cm" } ?: "unknown"}; near PD (as seen)=${fmt(nearPdMm(sample))} mm",
        )
        log(
            "Step 4  per-frame PD=${fmt(frame.pdMm)} mm${if (distance != null) " (far PD)" else " (no distance: near PD)"}, " +
                "face width=${fmt(frame.faceWidthMm)} mm",
        )

        // Step 5: gate + live PD, exactly as MeasureActivity.onResults runs it.
        val measurer = LiveMeasurer()
        val update = measurer.process(sample)
        log("Step 5  gate=${update.gate}, live PD=${update.pdMm?.let { "${fmt(it)} mm" } ?: "-"}")
    }

    /**
     * Checks the reused upright frames: the photo fed upright, then stored sideways with the
     * matching rotation, then upright again must give the same per-frame PD.
     */
    @Test
    fun rotatedAndRepeatedFramesGiveSamePd() {
        val jpegBytes = instrumentation.context.assets.open(FramePath).use { it.readBytes() }
        val decoded = BitmapFactory.decodeByteArray(
            jpegBytes, 0, jpegBytes.size,
            BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 },
        ) ?: error("could not decode $FramePath as an image")
        val upright = turn(decoded, exifRotationDegrees(jpegBytes))
        // Stored a quarter turn anticlockwise, so it needs 90° clockwise to stand upright,
        // like a camera sensor mounted sideways.
        val sideways = turn(upright, 270)

        val pds = listOf(upright to 0, sideways to 90, upright to 0).mapIndexed { i, (bitmap, rotation) ->
            val sample = feed(bitmap, rotation, frameTimeMs = 1_000L * (i + 1))
            measureFrame(sample).pdMm.also { log("Frame ${i + 1} rotation=$rotation: per-frame PD=${fmt(it, 2)} mm") }
        }
        // MediaPipe tracks from the previous frame, so allow a little difference.
        for (pd in pds.drop(1)) org.junit.Assert.assertEquals(pds[0], pd, PD_TOLERANCE_MM)
    }

    /** Sends one frame and waits for its sample. */
    private fun feed(bitmap: Bitmap, rotationDegrees: Int, frameTimeMs: Long): FrameSample {
        landmarkerThread.submit { helper.detectBitmap(bitmap, rotationDegrees, isFrontCamera, frameTimeMs) }.get()
        return when (val outcome = outcomes.poll(RESULT_TIMEOUT_S, TimeUnit.SECONDS)) {
            null -> fail("MediaPipe gave no result within $RESULT_TIMEOUT_S s").let { error("unreachable") }
            is FrameSample -> outcome
            else -> fail("frame failed: $outcome").let { error("unreachable") }
        }
    }

    private fun turn(bitmap: Bitmap, degrees: Int): Bitmap =
        if (degrees == 0) bitmap
        else Bitmap.createBitmap(
            bitmap, 0, 0, bitmap.width, bitmap.height,
            android.graphics.Matrix().apply { postRotate(degrees.toFloat()) }, false,
        )

    /**
     * Focal length in pixels of the upright [width] x [height] image, from the EXIF 35 mm
     * equivalent focal length (defined on the 43.27 mm diagonal of a 35 mm frame). Null if absent.
     */
    private fun exifFocalLengthPx(jpegBytes: ByteArray, width: Int, height: Int): Double? {
        val f35 = ExifInterface(jpegBytes.inputStream())
            .getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0)
        return if (f35 <= 0) null else f35 * kotlin.math.hypot(width.toDouble(), height.toDouble()) / 43.27
    }

    /** Clockwise degrees to turn the stored JPEG upright, from its EXIF orientation tag. */
    private fun exifRotationDegrees(jpegBytes: ByteArray): Int =
        when (
            ExifInterface(jpegBytes.inputStream())
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        ) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }

    private fun fmt(value: Double, decimals: Int = 1) = String.format(Locale.US, "%.${decimals}f", value)

    private fun log(message: String) {
        Log.i(TAG, message)
    }

    private companion object {
        const val TAG = "PdPipelineTest"
        const val RESULT_TIMEOUT_S = 10L
        const val PD_TOLERANCE_MM = 0.5
    }
}
