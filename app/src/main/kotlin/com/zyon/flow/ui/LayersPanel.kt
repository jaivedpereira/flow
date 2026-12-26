/**
 * Flow — the Layers panel.
 *
 * The user adds empty layers and fills each one with whatever they want: a cube,
 * a colour grade, an artistic effect, a caption or a sticker. The list is drawn
 * top-of-stack first, so what you see is what covers the photo. Each row can be
 * hidden, locked, moved and deleted; the selected row is what the other editing
 * tabs act on.
 */

package com.zyon.flow.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyon.flow.R
import com.zyon.flow.edit.EditState
import com.zyon.flow.edit.LayerBlendMode
import com.zyon.flow.edit.LayerContent
import com.zyon.flow.edit.PhotoLayer
import com.zyon.flow.ui.theme.glass
import com.zyon.flow.ui.theme.glassControl
import com.zyon.flow.ui.theme.GlassTint
import com.zyon.flow.ui.theme.Frost
import com.zyon.flow.ui.theme.FrostedPanel
import com.zyon.flow.ui.theme.FlowBlack
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowElevated
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import com.zyon.flow.ui.theme.LiquidMotion
import com.zyon.flow.ui.theme.rememberLiquidPressState

private val THUMB = 56.dp

@Composable
fun LayersPanel(
    state: EditState,
    thumbs: Map<Long, Bitmap>,
    baseThumb: Bitmap?,
    onAddLayer: () -> Unit,
    onPickContent: (PhotoLayer) -> Unit,
    onSelect: (Long?) -> Unit,
    onToggleVisible: (Long) -> Unit,
    onToggleLock: (Long) -> Unit,
    onMove: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    onOpacityChange: (Long, Float) -> Unit = { _, _ -> },
    onBlendModeChange: (Long, LayerBlendMode) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
    maskedLayerIds: Set<Long> = emptySet(),
    onEditLayerMask: (Long) -> Unit = {},
    onClearLayerMask: (Long) -> Unit = {},
) {
    // drawn top of stack first
    val stack = state.layers.reversed()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 300.dp)
            .verticalScroll(rememberScrollState())
            .padding(top = 4.dp, bottom = 8.dp),
    ) {
        // ---- header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LayersStackGlyph(FlowCream)
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.mode_layers),
                color = FlowText,
                style = MaterialTheme.typography.labelMedium,
                fontSize = 12.sp,
                letterSpacing = 0.6.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            val addInteraction = remember { MutableInteractionSource() }
            val addPress = rememberLiquidPressState(addInteraction, maxScale = 0.94f)
            Box(
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = addPress.scale
                        scaleY = addPress.scale
                    }
                    .glassControl(shape = RoundedCornerShape(999.dp), tint = GlassTint.ACTIVE)
                    .clickable(
                        interactionSource = addInteraction,
                        indication = null,
                        onClick = onAddLayer,
                    )
                    .padding(horizontal = 13.dp, vertical = 7.dp),
            ) {
                Text(
                    text = stringResource(R.string.layers_add),
                    color = FlowCream,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    letterSpacing = 0.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // ---- user layers, top first
        stack.forEachIndexed { index, layer ->
            val isSelected = layer.id == state.selectedLayerId
            val hasMask = layer.id in maskedLayerIds || layer.maskId != null
            LayerRow(
                layer = layer,
                thumb = thumbs[layer.id],
                selected = isSelected,
                hasMask = hasMask,
                isTop = index == 0,
                isBottom = index == stack.lastIndex,
                onClick = { onSelect(if (isSelected) null else layer.id) },
                onPickContent = { onPickContent(layer) },
                onToggleVisible = { onToggleVisible(layer.id) },
                onToggleLock = { onToggleLock(layer.id) },
                onUp = { onMove(layer.id, true) },
                onDown = { onMove(layer.id, false) },
                onDelete = { onDelete(layer.id) },
                onOpacityChange = { v -> onOpacityChange(layer.id, v) },
                onBlendModeChange = { m -> onBlendModeChange(layer.id, m) },
                onEditMask = { onEditLayerMask(layer.id) },
                onClearMask = { onClearLayerMask(layer.id) },
            )
        }

        if (state.layers.isEmpty()) {
            Text(
                text = stringResource(R.string.layers_empty),
                color = FlowTextDim,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.sp,
                lineHeight = 13.sp,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }

        Spacer(Modifier.height(6.dp))

        // ---- the photo, always at the bottom
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 3.dp)
                .glass(shape = RoundedCornerShape(12.dp), tint = GlassTint.PANEL)
                .clickable { onSelect(null) }
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(THUMB)
                    .clip(RoundedCornerShape(7.dp))
                    .background(FlowBlack),
            ) {
                if (baseThumb != null) {
                    val baseImg = remember(baseThumb) { baseThumb.asImageBitmap() }
                    Image(
                        bitmap = baseImg,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Medium,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .size(17.dp)
                        .clip(CircleShape)
                        .background(FlowBlack.copy(alpha = 0.66f)),
                    contentAlignment = Alignment.Center,
                ) {
                    LockGlyph(tint = FlowCream)
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.layers_background),
                    color = if (state.selectedLayerId == null) FlowText else FlowTextDim,
                    style = MaterialTheme.typography.labelMedium,
                    fontSize = 11.sp,
                )
                Text(
                    text = stringResource(R.string.layers_base_note),
                    color = FlowTextDim.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 8.sp,
                )
            }
            if (state.selectedLayerId == null) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(FlowCream),
                )
            }
        }

        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.layers_hint),
            color = FlowTextDim.copy(alpha = 0.55f),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 8.sp,
            lineHeight = 11.sp,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun LayerRow(
    layer: PhotoLayer,
    thumb: Bitmap?,
    selected: Boolean,
    hasMask: Boolean,
    isTop: Boolean,
    isBottom: Boolean,
    onClick: () -> Unit,
    onPickContent: () -> Unit,
    onToggleVisible: () -> Unit,
    onToggleLock: () -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onDelete: () -> Unit,
    onOpacityChange: (Float) -> Unit,
    onBlendModeChange: (LayerBlendMode) -> Unit,
    onEditMask: () -> Unit,
    onClearMask: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 3.dp)
            .glass(
                shape = RoundedCornerShape(12.dp),
                tint = if (selected) GlassTint.ACTIVE else GlassTint.PANEL,
                rimAlpha = if (selected) 0.42f else 0.18f,
            )
            // An empty layer has nothing to select, so a tap on it opens the
            // picker; a filled layer selects/deselects so the user can edit it
            // in the tabs or fade its opacity right here.
            .clickable(onClick = if (layer.content == LayerContent.EMPTY) onPickContent else onClick)
            .padding(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(THUMB)
                    .clip(RoundedCornerShape(7.dp))
                    .background(FlowBlack)
                    // Tapping the thumbnail changes what the layer holds;
                    // the eye and lock sit on top with their own targets.
                    .clickable(onClick = onPickContent),
            ) {
                if (thumb != null) {
                    val thumbImg = remember(thumb) { thumb.asImageBitmap() }
                    Image(
                        bitmap = thumbImg,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Medium,
                        modifier = Modifier.fillMaxSize(),
                        alpha = if (layer.visible) 1f else 0.30f,
                    )
                }
                // eye
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(2.dp)
                        .size(17.dp)
                        .clip(CircleShape)
                        .background(FlowBlack.copy(alpha = 0.66f))
                        .clickable(onClick = onToggleVisible),
                    contentAlignment = Alignment.Center,
                ) {
                    EyeGlyph(
                        open = layer.visible,
                        tint = if (layer.visible) FlowCream else FlowTextDim,
                    )
                }
                // lock
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .size(17.dp)
                        .clip(CircleShape)
                        .background(FlowBlack.copy(alpha = 0.66f))
                        .clickable(onClick = onToggleLock),
                    contentAlignment = Alignment.Center,
                ) {
                    LockGlyph(tint = if (layer.locked) FlowCream else FlowTextDim.copy(alpha = 0.65f))
                }
            }

            Spacer(Modifier.width(10.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    text = layer.displayName,
                    color = if (layer.visible) FlowText else FlowTextDim,
                    style = MaterialTheme.typography.labelMedium,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val maskBadge = stringResource(R.string.v19_layer_mask_badge)
                val subtitle = when {
                    layer.content == LayerContent.EMPTY -> stringResource(R.string.layers_tap_to_fill)
                    else -> buildString {
                        append(layer.content.label.uppercase())
                        if (!layer.blendMode.isNormal) {
                            append(" · ")
                            append(layer.blendMode.label.uppercase())
                        }
                        if (layer.opacity < 0.995f) {
                            append(" · ")
                            append("${(layer.opacity * 100).toInt()}%")
                        }
                        if (hasMask) {
                            append(" · ")
                            append(maskBadge)
                        }
                    }
                }
                Text(
                    text = subtitle,
                    color = FlowCream.copy(alpha = if (hasMask) 0.85f else 0.65f),
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 8.sp,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!layer.locked) {
                if (layer.content != LayerContent.EMPTY) {
                    MaskSquare(
                        active = hasMask,
                        contentDesc = stringResource(R.string.v19_layer_mask_cd),
                        onClick = onEditMask,
                    )
                }
                IconSquare(if (isTop) null else "↑", onUp)
                IconSquare(if (isBottom) null else "↓", onDown)
                BinSquare(onDelete)
            }
        }

        // Compact active mask badge bar with quick Edit & Clear actions
        AnimatedVisibility(
            visible = hasMask && !layer.locked && layer.content != LayerContent.EMPTY,
            enter = expandVertically(LiquidMotion.expandSpec()) +
                fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
            exit = shrinkVertically(LiquidMotion.collapseSpec()) +
                fadeOut(tween(130)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, top = 6.dp)
                    .glassControl(shape = RoundedCornerShape(9.dp), tint = GlassTint.ACTIVE)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(FlowCream),
                )
                Text(
                    text = stringResource(R.string.v19_layer_mask_active),
                    color = FlowCream,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 8.5.sp,
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onEditMask),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(FlowCream.copy(alpha = 0.18f))
                        .border(0.75.dp, FlowCream.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                        .clickable(onClick = onEditMask)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = stringResource(R.string.v19_layer_mask_edit),
                        color = FlowCream,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 7.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.35f))
                        .border(0.75.dp, FlowLine, RoundedCornerShape(999.dp))
                        .clickable(onClick = onClearMask)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = stringResource(R.string.v19_layer_mask_clear),
                        color = FlowTextDim,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 7.5.sp,
                        letterSpacing = 0.5.sp,
                    )
                }
            }
        }

        // Inline blend mode + opacity controls for any selected non-empty layer.
        AnimatedVisibility(
            visible = selected && layer.content != LayerContent.EMPTY && !layer.locked,
            enter = expandVertically(LiquidMotion.expandSpec()) +
                fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
            exit = shrinkVertically(LiquidMotion.collapseSpec()) +
                fadeOut(tween(130)),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val latestOnOpacity by rememberUpdatedState(onOpacityChange)
                Spacer(Modifier.height(6.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(LayerBlendMode.entries, key = { it.name }) { mode ->
                        val active = layer.blendMode == mode
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) FlowCream else FlowElevated)
                                .border(
                                    1.dp,
                                    if (active) FlowCream else FlowLine,
                                    RoundedCornerShape(999.dp),
                                )
                                .clickable { onBlendModeChange(mode) }
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = mode.label.uppercase(),
                                color = if (active) Color.Black else FlowTextDim,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 8.sp,
                                letterSpacing = 0.5.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 4.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.layers_opacity),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 8.sp,
                        letterSpacing = 1.sp,
                        color = FlowTextDim,
                        modifier = Modifier
                            .width(62.dp)
                            .pointerInput(Unit) {
                                detectTapGestures(onDoubleTap = { latestOnOpacity(1f) })
                            },
                    )
                    androidx.compose.material3.Slider(
                        value = layer.opacity.coerceIn(0f, 1f),
                        onValueChange = onOpacityChange,
                        valueRange = 0f..1f,
                        colors = androidx.compose.material3.SliderDefaults.colors(
                            thumbColor = FlowCream,
                            activeTrackColor = FlowCream.copy(alpha = 0.85f),
                            inactiveTrackColor = FlowLine,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${(layer.opacity * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        color = FlowCream,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .width(34.dp)
                            .pointerInput(Unit) {
                                detectTapGestures(onDoubleTap = { latestOnOpacity(1f) })
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun MaskSquare(
    active: Boolean,
    contentDesc: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .padding(start = 3.dp)
            .size(26.dp)
            .glassControl(
                shape = RoundedCornerShape(7.dp),
                tint = if (active) GlassTint.ACTIVE else GlassTint.CONTROL,
            )
            .then(
                if (active) {
                    Modifier.border(
                        1.dp,
                        FlowCream.copy(alpha = 0.65f),
                        RoundedCornerShape(7.dp),
                    )
                } else {
                    Modifier
                },
            )
            .semantics { contentDescription = contentDesc }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(12.dp)) {
            val w = size.minDimension * 0.11f
            val tint = if (active) FlowCream else FlowTextDim
            drawRoundRect(
                color = tint,
                topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.08f, size.height * 0.14f),
                size = androidx.compose.ui.geometry.Size(size.width * 0.84f, size.height * 0.72f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.18f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = w),
            )
            if (active) {
                drawCircle(
                    color = tint,
                    radius = size.minDimension * 0.18f,
                )
            } else {
                drawCircle(
                    color = tint,
                    radius = size.minDimension * 0.18f,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = w),
                )
            }
        }
    }
}

@Composable
private fun IconSquare(label: String?, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(start = 3.dp)
            .size(26.dp)
            .glassControl(shape = RoundedCornerShape(7.dp), tint = GlassTint.CONTROL)
            .clickable(enabled = label != null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label ?: "",
            color = if (label != null) FlowTextDim else Color.Transparent,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun BinSquare(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(start = 3.dp)
            .size(26.dp)
            .glassControl(shape = RoundedCornerShape(7.dp), tint = GlassTint.CONTROL)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(11.dp)) {
            val w = size.minDimension * 0.11f
            val c = FlowTextDim
            drawLine(c, androidx.compose.ui.geometry.Offset(0f, size.height * 0.22f),
                androidx.compose.ui.geometry.Offset(size.width, size.height * 0.22f), strokeWidth = w)
            drawLine(c, androidx.compose.ui.geometry.Offset(size.width * 0.34f, size.height * 0.22f),
                androidx.compose.ui.geometry.Offset(size.width * 0.34f, size.height * 0.10f), strokeWidth = w)
            drawLine(c, androidx.compose.ui.geometry.Offset(size.width * 0.66f, size.height * 0.22f),
                androidx.compose.ui.geometry.Offset(size.width * 0.66f, size.height * 0.10f), strokeWidth = w)
            drawLine(c, androidx.compose.ui.geometry.Offset(size.width * 0.34f, size.height * 0.10f),
                androidx.compose.ui.geometry.Offset(size.width * 0.66f, size.height * 0.10f), strokeWidth = w)
            drawLine(c, androidx.compose.ui.geometry.Offset(size.width * 0.16f, size.height * 0.22f),
                androidx.compose.ui.geometry.Offset(size.width * 0.24f, size.height), strokeWidth = w)
            drawLine(c, androidx.compose.ui.geometry.Offset(size.width * 0.84f, size.height * 0.22f),
                androidx.compose.ui.geometry.Offset(size.width * 0.76f, size.height), strokeWidth = w)
            drawLine(c, androidx.compose.ui.geometry.Offset(size.width * 0.24f, size.height),
                androidx.compose.ui.geometry.Offset(size.width * 0.76f, size.height), strokeWidth = w)
        }
    }
}

/** Modal content picker shown when a layer is added or its body is tapped. */
@Composable
fun LayerContentPicker(
    layer: PhotoLayer,
    onPick: (LayerContent) -> Unit,
    onDismiss: () -> Unit,
    backdrop: android.graphics.Bitmap? = null,
) {
    androidx.compose.ui.window.Dialog(
            onDismissRequest = onDismiss,
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
        androidx.compose.foundation.layout.Box(
            // widthIn first, then 90%: the cap has to be in the constraint chain
            // before the fraction is resolved, otherwise it does nothing.
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth(0.90f),
            contentAlignment = Alignment.Center,
        ) {
        FrostedPanel(
            backdrop = backdrop,
            shape = RoundedCornerShape(22.dp),
            frost = Frost.MEDIUM,
            padding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.layers_choose),
                color = FlowText,
                style = MaterialTheme.typography.labelMedium,
                fontSize = 12.sp,
                letterSpacing = 0.5.sp,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            val options = listOf(
                LayerContent.CUBE to stringResource(R.string.layers_kind_cube),
                LayerContent.COLOUR to stringResource(R.string.layers_kind_colour),
                LayerContent.EFFECT to stringResource(R.string.layers_kind_effect),
                LayerContent.TEXT to stringResource(R.string.layers_kind_text),
                LayerContent.STICKER to stringResource(R.string.layers_kind_sticker),
            )
            options.forEach { (content, label) ->
                val optInteraction = remember { MutableInteractionSource() }
                val optPress = rememberLiquidPressState(optInteraction, maxScale = 0.97f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .graphicsLayer {
                            scaleX = optPress.scale
                            scaleY = optPress.scale
                        }
                        .glassControl(
                            shape = RoundedCornerShape(13.dp),
                            tint = if (layer.content == content) GlassTint.ACTIVE else GlassTint.PANEL,
                        )
                        .clickable(
                            interactionSource = optInteraction,
                            indication = null,
                            onClick = { onPick(content) },
                        )
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(kindColor(content)),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = label,
                        color = FlowText,
                        style = MaterialTheme.typography.labelMedium,
                        fontSize = 12.sp,
                    )
                }
            }

            if (layer.content != LayerContent.EMPTY) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.layers_clear),
                    color = FlowTextDim,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onPick(LayerContent.EMPTY) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
        }
        }
    }
}

