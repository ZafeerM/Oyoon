package oyoon.core.fit

import oyoon.core.model.CatalogueFrame
import oyoon.core.model.ToleranceBand
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class FitTest {

    // Test-only numbers, not real optical tolerances (those come from QA in tolerance-bands.json).
    private val bands = listOf(
        ToleranceBand("pd", goodMinMm = 0.0, goodMaxMm = 4.0, okMinMm = -2.0, okMaxMm = 6.0, source = "test"),
        ToleranceBand("width", goodMinMm = -5.0, goodMaxMm = 10.0, okMinMm = -10.0, okMaxMm = 15.0, source = "test"),
    )

    private fun frame(id: String = "f", lens: Int = 52, bridge: Int = 18, total: Double = 135.0) = CatalogueFrame(
        id = id, name = id, lensWidthMm = lens, lensHeightMm = 40.0, bridgeMm = bridge, templeLengthMm = 140,
        totalWidthMm = total, shape = "rectangle", material = "acetate", colour = "black", priceRs = 0, sprite = null,
    )

    @Test
    fun `frame PD is lens plus bridge`() {
        assertEquals(70.0, frame(lens = 52, bridge = 18).framePdMm)
    }

    @Test
    fun `pd inside good range is good`() {
        val fit = fitFrame(frame(), userPdMm = 66.0, faceWidthMm = null, bands = bands)
        assertEquals(CheckResult(FitCheck.PD, 4.0, Rating.GOOD, null, bands[0]), fit.pd)
    }

    @Test
    fun `the shipped bands rate a typical frame`() {
        // contracts/tolerance-bands.json values: a 52-18 frame (PD 70) on a 64 mm PD is +6 mm, still good.
        val shipped = listOf(
            ToleranceBand("pd", 0.0, 6.0, -2.0, 10.0, "Team starting values"),
            ToleranceBand("width", -6.0, 4.0, -12.0, 8.0, "Team starting values"),
        )
        val fit = fitFrame(frame(total = 135.0), userPdMm = 64.0, faceWidthMm = 140.0, bands = shipped)
        assertEquals(Rating.GOOD, fit.pd.rating)
        assertEquals(Rating.GOOD, fit.width.rating) // 5 mm narrower than the face
        assertEquals(Rating.GOOD, fit.overall)
        assertEquals(shipped[0], fit.pd.band)
    }

    @Test
    fun `pd just outside good is ok and says which way`() {
        val fit = fitFrame(frame(), userPdMm = 72.0, faceWidthMm = null, bands = bands)
        assertEquals(Rating.OK, fit.pd.rating)
        assertEquals(Miss.TOO_SMALL, fit.pd.miss)
    }

    @Test
    fun `pd far outside is poor`() {
        val fit = fitFrame(frame(), userPdMm = 60.0, faceWidthMm = null, bands = bands)
        assertEquals(Rating.POOR, fit.pd.rating)
        assertEquals(Miss.TOO_LARGE, fit.pd.miss)
    }

    @Test
    fun `width waits for a face`() {
        val fit = fitFrame(frame(), userPdMm = 66.0, faceWidthMm = null, bands = bands)
        assertEquals(CheckResult(FitCheck.WIDTH, null, null, null), fit.width)
        assertEquals(Rating.GOOD, fit.overall)
    }

    @Test
    fun `overall is the worst rated check`() {
        // PD good (4 mm), width poor: 135 - 115 = 20 mm wider than the face.
        val fit = fitFrame(frame(total = 135.0), userPdMm = 66.0, faceWidthMm = 115.0, bands = bands)
        assertEquals(Rating.GOOD, fit.pd.rating)
        assertEquals(Rating.POOR, fit.width.rating)
        assertEquals(Miss.TOO_LARGE, fit.width.miss)
        assertEquals(Rating.POOR, fit.overall)
    }

    @Test
    fun `placeholder bands are not rated`() {
        val placeholders = bands.map { it.copy(source = "PLACEHOLDER - QA to replace") }
        val fit = fitFrame(frame(), userPdMm = 66.0, faceWidthMm = 130.0, bands = placeholders)
        assertEquals(4.0, fit.pd.valueMm)
        assertNull(fit.pd.rating)
        assertNull(fit.width.rating)
        assertNull(fit.overall)
    }

    @Test
    fun `missing bands are not rated`() {
        assertNull(fitFrame(frame(), 66.0, 130.0, emptyList()).overall)
    }

    @Test
    fun `ranking puts best fit first, unrated last`() {
        val good = fitFrame(frame("good"), 68.0, null, bands) // pd +2: good, centre of range
        val goodEdge = fitFrame(frame("edge"), 66.0, null, bands) // pd +4: good, at the edge
        val poor = fitFrame(frame("poor"), 60.0, null, bands)
        val unrated = FrameFit("none", CheckResult(FitCheck.PD, null, null, null), CheckResult(FitCheck.WIDTH, null, null, null), null)
        val ranked = rankFrames(listOf(unrated, poor, goodEdge, good), bands).map { it.frameId }
        assertEquals(listOf("good", "edge", "poor", "none"), ranked)
    }

    @Test
    fun `pd must be positive`() {
        assertFailsWith<IllegalArgumentException> { fitFrame(frame(), 0.0, null, bands) }
    }
}
