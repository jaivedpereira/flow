/**
 * Flow — LUT contact sheet modal for side-by-side look comparison.
 *
 * Renders 4 (2×2) or 6 (2×3) candidate LUTs asynchronously on [Dispatchers.Default]
 * over a downscaled preview so photographers can compare colour stocks at a glance
 * and tap any tile to apply immediately.
 */

package com.zyon.flow.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zyon.flow.edit.CubeCatalog
import com.zyon.flow.edit.CubeTag
import com.zyon.flow.edit.ImageOps
import com.zyon.flow.edit.Lut
import com.zyon.flow.edit.LutEntry
import com.zyon.flow.edit.LutPack
import com.zyon.flow.ui.theme.FlowBlack
import com.zyon.flow.ui.theme.FlowCanvas
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowMono
import com.zyon.flow.ui.theme.FlowOnPrimary
import com.zyon.flow.ui.theme.FlowSurface
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import com.zyon.flow.ui.theme.GlassTint
import com.zyon.flow.ui.theme.glassControl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.random.Random

private val DiverseTags = listOf(
    CubeTag.KODAK,
    CubeTag.FUJI,
    CubeTag.BW,
    CubeTag.WARM,
    CubeTag.COOL,
    CubeTag.MOODY,
    CubeTag.VINTAGE,
    CubeTag.CLEAN,
)

private val TileBottomScrim = Brush.verticalGradient(
    colorStops = arrayOf(
        0.0f to Color.Transparent,
        0.45f to Color.Black.copy(alpha = 0.25f),
        1.0f to Color.Black.copy(alpha = 0.84f),
    ),
)

