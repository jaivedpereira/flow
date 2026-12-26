/**
 * Flow — first-run onboarding.
 *
 * Three cards, one idea each. The point is not to explain every feature; it is
 * to make the value obvious in ten seconds and to teach the three gestures that
 * are otherwise impossible to discover (long-press compare, brush mask, drag text).
 */

package com.zyon.flow.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyon.flow.R
import com.zyon.flow.edit.AppLanguage
import com.zyon.flow.edit.AppLocale
import com.zyon.flow.ui.theme.DarkroomAmbientBackdrop
import com.zyon.flow.ui.theme.FlowCanvas
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowGlassRimTop
import com.zyon.flow.ui.theme.FlowLiquidGlassDefaults
import com.zyon.flow.ui.theme.FlowMono
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import com.zyon.flow.ui.theme.GlassTint
import com.zyon.flow.ui.theme.LiquidGlassBar
import com.zyon.flow.ui.theme.LiquidGlassPill
import com.zyon.flow.ui.theme.LiquidGlassScope
import com.zyon.flow.ui.theme.LiquidGlassSurface
import com.zyon.flow.ui.theme.LiquidMotion
import com.zyon.flow.ui.theme.glass
import com.zyon.flow.ui.theme.glassControl
import com.zyon.flow.ui.theme.rememberLiquidGlassGroup
import com.zyon.flow.ui.theme.rememberLiquidPressState
import com.zyon.flow.ui.theme.sizedFor
import kotlinx.coroutines.launch
import kotlin.math.abs

private data class Slide(
    val titleRes: Int,
    val bodyRes: Int,
    val accent: List<Color>,
    val auraPrimary: Color,
    val auraSecondary: Color,
)

private val Slides = listOf(
    Slide(
        titleRes = R.string.onboard_1_title,
        bodyRes = R.string.onboard_1_body,
        accent = listOf(Color(0xFFF7E2CE), Color(0xFFD67A68), Color(0xFF563A6C)),
        auraPrimary = Color(0xFFD67A68),
        auraSecondary = Color(0xFF563A6C),
    ),
    Slide(
        titleRes = R.string.onboard_2_title,
        bodyRes = R.string.onboard_2_body,
        accent = listOf(Color(0xFF3E5673), Color(0xFF233346), Color(0xFF0E131B)),
        auraPrimary = Color(0xFF4A739C),
        auraSecondary = Color(0xFF1F2D3D),
    ),
    Slide(
        titleRes = R.string.onboard_3_title,
        bodyRes = R.string.onboard_3_body,
        accent = listOf(Color(0xFFEDE7DC), Color(0xFF8C7A68), Color(0xFF1E1C22)),
        auraPrimary = Color(0xFFC9B49B),
        auraSecondary = Color(0xFF4B423D),
    ),
)

