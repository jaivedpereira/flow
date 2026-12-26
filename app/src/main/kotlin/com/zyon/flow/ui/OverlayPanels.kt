/**
 * Flow — mask shape picker, text editor, sticker picker and batch export.
 */

package com.zyon.flow.ui

import com.zyon.flow.R

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyon.flow.edit.FontEntry
import com.zyon.flow.edit.MaskGeometry
import com.zyon.flow.edit.MaskShape
import com.zyon.flow.edit.Overlays
import com.zyon.flow.edit.StickerLayer
import com.zyon.flow.edit.StickerPalette
import com.zyon.flow.edit.TextLayer
import com.zyon.flow.edit.TextStyle
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowElevated
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import com.zyon.flow.ui.theme.LiquidMotion

/** Shape chooser shown above the mask tools. */
@Composable
fun MaskShapeRow(
    shape: MaskShape,
    geometry: MaskGeometry,
    additive: Boolean,
    rangeMin: Float,
    rangeMax: Float,
    rangeHue: Float,
    rangeTolerance: Float,
    onShape: (MaskShape) -> Unit,
    onGeometry: (MaskGeometry) -> Unit,
    onAdditive: (Boolean) -> Unit,
    onRange: (Float, Float) -> Unit,
    onHue: (Float) -> Unit,
    onTolerance: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.effects_shape),
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.sp,
                letterSpacing = 1.2.sp,
                color = FlowTextDim,
                modifier = Modifier.width(46.dp),
            )
            MaskShape.entries.forEach { s ->
                val active = s == shape
                val chipBg by animateColorAsState(
                    targetValue = if (active) FlowCream else FlowElevated.copy(alpha = 0.85f),
                    animationSpec = LiquidMotion.expandSpec(),
                    label = "maskShapeChipBg",
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(chipBg)
                        .border(1.dp, if (active) FlowCream else FlowLine.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                        .clickable { onShape(s) }
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = s.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 8.sp,
                        letterSpacing = 0.6.sp,
                        color = if (active) Color.Black else FlowTextDim,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = shape == MaskShape.LUMA,
            enter = expandVertically(LiquidMotion.expandSpec()) + fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
            exit = shrinkVertically(LiquidMotion.collapseSpec()) + fadeOut(tween(130)),
        ) {
            Column(Modifier.fillMaxWidth()) {
                SliderRow(stringResource(R.string.effects_min_luma), rangeMin, 0f..1f) { onRange(it, rangeMax) }
                SliderRow(stringResource(R.string.effects_max_luma), rangeMax, 0f..1f) { onRange(rangeMin, it) }
            }
        }
        AnimatedVisibility(
            visible = shape == MaskShape.COLOUR,
            enter = expandVertically(LiquidMotion.expandSpec()) + fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
            exit = shrinkVertically(LiquidMotion.collapseSpec()) + fadeOut(tween(130)),
        ) {
            Column(Modifier.fillMaxWidth()) {
                SliderRow(stringResource(R.string.hsl_hue), rangeHue.coerceIn(0f, 360f), 0f..360f) { onHue(it) }
                SliderRow(stringResource(R.string.effects_range), rangeTolerance.coerceIn(4f, 180f), 4f..180f) { onTolerance(it) }
            }
        }
        AnimatedVisibility(
            visible = shape != MaskShape.BRUSH && shape != MaskShape.LUMA && shape != MaskShape.COLOUR,
            enter = expandVertically(LiquidMotion.expandSpec()) + fadeIn(tween(LiquidMotion.FastFadeDurationMs)),
            exit = shrinkVertically(LiquidMotion.collapseSpec()) + fadeOut(tween(130)),
        ) {
            Column(Modifier.fillMaxWidth()) {
                SliderRow(stringResource(R.string.effects_feather), geometry.feather, 0f..1f, resetValue = 0.35f) {
                    onGeometry(geometry.copy(feather = it))
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 2.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(FlowElevated)
                                .border(1.dp, FlowLine, RoundedCornerShape(999.dp))
                                .clickable { onGeometry(geometry.copy(invert = !geometry.invert)) }
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = if (geometry.invert) {
                                    stringResource(R.string.effects_inverted)
                                } else {
                                    stringResource(R.string.effects_invert)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 8.sp,
                                letterSpacing = 0.8.sp,
                                color = if (geometry.invert) FlowCream else FlowTextDim,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (additive) FlowCream else FlowElevated)
                                .border(1.dp, if (additive) FlowCream else FlowLine, RoundedCornerShape(999.dp))
                                .clickable { onAdditive(!additive) }
                                .padding(horizontal = 11.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = if (additive) {
                                    stringResource(R.string.effects_adding)
                                } else {
                                    stringResource(R.string.effects_replacing)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 8.sp,
                                letterSpacing = 0.8.sp,
                                color = if (additive) Color.Black else FlowTextDim,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    resetValue: Float? = null,
    onChange: (Float) -> Unit,
) {
    val latestOnChange by rememberUpdatedState(onChange)
    val latestReset by rememberUpdatedState(resetValue)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.sp,
            letterSpacing = 1.2.sp,
            color = FlowTextDim,
            modifier = Modifier
                .width(74.dp)
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { latestReset?.let { latestOnChange(it) } })
                },
        )
        androidx.compose.material3.Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = FlowCream,
                activeTrackColor = FlowCream.copy(alpha = 0.85f),
                inactiveTrackColor = FlowLine,
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = if (range.endInclusive <= 1.05f) "${(value * 100).toInt()}" else value.toInt().toString(),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            color = FlowCream,
            textAlign = TextAlign.End,
            modifier = Modifier
                .width(34.dp)
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { latestReset?.let { latestOnChange(it) } })
                },
        )
    }
}