@Composable
fun LutCompareSheet(
    basePreview: Bitmap,
    cubes: List<LutEntry>,
    activeCubeKey: String?,
    favouriteKeys: Set<String>,
    onSelect: (LutEntry) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var tileCount by remember(cubes.size) { mutableIntStateOf(if (cubes.size >= 6) 6 else 4) }
    var shuffleSeed by remember { mutableIntStateOf(0) }

    val candidates = remember(cubes, activeCubeKey, favouriteKeys, tileCount, shuffleSeed) {
        pickCompareCandidates(
            cubes = cubes,
            activeCubeKey = activeCubeKey,
            favouriteKeys = favouriteKeys,
            count = tileCount,
            shuffleSeed = shuffleSeed,
        )
    }

    var rendered by remember { mutableStateOf<Map<String, ImageBitmap>>(emptyMap()) }

    LaunchedEffect(basePreview, candidates) {
        val out = withContext(Dispatchers.Default) {
            if (basePreview.isRecycled || basePreview.width <= 0 || basePreview.height <= 0) {
                return@withContext emptyMap()
            }
            val thumbBase = ImageOps.sampleForHistogram(basePreview, 360)
            val result = LinkedHashMap<String, ImageBitmap>(candidates.size)
            var thumbUsedDirectly = false
            var completed = false
            try {
                for (entry in candidates) {
                    ensureActive()
                    val lut = LutPack.load(context, entry.key)
                    if (lut != null) {
                        val graded = Lut.apply(thumbBase, lut, 1f)
                        result[entry.key] = graded.asImageBitmap()
                    } else {
                        thumbUsedDirectly = true
                        result[entry.key] = thumbBase.asImageBitmap()
                    }
                }
                completed = true
                result
            } finally {
                if (thumbBase !== basePreview && (!completed || !thumbUsedDirectly) && !thumbBase.isRecycled) {
                    thumbBase.recycle()
                }
            }
        }
        rendered = out
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(FlowBlack)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            // Top bar: title, 2×2 / 2×3 toggle, shuffle, close
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "CONTACT SHEET",
                    style = MaterialTheme.typography.labelLarge,
                    color = FlowText,
                    letterSpacing = 2.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (cubes.size >= 6) {
                    SheetPillButton(
                        label = if (tileCount == 6) "2×3" else "2×2",
                        onClick = { tileCount = if (tileCount == 6) 4 else 6 },
                    )
                }

                SheetPillButton(
                    label = "SHUFFLE",
                    onClick = { shuffleSeed++ },
                )

                CircleButton(onClick = onDismiss) {
                    CloseGlyph(tint = FlowText)
                }
            }

            Spacer(Modifier.height(10.dp))

            val rows = remember(candidates) { candidates.chunked(2) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rows.forEach { rowEntries ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowEntries.forEach { entry ->
                            val isActive = entry.key == activeCubeKey
                            val preview = rendered[entry.key]
                            CompareTile(
                                entry = entry,
                                preview = preview,
                                isActive = isActive,
                                onClick = { onSelect(entry) },
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize(),
                            )
                        }
                        if (rowEntries.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = "Tap any look to apply",
                style = MaterialTheme.typography.labelSmall,
                color = FlowTextDim.copy(alpha = 0.72f),
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun CompareTile(
    entry: LutEntry,
    preview: ImageBitmap?,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    val code = remember(entry.key) { CubeCatalog.codeOf(entry) }
    val subtitle = remember(entry.key) { CubeCatalog.subtitleOf(entry) }

    Box(
        modifier = modifier
            .clip(shape)
            .background(FlowCanvas)
            .border(
                width = if (isActive) 2.dp else 1.dp,
                color = if (isActive) FlowCream else FlowLine.copy(alpha = 0.7f),
                shape = shape,
            )
            .clickable(onClick = onClick),
    ) {
        if (preview != null) {
            Image(
                bitmap = preview,
                contentDescription = CubeCatalog.fullLabel(entry),
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(FlowSurface),
            )
        }

        if (isActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(FlowCream)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "ACTIVE",
                    color = FlowOnPrimary,
                    fontFamily = FlowMono,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(TileBottomScrim)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(
                text = code,
                color = FlowCream,
                fontFamily = FlowMono,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    color = FlowTextDim,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SheetPillButton(
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .glassControl(shape = RoundedCornerShape(10.dp), tint = GlassTint.CONTROL)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = FlowText,
            fontFamily = FlowMono,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.sp,
        )
    }
}

private fun pickCompareCandidates(
    cubes: List<LutEntry>,
    activeCubeKey: String?,
    favouriteKeys: Set<String>,
    count: Int,
    shuffleSeed: Int,
): List<LutEntry> {
    if (cubes.isEmpty()) return emptyList()
    val target = count.coerceIn(1, cubes.size)
    val chosen = ArrayList<LutEntry>(target)
    val usedKeys = HashSet<String>(target)

    fun tryAdd(entry: LutEntry?) {
        if (entry != null && chosen.size < target && usedKeys.add(entry.key)) {
            chosen.add(entry)
        }
    }

    if (shuffleSeed == 0) {
        // Default view: active cube first, then favourites, then diverse stocks across tags.
        if (!activeCubeKey.isNullOrBlank()) {
            tryAdd(cubes.firstOrNull { it.key == activeCubeKey })
        }
        val favs = cubes.filter { it.key in favouriteKeys }
        favs.forEach { tryAdd(it) }

        if (chosen.size < target) {
            for (tag in DiverseTags) {
                if (chosen.size >= target) break
                val match = cubes.firstOrNull { it.key !in usedKeys && tag in CubeCatalog.tagsOf(it) }
                tryAdd(match)
            }
        }
        cubes.forEach { if (chosen.size < target) tryAdd(it) }
    } else {
        // Shuffled view: deterministic random per shuffle tap, preferring diverse tags.
        val rng = Random(shuffleSeed * 7919 + target * 31)
        val shuffledTags = DiverseTags.shuffled(rng)
        for (tag in shuffledTags) {
            if (chosen.size >= target) break
            val pool = cubes.filter { it.key !in usedKeys && tag in CubeCatalog.tagsOf(it) }
            if (pool.isNotEmpty()) {
                tryAdd(pool[rng.nextInt(pool.size)])
            }
        }
        val remaining = cubes.filter { it.key !in usedKeys }.shuffled(rng)
        remaining.forEach { if (chosen.size < target) tryAdd(it) }
    }

    return chosen
}
