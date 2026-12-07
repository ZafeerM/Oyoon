package oyoon.feature.tryon.ui

import android.graphics.Bitmap
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import oyoon.core.fit.CheckResult
import oyoon.core.fit.FitCheck
import oyoon.core.fit.Miss
import oyoon.core.fit.Rating
import oyoon.core.model.ToleranceBand
import oyoon.feature.tryon.R
import kotlin.math.abs

private val Scrim = Color(0xCC101418)
private val SoftWhite = Color(0xCCFFFFFF)
private val Accent = Color(0xFF00B4D8)

internal fun ratingColour(rating: Rating?): Color = when (rating) {
    Rating.GOOD -> Color(0xFF1B9E4B)
    Rating.OK -> Color(0xFFE0A100)
    Rating.POOR -> Color(0xFFD64545)
    null -> Color(0xFF6B7780)
}

@Composable
private fun ratingLabel(rating: Rating?): String = stringResource(
    when (rating) {
        Rating.GOOD -> R.string.rating_good
        Rating.OK -> R.string.rating_ok
        Rating.POOR -> R.string.rating_poor
        null -> R.string.rating_not_rated
    }
)

/**
 * Try-on screen: live camera with the picked glasses on the face, the frame picker along the
 * bottom and the picked frame's fit card above it.
 */
@Composable
fun TryOnScreen(
    state: TryOnUiState,
    previewView: PreviewView,
    loadThumbnail: (url: String) -> Bitmap?,
    onSelect: (frameId: String) -> Unit,
    onToggleSort: () -> Unit,
    onChangePd: () -> Unit,
    onRetry: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        GlassesOverlay(state.sprite, state.glasses, state.imageWidth, state.imageHeight, Modifier.fillMaxSize())

        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
            TopBar(state, onChangePd, onToggleSort)
            Spacer(Modifier.height(8.dp))
            StatusLine(state, onRetry)
            Spacer(Modifier.weight(1f))
            state.selected?.let {
                FitCard(it, state.ratingsSet, state.pdMm, state.faceWidthMm, Modifier.align(Alignment.CenterHorizontally))
            }
            Spacer(Modifier.height(10.dp))
            FramePicker(state, loadThumbnail, onSelect)
        }
    }
}

@Composable
private fun Pill(text: String, modifier: Modifier = Modifier, colour: Color = Scrim, onClick: (() -> Unit)? = null) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(colour)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) { Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium) }
}

@Composable
private fun TopBar(state: TryOnUiState, onChangePd: () -> Unit, onToggleSort: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        state.pdMm?.let { Pill(stringResource(R.string.tryon_pd_chip, it)) }
        Pill(stringResource(R.string.tryon_change_pd), onClick = onChangePd)
        Spacer(Modifier.weight(1f))
        Pill(
            stringResource(if (state.sortByFit) R.string.tryon_sort_fit else R.string.tryon_sort_catalogue),
            onClick = onToggleSort,
        )
    }
}

@Composable
private fun StatusLine(state: TryOnUiState, onRetry: () -> Unit) {
    val text = when (val c = state.catalogue) {
        CatalogueStatus.Loading -> stringResource(R.string.tryon_loading)
        is CatalogueStatus.Failed -> stringResource(R.string.tryon_failed, c.message)
        is CatalogueStatus.Loaded -> when {
            state.frames.isEmpty() -> stringResource(R.string.tryon_no_frames)
            c.fromCache -> stringResource(R.string.tryon_offline)
            state.message != null -> state.message
            !state.faceVisible -> stringResource(R.string.tryon_no_face)
            state.selected?.frame?.let { it.sprite == null && !it.has3dModel } == true -> stringResource(R.string.tryon_no_sprite)
            else -> null
        }
    } ?: return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Pill(text)
        if (state.catalogue is CatalogueStatus.Failed || (state.catalogue as? CatalogueStatus.Loaded)?.fromCache == true) {
            Spacer(Modifier.width(8.dp))
            Pill(stringResource(R.string.tryon_retry), colour = Accent, onClick = onRetry)
        }
    }
}

