/*
 * Copyright 2023 The TensorFlow Authors. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *             http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Modified by Oyoon (2026): adapted from google-ai-edge/mediapipe-samples
 * examples/face_landmarker/android. Kept only LIVE_STREAM mode, fixed to one
 * face, enabled facial transformation matrixes, disabled blendshapes, added
 * GPU-to-CPU fallback and a per-phone GPU/CPU timing choice, draw each frame
 * upright into a small pool of reused bitmaps instead of a new bitmap per
 * frame, time each stage, and split out detectBitmap so tests can feed a
 * still image as a frame.
 */
package oyoon.tracking.landmarker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.util.Log
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapExtractor
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult

/**
 * Wraps a MediaPipe [FaceLandmarker] running in [RunningMode.LIVE_STREAM].
 *
 * Create, use and close it on one background thread (the landmarker thread): the GPU
 * delegate must be used on the thread that created it.
 */
class FaceLandmarkerHelper(
    private val context: Context,
    private val listener: LandmarkerListener,
    delegateMode: DelegateMode = DelegateMode.AUTO,
) {

    private var faceLandmarker: FaceLandmarker? = null

    /** Raw camera frame, reused while its size stays the same. Landmarker thread only. */
    private var cameraBuffer: Bitmap? = null

    private val chooser = DelegateChooser(context)

    /** Delegate actually in use, or null when closed. */
    @Volatile var delegate: Delegate? = null
        private set

    /** How the delegate is picked. Change it with [changeDelegateMode]. */
    @Volatile var delegateMode: DelegateMode = delegateMode
        private set

    /** Debug text about the delegate choice, e.g. "GPU 85 ms · CPU 61 ms" or "timing GPU…". */
    val delegateReport: String
        get() = when {
            chooser.timing -> "timing ${delegate ?: "?"}… ${chooser.report()}"
            else -> chooser.report()
        }

    val isClosed: Boolean
        get() = faceLandmarker == null

    // Upright frames sent to MediaPipe and not yet answered, by timestamp, plus free ones.
    // Touched on the landmarker thread (send) and the result thread (release): guarded by [lock].
    private val lock = Any()
    private val inFlight = sortedMapOf<Long, SentFrame>()
    private val freeFrames = ArrayDeque<UprightFrame>()
    private val drawPaint = Paint() // no filtering: 90° turns and mirroring move whole pixels
    private val bounds = RectF()

    /** Starts the landmarker on the delegate [delegateMode] asks for. */
    fun setup() {
        if (faceLandmarker != null) return
        val order = when (delegateMode) {
            DelegateMode.CPU -> listOf(Delegate.CPU)
            DelegateMode.GPU -> listOf(Delegate.GPU, Delegate.CPU)
            DelegateMode.AUTO -> {
                val saved = chooser.saved()
                if (saved != null) {
                    listOf(saved) + (listOf(Delegate.GPU, Delegate.CPU) - saved)
                } else {
                    chooser.startTiming()
                    listOf(Delegate.GPU, Delegate.CPU)
                }
            }
        }
        if (!start(order)) listener.onError("no usable delegate (tried $order)")
    }

    /** Closes and restarts with [mode]. AUTO forgets the saved choice and times both again. */
    fun changeDelegateMode(mode: DelegateMode) {
        close()
        delegateMode = mode
        if (mode == DelegateMode.AUTO) chooser.clearSaved()
        setup()
    }

    private fun start(order: List<Delegate>): Boolean {
        for (candidate in order) {
            try {
                faceLandmarker = FaceLandmarker.createFromOptions(context, buildOptions(candidate))
                delegate = candidate
                Log.i(TAG, "Face landmarker started on $candidate")
                return true
            } catch (e: RuntimeException) {
                Log.w(TAG, "Face landmarker failed on $candidate", e)
            }
        }
        return false
    }

    fun close() {
        faceLandmarker?.close()
        faceLandmarker = null
        delegate = null
        // A closed landmarker sends no more results: its frames are free again.
        synchronized(lock) {
            inFlight.values.forEach { freeFrames.addLast(it.frame) }
            inFlight.clear()
        }
    }

    private fun buildOptions(delegate: Delegate): FaceLandmarker.FaceLandmarkerOptions {
        val baseOptions = BaseOptions.builder()
            .setDelegate(delegate)
            .setModelAssetPath(MODEL_ASSET)
            .build()
        return FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumFaces(1)
            .setOutputFacialTransformationMatrixes(true)
            .setOutputFaceBlendshapes(false)
            .setMinFaceDetectionConfidence(DEFAULT_CONFIDENCE)
            .setMinFacePresenceConfidence(DEFAULT_CONFIDENCE)
            .setMinTrackingConfidence(DEFAULT_CONFIDENCE)
            .setResultListener(this::returnLivestreamResult)
            .setErrorListener(this::returnLivestreamError)
            .build()
    }

    /**
     * Converts a CameraX RGBA_8888 frame to an upright image and sends it to the landmarker.
     * Front-camera frames are mirrored so landmarks line up with the mirrored preview.
     * Always closes [imageProxy].
     */
    fun detectLiveStream(imageProxy: ImageProxy, isFrontCamera: Boolean) {
        advanceDelegateTiming()
        if (faceLandmarker == null) {
            imageProxy.close()
            return
        }
        val frameTime = SystemClock.uptimeMillis()

        val rotationDegrees = imageProxy.imageInfo.rotationDegrees
        val buffer = imageProxy.use { frame ->
            val plane = frame.planes[0]
            if (plane.rowStride == frame.width * plane.pixelStride) {
                // Tightly packed rows: copy straight into a reused bitmap.
                (cameraBuffer
                    ?.takeIf { it.width == frame.width && it.height == frame.height }
                    ?: Bitmap.createBitmap(frame.width, frame.height, Bitmap.Config.ARGB_8888)
                        .also { cameraBuffer = it })
                    .apply { copyPixelsFromBuffer(plane.buffer) }
            } else {
                // Some devices pad each row; let CameraX handle the stride.
                frame.toBitmap()
            }
        }

        detectBitmap(buffer, rotationDegrees, isFrontCamera, frameTime)
    }

    /**
     * Draws [bitmap] (ARGB_8888) upright, turned [rotationDegrees] clockwise (a multiple of 90)
     * and mirrored when [isFrontCamera], into a reused frame, and sends it to the landmarker.
     * Used by [detectLiveStream] for camera frames, and directly by tests that feed a still
     * image as a frame. [frameTimeMs] must grow from one call to the next; it is also when the
     * frame's timing starts. Skips the frame if every reused frame is still with MediaPipe.
     */
    fun detectBitmap(
        bitmap: Bitmap,
        rotationDegrees: Int,
        isFrontCamera: Boolean,
        frameTimeMs: Long = SystemClock.uptimeMillis(),
    ) {
        val landmarker = faceLandmarker ?: return
        val quarterTurn = rotationDegrees % 180 != 0
        val width = if (quarterTurn) bitmap.height else bitmap.width
        val height = if (quarterTurn) bitmap.width else bitmap.height
        val frame = takeFreeFrame(width, height) ?: return

        val matrix = Matrix().apply {
            postRotate(rotationDegrees.toFloat())
            bounds.set(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
            mapRect(bounds)
            postTranslate(-bounds.left, -bounds.top)
            if (isFrontCamera) postScale(-1f, 1f, width / 2f, 0f)
        }
        frame.canvas.drawBitmap(bitmap, matrix, drawPaint)
        val sentAt = SystemClock.uptimeMillis()

        synchronized(lock) { inFlight[frameTimeMs] = SentFrame(frame, sentAt, convertMs = sentAt - frameTimeMs) }
        try {
            landmarker.detectAsync(BitmapImageBuilder(frame.bitmap).build(), frameTimeMs)
        } catch (e: RuntimeException) {
            synchronized(lock) { inFlight.remove(frameTimeMs)?.let { freeFrames.addLast(it.frame) } }
            throw e
        }
    }

    /**
     * A free upright frame of this size, or null when all [MAX_FRAMES] of this size are still
     * with MediaPipe. Free frames of another size (after a resolution change) are dropped.
     */
    private fun takeFreeFrame(width: Int, height: Int): UprightFrame? = synchronized(lock) {
        fun UprightFrame.fits() = bitmap.width == width && bitmap.height == height
        freeFrames.removeAll { !it.fits() }
        freeFrames.removeFirstOrNull()?.let { return it }
        if (inFlight.values.count { it.frame.fits() } >= MAX_FRAMES) return null
        UprightFrame(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888))
    }

    /** Frees every sent frame up to [timestampMs]: MediaPipe answers in order and skips dropped ones. */
    private fun release(timestampMs: Long) = synchronized(lock) {
        val done = inFlight.headMap(timestampMs + 1)
        done.values.forEach { freeFrames.addLast(it.frame) }
        done.clear()
    }

    /**
     * During a timing run, moves from GPU to CPU once GPU has enough frames, then picks and
     * saves the faster one. Runs on the landmarker thread, before each frame.
     */
    private fun advanceDelegateTiming() {
        if (!chooser.timing) return
        val current = delegate ?: return
        if (!chooser.done(current)) return
        chooser.finish(current)
        val other = if (current == Delegate.GPU) Delegate.CPU else Delegate.GPU
        val next = if (other in chooser.medians) null else other
        close()
        if (next != null && start(listOf(next))) return
        val best = chooser.choose(fallback = current)
        Log.i(TAG, "Delegate timing: ${chooser.report()}, using $best")
        if (!start(listOf(best)) && !start(listOf(current))) listener.onError("no usable delegate after timing")
    }

    private fun returnLivestreamResult(result: FaceLandmarkerResult, input: MPImage) {
        val now = SystemClock.uptimeMillis()
        val timestamp = result.timestampMs()
        val sent = synchronized(lock) { inFlight[timestamp] }
        val mediapipeMs = sent?.let { now - it.sentAtMs } ?: 0L
        if (sent != null) delegate?.let { chooser.add(it, mediapipeMs) }
        try {
            if (result.faceLandmarks().isEmpty()) {
                listener.onEmpty(input.width, input.height)
                return
            }
            listener.onResults(
                ResultBundle(
                    result = result,
                    inferenceTimeMs = now - timestamp,
                    convertMs = sent?.convertMs ?: 0L,
                    mediapipeMs = mediapipeMs,
                    inputImageWidth = input.width,
                    inputImageHeight = input.height,
                    inputImage = BitmapExtractor.extract(input),
                )
            )
        } finally {
            release(timestamp)
        }
    }

    private fun returnLivestreamError(error: RuntimeException) {
        listener.onError(error.message ?: "unknown error")
    }

    /** A reused upright frame and a canvas that draws into it. */
    private class UprightFrame(val bitmap: Bitmap) {
        val canvas = Canvas(bitmap)
    }

    private class SentFrame(val frame: UprightFrame, val sentAtMs: Long, val convertMs: Long)

    data class ResultBundle(
        val result: FaceLandmarkerResult,
        /** Camera frame to result, in ms (convert + MediaPipe, including any queueing). */
        val inferenceTimeMs: Long,
        /** Camera frame to upright bitmap, in ms. */
        val convertMs: Long = 0L,
        /** Sent to MediaPipe to result, in ms. */
        val mediapipeMs: Long = 0L,
        val inputImageWidth: Int,
        val inputImageHeight: Int,
        /**
         * The upright, mirrored frame MediaPipe processed. It is a reused bitmap: read it only
         * inside [LandmarkerListener.onResults]; later frames overwrite it.
         */
        val inputImage: Bitmap,
    )

    interface LandmarkerListener {
        fun onResults(resultBundle: ResultBundle)
        /** No face in the frame; the frame size still sizes the UI's face guide. */
        fun onEmpty(inputImageWidth: Int, inputImageHeight: Int)
        fun onError(error: String)
    }

    companion object {
        private const val TAG = "FaceLandmarkerHelper"
        private const val MODEL_ASSET = "face_landmarker.task"
        private const val DEFAULT_CONFIDENCE = 0.5f

        /** Upright frames that can be with MediaPipe at once; later camera frames wait (are skipped). */
        private const val MAX_FRAMES = 3
    }
}
