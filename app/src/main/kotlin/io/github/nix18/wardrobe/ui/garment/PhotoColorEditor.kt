package io.github.nix18.wardrobe.ui.garment

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.nix18.wardrobe.R
import io.github.nix18.wardrobe.core.domain.PhotoColors
import io.github.nix18.wardrobe.core.model.ColorAdjust
import io.github.nix18.wardrobe.ui.components.AppIcon
import io.github.nix18.wardrobe.ui.components.ImageLabel
import io.github.nix18.wardrobe.ui.components.LoadingBox
import io.github.nix18.wardrobe.ui.components.MissingImagePlaceholder
import io.github.nix18.wardrobe.ui.components.SubPageTopBar
import io.github.nix18.wardrobe.ui.components.TagPill
import io.github.nix18.wardrobe.ui.components.TopBarPillButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

/** A photo to correct, and how it is corrected now */
data class PhotoToColor(
    val key: String,
    /** The photo as it was taken: every correction starts from it */
    val originalFile: String,
    val adjust: ColorAdjust = ColorAdjust(),
    /** Other photos of the same item */
    val others: Int = 0,
)

/**
 * Full-screen editor for the white balance and hue of one photo. It never writes anything itself:
 * [onApply] gets the settings and whether the other photos of the item should get them too.
 */
@Composable
internal fun PhotoColorEditor(photo: PhotoToColor, onApply: (ColorAdjust, Boolean) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val preview by produceState<Preview>(Preview.Loading, photo.originalFile) {
        value = withContext(Dispatchers.IO) { decodePreview(File(context.filesDir, photo.originalFile)) }?.let { Preview.Ready(it) } ?: Preview.Missing
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        PhotoColorPage(preview, photo.adjust, photo.others, onApply, onDismiss)
    }
}

internal sealed interface Preview {
    data object Loading : Preview
    data object Missing : Preview
    class Ready(val bitmap: Bitmap) : Preview
}