@Composable
fun OnboardingScreen(
    onDone: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit = {},
) {
    val context = LocalContext.current
    val pager = rememberPagerState(pageCount = { Slides.size })
    val scope = rememberCoroutineScope()
    var activeLang by remember { mutableStateOf(AppLocale.current(context)) }
    var showLangBar by remember { mutableStateOf(false) }

    LiquidGlassScope(
        modifier = Modifier
            .fillMaxSize()
            .background(FlowCanvas),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // ---- Rich darkroom atmospheric backdrop + page-driven studio blooms for vivid refraction
            DarkroomAmbientBackdrop(intensity = 1.15f)
            OnboardingAmbientStage(pager = pager)

            // ---- Centerpiece hero carousel
            HorizontalPager(
                state = pager,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(top = 64.dp, bottom = 144.dp),
            ) { page ->
                val slide = Slides[page]

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp)
                        .graphicsLayer {
                            val absOffset = abs(pager.getOffsetDistanceInPages(page)).coerceIn(0f, 1f)
                            val contentScale = 1f - 0.08f * absOffset
                            scaleX = contentScale
                            scaleY = contentScale
                            alpha = 1f - 0.42f * absOffset
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    // Studio emblem with luminous smoked glass bezel ring
                    Box(
                        modifier = Modifier
                            .size(226.dp)
                            .graphicsLayer {
                                translationX = -pager.getOffsetDistanceInPages(page) * 38f
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(220.dp)
                                .glass(
                                    shape = CircleShape,
                                    tint = GlassTint.CONTROL,
                                    elevation = 20.dp,
                                    rimAlpha = 0.36f,
                                )
                                .padding(13.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(slide.accent))
                                    .border(
                                        width = 1.25.dp,
                                        brush = Brush.verticalGradient(
                                            listOf(
                                                FlowGlassRimTop.copy(alpha = 0.55f),
                                                Color.White.copy(alpha = 0.12f),
                                            ),
                                        ),
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                SlideGlyph(page)
                            }
                        }
                    }

                    Spacer(Modifier.height(40.dp))

                    Text(
                        text = stringResource(slide.titleRes),
                        color = FlowCream,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        lineHeight = 34.sp,
                    )

                    Spacer(Modifier.height(14.dp))

                    Text(
                        text = stringResource(slide.bodyRes),
                        color = FlowTextDim,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        lineHeight = 24.sp,
                    )
                }
            }

            // ---- Floating Liquid Glass top bar + animated language drawer
            val topGroup = rememberLiquidGlassGroup(mergeRadius = 16.dp)
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LiquidGlassSurface(
                        modifier = Modifier.height(38.dp),
                        cornerRadius = 19.dp,
                        tint = FlowLiquidGlassDefaults.ControlTint,
                        group = topGroup,
                        appearance = FlowLiquidGlassDefaults.Appearance.sizedFor(38.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                    ) {
                        AnimatedContent(
                            targetState = pager.currentPage + 1,
                            transitionSpec = {
                                fadeIn(tween(LiquidMotion.FastFadeDurationMs)) togetherWith
                                    fadeOut(tween(110))
                            },
                            label = "onboardStep",
                        ) { step ->
                            Text(
                                text = "$step / ${Slides.size}",
                                color = FlowCream,
                                fontFamily = FlowMono,
                                letterSpacing = 1.4.sp,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }

                    LiquidGlassPill(
                        onClick = { showLangBar = !showLangBar },
                        active = showLangBar,
                        height = 38.dp,
                        cornerRadius = 19.dp,
                        group = topGroup,
                        mergeRadius = 10.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = if (activeLang == AppLanguage.SYSTEM) {
                                stringResource(R.string.lang_system)
                            } else {
                                activeLang.nativeName
                            },
                            color = FlowCream,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    LiquidGlassPill(
                        onClick = onDone,
                        height = 38.dp,
                        cornerRadius = 19.dp,
                        group = topGroup,
                        mergeRadius = 10.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.onboard_skip),
                            color = FlowText,
                            style = MaterialTheme.typography.labelMedium,
                            letterSpacing = 1.2.sp,
                            fontSize = 10.sp,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showLangBar,
                    enter = fadeIn(tween(LiquidMotion.FastFadeDurationMs)) +
                        slideInVertically(animationSpec = LiquidMotion.NavigationSpring) { -it / 2 } +
                        expandVertically(animationSpec = LiquidMotion.expandSpec()),
                    exit = fadeOut(tween(140)) +
                        slideOutVertically(animationSpec = LiquidMotion.NavigationSpring) { -it / 2 } +
                        shrinkVertically(animationSpec = LiquidMotion.collapseSpec()),
                ) {
                    LiquidGlassBar(
                        modifier = Modifier.fillMaxWidth(),
                        height = 48.dp,
                        cornerRadius = 24.dp,
                        tint = FlowLiquidGlassDefaults.DockTint,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    ) {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            items(AppLanguage.entries, key = { it.name }) { lang ->
                                val selected = lang == activeLang
                                val label = if (lang == AppLanguage.SYSTEM) {
                                    stringResource(R.string.lang_system)
                                } else {
                                    lang.nativeName
                                }
                                OnboardingLangChip(
                                    label = label,
                                    selected = selected,
                                ) {
                                    activeLang = lang
                                    showLangBar = false
                                    onSelectLanguage(lang)
                                }
                            }
                        }
                    }
                }
            }

            // ---- Floating Liquid Glass bottom dock: animated page dots + tactile primary CTA
            val bottomGroup = rememberLiquidGlassGroup(mergeRadius = 16.dp)
            val isLast = pager.currentPage == Slides.lastIndex

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LiquidGlassSurface(
                    modifier = Modifier.height(28.dp),
                    cornerRadius = 14.dp,
                    tint = FlowLiquidGlassDefaults.DockTint,
                    group = bottomGroup,
                    appearance = FlowLiquidGlassDefaults.Appearance.sizedFor(32.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        repeat(Slides.size) { i ->
                            val active = pager.currentPage == i
                            val dotWidth by animateDpAsState(
                                targetValue = if (active) 24.dp else 7.dp,
                                animationSpec = LiquidMotion.IndicatorDpSpring,
                                label = "onboardDotWidth",
                            )
                            val dotColor by animateColorAsState(
                                targetValue = if (active) FlowCream else FlowCream.copy(alpha = 0.30f),
                                animationSpec = LiquidMotion.expandSpec(),
                                label = "onboardDotColor",
                            )
                            Box(
                                modifier = Modifier
                                    .size(width = dotWidth, height = 7.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                        }
                    }
                }

                LiquidGlassPill(
                    onClick = {
                        if (isLast) {
                            onDone()
                        } else {
                            scope.launch {
                                pager.animateScrollToPage(
                                    page = pager.currentPage + 1,
                                    animationSpec = LiquidMotion.expandSpec(),
                                )
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    active = true,
                    height = 56.dp,
                    cornerRadius = 28.dp,
                    tint = FlowLiquidGlassDefaults.PrimaryActionTint,
                    group = bottomGroup,
                    mergeRadius = 12.dp,
                    pressScale = 1.05f,
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 15.dp),
                ) {
                    AnimatedContent(
                        targetState = isLast,
                        transitionSpec = {
                            fadeIn(tween(LiquidMotion.FastFadeDurationMs)) togetherWith
                                fadeOut(tween(120))
                        },
                        label = "onboardCtaText",
                    ) { last ->
                        Text(
                            text = stringResource(if (last) R.string.onboard_start else R.string.onboard_next),
                            color = FlowCream,
                            style = MaterialTheme.typography.labelLarge,
                            letterSpacing = 1.6.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Page-interpolated darkroom tonal stage behind onboarding slides so floating
 * Liquid Glass pills, dots, and CTA visibly refract warm/cool editorial light.
 */
@Composable
private fun OnboardingAmbientStage(pager: PagerState) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val current = pager.currentPage.coerceIn(0, Slides.lastIndex)
        val offset = pager.currentPageOffsetFraction
        val neighbor = when {
            offset > 0f -> (current + 1).coerceAtMost(Slides.lastIndex)
            offset < 0f -> (current - 1).coerceAtLeast(0)
            else -> current
        }
        val blend = abs(offset).coerceIn(0f, 1f)
        val primaryGlow = lerp(Slides[current].auraPrimary, Slides[neighbor].auraPrimary, blend)
        val secondaryGlow = lerp(Slides[current].auraSecondary, Slides[neighbor].auraSecondary, blend)

        val w = size.width
        val h = size.height
        val maxDim = maxOf(w, h).coerceAtLeast(1f)
        val driftX = -offset * w * 0.14f

        // Upper-center studio bloom behind emblem & top glass pills
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to primaryGlow.copy(alpha = 0.28f),
                    0.45f to primaryGlow.copy(alpha = 0.11f),
                    1.0f to Color.Transparent,
                ),
                center = Offset(w * 0.50f + driftX, h * 0.34f),
                radius = maxDim * 0.56f,
            ),
        )

        // Lower-edge luminous horizon behind the floating CTA dock so glass visibly bends light
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to secondaryGlow.copy(alpha = 0.36f),
                    0.50f to primaryGlow.copy(alpha = 0.14f),
                    1.0f to Color.Transparent,
                ),
                center = Offset(w * 0.52f - driftX * 0.6f, h * 0.90f),
                radius = maxDim * 0.54f,
            ),
        )

        // Subtle crisp studio light band near the top bar for specular edge prism
        drawRect(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = 0.08f),
                    0.55f to primaryGlow.copy(alpha = 0.06f),
                    1.0f to Color.Transparent,
                ),
                center = Offset(w * 0.78f + driftX * 0.5f, h * 0.08f),
                radius = maxDim * 0.38f,
            ),
        )
    }
}

