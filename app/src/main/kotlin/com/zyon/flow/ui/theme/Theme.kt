/**
 * Flow — open-source photo editor.
 * Theme: Charcoal Editorial Darkroom — neutral charcoal surfaces, crisp 1dp
 * hairlines (#474747), pure white primary actions, Playfair editorial headlines,
 * Red Hat Text body and Red Hat Mono technical readouts.
 */

package com.zyon.flow.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.zyon.flow.R

// Neutral charcoal darkroom surface ramp (Stitch editorial palette).
val FlowCanvas = Color(0xFF0E0E0E)       // surface-container-lowest (editor canvas, dark pills)
val FlowBlack = Color(0xFF131313)        // background / surface
val FlowSurface = Color(0xFF1B1B1B)      // surface-container-low (cards, nav dock, buttons)
val FlowElevated = Color(0xFF1F1F1F)     // surface-container (tiles inside cards)
val FlowRaised = Color(0xFF2A2A2A)       // surface-container-high (active nav pill, slider track)
val FlowHighest = Color(0xFF353535)      // surface-container-highest
val FlowLine = Color(0xFF474747)         // outline-variant (crisp 1dp hairline)
val FlowOutline = Color(0xFF919191)      // outline (muted mono captions, placeholders)
val FlowCream = Color(0xFFFFFFFF)        // primary (pure white editorial highlight & CTAs)
val FlowOnPrimary = Color(0xFF1B1B1B)    // on-primary (dark ink on white controls)
val FlowPrimaryTrack = Color(0xFFD4D4D4) // primary-container (slider fill)
val FlowText = Color(0xFFE2E2E2)         // on-surface (primary text)
val FlowTextDim = Color(0xFFC6C6C6)      // on-surface-variant (secondary text)
val FlowDanger = Color(0xFFFFB4AB)       // error
val FlowAccent = Color(0xFFE2E2E2)       // tertiary

// Optical darkroom glass tokens shared across LiquidGlass, Glass, and FrostedGlass.
val FlowGlassSmoke = Color(0xFF141517)       // smoked darkroom glass base
val FlowGlassRimTop = Color(0xFFFFFFFF)      // upper specular catchlight
val FlowGlassRimBottom = Color(0xFFDCE6FF)   // subtle cool lower reflection
val FlowGlassSheen = Color(0xFFF2F6FF)       // cool-white optical sheen

private val FlowScheme = darkColorScheme(
    primary = FlowCream,
    onPrimary = FlowOnPrimary,
    primaryContainer = FlowPrimaryTrack,
    onPrimaryContainer = Color.Black,
    secondary = FlowTextDim,
    onSecondary = FlowOnPrimary,
    secondaryContainer = FlowLine,
    onSecondaryContainer = FlowText,
    tertiary = FlowAccent,
    onTertiary = FlowOnPrimary,
    background = FlowBlack,
    onBackground = FlowText,
    surface = FlowBlack,
    onSurface = FlowText,
    surfaceVariant = FlowLine,
    onSurfaceVariant = FlowTextDim,
    outline = FlowOutline,
    outlineVariant = FlowLine,
    error = FlowDanger,
    onError = Color(0xFF690005),
)

val FlowHeadline = FontFamily(
    Font(R.font.playfair_semibold, FontWeight.Normal),
    Font(R.font.playfair_semibold, FontWeight.Medium),
    Font(R.font.playfair_semibold, FontWeight.SemiBold),
    Font(R.font.playfair_semibold, FontWeight.Bold),
)

val FlowSans = FontFamily(
    Font(R.font.redhat_text_regular, FontWeight.Normal),
    Font(R.font.redhat_text_semibold, FontWeight.Medium),
    Font(R.font.redhat_text_semibold, FontWeight.SemiBold),
    Font(R.font.redhat_text_semibold, FontWeight.Bold),
)

val FlowMono = FontFamily(
    Font(R.font.redhat_mono_medium, FontWeight.Normal),
    Font(R.font.redhat_mono_medium, FontWeight.Medium),
    Font(R.font.redhat_mono_medium, FontWeight.SemiBold),
    Font(R.font.redhat_mono_medium, FontWeight.Bold),
)

// Kept as alias so existing call sites stay source-compatible.
val Inter = FlowSans

private fun TextStyle.headlineStyle(size: Int, line: Int, spacing: Double) = copy(
    fontFamily = FlowHeadline,
    fontWeight = FontWeight.SemiBold,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = spacing.sp,
)

private fun TextStyle.sansStyle(weight: FontWeight, spacing: Double = 0.0) = copy(
    fontFamily = FlowSans,
    fontWeight = weight,
    letterSpacing = spacing.sp,
)

val FlowTypography = Typography().run {
    Typography(
        displayLarge = displayLarge.headlineStyle(40, 44, -0.5),
        displayMedium = displayMedium.headlineStyle(30, 34, -0.3),
        displaySmall = displaySmall.headlineStyle(26, 32, -0.2),
        headlineLarge = headlineLarge.headlineStyle(34, 40, -0.3),
        headlineMedium = headlineMedium.headlineStyle(26, 32, -0.2),
        headlineSmall = headlineSmall.headlineStyle(22, 28, -0.15),
        titleLarge = titleLarge.sansStyle(FontWeight.SemiBold, 0.0),
        titleMedium = titleMedium.sansStyle(FontWeight.SemiBold, 0.0),
        titleSmall = titleSmall.sansStyle(FontWeight.SemiBold, 0.1),
        bodyLarge = bodyLarge.sansStyle(FontWeight.Normal, 0.0),
        bodyMedium = bodyMedium.sansStyle(FontWeight.Normal, 0.1),
        bodySmall = bodySmall.sansStyle(FontWeight.Normal, 0.1),
        labelLarge = labelLarge.sansStyle(FontWeight.SemiBold, 0.2),
        labelMedium = labelMedium.sansStyle(FontWeight.SemiBold, 0.4),
        labelSmall = labelSmall.sansStyle(FontWeight.Medium, 0.6),
    )
}

@Composable
fun FlowTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FlowScheme,
        typography = FlowTypography,
        content = content,
    )
}
