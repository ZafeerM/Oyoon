package oyoon.core.capture

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class PdCaptureTest {

    private val cfg = CaptureConfig()

    /** Feeds one frame every [stepMs] from [fromMs] for [count] frames with PDs from [pd]. */
    private fun PdCapture.feed(fromMs: Long, count: Int, stepMs: Long = 200, pd: (Int) -> Double?): CaptureState {
        var s = state
        for (i in 0 until count) s = onFrame(fromMs + i * stepMs, pd(i))
        return s
    }

    @Test
    fun `idle ignores frames until started`() {
        val c = PdCapture(cfg)
        assertEquals(CaptureState.Idle, c.onFrame(0, 64.0))
    }

    @Test
    fun `steady frames lock after the hold time`() {
        val c = PdCapture(cfg)
        c.start(0)
        // 5 frames per second, PDs 63.8-64.2: 5 s hold is complete at the frame at 5000 ms.
        val s = c.feed(100, 30) { 64.0 + (it % 5 - 2) * 0.1 }
        val locked = assertIs<CaptureState.Locked>(s)
        assertEquals(64.0, locked.pdMm)
    }

    @Test
    fun `counts down while holding`() {
        val c = PdCapture(cfg)
        c.start(0)
        val s = c.feed(0, 11) { 64.0 } // 0..2000 ms of hold
        val holding = assertIs<CaptureState.Holding>(s)
        assertEquals(3, holding.secondsLeft)
        assertEquals(0.4, holding.progress, 1e-9)
    }

    @Test
    fun `a long gap restarts the hold`() {
        val c = PdCapture(cfg)
        c.start(0)
        c.feed(0, 10) { 64.0 } // holding up to 1800 ms
        // No accepted frame for 1.4 s: the user moved.
        val s = c.feed(2000, 7) { null }
        assertEquals(CaptureState.Aligning, s)
    }

    @Test
    fun `a short gap keeps holding`() {
        val c = PdCapture(cfg)
        c.start(0)
        c.feed(0, 10) { 64.0 }
        val s = c.feed(2000, 3) { null } // up to 2400 ms; last accepted at 1800
        assertIs<CaptureState.Holding>(s)
    }

    @Test
    fun `single outliers do not move the final PD`() {
        val c = PdCapture(cfg)
        c.start(0)
        val s = c.feed(0, 30) { if (it % 7 == 3) 58.0 else 64.1 }
        assertEquals(64.0, assertIs<CaptureState.Locked>(s).pdMm)
    }

    @Test
    fun `spread PDs never lock and fail after the longest hold`() {
        val c = PdCapture(cfg)
        c.start(0)
        // Alternating 61 and 65: IQR 4 mm, above the 1.5 mm limit.
        val s = c.feed(0, 100) { if (it % 2 == 0) 61.0 else 65.0 }
        assertEquals(CaptureState.Failed(FailReason.NOT_STEADY), s)
    }

    @Test
    fun `too few frames keep holding`() {
        val c = PdCapture(cfg)
        c.start(0)
        // One accepted frame per second: 6 frames in 5 s, fewer than 8.
        val s = c.feed(0, 6, stepMs = 1000) { 64.0 }
        val holding = assertIs<CaptureState.Holding>(s)
        assertEquals(0, holding.secondsLeft)
    }

    @Test
    fun `no face for a minute fails`() {
        val c = PdCapture(cfg)
        c.start(0)
        assertEquals(CaptureState.Failed(FailReason.NO_STEADY_FACE), c.onFrame(60_001, null))
    }

    @Test
    fun `final PD rounds to half millimetres`() {
        assertEquals(63.5, finalPd(List(10) { 63.6 })!!.pdMm)
        assertEquals(64.0, finalPd(List(10) { 63.8 })!!.pdMm)
    }

    @Test
    fun `final PD needs enough frames`() {
        assertNull(finalPd(List(7) { 64.0 }))
    }

    @Test
    fun `iqr of a simple list`() {
        assertEquals(2.0, iqr(listOf(1.0, 2.0, 3.0, 4.0, 5.0)), 1e-12)
    }
}
