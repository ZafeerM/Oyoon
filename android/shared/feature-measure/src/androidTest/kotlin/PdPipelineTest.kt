package oyoon.feature.measure

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.mediapipe.tasks.core.Delegate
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
import oyoon.core.measure.irisDiameterPxA
import oyoon.core.measure.irisDiameterPxB
import oyoon.core.measure.irisWidth
import oyoon.core.measure.limbusDiameterPxA
import oyoon.core.measure.limbusDiameterPxB
import oyoon.core.measure.measureFrame
import oyoon.core.measure.mmPerPx
import oyoon.core.model.Landmarks
import oyoon.feature.measure.live.LiveMeasurer
import oyoon.tracking.landmarker.FaceLandmarkerHelper
import oyoon.tracking.landmarker.FrameSampler
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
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

    private val listener = object : FaceLandmarkerHelper.LandmarkerListener {
        override fun onResults(resultBundle: FaceLandmarkerHelper.ResultBundle) {
            bundle = resultBundle
            resultReady.countDown()
        }

        override fun onEmpty() {
            noFace = true
            resultReady.countDown()
        }

        override fun onError(error: String) {
            landmarkerError = error
            resultReady.countDown()
        }
    }

    @Before
    fun setUp() {
        landmarkerThread = Executors.newSingleThreadExecutor()
        // The emulator's GL translator starts MediaPipe's GPU delegate but then fails at the
        // first inference (GL_INVALID_ENUM), so use CPU there. A real phone tries GPU first,
        // like the app.
        val delegates = if (isEmulator()) listOf(Delegate.CPU) else listOf(Delegate.GPU, Delegate.CPU)
        helper = FaceLandmarkerHelper(instrumentation.targetContext, listener, delegates)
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
                "inference ${result.inferenceTimeMs} ms",
        )

        // Step 3: MediaPipe result -> FrameSample (normalized -> pixels, matrix, brightness).
        val sample = FrameSampler.from(result)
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
        log("Step 4  per-frame PD=${fmt(frame.pdMm)} mm, face width=${fmt(frame.faceWidthMm)} mm")

        // Step 5: gate + live PD, exactly as MeasureActivity.onResults runs it.
        val measurer = LiveMeasurer()
        val update = measurer.process(sample)
        log("Step 5  gate=${update.gate}, live PD=${update.pdMm?.let { "${fmt(it)} mm" } ?: "-"}")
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
    }
}