@Composable
private fun FitCard(item: FrameItem, ratingsSet: Boolean, pdMm: Double?, faceWidthMm: Double?, modifier: Modifier = Modifier) {
    val frame = item.frame
    // Collapsed: only the name, price and overall rating show; tap the top row to open or close.
    var expanded by rememberSaveable { mutableStateOf(true) }
    Column(
        modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Scrim)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.clickable { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(frame.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    stringResource(R.string.tryon_sizes, frame.lensWidthMm, frame.bridgeMm, frame.templeLengthMm, frame.shape, frame.material),
                    color = SoftWhite, fontSize = 12.sp,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(stringResource(R.string.tryon_price, frame.priceRs), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                RatingBadge(item.fit.overall)
            }
            Text(
                if (expanded) "▾" else "▴",
                color = Color.White, fontSize = 20.sp, modifier = Modifier.padding(start = 12.dp),
            )
        }
        if (!expanded) {
            Text(stringResource(R.string.fit_show_details), color = SoftWhite, fontSize = 11.sp)
            return@Column
        }
        Divider()
        CheckBlock(item.fit.pd, numbers = pdMm?.let { stringResource(R.string.pd_numbers, frame.framePdMm.toInt(), frame.lensWidthMm, frame.bridgeMm, it) })
        Divider()
        CheckBlock(
            item.fit.width,
            numbers = faceWidthMm?.let { stringResource(R.string.width_numbers, frame.totalWidthMm, it) }
                ?: stringResource(R.string.width_waiting),
        )
        Text(
            stringResource(if (ratingsSet) R.string.fit_overall_note else R.string.rating_bands_missing),
            color = SoftWhite, fontSize = 11.sp,
        )
        Text(stringResource(R.string.fit_hide_details), color = SoftWhite, fontSize = 11.sp)
    }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x22FFFFFF)))
}

