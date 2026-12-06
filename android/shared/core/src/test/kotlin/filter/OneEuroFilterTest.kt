package oyoon.core.filter

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class OneEuroFilterTest {

    @Test
    fun `first value passes through`() {
        assertEquals(5.0, OneEuroFilter().filter(5.0, 0.0))
    }

    @Test
    fun `constant input stays constant`() {
        val f = OneEuroFilter()
        repeat(50) { assertEquals(3.0, f.filter(3.0, it / 30.0), 1e-12) }
    }

    @Test
    fun `noise is smoothed`() {
        val f = OneEuroFilter(minCutoffHz = 1.0)
        val out = (0 until 120).map { f.filter(if (it % 2 == 0) 1.0 else -1.0, it / 30.0) }
        assertTrue(out.takeLast(30).all { abs(it) < 0.3 }, "last values $out")
    }

    @Test
    fun `beta follows a jump sooner`() {
        fun settleTime(beta: Double): Int {
            val f = OneEuroFilter(minCutoffHz = 0.5, beta = beta)
            f.filter(0.0, 0.0)
            for (i in 1..300) if (f.filter(100.0, i / 30.0) > 95.0) return i
            return Int.MAX_VALUE
        }
        assertTrue(settleTime(0.5) < settleTime(0.0))
    }

    @Test
    fun `same time twice keeps the last value`() {
        val f = OneEuroFilter()
        f.filter(1.0, 1.0)
        assertEquals(1.0, f.filter(9.0, 1.0))
    }

    @Test
    fun `reset starts again`() {
        val f = OneEuroFilter()
        f.filter(1.0, 0.0)
        f.filter(1.0, 0.1)
        f.reset()
        assertEquals(42.0, f.filter(42.0, 0.2))
    }

    @Test
    fun `bad settings are refused`() {
        assertFailsWith<IllegalArgumentException> { OneEuroFilter(minCutoffHz = 0.0) }
        assertFailsWith<IllegalArgumentException> { OneEuroFilter(beta = -1.0) }
    }
}
