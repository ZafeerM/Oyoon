package oyoon.feature.tryon.ui

import android.graphics.Bitmap
import oyoon.core.fit.FrameFit
import oyoon.core.model.CatalogueFrame
import oyoon.core.tryon.DrawnTriangles
import oyoon.core.tryon.SpriteQuad

/** Which screen is showing. */
enum class Step { PD_ENTRY, TRY_ON }

/** Loading state of the catalogue. */
sealed interface CatalogueStatus {
    data object Loading : CatalogueStatus
    /** [fromCache]: the server could not be reached; showing the phone's saved copy. */
    data class Loaded(val fromCache: Boolean) : CatalogueStatus
    data class Failed(val message: String) : CatalogueStatus
}

/** One frame in the picker, with its fit for this user. */
data class FrameItem(val frame: CatalogueFrame, val fit: FrameFit)

/** What to draw on the face this frame, in camera image pixels. */
sealed interface GlassesDraw {
    /** The flat sprite, warped onto these corners. */
    class Flat(val quad: SpriteQuad) : GlassesDraw
    /** The 3D model's triangles, far to near, and its texture (with the white strip) if any. */
    class Solid(val triangles: DrawnTriangles, val texture: Bitmap?) : GlassesDraw
}

data class TryOnUiState(
    val step: Step = Step.PD_ENTRY,
    val pdMm: Double? = null,
    val catalogue: CatalogueStatus = CatalogueStatus.Loading,
    /** Frames in picker order (best fit first when [sortByFit]). */
    val frames: List<FrameItem> = emptyList(),
    val sortByFit: Boolean = true,
    val selectedId: String? = null,
    /** Selected frame's picture; null while loading or if it has none. */
    val sprite: Bitmap? = null,
    /** True while the selected frame's picture or model is loading. */
    val spriteLoading: Boolean = false,
    /** What to draw on the face; null with no face, or with the head turned too far. */
    val glasses: GlassesDraw? = null,
    val imageWidth: Int = 1,
    val imageHeight: Int = 1,
    val faceVisible: Boolean = false,
    /** Median face width over recent frames, for the width rating; null until a face is seen. */
    val faceWidthMm: Double? = null,
    /** False while every band is a placeholder: the card says "not rated yet". */
    val ratingsSet: Boolean = false,
    val message: String? = null,
    /** Debug builds only. */
    val serverUrl: String = "",
) {
    val selected: FrameItem? get() = frames.firstOrNull { it.frame.id == selectedId }
}