@Composable
private fun RatingBadge(rating: Rating?) {
    Box(
        Modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(ratingColour(rating)).padding(horizontal = 10.dp, vertical = 3.dp)
    ) { Text(ratingLabel(rating), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
}

/**
 * One check: name, value and rating on the first line; the numbers behind it; what that means
 * for the wearer and why it got its rating; and a bar showing where the value sits in the bands.
 */
@Composable
private fun CheckBlock(check: CheckResult, numbers: String?) {
    val isPd = check.check == FitCheck.PD
    val v = check.valueMm
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(ratingColour(check.rating)))
            Text(stringResource(if (isPd) R.string.check_pd else R.string.check_width), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text(v?.let { stringResource(R.string.check_value, it) } ?: stringResource(R.string.check_waiting_face), color = Color.White, fontSize = 14.sp)
            if (check.rating != null) {
                Box(Modifier.clip(RoundedCornerShape(50)).background(ratingColour(check.rating)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                    Text(ratingLabel(check.rating), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        numbers?.let { Text(it, color = SoftWhite, fontSize = 12.sp) }
        if (v != null) {
            val effect = if (isPd) when {
                abs(v) < 0.25 -> stringResource(R.string.pd_effect_match)
                v > 0 -> stringResource(R.string.pd_effect_inward, v / 2)
                else -> stringResource(R.string.pd_effect_outward, -v / 2)
            } else when {
                abs(v) < 0.5 -> stringResource(R.string.width_effect_same)
                v > 0 -> stringResource(R.string.width_effect_wider, v)
                else -> stringResource(R.string.width_effect_narrower, -v)
            }
            val why = whyText(isPd, check.rating, check.miss)
            Text(if (why != null) "$effect $why" else effect, color = Color.White, fontSize = 12.sp)
        }
        check.band?.let { band ->
            if (v != null) RangeBar(v, band)
            Text(stringResource(R.string.check_range, band.goodMinMm, band.goodMaxMm, band.okMinMm, band.okMaxMm), color = SoftWhite, fontSize = 10.sp)
        }
    }
}

@Composable
private fun whyText(isPd: Boolean, rating: Rating?, miss: Miss?): String? {
    val large = miss == Miss.TOO_LARGE
    val id = when (rating) {
        null -> return null
        Rating.GOOD -> if (isPd) R.string.pd_why_good else R.string.width_why_good
        Rating.OK -> if (isPd) {
            if (large) R.string.pd_why_ok_large else R.string.pd_why_ok_small
        } else {
            if (large) R.string.width_why_ok_large else R.string.width_why_ok_small
        }
        Rating.POOR -> if (isPd) {
            if (large) R.string.pd_why_poor_large else R.string.pd_why_poor_small
        } else {
            if (large) R.string.width_why_poor_large else R.string.width_why_poor_small
        }
    }
    return stringResource(id)
}

/** A thin bar: red outside OK, amber for OK, green for Good, and a white tick at [valueMm]. */
@Composable
private fun RangeBar(valueMm: Double, band: ToleranceBand) {
    val margin = ((band.okMaxMm - band.okMinMm) * 0.25).coerceAtLeast(2.0)
    val lo = minOf(band.okMinMm - margin, valueMm - 1)
    val hi = maxOf(band.okMaxMm + margin, valueMm + 1)
    Canvas(Modifier.fillMaxWidth().height(12.dp).padding(vertical = 2.dp)) {
        fun x(mm: Double) = ((mm - lo) / (hi - lo)).toFloat() * size.width
        val h = size.height
        val r = CornerRadius(h / 2, h / 2)
        drawRoundRect(ratingColour(Rating.POOR).copy(alpha = 0.55f), cornerRadius = r)
        drawRect(ratingColour(Rating.OK).copy(alpha = 0.8f), topLeft = Offset(x(band.okMinMm), 0f), size = Size(x(band.okMaxMm) - x(band.okMinMm), h))
        drawRect(ratingColour(Rating.GOOD), topLeft = Offset(x(band.goodMinMm), 0f), size = Size(x(band.goodMaxMm) - x(band.goodMinMm), h))
        val vx = x(valueMm)
        drawRect(Color.White, topLeft = Offset(vx - 2.dp.toPx(), -2.dp.toPx()), size = Size(4.dp.toPx(), h + 4.dp.toPx()))
    }
}

@Composable
private fun FramePicker(state: TryOnUiState, loadThumbnail: (String) -> Bitmap?, onSelect: (String) -> Unit) {
    val listState = rememberLazyListState()
    // Keep the picked frame in view, for example after sorting.
    LaunchedEffect(state.selectedId, state.sortByFit) {
        val index = state.frames.indexOfFirst { it.frame.id == state.selectedId }
        if (index >= 0) listState.animateScrollToItem(index)
    }
    // Only cards on screen are composed, so only their thumbnails load (lazy loading).
    LazyRow(state = listState, horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
        items(state.frames, key = { it.frame.id }) { item ->
            FrameCard(item, selected = item.frame.id == state.selectedId, loadThumbnail, onClick = { onSelect(item.frame.id) })
        }
    }
}

private val GoldLight = Color(0xFFFFE08A)
private val Gold = Color(0xFFE5B323)
private val GoldDark = Color(0xFFB07D12)

/** Gold "3D" tag for frames drawn from a 3D model (they turn with the head and show their arms). */
@Composable
private fun ThreeDBadge(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(GoldLight, Gold, GoldDark)))
            .border(BorderStroke(1.dp, Color(0x99FFF4CC)), shape)
            .padding(horizontal = 6.dp, vertical = 1.dp),
    ) {
        Text(stringResource(R.string.tryon_3d_badge), color = Color(0xFF3A2A00), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun FrameCard(item: FrameItem, selected: Boolean, loadThumbnail: (String) -> Bitmap?, onClick: () -> Unit) {
    val url = item.frame.sprite?.url
    val thumbnail by produceState<Bitmap?>(initialValue = null, url) {
        value = url?.let { withContext(Dispatchers.IO) { loadThumbnail(it) } }
    }
    Column(
        Modifier
            .width(132.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) Color(0xEE1E2A33) else Scrim)
            .border(if (selected) BorderStroke(2.dp, Accent) else BorderStroke(0.dp, Color.Transparent), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFF1F4F6)), contentAlignment = Alignment.Center) {
            thumbnail?.let {
                Image(it.asImageBitmap(), contentDescription = item.frame.name, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
            }
            if (item.frame.has3dModel) ThreeDBadge(Modifier.align(Alignment.TopEnd).padding(3.dp))
        }
        Text(item.frame.name, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.clip(RoundedCornerShape(50)).background(ratingColour(item.fit.overall)).padding(horizontal = 8.dp, vertical = 2.dp)) {
            Text(ratingLabel(item.fit.overall), color = Color.White, fontSize = 11.sp)
        }
    }
}
