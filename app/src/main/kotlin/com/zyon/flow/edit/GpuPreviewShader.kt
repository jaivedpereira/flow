/**
 * Flow — API 33+ AGSL GPU live-preview shader.
 *
 * Applies interactive slider adjustments (exposure, contrast, saturation, warmth,
 * fade, vignette, and luminance-weighted analog film grain) directly on the GPU
 * via [android.graphics.RuntimeShader] + Compose [RenderEffect] for 60–120fps
 * drags, while returning `null` safely on Android 8–12 (API < 33).
 */

package com.zyon.flow.edit

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import kotlin.math.abs

/** Real-time shader parameters mirroring [buildColorMatrixValues] + vignette + analog grain. */
data class GpuPreviewParams(
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val warmth: Float = 0f,
    val fade: Float = 0f,
    val vignette: Float = 0f,
    val grain: Float = 0f,
    val grainSize: Float = 0.5f,
    val grainRoughness: Float = 0.5f,
    val grainColor: Float = 0f,
    val grainShadows: Float = 0.5f,
) {
    /** True when at least one shader stage has a visible effect. */
    val hasDelta: Boolean
        get() = abs(exposure) > 1e-3f ||
            abs(contrast) > 1e-3f ||
            abs(saturation) > 1e-3f ||
            abs(warmth) > 1e-3f ||
            fade > 1e-3f ||
            vignette > 1e-3f ||
            grain > 1e-3f

    companion object {
        /** Build shader params directly from [Adjustments]. */
        fun fromAdjustments(adj: Adjustments): GpuPreviewParams = GpuPreviewParams(
            exposure = adj.exposure,
            contrast = adj.contrast,
            saturation = adj.saturation,
            warmth = adj.warmth,
            fade = adj.fade,
            vignette = adj.vignette,
            grain = adj.grain,
            grainSize = adj.grainSize,
            grainRoughness = adj.grainRoughness,
            grainColor = adj.grainColor,
            grainShadows = adj.grainShadows,
        )

        /** Build incremental delta params relative to an already-rendered [base] adjustment state. */
        fun delta(current: Adjustments, base: Adjustments): GpuPreviewParams = GpuPreviewParams(
            exposure = (current.exposure - base.exposure).coerceIn(-1f, 1f),
            contrast = (current.contrast - base.contrast).coerceIn(-1f, 1f),
            saturation = (current.saturation - base.saturation).coerceIn(-1f, 1f),
            warmth = (current.warmth - base.warmth).coerceIn(-1f, 1f),
            fade = (current.fade - base.fade).coerceIn(0f, 1f),
            vignette = (current.vignette - base.vignette).coerceIn(0f, 1f),
            grain = (current.grain - base.grain).coerceIn(0f, 1f),
            grainSize = current.grainSize,
            grainRoughness = current.grainRoughness,
            grainColor = current.grainColor,
            grainShadows = current.grainShadows,
        )
    }
}

object GpuPreviewShader {