@Composable
private fun OnboardingLangChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val press = rememberLiquidPressState(interactionSource, maxScale = 1.07f)
    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = press.scale
                scaleY = press.scale
            }
            .glassControl(
                shape = RoundedCornerShape(999.dp),
                tint = if (selected) GlassTint.ACTIVE else GlassTint.CONTROL,
            )
            .then(
                if (selected) {
                    Modifier.border(
                        1.dp,
                        FlowCream.copy(alpha = 0.68f),
                        RoundedCornerShape(999.dp),
                    )
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            color = if (selected) FlowCream else FlowTextDim,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun SlideGlyph(page: Int) {
    Canvas(Modifier.size(64.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.045f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val ink = Color.White.copy(alpha = 0.92f)
        when (page) {
            0 -> {
                // Isometric cube outline
                val hex = Path().apply {
                    moveTo(w * 0.50f, h * 0.14f)
                    lineTo(w * 0.84f, h * 0.33f)
                    lineTo(w * 0.84f, h * 0.67f)
                    lineTo(w * 0.50f, h * 0.86f)
                    lineTo(w * 0.16f, h * 0.67f)
                    lineTo(w * 0.16f, h * 0.33f)
                    close()
                }
                drawPath(hex, ink, style = stroke)
                drawLine(ink, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.50f, h * 0.86f), stroke.width, StrokeCap.Round)
                drawLine(ink, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.16f, h * 0.33f), stroke.width, StrokeCap.Round)
                drawLine(ink, Offset(w * 0.50f, h * 0.50f), Offset(w * 0.84f, h * 0.33f), stroke.width, StrokeCap.Round)
            }
            1 -> {
                // Minimal offline shield / lock emblem
                val body = Size(w * 0.52f, h * 0.38f)
                drawRoundRect(
                    ink,
                    topLeft = Offset(w * 0.24f, h * 0.46f),
                    size = body,
                    cornerRadius = CornerRadius(w * 0.08f),
                    style = stroke,
                )
                val shackle = Path().apply {
                    moveTo(w * 0.34f, h * 0.46f)
                    lineTo(w * 0.34f, h * 0.33f)
                    cubicTo(w * 0.34f, h * 0.16f, w * 0.66f, h * 0.16f, w * 0.66f, h * 0.33f)
                    lineTo(w * 0.66f, h * 0.46f)
                }
                drawPath(shackle, ink, style = stroke)
                drawCircle(ink, radius = w * 0.05f, center = Offset(w * 0.50f, h * 0.65f))
            }
            else -> {
                // Split compare + brush stroke mark
                drawRoundRect(
                    ink,
                    topLeft = Offset(w * 0.16f, h * 0.20f),
                    size = Size(w * 0.68f, h * 0.60f),
                    cornerRadius = CornerRadius(w * 0.10f),
                    style = stroke,
                )
                drawLine(
                    ink,
                    Offset(w * 0.50f, h * 0.12f),
                    Offset(w * 0.50f, h * 0.88f),
                    strokeWidth = stroke.width,
                    cap = StrokeCap.Round,
                )
                drawCircle(ink, radius = w * 0.07f, center = Offset(w * 0.50f, h * 0.50f))
            }
        }
    }
}
