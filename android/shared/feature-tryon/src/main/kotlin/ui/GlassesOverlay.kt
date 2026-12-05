package oyoon.feature.tryon.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntSize
import oyoon.core.tryon.Placement
import oyoon.tracking.ui.PreviewMapping

/**
 * Draws [sprite] on the face over a FIT_CENTER camera preview. [placement] is in camera image
 * pixels (from `:shared:core`'s `placeSprite`); this only maps it to the screen and draws.
 */
@Composable
fun GlassesOverlay(sprite: Bitmap?, placement: Placement?, imageWidth: Int, imageHeight: Int, modifier: Modifier = Modifier) {
    val image = remember(sprite) { sprite?.asImageBitmap() }
    Canvas(modifier) {
        if (image == null || placement == null || imageWidth <= 1 || imageHeight <= 1) return@Canvas
        val mapping = PreviewMapping(size.width, size.height, imageWidth, imageHeight)
        val viewPerImagePx = PreviewMapping.scale(size.width, size.height, imageWidth, imageHeight)
        val at = mapping.map(
            (placement.eyeMidImage.x / imageWidth).toFloat(),
            (placement.eyeMidImage.y / imageHeight).toFloat(),
        )
        val s = (placement.scale * viewPerImagePx).toFloat()
        withTransform({
            translate(at.x, at.y)
            rotate(placement.rotationDeg.toFloat(), pivot = Offset.Zero)
            scale(s, s, pivot = Offset.Zero)
            translate(-placement.anchorSprite.x.toFloat(), -placement.anchorSprite.y.toFloat())
        }) {
            drawImage(image, dstSize = IntSize(image.width, image.height), filterQuality = FilterQuality.High)
        }
    }
}