    /** True on Android 13 (API 33) and newer where AGSL [RuntimeShader] is supported. */
    val isSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /**
     * Build a Compose [RenderEffect] for `graphicsLayer { renderEffect = ... }`,
     * or return `null` on API < 33, invalid dimensions, or when [params] is neutral.
     */
    fun createRenderEffect(
        params: GpuPreviewParams,
        width: Float,
        height: Float,
    ): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        if (!params.hasDelta || width <= 1f || height <= 1f) return null
        return runCatching {
            Api33.create(params, width, height)
        }.getOrNull()
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private object Api33 {
        private const val AGSL_SOURCE = """
            uniform shader image;
            uniform float2 resolution;
            uniform float exposure;
            uniform float contrast;
            uniform float saturation;
            uniform float warmth;
            uniform float fade;
            uniform float vignette;
            uniform float grain;
            uniform float grainSize;
            uniform float grainRoughness;
            uniform float grainColor;
            uniform float grainShadows;

            float hash12(float2 p) {
                float3 p3 = fract(float3(p.xyx) * 0.1031);
                p3 += dot(p3, p3.yzx + 33.33);
                return fract((p3.x + p3.y) * p3.z);
            }

            float filmNoise(float2 cell, float seed, float rough) {
                float2 p = cell + float2(seed * 17.3, seed * 31.7);
                float u1 = hash12(p);
                float u2 = hash12(p + float2(19.19, 47.73));
                // Smooth bell-shaped noise vs clumped high-variance grain
                float smoothN = (u1 + u2) - 1.0;
                float roughN = (u1 * 2.0 - 1.0) * (1.15 + 0.55 * abs(u2 - 0.5));
                return mix(smoothN, roughN, rough);
            }

            half4 main(float2 fragCoord) {
                half4 src = image.eval(fragCoord);
                float alpha = float(src.a);
                if (alpha <= 0.001) {
                    return src;
                }
                float3 rgb = float3(src.rgb) / alpha;

                // 1. Exposure (brightness scale matching Filters.kt)
                float brightness = clamp(1.0 + exposure * 0.55, 0.2, 2.4);
                rgb *= brightness;

                // 2. Contrast around mid-grey + matte fade floor lift
                float c = clamp(1.0 + contrast * 0.6, 0.3, 2.4);
                float fadeEff = clamp(fade * 0.55, 0.0, 0.6);
                rgb = (rgb - 0.5) * c + 0.5 + fadeEff * (45.0 / 255.0);

                // 3. Saturation (Rec.709 weights matching ColorMatrix)
                float sat = clamp(1.0 + saturation * 0.75, 0.0, 2.4);
                float luma = dot(rgb, float3(0.213, 0.715, 0.072));
                rgb = mix(float3(luma), rgb, sat);

                // 4. Warmth / temperature shift
                float warmEff = clamp(warmth * 0.6, -0.6, 0.6);
                rgb.r += warmEff * (34.0 / 255.0);
                rgb.b -= warmEff * (34.0 / 255.0);

                // 5. Matte fade slight desaturation
                if (fadeEff > 0.001) {
                    float fl = dot(rgb, float3(0.213, 0.715, 0.072));
                    rgb = mix(float3(fl), rgb, 1.0 - fadeEff * 0.35);
                }

                // 6. Radial vignette darkening toward corners
                if (vignette > 0.001) {
                    float2 uv = (fragCoord / max(resolution, float2(1.0, 1.0))) * 2.0 - 1.0;
                    float dist = length(uv);
                    float vig = smoothstep(0.45, 1.45, dist);
                    rgb *= 1.0 - clamp(vignette * 0.8, 0.0, 0.92) * vig;
                }

                // 7. Luminance-weighted analog film grain
                if (grain > 0.001) {
                    float cellPx = 1.0 + clamp(grainSize, 0.0, 1.0) * 2.0;
                    float2 cell = floor(fragCoord / cellPx);
                    float rough = clamp(grainRoughness, 0.0, 1.0);
                    float mono = filmNoise(cell, 1.0, rough);
                    float3 chromaN = float3(
                        mono,
                        filmNoise(cell, 2.7, rough),
                        filmNoise(cell, 5.3, rough)
                    );
                    float3 n = mix(float3(mono), chromaN, clamp(grainColor, 0.0, 1.0));
                    float gLuma = clamp(dot(rgb, float3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);
                    // Higher grainShadows concentrates grain in shadows/midtones, sparing highlights
                    float shadowBias = clamp((1.0 - gLuma) * 1.35 + 0.15, 0.1, 1.35);
                    float weight = mix(1.0, shadowBias, clamp(grainShadows, 0.0, 1.0));
                    float amp = clamp(grain * 0.8, 0.0, 1.0) * 0.18 * weight;
                    rgb += n * amp;
                }

                rgb = clamp(rgb, 0.0, 1.0);
                return half4(half3(rgb * alpha), half(alpha));
            }
        """

        // Reuse the compiled RuntimeShader so 120fps slider drags never recompile AGSL.
        @Volatile
        private var shader: RuntimeShader? = null

        fun create(params: GpuPreviewParams, width: Float, height: Float): RenderEffect {
            val s = shader ?: synchronized(this) {
                shader ?: RuntimeShader(AGSL_SOURCE).also { shader = it }
            }
            synchronized(s) {
                s.setFloatUniform("resolution", width, height)
                s.setFloatUniform("exposure", params.exposure.coerceIn(-1f, 1f))
                s.setFloatUniform("contrast", params.contrast.coerceIn(-1f, 1f))
                s.setFloatUniform("saturation", params.saturation.coerceIn(-1f, 1f))
                s.setFloatUniform("warmth", params.warmth.coerceIn(-1f, 1f))
                s.setFloatUniform("fade", params.fade.coerceIn(0f, 1f))
                s.setFloatUniform("vignette", params.vignette.coerceIn(0f, 1f))
                s.setFloatUniform("grain", params.grain.coerceIn(0f, 1f))
                s.setFloatUniform("grainSize", params.grainSize.coerceIn(0f, 1f))
                s.setFloatUniform("grainRoughness", params.grainRoughness.coerceIn(0f, 1f))
                s.setFloatUniform("grainColor", params.grainColor.coerceIn(0f, 1f))
                s.setFloatUniform("grainShadows", params.grainShadows.coerceIn(0f, 1f))
                return android.graphics.RenderEffect
                    .createRuntimeShaderEffect(s, "image")
                    .asComposeRenderEffect()
            }
        }
    }
}