@Composable
internal fun PhotoColorPage(
    preview: Preview,
    initial: ColorAdjust,
    others: Int,
    onApply: (ColorAdjust, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var adjust by remember { mutableStateOf(initial) }
    var includeOthers by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    val bitmap = (preview as? Preview.Ready)?.bitmap

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            SubPageTopBar(
                title = stringResource(R.string.photo_colors_title),
                onBack = onDismiss,
                actions = {
                    TopBarPillButton(
                        text = stringResource(R.string.photo_colors_apply),
                        onClick = { if (adjust == initial && !includeOthers) onDismiss() else onApply(adjust, includeOthers) },
                        enabled = bitmap != null,
                    )
                },
            )
        },
    ) { padding ->
        when (preview) {
            Preview.Loading -> LoadingBox(Modifier.padding(padding))
            Preview.Missing -> MissingImagePlaceholder(Modifier.padding(padding).fillMaxSize())
            is Preview.Ready -> Column(Modifier.padding(padding).fillMaxSize()) {
                // The photo stays in view while the settings below scroll
                PhotoPreview(
                    bitmap = preview.bitmap,
                    adjust = adjust,
                    onTap = { x, y ->
                        if (picking) {
                            val found = preview.bitmap.averageAround(x, y).let { (r, g, b) -> PhotoColors.neutralize(r, g, b) }
                            if (found != null) adjust = found.copy(hue = adjust.hue)
                            message = if (found == null) R.string.photo_colors_pick_failed else null
                        }
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                )
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        stringResource(message ?: if (picking) R.string.photo_colors_pick_hint else R.string.photo_colors_compare),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (message in FAILURES) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TagPill(
                            stringResource(R.string.photo_colors_auto),
                            selected = false,
                            onClick = {
                                picking = false
                                scope.launch {
                                    val found = withContext(Dispatchers.Default) { PhotoColors.auto(preview.bitmap.sample()) }
                                    message = when {
                                        found == null -> R.string.photo_colors_auto_failed
                                        found.isSlight -> R.string.photo_colors_auto_good
                                        else -> null
                                    }
                                    if (found != null) adjust = ColorAdjust(hue = adjust.hue).let { if (found.isSlight) it else found.copy(hue = it.hue) }
                                }
                            },
                            leading = { AppIcon(R.drawable.ic_sparkle, null, size = 15.dp) },
                        )
                        TagPill(
                            stringResource(R.string.photo_colors_pick),
                            selected = picking,
                            onClick = { picking = !picking; message = null },
                            leading = { AppIcon(R.drawable.ic_scan, null, size = 15.dp) },
                        )
                        TagPill(
                            stringResource(R.string.photo_colors_reset),
                            selected = false,
                            onClick = if (adjust.isNeutral) null else ({ adjust = ColorAdjust(); message = null }),
                            leading = { AppIcon(R.drawable.ic_refresh, null, size = 15.dp) },
                        )
                    }
                    ColorSlider(
                        R.string.photo_colors_warmth, WARMTH_TRACK, adjust.warmth, "%+d".format((adjust.warmth * 100).roundToInt()),
                        R.string.photo_colors_cooler, R.string.photo_colors_warmer,
                    ) { adjust = adjust.copy(warmth = it); message = null }
                    ColorSlider(
                        R.string.photo_colors_tint, TINT_TRACK, adjust.tint, "%+d".format((adjust.tint * 100).roundToInt()),
                        R.string.photo_colors_greener, R.string.photo_colors_pinker,
                    ) { adjust = adjust.copy(tint = it); message = null }
                    ColorSlider(
                        R.string.photo_colors_hue, HUE_TRACK, adjust.hue, "%+d°".format((adjust.hue * PhotoColors.HUE_DEGREES).roundToInt()),
                    ) { adjust = adjust.copy(hue = it); message = null }
                    Text(
                        stringResource(R.string.photo_colors_hue_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (others > 0) {
                        Row(
                            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                                .clickable(role = Role.Checkbox) { includeOthers = !includeOthers }.heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(includeOthers, onCheckedChange = null)
                            Spacer(Modifier.width(10.dp))
                            Text(pluralStringResource(R.plurals.photo_colors_others, others, others), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

/** The photo with the correction applied live; [onTap] gets the position as a share of the width and height */
@Composable
private fun PhotoPreview(bitmap: Bitmap, adjust: ColorAdjust, onTap: (Float, Float) -> Unit, modifier: Modifier = Modifier) {
    val tap by rememberUpdatedState(onTap)
    var comparing by remember { mutableStateOf(false) }
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    val filter = remember(adjust) { if (adjust.isNeutral) null else ColorFilter.colorMatrix(ColorMatrix(PhotoColors.matrix(adjust))) }
    val description = stringResource(R.string.photo_colors_title)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val aspect = bitmap.width.toFloat() / bitmap.height
        val height = minOf(maxHeight, maxWidth / aspect)
        Box(
            Modifier.size(height * aspect, height).clip(MaterialTheme.shapes.medium)
                .semantics { contentDescription = description }
                .pointerInput(bitmap) {
                    detectTapGestures(
                        onPress = { tryAwaitRelease(); comparing = false },
                        onLongPress = { comparing = true },
                        onTap = { tap(it.x / size.width, it.y / size.height) },
                    )
                },
        ) {
            Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, colorFilter = filter.takeIf { !comparing })
            if (comparing) ImageLabel(stringResource(R.string.photo_colors_before), Modifier.align(Alignment.TopStart).padding(10.dp))
        }
    }
}

/** The [track] shows which way the colors go */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColorSlider(
    @StringRes label: Int,
    track: List<Color>,
    value: Float,
    shown: String,
    @StringRes low: Int? = null,
    @StringRes high: Int? = null,
    onChange: (Float) -> Unit,
) {
    val name = stringResource(label)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(name, style = MaterialTheme.typography.labelLarge)
            Text(if (value == 0f) "0" else shown, style = MaterialTheme.typography.labelMedium, color = muted)
        }
        Slider(
            value = value,
            // Easy to put back in the middle
            onValueChange = { onChange(if (it in -SNAP..SNAP) 0f else it) },
            valueRange = -1f..1f,
            track = { Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(Brush.horizontalGradient(track))) },
            modifier = Modifier.height(36.dp).semantics { contentDescription = name },
        )
        if (low != null && high != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stringResource(low), style = MaterialTheme.typography.labelSmall, color = muted)
                Text(stringResource(high), style = MaterialTheme.typography.labelSmall, color = muted)
            }
        }
    }
}

private val WARMTH_TRACK = listOf(Color(0xFF6F9FE0), Color(0xFFD9D6D2), Color(0xFFEDB04A))
private val TINT_TRACK = listOf(Color(0xFF6DB87A), Color(0xFFD9D6D2), Color(0xFFD877B4))
private val HUE_TRACK = listOf(Color(0xFFD98AC4), Color(0xFFE28A7D), Color(0xFFE0BE6A), Color(0xFF8CC08A), Color(0xFF7FB2DC))

private const val SNAP = 0.02f
private const val PREVIEW_SIDE = 1280
private const val SAMPLE_SIDE = 160
private val FAILURES = setOf(R.string.photo_colors_pick_failed, R.string.photo_colors_auto_failed)

/** Too little to see */
private val ColorAdjust.isSlight: Boolean get() = warmth in -0.03f..0.03f && tint in -0.03f..0.03f

/** Stored photos are upright and in sRGB already, so they only need to be made smaller */
private fun decodePreview(file: File): Bitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, options)
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (maxOf(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= PREVIEW_SIDE) options.inSampleSize *= 2
    return BitmapFactory.decodeFile(file.path, options)
}

/** Average color around a point, given as a share of the width and height, so noise and weave don't matter */
internal fun Bitmap.averageAround(x: Float, y: Float): Triple<Int, Int, Int> {
    val radius = maxOf(2, maxOf(width, height) / 100)
    val left = ((x * width).toInt() - radius).coerceIn(0, width - 1)
    val top = ((y * height).toInt() - radius).coerceIn(0, height - 1)
    val w = minOf(radius * 2 + 1, width - left)
    val h = minOf(radius * 2 + 1, height - top)
    val pixels = IntArray(w * h).also { getPixels(it, 0, w, left, top, w, h) }
    return Triple(
        pixels.sumOf { it shr 16 and 0xFF } / pixels.size,
        pixels.sumOf { it shr 8 and 0xFF } / pixels.size,
        pixels.sumOf { it and 0xFF } / pixels.size,
    )
}

/** A small version of the picture: enough to judge the light by */
private fun Bitmap.sample(): IntArray {
    val scale = SAMPLE_SIDE.toFloat() / maxOf(width, height)
    val small = if (scale >= 1f) this else {
        Bitmap.createScaledBitmap(this, (width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1), true)
    }
    return IntArray(small.width * small.height).also { small.getPixels(it, 0, small.width, 0, 0, small.width, small.height) }
}
