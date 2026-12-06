package oyoon.core.model

import oyoon.core.geometry.Point2

/**
 * One eyeglass frame from the catalogue (`GET /frames`), with its current front sprite if it has
 * one. Sizes are in millimetres. Field names follow `contracts/openapi.yaml`.
 */
data class CatalogueFrame(
    val id: String,
    val name: String,
    val lensWidthMm: Int,
    val lensHeightMm: Double,
    val bridgeMm: Int,
    val templeLengthMm: Int,
    /** Full front width: the sprite's full width is drawn this wide on the face. */
    val totalWidthMm: Double,
    val shape: String,
    val material: String,
    val colour: String,
    val priceRs: Int,
    val sprite: Sprite?,
    /** The frame's 3D model (.glb), or null: then the flat sprite is drawn. */
    val modelUrl: String? = null,
) {
    /** True when the frame has a 3D model (shown with a "3D" badge in the picker). */
    val has3dModel: Boolean get() = modelUrl != null

    /** The frame's own PD: lens width plus bridge (the "boxing" distance between lens centres). */
    val framePdMm: Double get() = (lensWidthMm + bridgeMm).toDouble()
}

/** A frame's picture: where to download it and its key points. */
data class Sprite(val url: String, val anchors: SpriteAnchors)

/**
 * Key points on a sprite as fractions (0 to 1) of its width and height, so they stay right
 * whatever size the picture is decoded at. "Left" is the left of the picture as stored.
 */
data class SpriteAnchors(
    val bridge: Point2,
    val lensLeft: Point2,
    val lensRight: Point2,
    val hingeLeft: Point2,
    val hingeRight: Point2,
) {
    init {
        for ((name, p) in listOf(
            "bridge" to bridge, "lensLeft" to lensLeft, "lensRight" to lensRight,
            "hingeLeft" to hingeLeft, "hingeRight" to hingeRight,
        )) {
            require(p.x in 0.0..1.0 && p.y in 0.0..1.0) { "anchor $name must be within 0..1, was $p" }
        }
        require(lensLeft.x < lensRight.x) { "lensLeft must be left of lensRight" }
    }
}

/**
 * Fit tolerance for one check (`GET /tolerance-bands`, `contracts/tolerance-bands.json`).
 * A value inside good is Good, inside ok is OK, else Poor.
 */
data class ToleranceBand(
    val check: String,
    val goodMinMm: Double,
    val goodMaxMm: Double,
    val okMinMm: Double,
    val okMaxMm: Double,
    val source: String,
) {
    /** Not filled in yet by QA: the app must not rate with it. */
    val isPlaceholder: Boolean get() = source.trimStart().startsWith("PLACEHOLDER", ignoreCase = true)
}