/** Text layer list plus the editor for the selected layer. */
@Composable
fun TextPanel(
    overlays: Overlays,
    selectedId: Long?,
    fonts: List<FontEntry>,
    onSelect: (Long) -> Unit,
    onChange: (Overlays) -> Unit,
    onImportFont: () -> Unit,
    onDeleteFont: (FontEntry) -> Unit,
    modifier: Modifier = Modifier,
    singleLayerMode: Boolean = false,
) {
    val layer = overlays.texts.firstOrNull { it.id == selectedId } ?: overlays.texts.firstOrNull()

    fun update(l: TextLayer) {
        onChange(overlays.copy(texts = overlays.texts.map { if (it.id == l.id) l else it }))
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 300.dp)
            .verticalScroll(rememberScrollState())
            .padding(top = 8.dp, bottom = 6.dp),
    ) {
        if (!singleLayerMode) {
            // add / select
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Chip(stringResource(R.string.text_add), active = true) {
                        val id = overlays.nextTextId()
                        val fresh = TextLayer(id = id, text = "FLOW")
                        onChange(overlays.copy(texts = overlays.texts + fresh))
                        onSelect(id)
                    }
                }
                items(overlays.texts, key = { it.id }) { t ->
                    Chip(t.text.take(8).ifBlank { "—" }, active = t.id == layer?.id) {
                        onSelect(t.id)
                    }
                }
            }
        }

        if (layer == null) {
            Text(
                text = stringResource(R.string.text_empty_hint),
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.sp,
                color = FlowTextDim,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
            )
            return@Column
        }

        if (!singleLayerMode) Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = layer.text,
            onValueChange = { update(layer.copy(text = it)) },
            singleLine = true,
            label = { Text(stringResource(R.string.text_caption), fontSize = 11.sp) },
            colors = TextFieldDefaults.colors(
                focusedTextColor = FlowText,
                unfocusedTextColor = FlowText,
                focusedContainerColor = FlowElevated,
                unfocusedContainerColor = FlowElevated,
                focusedIndicatorColor = FlowCream,
                unfocusedIndicatorColor = FlowLine,
                cursorColor = FlowCream,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        )

        Spacer(Modifier.height(6.dp))

        // fonts: built-in families plus anything the user imported
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Chip(stringResource(R.string.text_add_font), active = false) { onImportFont() }
            }
            items(fonts, key = { it.name + (it.file ?: "") }) { f ->
                val active = if (f.file == null) {
                    layer.fontFile == null &&
                        layer.style == when (f.name) {
                            "Serif" -> TextStyle.SERIF
                            "Mono" -> TextStyle.MONO
                            else -> TextStyle.SANS
                        }
                } else {
                    layer.fontFile == f.file
                }
                Box {
                    Chip(f.name, active = active) {
                        update(
                            if (f.file == null) {
                                layer.copy(
                                    fontFile = null,
                                    style = when (f.name) {
                                        "Serif" -> TextStyle.SERIF
                                        "Mono" -> TextStyle.MONO
                                        else -> TextStyle.SANS
                                    },
                                )
                            } else {
                                layer.copy(fontFile = f.file)
                            },
                        )
                    }
                }
            }
            item { Chip("BOLD", active = layer.bold) { update(layer.copy(bold = !layer.bold)) } }
            item { Chip("SHADOW", active = layer.shadow) { update(layer.copy(shadow = !layer.shadow)) } }
        }

        // Manage imported fonts
        if (fonts.any { it.file != null }) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(fonts.filter { it.file != null }, key = { "del_" + (it.file ?: "") }) { f ->
                    Chip("✕ " + f.name.take(10), active = false) { onDeleteFont(f) }
                }
            }
        }

        SliderRow(stringResource(R.string.text_size), layer.size, 0.02f..0.30f, resetValue = 0.08f) { update(layer.copy(size = it)) }
        SliderRow(stringResource(R.string.text_track), layer.letterSpacing, 0f..0.5f, resetValue = 0.15f) { update(layer.copy(letterSpacing = it)) }
        SliderRow("Y", layer.y, 0.05f..0.95f, resetValue = 0.85f) { update(layer.copy(y = it)) }
        SliderRow("X", layer.x, 0.05f..0.95f, resetValue = 0.5f) { update(layer.copy(x = it)) }
        SliderRow(stringResource(R.string.text_rotate), layer.rotation, -45f..45f, resetValue = 0f) { update(layer.copy(rotation = it)) }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Chip("WHITE", active = layer.color == 0xFFFFFFFF.toInt()) {
                update(layer.copy(color = 0xFFFFFFFF.toInt()))
            }
            Chip("BLACK", active = layer.color == 0xFF000000.toInt()) {
                update(layer.copy(color = 0xFF000000.toInt()))
            }
            Chip("CREAM", active = layer.color == 0xFFEDE7DC.toInt()) {
                update(layer.copy(color = 0xFFEDE7DC.toInt()))
            }
            Chip(stringResource(R.string.text_delete), active = false) {
                val rest = overlays.texts.filterNot { it.id == layer.id }
                onChange(overlays.copy(texts = rest))
                rest.firstOrNull()?.let { onSelect(it.id) }
            }
        }
    }
}

