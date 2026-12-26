/**
 * Flow — smoked darkroom glass surfaces.
 *
 * Designed to pair seamlessly with Flow's refractive Liquid Glass chrome:
 * translucent dark smoked charcoal gradients, a luminous top-edge specular
 * hairline, and soft ambient shadow — preserving high contrast for sliders,
 * curves, color wheels, and typography over bright photographs.
 *
 * Brushes for standard tints and rim alphas are pre-allocated at top level
 * so recompositions never recreate gradient arrays.
 */

package com.zyon.flow.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** How prominent a smoked glass surface is. */
enum class GlassTint {
    /** Panels, cards, and trays that hold dense editing controls. */
    PANEL,

    /** Small controls and chips sitting on top of panels or the editor. */
    CONTROL,

    /** The chosen option in a group. */
    ACTIVE,
}

private val PanelSmokedFill = Brush.verticalGradient(
    colorStops = arrayOf(
        0.0f to Color(0xFF232428).copy(alpha = 0.86f),
        0.14f to FlowSurface.copy(alpha = 0.88f),
        1.0f to FlowCanvas.copy(alpha = 0.93f),
    ),
)

private val ControlSmokedFill = Brush.verticalGradient(
    colorStops = arrayOf(
        0.0f to Color(0xFF2A2B30).copy(alpha = 0.82f),
        0.35f to FlowElevated.copy(alpha = 0.84f),
        1.0f to FlowGlassSmoke.copy(alpha = 0.90f),
    ),
)

private val ActiveSmokedFill = Brush.verticalGradient(
    colorStops = arrayOf(
        0.0f to Color(0xFF3E4047).copy(alpha = 0.90f),
        0.45f to FlowRaised.copy(alpha = 0.90f),
        1.0f to Color(0xFF212226).copy(alpha = 0.94f),
    ),
)

private val ActiveSpecularRim = Brush.verticalGradient(
    colorStops = arrayOf(
        0.0f to FlowGlassRimTop.copy(alpha = 0.62f),
        0.45f to FlowLine.copy(alpha = 0.24f),
        1.0f to FlowGlassRimBottom.copy(alpha = 0.34f),
    ),
)

private fun buildSpecularRimBrush(tint: GlassTint, rimAlpha: Float): Brush {
    val topAlpha = when (tint) {
        GlassTint.PANEL -> (rimAlpha + 0.08f).coerceIn(0.16f, 0.42f)
        GlassTint.CONTROL -> (rimAlpha + 0.12f).coerceIn(0.20f, 0.46f)
        GlassTint.ACTIVE -> return ActiveSpecularRim
    }
    val midAlpha = (topAlpha * 0.32f).coerceAtLeast(0.06f)
    val bottomAlpha = (topAlpha * 0.50f).coerceAtLeast(0.10f)
    return Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to FlowGlassRimTop.copy(alpha = topAlpha),
            0.45f to FlowLine.copy(alpha = midAlpha),
            1.0f to FlowGlassRimBottom.copy(alpha = bottomAlpha),
        ),
    )
}

private val PanelSpecularRim20 = buildSpecularRimBrush(GlassTint.PANEL, 0.20f)
private val PanelSpecularRim24 = buildSpecularRimBrush(GlassTint.PANEL, 0.24f)
private val ControlSpecularRim20 = buildSpecularRimBrush(GlassTint.CONTROL, 0.20f)
private val ControlSpecularRim22 = buildSpecularRimBrush(GlassTint.CONTROL, 0.22f)

private val GlassShadowAmbient = Color.Black.copy(alpha = 0.68f)
private val GlassShadowSpot = Color.Black.copy(alpha = 0.82f)
private val ControlShadowAmbient = Color.Black.copy(alpha = 0.58f)
private val ControlShadowSpot = Color.Black.copy(alpha = 0.72f)

private fun smokedFillBrush(tint: GlassTint): Brush = when (tint) {
    GlassTint.PANEL -> PanelSmokedFill
    GlassTint.CONTROL -> ControlSmokedFill
    GlassTint.ACTIVE -> ActiveSmokedFill
}

private fun specularRimBrush(tint: GlassTint, rimAlpha: Float): Brush = when (tint) {
    GlassTint.ACTIVE -> ActiveSpecularRim
    GlassTint.PANEL -> when (rimAlpha) {
        0.20f -> PanelSpecularRim20
        0.24f -> PanelSpecularRim24
        else -> buildSpecularRimBrush(tint, rimAlpha)
    }
    GlassTint.CONTROL -> when (rimAlpha) {
        0.20f -> ControlSpecularRim20
        0.22f -> ControlSpecularRim22
        else -> buildSpecularRimBrush(tint, rimAlpha)
    }
}

/**
 * A translucent dark smoked glass surface with a luminous top specular hairline
 * and soft depth shadow.
 */
fun Modifier.glass(
    shape: Shape = RoundedCornerShape(14.dp),
    tint: GlassTint = GlassTint.PANEL,
    elevation: Dp = 0.dp,
    rimAlpha: Float = 0.20f,
): Modifier = this
    .then(
        if (elevation > 0.dp) {
            Modifier.shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = GlassShadowAmbient,
                spotColor = GlassShadowSpot,
            )
        } else {
            Modifier
        },
    )
    .clip(shape)
    .background(smokedFillBrush(tint))
    .border(width = 1.dp, brush = specularRimBrush(tint, rimAlpha), shape = shape)

/** Same smoked glass surface, tuned for pill-shaped buttons and small controls. */
fun Modifier.glassControl(
    shape: Shape = RoundedCornerShape(12.dp),
    tint: GlassTint = GlassTint.CONTROL,
    elevation: Dp = 0.dp,
): Modifier = this
    .then(
        if (elevation > 0.dp) {
            Modifier.shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = ControlShadowAmbient,
                spotColor = ControlShadowSpot,
            )
        } else {
            Modifier
        },
    )
    .clip(shape)
    .background(smokedFillBrush(tint))
    .border(width = 1.dp, brush = specularRimBrush(tint, rimAlpha = 0.22f), shape = shape)

/** The translucent smoked darkroom glass container used by editing panels and trays. */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
    tint: GlassTint = GlassTint.PANEL,
    padding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .glass(shape = shape, tint = tint, elevation = 12.dp, rimAlpha = 0.24f)
            .padding(padding),
        content = content,
    )
}
