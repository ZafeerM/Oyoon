package oyoon.core.model

import oyoon.core.geometry.Point2
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CatalogueTest {

    private fun anchors(bridge: Point2 = Point2(0.5, 0.3), lensLeft: Point2 = Point2(0.24, 0.52)) = SpriteAnchors(
        bridge = bridge, lensLeft = lensLeft, lensRight = Point2(0.76, 0.52),
        hingeLeft = Point2(0.0, 0.27), hingeRight = Point2(1.0, 0.27),
    )

    @Test
    fun `anchors must be fractions`() {
        anchors()
        assertFailsWith<IllegalArgumentException> { anchors(bridge = Point2(1.2, 0.3)) }
        assertFailsWith<IllegalArgumentException> { anchors(bridge = Point2(0.5, -0.1)) }
    }

    @Test
    fun `left lens must be left of right lens`() {
        assertFailsWith<IllegalArgumentException> { anchors(lensLeft = Point2(0.9, 0.52)) }
    }

    @Test
    fun `placeholder bands are recognised`() {
        assertTrue(ToleranceBand("pd", 0.0, 0.0, 0.0, 0.0, "PLACEHOLDER - QA to replace").isPlaceholder)
        assertTrue(ToleranceBand("pd", 0.0, 0.0, 0.0, 0.0, "  placeholder").isPlaceholder)
        assertFalse(ToleranceBand("pd", 0.0, 4.0, -2.0, 6.0, "ABDO guidance").isPlaceholder)
    }
}
