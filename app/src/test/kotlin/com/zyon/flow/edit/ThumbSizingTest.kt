package com.zyon.flow.edit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbSizingTest {

    @Test
    fun cropTargetSize_landscapeAndPortraitHitMinShortEdge() {
        assertEquals(720 to 540, ImageOps.cropTargetSize(4000, 3000, minShortEdge = 540, maxLongEdge = 1280))
        assertEquals(540 to 720, ImageOps.cropTargetSize(3000, 4000, minShortEdge = 540, maxLongEdge = 1280))
        assertEquals(960 to 540, ImageOps.cropTargetSize(4000, 2250, minShortEdge = 540, maxLongEdge = 1280))
    }

    @Test
    fun cropTargetSize_ultrawideAndPanoramaRespectMaxLongEdgeCap() {
        // 20:9 under cap hits exact short edge
        assertEquals(1200 to 540, ImageOps.cropTargetSize(4000, 1800, minShortEdge = 540, maxLongEdge = 1280))

        // 20:9 with crop-inflated target caps longest edge at maxLongEdge
        assertEquals(1280 to 576, ImageOps.cropTargetSize(4000, 1800, minShortEdge = 729, maxLongEdge = 1280))

        // Extreme panorama caps cleanly at maxLongEdge
        assertEquals(1280 to 160, ImageOps.cropTargetSize(8000, 1000, minShortEdge = 540, maxLongEdge = 1280))
    }

    @Test
    fun cropTargetSize_neverUpscalesSmallSource() {
        assertEquals(300 to 200, ImageOps.cropTargetSize(300, 200, minShortEdge = 540, maxLongEdge = 1280))
        assertEquals(200 to 300, ImageOps.cropTargetSize(200, 300, minShortEdge = 540, maxLongEdge = 1280))
        // Short edge smaller than minShortEdge, but long edge exceeds maxLongEdge -> still downscales to cap
        assertEquals(1280 to 320, ImageOps.cropTargetSize(1600, 400, minShortEdge = 540, maxLongEdge = 1280))
    }

    @Test
    fun fitLongEdge_scalesDownWithoutUpscaling() {
        assertEquals(1600 to 1200, ImageOps.fitLongEdge(4000, 3000, maxDim = 1600))
        assertEquals(1200 to 1600, ImageOps.fitLongEdge(3000, 4000, maxDim = 1600))
        assertEquals(800 to 600, ImageOps.fitLongEdge(800, 600, maxDim = 1600))
    }

    @Test
    fun computeSampleSize_neverUnderDecodesEitherAxis() {
        // 4000x2250 -> target 960x540: /4 = 1000x562 (>= target), /8 = 500x281 (< target)
        assertEquals(4, ImageOps.computeSampleSize(4000, 2250, 960, 540))

        // 8000x1000 -> target 1280x160: /4 = 2000x250 (>= target), /8 = 1000x125 (< target)
        val panoSample = ImageOps.computeSampleSize(8000, 1000, 1280, 160)
        assertEquals(4, panoSample)
        assertTrue(8000 / panoSample >= 1280 && 1000 / panoSample >= 160)

        // Small source stays at 1
        assertEquals(1, ImageOps.computeSampleSize(640, 480, 640, 480))
    }
}
