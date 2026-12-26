package com.zyon.flow.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorPreviewTest {

    @Test
    fun editorPreviewMaxDim_keepsFhdUnderDetailCapAndScalesUpForQhd() {
        // 720p & 1080p phones stay at 1600px (4:3 = 1.92 MP < 2 MP detail cap).
        assertEquals(1600, editorPreviewMaxDim(720, 1600))
        assertEquals(1600, editorPreviewMaxDim(1080, 2400))
        assertEquals(1600, editorPreviewMaxDim(2400, 1080))

        // 1.5K display scales proportionally between 1600 and 2048.
        val mid = editorPreviewMaxDim(1220, 2712)
        assertTrue(mid in 1601..2047)

        // QHD+ and high-res tablets cap cleanly at 2048px.
        assertEquals(2048, editorPreviewMaxDim(1440, 3120))
        assertEquals(2048, editorPreviewMaxDim(1600, 2560))
    }

    @Test
    fun fastPreviewSize_scalesLongEdgeWithoutUpscalingSmallSources() {
        assertEquals(800 to 600, fastPreviewSize(1600, 1200))
        assertEquals(600 to 800, fastPreviewSize(1200, 1600))
        assertEquals(450 to 800, fastPreviewSize(900, 1600))
        assertEquals(640 to 480, fastPreviewSize(640, 480))
    }

    @Test
    fun renderGate_blocksLateFastFrameAfterFullFrameSettles() {
        val gate = PreviewRenderGate()
        val g1 = gate.nextGeneration()
        assertTrue(gate.isFastEligible(g1))

        // Full render settles first.
        assertTrue(gate.markFullSettled(g1))

        // A late fast render for the same generation must be rejected.
        assertFalse(gate.isFastEligible(g1))
        assertFalse(gate.shouldApplyFast(g1))
    }

    @Test
    fun renderGate_allowsLiveFastUpdatesDuringContinuousDragThenRejectsStaleFrames() {
        val gate = PreviewRenderGate()
        val g1 = gate.nextGeneration()
        val g2 = gate.nextGeneration()
        val g3 = gate.nextGeneration()

        // During drag, g1 finishes while g3 is already queued: g1 still applies for live feedback.
        assertTrue(gate.shouldApplyFast(g1))
        // g3 applies next.
        assertTrue(gate.shouldApplyFast(g3))
        // Stale g2 finishing out-of-order after g3 is rejected.
        assertFalse(gate.shouldApplyFast(g2))

        // Only the latest generation can mark full settled.
        assertFalse(gate.markFullSettled(g2))
        assertTrue(gate.markFullSettled(g3))

        // Once g3 is settled, no fast frame <= g3 can overwrite it.
        assertFalse(gate.shouldApplyFast(g3))
    }

    @Test
    fun renderGate_resetRejectsInFlightFramesFromPreviousPhoto() {
        val gate = PreviewRenderGate()
        val oldGen = gate.nextGeneration()
        gate.reset()

        assertFalse(gate.isFastEligible(oldGen))
        assertFalse(gate.shouldApplyFast(oldGen))
        assertFalse(gate.markFullSettled(oldGen))

        val freshGen = gate.nextGeneration()
        assertTrue(gate.isFastEligible(freshGen))
        assertTrue(gate.markFullSettled(freshGen))
    }
}
