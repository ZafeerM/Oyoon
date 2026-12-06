package oyoon.core.tryon

import oyoon.core.geometry.Point2
import oyoon.core.geometry.Vec3
import oyoon.core.model.SpriteAnchors

/**
 * Where to draw a flat glasses picture: its four corners in image pixels (top-left, top-right,
 * bottom-right, bottom-left of the picture) and how opaque to draw it. Drawing the picture onto
 * these corners (a perspective warp) makes it turn and nod with the head.
 */
data class SpriteQuad(val corners: List<Point2>, val opacity: Double)

/**
 * Real-size placement of a front picture on the head: the picture is a flat plate in front of the
 * eyes ([HeadFrame.GLASSES_ORIGIN]), its full width is [totalWidthMm], and the midpoint of its
 * two lens centres sits on the glasses origin (a little below the pupils).
 *
 * [spriteWidthPx] and [spriteHeightPx] are the decoded picture's size; anchors are fractions of it.
 */
fun placeSprite(
    head: HeadFrame,
    anchors: SpriteAnchors,
    totalWidthMm: Double,
    spriteWidthPx: Int,
    spriteHeightPx: Int,
): SpriteQuad {
    require(totalWidthMm > 0) { "totalWidthMm must be positive, was $totalWidthMm" }
    require(spriteWidthPx > 0 && spriteHeightPx > 0) { "sprite size must be positive" }

    val spritePxPerMm = spriteWidthPx / totalWidthMm
    val lensMidX = (anchors.lensLeft.x + anchors.lensRight.x) / 2 * spriteWidthPx
    val lensMidY = (anchors.lensLeft.y + anchors.lensRight.y) / 2 * spriteHeightPx
    fun corner(sx: Double, sy: Double): Point2 {
        val local = Vec3((sx - lensMidX) / spritePxPerMm, -(sy - lensMidY) / spritePxPerMm, 0.0)
        val p = head.project(HeadFrame.GLASSES_ORIGIN + local)
        return Point2(p.x, p.y)
    }
    val w = spriteWidthPx.toDouble()
    val h = spriteHeightPx.toDouble()
    return SpriteQuad(listOf(corner(0.0, 0.0), corner(w, 0.0), corner(w, h), corner(0.0, h)), head.opacity)
}
