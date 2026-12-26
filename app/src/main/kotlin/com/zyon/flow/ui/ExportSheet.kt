/**
 * Flow — the export sheet.
 *
 * A full-height sheet rather than a small dialog: export is a decision with four
 * parts (format, size, quality, where it goes) and cramming it into a narrow card
 * made every option feel cramped.
 *
 * Layout, top to bottom: a grab handle, the title, a live spec preview of what
 * will be written, then the three groups of options, then one large action button.
 */

package com.zyon.flow.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zyon.flow.R
import com.zyon.flow.edit.ExportFormat
import com.zyon.flow.edit.ExportProfile
import com.zyon.flow.edit.ExportProfileStore
import com.zyon.flow.edit.ExportSettings
import com.zyon.flow.edit.ExportSize
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowElevated
import com.zyon.flow.ui.theme.FlowGlassRimBottom
import com.zyon.flow.ui.theme.FlowGlassRimTop
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowMono
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import com.zyon.flow.ui.theme.Frost
import com.zyon.flow.ui.theme.FrostedPanel
import com.zyon.flow.ui.theme.GlassTint
import com.zyon.flow.ui.theme.LiquidMotion
import com.zyon.flow.ui.theme.glass
import com.zyon.flow.ui.theme.glassControl
import com.zyon.flow.ui.theme.rememberLiquidPressState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun ExportSheet(
    settings: ExportSettings,
    sourceWidth: Int,
    sourceHeight: Int,
    preview: Bitmap? = null,
    onChange: (ExportSettings) -> Unit,
    onExport: () -> Unit,
    onDismiss: () -> Unit,
    backdrop: Bitmap? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var profiles by remember { mutableStateOf(ExportProfileStore.BUILT_IN) }
    var showSaveProfileDialog by remember { mutableStateOf(false) }
    var profileNameInput by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        profiles = withContext(Dispatchers.IO) { ExportProfileStore.list(context) }
    }

    // Fall back to preview dimensions if full-size exportSrc is still decoding.
    val effW = if (sourceWidth > 0) sourceWidth else (preview?.width ?: 0)
    val effH = if (sourceHeight > 0) sourceHeight else (preview?.height ?: 0)
    val (outW, outH) = settings.outputDimensions(effW, effH)
    val sizeEstimate = settings.estimatedSizeLabel(outW, outH)
    val aspectLabel = ExportSettings.aspectLabel(outW, outH)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(0.94f)
                .heightIn(max = 740.dp),
            contentAlignment = Alignment.Center,
        ) {
            FrostedPanel(
                backdrop = backdrop,
                shape = RoundedCornerShape(26.dp),
                frost = Frost.MEDIUM,
                padding = PaddingValues(0.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    GrabHandle()

                    // ---- title row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 22.dp, end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.export_title),
                                color = FlowText,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                            )
                            Text(
                                text = stringResource(R.string.export_sub),
                                color = FlowTextDim,
                                fontSize = 10.sp,
                            )
                        }
                        val closeInteraction = remember { MutableInteractionSource() }
                        val closePress = rememberLiquidPressState(closeInteraction, maxScale = 0.90f)
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .graphicsLayer {
                                    scaleX = closePress.scale
                                    scaleY = closePress.scale
                                }
                                .glassControl(shape = CircleShape, tint = GlassTint.CONTROL)
                                .clickable(
                                    interactionSource = closeInteraction,
                                    indication = null,
                                    onClick = onDismiss,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            CloseGlyph(FlowText)
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // ---- output spec card
                    OutputCard(
                        preview = preview ?: backdrop,
                        width = outW,
                        height = outH,
                        aspectLabel = aspectLabel,
                        sizeEstimate = sizeEstimate,
                        settings = settings,
                    )

                    Spacer(Modifier.height(16.dp))

                    // ---- export profiles
                    SectionTitle(stringResource(R.string.v19_export_profiles_title))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(profiles, key = { it.id }) { profile ->
                            ExportSheetProfileChip(
                                profile = profile,
                                active = settings == profile.settings,
                                onSelect = { onChange(profile.settings) },
                                onDelete = if (profile.builtIn) {
                                    null
                                } else {
                                    {
                                        scope.launch {
                                            profiles = withContext(Dispatchers.IO) {
                                                ExportProfileStore.delete(context, profile.id)
                                            }
                                        }
                                    }
                                },
                            )
                        }
                        item(key = "save_custom_profile") {
                            SaveProfileChip(
                                label = stringResource(R.string.v19_export_profile_save_chip),
                                onClick = {
                                    profileNameInput = "${settings.format.label} · ${settings.size.label}"
                                    showSaveProfileDialog = true
                                },
                            )
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    // ---- format
                    SectionTitle(stringResource(R.string.export_format))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ExportFormat.entries.forEach { f ->
                            FormatCard(
                                label = f.label,
                                hint = when (f) {
                                    ExportFormat.JPEG -> stringResource(R.string.lib_format_jpeg_hint)
                                    ExportFormat.PNG -> stringResource(R.string.lib_format_png_hint)
                                    ExportFormat.WEBP -> stringResource(R.string.lib_format_webp_hint)
                                },
                                active = settings.format == f,
                                modifier = Modifier.weight(1f),
                            ) { onChange(settings.copy(format = f)) }
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    // ---- size
                    SectionTitle(stringResource(R.string.export_size))
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        ExportSize.entries.chunked(2).forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                row.forEach { s ->
                                    SizeCard(
                                        label = s.label,
                                        hint = if (s.maxDim == null) {
                                            stringResource(R.string.lib_size_original_hint)
                                        } else {
                                            stringResource(R.string.lib_size_max_hint)
                                        },
                                        active = settings.size == s,
                                        modifier = Modifier.weight(1f),
                                    ) { onChange(settings.copy(size = s)) }
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }

                    // ---- quality
                    Spacer(Modifier.height(8.dp))
                    AnimatedContent(
                        targetState = settings.format.usesQuality,
                        transitionSpec = {
                            fadeIn(tween(LiquidMotion.FastFadeDurationMs))
                                .togetherWith(fadeOut(tween(130)))
                        },
                        label = "exportQualityMode",
                    ) { usesQuality ->
                        if (usesQuality) {
                            Column(Modifier.fillMaxWidth()) {
                                val tier = when {
                                    settings.quality >= 95 -> stringResource(R.string.lib_quality_max)
                                    settings.quality >= 85 -> stringResource(R.string.lib_quality_high)
                                    else -> stringResource(R.string.lib_quality_balanced)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 22.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    SectionTitle(stringResource(R.string.export_quality), inline = true)
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        text = "$tier · ",
                                        color = FlowTextDim,
                                        fontSize = 10.sp,
                                    )
                                    Text(
                                        text = "${settings.quality}%",
                                        color = FlowCream,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Slider(
                                    value = settings.quality.toFloat(),
                                    onValueChange = {
                                        onChange(settings.copy(quality = it.toInt().coerceIn(70, 100)))
                                    },
                                    valueRange = 70f..100f,
                                    steps = 29,
                                    colors = SliderDefaults.colors(
                                        thumbColor = FlowCream,
                                        activeTrackColor = FlowCream.copy(alpha = 0.78f),
                                        inactiveTrackColor = FlowLine,
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp),
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .glass(shape = RoundedCornerShape(12.dp), tint = GlassTint.CONTROL, rimAlpha = 0.16f)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.export_lossless_note),
                                    color = FlowTextDim,
                                    fontSize = 9.sp,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // ---- EXIF metadata privacy toggle
                    SectionTitle(stringResource(R.string.v19_export_privacy_title))
                    StripExifToggleRow(
                        stripExif = settings.stripExif,
                        onToggle = { onChange(settings.copy(stripExif = !settings.stripExif)) },
                    )

                    Spacer(Modifier.height(22.dp))

                    // ---- action
                    val exportInteraction = remember { MutableInteractionSource() }
                    val exportPress = rememberLiquidPressState(exportInteraction, maxScale = 0.96f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .graphicsLayer {
                                scaleX = exportPress.scale
                                scaleY = exportPress.scale
                            }
                            .clip(RoundedCornerShape(999.dp))
                            .background(FlowCream)
                            .clickable(
                                interactionSource = exportInteraction,
                                indication = null,
                                onClick = onExport,
                            )
                            .padding(vertical = 15.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ExportGlyph(Color(0xFF101014))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.export_do),
                                color = Color(0xFF101014),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp,
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.export_destination),
                        color = FlowTextDim.copy(alpha = 0.75f),
                        fontSize = 8.sp,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(18.dp))
                }
            }
        }
    }

    if (showSaveProfileDialog) {
        SaveExportProfileDialog(
            name = profileNameInput,
            settings = settings,
            backdrop = backdrop,
            onNameChange = { profileNameInput = it },
            onDismiss = { showSaveProfileDialog = false },
            onConfirm = {
                val chosenName = profileNameInput
                showSaveProfileDialog = false
                scope.launch {
                    profiles = withContext(Dispatchers.IO) {
                        ExportProfileStore.saveCustom(context, chosenName, settings)
                        ExportProfileStore.list(context)
                    }
                }
            },
        )
    }
}

// ---------------------------------------------------------------- pieces

@Composable
private fun GrabHandle() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(38.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.22f)),
        )
    }
}