/** Sticker picker. */
@Composable
fun StickerPanel(
    overlays: Overlays,
    onChange: (Overlays) -> Unit,
    modifier: Modifier = Modifier,
    singleLayerMode: Boolean = false,
) {
    val activeSticker = overlays.stickers.lastOrNull()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 300.dp)
            .verticalScroll(rememberScrollState())
            .padding(top = 8.dp, bottom = 6.dp),
    ) {
        Text(
            text = stringResource(R.string.sticker_tap),
            style = MaterialTheme.typography.labelSmall,
            fontSize = 9.sp,
            letterSpacing = 1.4.sp,
            color = FlowTextDim,
            modifier = Modifier.padding(start = 20.dp, bottom = 6.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(StickerPalette, key = { it }) { glyph ->
                val selected = singleLayerMode && activeSticker?.emoji == glyph
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (selected) FlowCream else FlowElevated)
                        .border(
                            1.dp,
                            if (selected) FlowCream else FlowLine,
                            RoundedCornerShape(9.dp),
                        )
                        .clickable {
                            if (singleLayerMode && activeSticker != null) {
                                onChange(overlays.copy(stickers = listOf(activeSticker.copy(emoji = glyph))))
                            } else {
                                val n = overlays.stickers.size
                                val dx = if (n == 0) 0f else (((n % 5) - 2) * 0.045f)
                                val dy = if (n == 0) 0f else ((((n / 5) % 3) - 1) * 0.045f)
                                val s = StickerLayer(
                                    id = overlays.nextStickerId(),
                                    emoji = glyph,
                                    x = (0.5f + dx).coerceIn(0.15f, 0.85f),
                                    y = (0.5f + dy).coerceIn(0.15f, 0.85f),
                                )
                                onChange(overlays.copy(stickers = overlays.stickers + s))
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(glyph, color = if (selected) Color.Black else FlowText, fontSize = 18.sp)
                }
            }
        }

        if (activeSticker != null) {
            Spacer(Modifier.height(8.dp))
            SliderRow(
                label = stringResource(R.string.sticker_size),
                value = activeSticker.size,
                range = 0.04f..0.38f,
                resetValue = 0.14f,
            ) { sz ->
                onChange(
                    overlays.copy(
                        stickers = overlays.stickers.map {
                            if (it.id == activeSticker.id) it.copy(size = sz) else it
                        },
                    ),
                )
            }
            SliderRow(
                label = stringResource(R.string.sticker_rotate),
                value = activeSticker.rotation,
                range = -45f..45f,
                resetValue = 0f,
            ) { rot ->
                onChange(
                    overlays.copy(
                        stickers = overlays.stickers.map {
                            if (it.id == activeSticker.id) it.copy(rotation = rot) else it
                        },
                    ),
                )
            }
        }

        if (overlays.stickers.isNotEmpty() && !singleLayerMode) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.sticker_placed, overlays.stickers.size),
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 9.sp,
                    color = FlowTextDim,
                    modifier = Modifier.weight(1f),
                )
                Chip(stringResource(R.string.sticker_remove_last), active = false) {
                    onChange(overlays.copy(stickers = overlays.stickers.dropLast(1)))
                }
                Chip(stringResource(R.string.sticker_clear), active = false) {
                    onChange(overlays.copy(stickers = emptyList()))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun Chip(label: String, active: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(
        targetValue = if (active) FlowCream else FlowElevated.copy(alpha = 0.85f),
        animationSpec = LiquidMotion.expandSpec(),
        label = "overlayChipBg",
    )
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .border(1.dp, if (active) FlowCream else FlowLine.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 8.sp,
            letterSpacing = 0.7.sp,
            color = if (active) Color.Black else FlowText,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