private fun kindColor(content: LayerContent): Color = when (content) {
    LayerContent.EMPTY -> FlowLine
    LayerContent.CUBE -> Color(0xFFD67A68)
    LayerContent.COLOUR -> Color(0xFF6BB6FF)
    LayerContent.EFFECT -> Color(0xFF8E5BD0)
    LayerContent.TEXT -> Color(0xFFEDE7DC)
    LayerContent.STICKER -> Color(0xFFE08A3C)
}

@Composable
private fun EyeGlyph(open: Boolean, tint: Color) {
    Box(
        Modifier
            .size(10.dp)
            .drawWithCache {
                val w = size.minDimension * 0.10f
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(0f, size.height / 2f)
                    cubicTo(
                        size.width * 0.25f, 0f,
                        size.width * 0.75f, 0f,
                        size.width, size.height / 2f,
                    )
                    cubicTo(
                        size.width * 0.75f, size.height,
                        size.width * 0.25f, size.height,
                        0f, size.height / 2f,
                    )
                }
                val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = w)
                onDrawBehind {
                    if (open) {
                        drawPath(path, tint, style = stroke)
                        drawCircle(tint, radius = size.minDimension * 0.12f)
                    } else {
                        drawPath(path, tint.copy(alpha = 0.45f), style = stroke)
                        drawLine(
                            tint,
                            androidx.compose.ui.geometry.Offset(0f, size.height),
                            androidx.compose.ui.geometry.Offset(size.width, 0f),
                            strokeWidth = w * 1.4f,
                        )
                    }
                }
            },
    )
}

