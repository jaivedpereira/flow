/**
 * Flow — render and export progress.
 *
 * Rendering a full-resolution export takes a noticeable moment, and until now the
 * screen simply froze with no feedback. This overlay covers the editor with the
 * photo blurred behind it and a spinner that reports which stage is running.
 *
 * Deliberately blocking: while an export is in flight the edit state must not
 * change underneath it.
 */

package com.zyon.flow.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyon.flow.R
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import com.zyon.flow.ui.theme.GlassTint
import com.zyon.flow.ui.theme.LiquidMotion
import com.zyon.flow.ui.theme.glass

/** Which part of the pipeline is running, so the text is honest. */
enum class RenderStage(val labelRes: Int) {
    PREPARING(1),
    RENDERING(2),
    WRITING(3),
}

/**
 * A blocking progress overlay.
 *
 * [stage] drives the caption and the position of the determinate bar; [progress]
 * is 0..1 when a real fraction is known, or null to keep the bar indeterminate.
 */
@Composable
fun RenderOverlay(
    visible: Boolean,
    stage: RenderStage = RenderStage.RENDERING,
    progress: Float? = null,
    preview: Bitmap? = null,
    caption: String? = null,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(LiquidMotion.StandardFadeDurationMs)),
        exit = fadeOut(tween(LiquidMotion.FastFadeDurationMs)),
    ) {
        // the backdrop is the photo itself, heavily dimmed: the editor is still there,
        // just out of reach until the write finishes
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0A0D).copy(alpha = 0.80f))
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (preview != null) {
                val previewBitmap = remember(preview) { preview.asImageBitmap() }
                Image(
                    bitmap = previewBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    filterQuality = FilterQuality.High,
                    // Crop keeps the photo's proportion behind the overlay too
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(0.14f),
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .fillMaxWidth(0.82f)
                    .glass(
                        shape = RoundedCornerShape(26.dp),
                        tint = GlassTint.PANEL,
                        elevation = 22.dp,
                        rimAlpha = 0.30f,
                    )
                    .padding(horizontal = 24.dp, vertical = 26.dp),
            ) {
                Spinner()

                Spacer(Modifier.height(20.dp))

                AnimatedContent(
                    targetState = caption ?: stageLabel(stage),
                    transitionSpec = {
                        (fadeIn(tween(LiquidMotion.FastFadeDurationMs)) +
                            scaleIn(LiquidMotion.expandSpec(), initialScale = 0.96f))
                            .togetherWith(
                                fadeOut(tween(120)) +
                                    scaleOut(LiquidMotion.collapseSpec(), targetScale = 0.96f),
                            )
                    },
                    label = "renderStageLabel",
                ) { title ->
                    Text(
                        text = title,
                        color = FlowText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.4.sp,
                    )
                }

                Spacer(Modifier.height(6.dp))

                Text(
                    text = stageHint(stage),
                    color = FlowTextDim,
                    fontSize = 9.sp,
                )

                Spacer(Modifier.height(18.dp))

                ProgressBar(progress)
            }
        }
    }
}

@Composable
private fun Spinner() {
    val transition = rememberInfiniteTransition(label = "render-spin")
    val angle = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "angle",
    )

    Box(contentAlignment = Alignment.Center) {
        Canvas(
            modifier = Modifier
                .size(46.dp)
                .graphicsLayer { rotationZ = angle.value },
        ) {
            val w = size.minDimension * 0.085f
            // faint full ring
            drawCircle(
                color = FlowCream.copy(alpha = 0.12f),
                radius = size.minDimension / 2f - w,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = w),
            )
            // bright arc
            drawArc(
                color = FlowCream,
                startAngle = 0f,
                sweepAngle = 96f,
                useCenter = false,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = w,
                    cap = StrokeCap.Round,
                ),
            )
        }
        // the little dot in the middle, so it reads as a lens rather than a hole
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(FlowCream.copy(alpha = 0.5f)),
        )
    }
}

private val ProgressFillBrush = Brush.horizontalGradient(
    listOf(FlowCream.copy(alpha = 0.55f), FlowCream),
)

@Composable
private fun ProgressBar(progress: Float?) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(CircleShape)
            .background(FlowCream.copy(alpha = 0.12f)),
    ) {
        if (progress != null) {
            val smoothProgress by animateFloatAsState(
                targetValue = progress.coerceIn(0f, 1f),
                animationSpec = LiquidMotion.IndicatorSpring,
                label = "renderSmoothProgress",
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(smoothProgress)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(ProgressFillBrush),
            )
        } else {
            val transition = rememberInfiniteTransition(label = "render-bar")
            val shift = transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1250, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "shift",
            )
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                val track = maxWidth
                val segment = track * 0.34f
                val travel = track + segment
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            translationX = (-segment + travel * shift.value).toPx()
                        }
                        .width(segment)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(FlowCream),
                )
            }
        }
    }
}

@Composable
private fun stageLabel(stage: RenderStage): String = when (stage) {
    RenderStage.PREPARING -> stringResource(R.string.render_preparing)
    RenderStage.RENDERING -> stringResource(R.string.render_rendering)
    RenderStage.WRITING -> stringResource(R.string.render_writing)
}

@Composable
private fun stageHint(stage: RenderStage): String = when (stage) {
    RenderStage.PREPARING -> stringResource(R.string.render_preparing_hint)
    RenderStage.RENDERING -> stringResource(R.string.render_rendering_hint)
    RenderStage.WRITING -> stringResource(R.string.render_writing_hint)
}
