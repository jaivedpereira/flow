package com.zyon.flow.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassTest {

    @Test
    fun sizedFor_clampsSmallAndInterpolatesBetweenAnchors() {
        val base = LiquidGlassAppearance()

        val tiny = base.sizedFor(20.dp)
        assertEquals(6.dp, tiny.bevelWidth)
        assertEquals(2.5.dp, tiny.extrusion)

        val mid = base.sizedFor(48.dp) // midpoint between 40dp (8, 3) and 56dp (12, 4)
        assertEquals(10f, mid.bevelWidth.value, 0.01f)
        assertEquals(3.5f, mid.extrusion.value, 0.01f)

        val large = base.sizedFor(96.dp)
        assertEquals(20.dp, large.bevelWidth)
        assertEquals(6.dp, large.extrusion)
    }

    @Test
    fun corners_flipHorizontallyInRtl() {
        val corners = LiquidGlassCorners(topStart = 4.dp, topEnd = 8.dp, bottomEnd = 12.dp, bottomStart = 16.dp)
        val ltr = corners.resolve(LayoutDirection.Ltr) { it.value }
        val rtl = corners.resolve(LayoutDirection.Rtl) { it.value }

        assertEquals(LiquidGlassCornerRadii(4f, 8f, 12f, 16f), ltr)
        assertEquals(LiquidGlassCornerRadii(8f, 4f, 16f, 12f), rtl)
    }

    @Test
    fun corners_lerpInterpolatesAllFourCorners() {
        val a = LiquidGlassCorners(topStart = 4.dp, topEnd = 8.dp, bottomEnd = 12.dp, bottomStart = 16.dp)
        val b = LiquidGlassCorners(topStart = 20.dp, topEnd = 24.dp, bottomEnd = 28.dp, bottomStart = 32.dp)
        val mid = lerp(a, b, 0.5f)

        assertEquals(12f, mid.topStart.value, 0.01f)
        assertEquals(16f, mid.topEnd.value, 0.01f)
        assertEquals(20f, mid.bottomEnd.value, 0.01f)
        assertEquals(24f, mid.bottomStart.value, 0.01f)
    }

    @Test
    fun sampleReach_sumsAllSamplingRadii() {
        val appearance = LiquidGlassAppearance(strength = 112f, aberration = 28f)
        assertEquals(168f, liquidGlassSampleReach(appearance, mergeRadiusPx = 20f, blurRadiusPx = 8f), 0.001f)
    }

    @Test
    fun batchBounds_tightensLargeDockAndCoversSmallButtonOverspillAndShadow() {
        val scope = LiquidGlassScopeImpl()
        val node = LiquidGlassElementNode(
            scope = scope,
            corners = LiquidGlassCorners(24.dp),
            tint = FlowLiquidGlassDefaults.DockTint,
            group = null,
            appearance = null,
            mergeRadius = 0.dp,
            scale = 1f,
            rimBoost = 0f,
            dynamic = null,
        )
        val appearance = FlowLiquidGlassDefaults.Appearance // strength=112, aberration=28 => 140px
        val screen = IntRect(0, 0, 1080, 2400)

        // Wide 1000x200 dock: inward refraction stays inside dock; only shadow (42+2=44, bottom 42+15+2=59) pads it.
        val dockMember = LiquidMember(
            node = node,
            topLeft = Offset(40f, 2000f),
            layoutSize = Size(1000f, 200f),
            scale = 1f,
            bounds = LiquidGlassBounds(
                center = Offset(540f, 2100f),
                halfSize = Size(500f, 100f),
                cornerRadii = LiquidGlassCornerRadii(100f, 100f, 100f, 100f),
                tint = FlowLiquidGlassDefaults.DockTint,
                mergeRadius = 0f,
            ),
        )
        val dockBounds = liquidGlassBatchBounds(
            members = listOf(dockMember),
            appearance = appearance,
            groupMergePx = 0f,
            blurRadiusPx = 5f,
            shadowRadiusPx = 42f,
            shadowOffsetYPx = 15f,
            scopeBounds = screen,
        )
        assertEquals(0, dockBounds.left)
        assertEquals(1956, dockBounds.top)
        assertEquals(1080, dockBounds.right)
        assertEquals(2259, dockBounds.bottom)
        assertTrue(dockBounds.height < 320) // Much tighter than old +280..400px bloat

        // Tiny 60x60 chip: inward refraction overspills opposite edge by 140-60=80px + blur 12.5 + 2 = 94.5px.
        val tinyMember = LiquidMember(
            node = node,
            topLeft = Offset(400f, 400f),
            layoutSize = Size(60f, 60f),
            scale = 1f,
            bounds = LiquidGlassBounds(
                center = Offset(430f, 430f),
                halfSize = Size(30f, 30f),
                cornerRadii = LiquidGlassCornerRadii(30f, 30f, 30f, 30f),
                tint = FlowLiquidGlassDefaults.ControlTint,
                mergeRadius = 0f,
            ),
        )
        val tinyBounds = liquidGlassBatchBounds(
            members = listOf(tinyMember),
            appearance = appearance,
            groupMergePx = 0f,
            blurRadiusPx = 5f,
            shadowRadiusPx = 42f,
            shadowOffsetYPx = 15f,
            scopeBounds = screen,
        )
        assertEquals(305, tinyBounds.left)
        assertEquals(555, tinyBounds.right)
        assertEquals(305, tinyBounds.top)
        assertEquals(555, tinyBounds.bottom)
    }

    @Test
    fun pressInterpolation_scalesTightensCornersAndBoostsRimAndMerge() {
        assertEquals(1.0f, liquidPressScale(0f, maxScale = 1.10f), 0.0001f)
        assertEquals(1.05f, liquidPressScale(0.5f, maxScale = 1.10f), 0.0001f)
        assertEquals(1.10f, liquidPressScale(1.0f, maxScale = 1.10f), 0.0001f)

        val restCorner = 24.dp
        assertEquals(24f, liquidPressCornerRadius(restCorner, 0f, tightenFactor = 0.85f).value, 0.01f)
        assertEquals(20.4f, liquidPressCornerRadius(restCorner, 1f, tightenFactor = 0.85f).value, 0.01f)

        assertEquals(0f, liquidPressRimBoost(0f, maxBoost = 0.45f), 0.0001f)
        assertEquals(0.45f, liquidPressRimBoost(1f, maxBoost = 0.45f), 0.0001f)

        assertEquals(12f, liquidPressMergeBoost(base = 12.dp, progress = 0f, extra = 8.dp).value, 0.01f)
        assertEquals(20f, liquidPressMergeBoost(base = 12.dp, progress = 1f, extra = 8.dp).value, 0.01f)
    }

    @Test
    fun pressState_transformsCornersConsistentlyAndReadsLazily() {
        var progress = 0f
        var pressed = false
        val state = LiquidPressState(
            progressProvider = { progress },
            pressedProvider = { pressed },
            maxScale = 1.08f,
            maxRimBoost = 0.40f,
        )
        assertEquals(1.0f, state.scale, 0.0001f)
        assertEquals(0.0f, state.rimBoost, 0.0001f)

        progress = 1f
        pressed = true
        val rest = LiquidGlassCorners(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 10.dp, bottomStart = 10.dp)
        val pressedCorners = state.corners(rest, tightenFactor = 0.80f)

        assertEquals(1.08f, state.scale, 0.0001f)
        assertEquals(0.40f, state.rimBoost, 0.0001f)
        assertEquals(16f, pressedCorners.topStart.value, 0.01f)
        assertEquals(8f, pressedCorners.bottomStart.value, 0.01f)
    }

    @Test
    fun computeScaledBounds_scalesHalfSizeAndRadiiAroundCenter() {
        val radii = LiquidGlassCornerRadii(10f, 12f, 14f, 16f)
        val bounds = computeScaledBounds(
            topLeft = Offset(100f, 200f),
            width = 80f,
            height = 40f,
            radii = radii,
            tint = Color.White,
            mergeRadiusPx = 18f,
            scale = 1.10f,
            rimBoost = 0.35f,
        )

        assertEquals(Offset(140f, 220f), bounds.center)
        assertEquals(44f, bounds.halfSize.width, 0.001f)
        assertEquals(22f, bounds.halfSize.height, 0.001f)
        assertEquals(11f, bounds.cornerRadii.topLeft, 0.001f)
        assertEquals(17.6f, bounds.cornerRadii.bottomLeft, 0.001f)
        assertEquals(18f, bounds.mergeRadius, 0.001f)
        assertEquals(0.35f, bounds.rimBoost, 0.001f)
    }

    @Test
    fun defaults_useCrystalClearLowTintOpticalSettings() {
        val appearance = FlowLiquidGlassDefaults.Appearance
        assertTrue(appearance.strength >= 105f)
        assertTrue(appearance.aberration >= 26f)
        assertTrue(appearance.rimStrength >= 0.85f)
        assertTrue(FlowLiquidGlassDefaults.DockTint.alpha in 0.14f..0.26f)
        assertTrue(FlowLiquidGlassDefaults.ControlTint.alpha in 0.14f..0.26f)
    }
}