@Composable
private fun LockGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(9.dp)) {
        val w = size.minDimension * 0.11f
        drawRect(
            tint,
            topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.18f, size.height * 0.48f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.64f, size.height * 0.46f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = w),
        )
        drawArc(
            color = tint,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.30f, size.height * 0.14f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.40f, size.height * 0.42f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = w),
        )
    }
}

@Composable
private fun LayersStackGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(15.dp)) {
        val s = size.minDimension
        val w = s * 0.08f
        repeat(3) { i ->
            val y = s * (0.26f + i * 0.22f)
            drawLine(tint, androidx.compose.ui.geometry.Offset(s * 0.5f, y),
                androidx.compose.ui.geometry.Offset(s * 0.88f, y + s * 0.11f),
                strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(tint, androidx.compose.ui.geometry.Offset(s * 0.5f, y),
                androidx.compose.ui.geometry.Offset(s * 0.12f, y + s * 0.11f),
                strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(tint, androidx.compose.ui.geometry.Offset(s * 0.12f, y + s * 0.11f),
                androidx.compose.ui.geometry.Offset(s * 0.5f, y + s * 0.22f),
                strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(tint, androidx.compose.ui.geometry.Offset(s * 0.88f, y + s * 0.11f),
                androidx.compose.ui.geometry.Offset(s * 0.5f, y + s * 0.22f),
                strokeWidth = w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
    }
}