@Composable
private fun OutputCard(
    preview: Bitmap?,
    width: Int,
    height: Int,
    aspectLabel: String,
    sizeEstimate: String,
    settings: ExportSettings,
) {
    val hasDims = width > 0 && height > 0
    val mp = if (hasDims) {
        String.format(Locale.US, "%.1f MP", (width.toLong() * height.toLong()) / 1_000_000f)
    } else {
        "—"
    }
    val formatSpec = if (settings.format.usesQuality) {
        "${settings.format.label} · ${settings.quality}%"
    } else {
        "${settings.format.label} · " + stringResource(R.string.lib_batch_lossless)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .glass(shape = RoundedCornerShape(18.dp), tint = GlassTint.CONTROL, rimAlpha = 0.24f)
            .padding(11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(66.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(FlowElevated)
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(11.dp)),
        ) {
            if (preview != null) {
                val previewBitmap = remember(preview) { preview.asImageBitmap() }
                Image(
                    bitmap = previewBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.Medium,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (hasDims) "$width × $height" else "—",
                    color = FlowText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (hasDims) {
                    Spacer(Modifier.width(7.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(FlowCream.copy(alpha = 0.14f))
                            .border(0.5.dp, FlowCream.copy(alpha = 0.30f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = aspectLabel,
                            color = FlowCream,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "$formatSpec  ·  $mp",
                color = FlowTextDim,
                fontSize = 10.sp,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = sizeEstimate,
                color = FlowCream.copy(alpha = 0.90f),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String, inline: Boolean = false) {
    Text(
        text = text,
        color = FlowTextDim,
        fontSize = 8.sp,
        letterSpacing = 1.4.sp,
        fontWeight = FontWeight.Medium,
        modifier = if (inline) Modifier else Modifier.padding(start = 22.dp, bottom = 8.dp),
    )
}

private val ExportOptionActiveRim = Brush.verticalGradient(
    listOf(
        FlowCream.copy(alpha = 0.85f),
        FlowGlassRimBottom.copy(alpha = 0.45f),
    ),
)

private val ExportOptionIdleRim = Brush.verticalGradient(
    listOf(
        FlowGlassRimTop.copy(alpha = 0.20f),
        FlowGlassRimBottom.copy(alpha = 0.08f),
    ),
)

private val FormatCardShape = RoundedCornerShape(14.dp)
private val SizeCardShape = RoundedCornerShape(13.dp)
private val ProfileChipShape = RoundedCornerShape(13.dp)

@Composable
private fun ExportSheetProfileChip(
    profile: ExportProfile,
    active: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPressState(interactionSource, maxScale = 0.96f)
    val bg by animateColorAsState(
        targetValue = if (active) FlowCream.copy(alpha = 0.15f) else Color.Black.copy(alpha = 0.24f),
        animationSpec = LiquidMotion.expandSpec(),
        label = "exportProfileBg",
    )
    Row(
        modifier = Modifier
            .graphicsLayer {
                scaleX = press.scale
                scaleY = press.scale
            }
            .clip(ProfileChipShape)
            .background(bg)
            .border(
                width = if (active) 1.4.dp else 1.dp,
                brush = if (active) ExportOptionActiveRim else ExportOptionIdleRim,
                shape = ProfileChipShape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onSelect,
            )
            .padding(start = 11.dp, end = if (onDelete != null) 7.dp else 11.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.widthIn(max = 160.dp)) {
            Text(
                text = profile.name,
                color = if (active) FlowCream else FlowText,
                fontSize = 11.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = profile.summary(),
                color = FlowTextDim.copy(alpha = if (active) 0.90f else 0.70f),
                fontFamily = FlowMono,
                fontSize = 8.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onDelete != null) {
            Spacer(Modifier.width(7.dp))
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .border(0.6.dp, FlowLine.copy(alpha = 0.6f), CircleShape)
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "✕",
                    color = FlowTextDim,
                    fontSize = 8.sp,
                )
            }
        }
    }
}

@Composable
private fun SaveProfileChip(
    label: String,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPressState(interactionSource, maxScale = 0.95f)
    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = press.scale
                scaleY = press.scale
            }
            .glassControl(shape = ProfileChipShape, tint = GlassTint.ACTIVE)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 13.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = FlowCream,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.3.sp,
        )
    }
}

@Composable
private fun StripExifToggleRow(
    stripExif: Boolean,
    onToggle: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPressState(interactionSource, maxScale = 0.98f)
    val bg by animateColorAsState(
        targetValue = if (stripExif) FlowCream.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.24f),
        animationSpec = LiquidMotion.expandSpec(),
        label = "stripExifBg",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .graphicsLayer {
                scaleX = press.scale
                scaleY = press.scale
            }
            .clip(SizeCardShape)
            .background(bg)
            .border(
                width = if (stripExif) 1.4.dp else 1.dp,
                brush = if (stripExif) ExportOptionActiveRim else ExportOptionIdleRim,
                shape = SizeCardShape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onToggle,
            )
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(R.string.v19_export_strip_exif_title),
                color = if (stripExif) FlowCream else FlowText,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(
                    if (stripExif) R.string.v19_export_strip_exif_on else R.string.v19_export_strip_exif_off,
                ),
                color = FlowTextDim.copy(alpha = 0.85f),
                fontSize = 8.5.sp,
                lineHeight = 11.sp,
            )
        }
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(
                    if (stripExif) FlowCream.copy(alpha = 0.22f) else FlowLine.copy(alpha = 0.45f),
                )
                .border(
                    0.75.dp,
                    if (stripExif) FlowCream.copy(alpha = 0.65f) else FlowLine,
                    CircleShape,
                )
                .padding(horizontal = 9.dp, vertical = 3.dp),
        ) {
            Text(
                text = if (stripExif) "ON" else "OFF",
                color = if (stripExif) FlowCream else FlowTextDim,
                fontFamily = FlowMono,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun SaveExportProfileDialog(
    name: String,
    settings: ExportSettings,
    backdrop: Bitmap?,
    onNameChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth(0.88f),
            contentAlignment = Alignment.Center,
        ) {
            FrostedPanel(
                backdrop = backdrop,
                shape = RoundedCornerShape(22.dp),
                frost = Frost.MEDIUM,
                padding = PaddingValues(18.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.v19_export_profile_save_title),
                        color = FlowText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.v19_export_profile_save_hint),
                        color = FlowTextDim,
                        fontSize = 9.5.sp,
                        lineHeight = 13.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = ExportProfile(id = "", name = "", settings = settings).summary(),
                        color = FlowCream.copy(alpha = 0.85f),
                        fontFamily = FlowMono,
                        fontSize = 9.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = onNameChange,
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        placeholder = {
                            Text(
                                text = stringResource(R.string.v19_export_profile_name_placeholder),
                                fontSize = 11.sp,
                                color = FlowTextDim,
                            )
                        },
                        colors = TextFieldDefaults.colors(
                            focusedTextColor = FlowText,
                            unfocusedTextColor = FlowText,
                            focusedContainerColor = Color.Black.copy(alpha = 0.25f),
                            unfocusedContainerColor = Color.Black.copy(alpha = 0.18f),
                            focusedIndicatorColor = FlowCream,
                            unfocusedIndicatorColor = FlowLine,
                            cursorColor = FlowCream,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(onClick = onDismiss)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.v19_export_profile_cancel),
                                color = FlowTextDim,
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(FlowCream)
                                .clickable(onClick = onConfirm)
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.v19_export_profile_save_confirm),
                                color = Color(0xFF101014),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatCard(
    label: String,
    hint: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPressState(interactionSource, maxScale = 0.95f)
    val bg by animateColorAsState(
        targetValue = if (active) FlowCream.copy(alpha = 0.15f) else Color.Black.copy(alpha = 0.24f),
        animationSpec = LiquidMotion.expandSpec(),
        label = "formatBg",
    )
    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = press.scale
                scaleY = press.scale
            }
            .clip(FormatCardShape)
            .background(bg)
            .border(
                width = if (active) 1.4.dp else 1.dp,
                brush = if (active) ExportOptionActiveRim else ExportOptionIdleRim,
                shape = FormatCardShape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 11.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            color = if (active) FlowCream else FlowText,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        )
        Spacer(Modifier.height(1.dp))
        Text(
            text = hint,
            color = FlowTextDim.copy(alpha = if (active) 0.92f else 0.62f),
            fontSize = 8.sp,
            letterSpacing = 0.2.sp,
        )
    }
}

@Composable
private fun SizeCard(
    label: String,
    hint: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPressState(interactionSource, maxScale = 0.96f)
    val bg by animateColorAsState(
        targetValue = if (active) FlowCream.copy(alpha = 0.15f) else Color.Black.copy(alpha = 0.24f),
        animationSpec = LiquidMotion.expandSpec(),
        label = "sizeBg",
    )
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = press.scale
                scaleY = press.scale
            }
            .clip(SizeCardShape)
            .background(bg)
            .border(
                width = if (active) 1.4.dp else 1.dp,
                brush = if (active) ExportOptionActiveRim else ExportOptionIdleRim,
                shape = SizeCardShape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                color = if (active) FlowCream else FlowText,
                fontSize = 11.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            )
            Text(
                text = hint,
                color = FlowTextDim.copy(alpha = 0.72f),
                fontSize = 8.sp,
            )
        }
        if (active) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(FlowCream),
            )
        }
    }
}

