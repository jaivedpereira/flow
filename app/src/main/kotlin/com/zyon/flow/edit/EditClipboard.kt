/**
 * Flow — in-memory clipboard for a whole look.
 *
 * Deliberately not persisted: this is a "carry it to the next photo" action, not
 * a preset. Saved looks live in RecipeStore.
 */

package com.zyon.flow.edit

object EditClipboard {

    private var held: EditState? = null

    val hasContent: Boolean get() = held != null

    /** Snapshot the look, minus anything tied to this specific photo. */
    fun copy(state: EditState) {
        held = state.copy(
            transform = Transform(),
            overlays = Overlays(),
            spots = emptyList(),
            useMask = false,
            layers = state.layers.filter { it.content.isAdjustment && it.isRenderable },
            selectedLayerId = null,
            customLut = null,
            customLutName = null,
        )
    }

    /**
     * Paste onto [target]. Geometry, overlays and the mask are left alone so a
     * paste never silently moves the frame or the caption of the new photo.
     */
    fun paste(target: EditState): EditState {
        val clip = held ?: return target
        val keepContent = target.layers.filter { !it.content.isAdjustment }
        val copiedAdj = clip.layers.mapIndexed { idx, l ->
            l.copy(id = System.nanoTime() + idx + 1L, maskId = null)
        }
        return target.copy(
            lutKey = clip.lutKey,
            lutIntensity = clip.lutIntensity,
            customLut = null,
            customLutName = null,
            effectId = clip.effectId,
            effectIntensity = clip.effectIntensity,
            effectParam = clip.effectParam,
            presetId = clip.presetId,
            adjustments = clip.adjustments,
            curves = clip.curves,
            hsl = clip.hsl,
            splitShadow = clip.splitShadow,
            splitHighlight = clip.splitHighlight,
            colorGrading = clip.colorGrading,
            border = clip.border,
            layers = copiedAdj + keepContent,
            selectedLayerId = null,
        )
    }

    fun clear() {
        held = null
    }
}
