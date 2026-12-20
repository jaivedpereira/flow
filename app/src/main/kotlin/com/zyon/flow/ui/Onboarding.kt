/**
 * Flow — first-run onboarding.
 *
 * Three cards, one idea each. The point is not to explain every feature; it is
 * to make the value obvious in ten seconds and to teach the three gestures that
 * are otherwise impossible to discover (long-press compare, brush mask, drag text).
 */

package com.zyon.flow.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyon.flow.R
import com.zyon.flow.edit.AppLanguage
import com.zyon.flow.edit.AppLocale
import com.zyon.flow.ui.theme.FlowBlack
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowElevated
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowSurface
import com.zyon.flow.ui.theme.FlowTextDim
import kotlinx.coroutines.launch

private data class Slide(
    val titleRes: Int,
    val bodyRes: Int,
    val accent: List<Color>,
)

private val Slides = listOf(
    Slide(
        R.string.onboard_1_title,
        R.string.onboard_1_body,
        listOf(Color(0xFFF7E2CE), Color(0xFFD67A68), Color(0xFF563A6C)),
    ),
    Slide(
        R.string.onboard_2_title,
        R.string.onboard_2_body,
        listOf(Color(0xFF1A2533), Color(0xFF2E3A48), Color(0xFF0E1016)),
    ),
    Slide(
        R.string.onboard_3_title,
        R.string.onboard_3_body,
        listOf(Color(0xFFEDE7DC), Color(0xFF8C7A68), Color(0xFF1E1C22)),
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FlowBlack)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // top bar: step indicator + language pill + skip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${pager.currentPage + 1} / ${Slides.size}",
                color = FlowTextDim.copy(alpha = 0.75f),
                style = MaterialTheme.typography.labelSmall,
                letterSpacing = 1.4.sp,
                fontSize = 10.sp,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (showLangBar) FlowCream else FlowElevated)
                    .border(1.dp, if (showLangBar) FlowCream else FlowLine, RoundedCornerShape(10.dp))
                    .clickable { showLangBar = !showLangBar }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = if (activeLang == AppLanguage.SYSTEM) {
                        stringResource(R.string.lang_system)
                    } else {
                        activeLang.nativeName
                    },
                    color = if (showLangBar) Color.Black else FlowCream,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Text(
                text = stringResource(R.string.onboard_skip),
                color = FlowTextDim,
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 1.5.sp,
                fontSize = 10.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onDone() }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        if (showLangBar) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            ) {
                items(AppLanguage.entries, key = { it.name }) { lang ->
                    val selected = lang == activeLang
                    val label = if (lang == AppLanguage.SYSTEM) {
                        stringResource(R.string.lang_system)
                    } else {
                        lang.nativeName
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) FlowCream else FlowElevated)
                            .border(1.dp, if (selected) FlowCream else FlowLine, RoundedCornerShape(8.dp))
                            .clickable {
                                activeLang = lang
                                showLangBar = false
                                onSelectLanguage(lang)
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = label,
                            color = if (selected) Color.Black else FlowTextDim,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }

        HorizontalPager(
            state = pager,
            modifier = Modifier.weight(1f),
        ) { page ->
            val slide = Slides[page]
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 36.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                // studio emblem with outer ring and slide glyph
                Box(
                    modifier = Modifier
                        .size(216.dp)
                        .clip(CircleShape)
                        .background(FlowSurface)
                        .border(1.dp, FlowLine, CircleShape)
                        .padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(Brush.linearGradient(slide.accent))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        SlideGlyph(page)
                    }
                }

                Spacer(Modifier.height(44.dp))

                Text(
                    text = stringResource(slide.titleRes),
                    color = FlowCream,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    lineHeight = 34.sp,
                )

                Spacer(Modifier.height(16.dp))

                Text(
                    text = stringResource(slide.bodyRes),
                    color = FlowTextDim,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    lineHeight = 24.sp,
                )
            }
        }

        // dots
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            repeat(Slides.size) { i ->
                val active = pager.currentPage == i
                Box(
                    modifier = Modifier
                        .padding(horizontal = 5.dp)
                        .size(width = if (active) 26.dp else 8.dp, height = 8.dp)
                        .clip(CircleShape)
                        .background(if (active) FlowCream else FlowElevated),
                )
            }
        }

        // primary button
        val isLast = pager.currentPage == Slides.lastIndex
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 36.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(FlowCream)
                .clickable {
                    if (isLast) {
                        onDone()
                    } else {
                        scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                    }
                }
                .padding(vertical = 17.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(if (isLast) R.string.onboard_start else R.string.onboard_next),
                color = FlowBlack,
                style = MaterialTheme.typography.labelLarge,
                letterSpacing = 1.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun SlideGlyph(page: Int) {
    Canvas(Modifier.size(64.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = w * 0.045f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val ink = Color.White.copy(alpha = 0.90f)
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