@Composable
private fun CloseGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(11.dp)) {
        val w = size.minDimension * 0.13f
        drawLine(
            tint,
            androidx.compose.ui.geometry.Offset(0f, 0f),
            androidx.compose.ui.geometry.Offset(size.width, size.height),
            strokeWidth = w,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            tint,
            androidx.compose.ui.geometry.Offset(size.width, 0f),
            androidx.compose.ui.geometry.Offset(0f, size.height),
            strokeWidth = w,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}

@Composable
private fun ExportGlyph(tint: Color) {
    Box(
        Modifier
            .size(13.dp)
            .drawWithCache {
                val w = size.minDimension * 0.12f
                val tray = androidx.compose.ui.graphics.Path().apply {
                    moveTo(size.width * 0.10f, size.height * 0.58f)
                    lineTo(size.width * 0.10f, size.height * 0.88f)
                    lineTo(size.width * 0.90f, size.height * 0.88f)
                    lineTo(size.width * 0.90f, size.height * 0.58f)
                }
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = w)
                onDrawBehind {
                    drawPath(tray, tint, style = stroke)
                    drawLine(
                        tint,
                        androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.70f),
                        androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.10f),
                        strokeWidth = w,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                    drawLine(
                        tint,
                        androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.10f),
                        androidx.compose.ui.geometry.Offset(size.width * 0.26f, size.height * 0.34f),
                        strokeWidth = w,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                    drawLine(
                        tint,
                        androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.10f),
                        androidx.compose.ui.geometry.Offset(size.width * 0.74f, size.height * 0.34f),
                        strokeWidth = w,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    )
                }
            },
    )
}
