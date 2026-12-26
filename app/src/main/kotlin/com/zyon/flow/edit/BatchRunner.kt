/**
 * Flow — batch apply.
 *
 * Pick N photos, pick one saved look, optional aspect override and export
 * profile/settings, then export them all. Heavy work runs on Dispatchers.Default
 * one photo at a time so the phone never runs out of memory on a large selection.
 */

package com.zyon.flow.edit

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class BatchProgress(
    val index: Int,
    val total: Int,
    val currentUri: Uri? = null,
    val succeeded: Int = 0,
    val failed: Int = 0,
    val currentName: String = "",
) {
    /** Total items completed so far (succeeded + failed). */
    val done: Int get() = succeeded + failed
}

object BatchRunner {

    /**
     * Apply [state] to every URI in [uris], exporting each to Pictures/Flow.
     * [onProgress] is called before and after each photo on the main thread.
     */
    suspend fun run(
        context: Context,
        uris: List<Uri>,
        state: EditState,
        lut: Lut?,
        /** Optional caption applied to every photo; supports {n}, {total}, {name}. */
        caption: String? = null,
        /** Optional crop aspect override applied to every photo in the batch. */
        aspectOverride: CropRatio? = null,
        /** Output format, quality, resize limit, and EXIF strip preference. */
        exportSettings: ExportSettings = ExportSettings(),
        onProgress: (BatchProgress) -> Unit,
    ): BatchProgress = withContext(Dispatchers.Default) {
        val baseState = if (aspectOverride != null) {
            state.copy(transform = state.transform.copy(aspect = aspectOverride.ratio))
        } else {
            state
        }
        val loadMax = maxOf(2400, exportSettings.size.maxDim ?: 2400)
        val needsExifFrame = baseState.border.frameStyle == FrameStyle.EXIF_LIGHT ||
            baseState.border.frameStyle == FrameStyle.EXIF_DARK ||
            baseState.border.frameStyle == FrameStyle.FILM_STRIP

        var succeeded = 0
        var failed = 0
        for ((i, uri) in uris.withIndex()) {
            val itemIndex = i + 1
            val name = uri.lastPathSegment?.takeLast(24) ?: "photo"
            withContext(Dispatchers.Main) {
                onProgress(
                    BatchProgress(
                        index = itemIndex,
                        total = uris.size,
                        currentUri = uri,
                        succeeded = succeeded,
                        failed = failed,
                        currentName = name,
                    ),
                )
            }
            try {
                val src = ImageOps.load(context, uri, loadMax)
                if (src == null) {
                    failed++
                } else {
                    val perPhoto = if (caption.isNullOrBlank()) {
                        baseState
                    } else {
                        val resolved = caption
                            .replace("{n}", itemIndex.toString())
                            .replace("{total}", uris.size.toString())
                            .replace("{name}", name)
                        val template = baseState.overlays.texts.firstOrNull()
                            ?: TextLayer(id = 0L, text = "")
                        baseState.copy(
                            overlays = baseState.overlays.copy(
                                texts = listOf(template.copy(id = 0L, text = resolved, visible = true)),
                            ),
                        )
                    }
                    val exifInfo = if (needsExifFrame) ImageOps.readExif(context, uri) else null
                    val out = ImageOps.render(
                        src = src,
                        state = perPhoto,
                        lut = lut,
                        mask = null,
                        customTypeface = { fontName, bold -> FontStore.typeface(context, fontName, bold) },
                        lutResolver = { key -> runCatching { LutPack.load(context, key) }.getOrNull() },
                        exifInfo = exifInfo,
                    )
                    val ok = ImageOps.export(
                        context = context,
                        bitmap = out,
                        settings = exportSettings,
                        sourceUri = uri,
                        stripExif = exportSettings.stripExif,
                    )
                    if (ok) succeeded++ else failed++
                    if (out !== src) out.recycle()
                    src.recycle()
                }
            } catch (t: Throwable) {
                failed++
            }
            withContext(Dispatchers.Main) {
                onProgress(
                    BatchProgress(
                        index = itemIndex,
                        total = uris.size,
                        currentUri = uri,
                        succeeded = succeeded,
                        failed = failed,
                        currentName = name,
                    ),
                )
            }
        }
        BatchProgress(
            index = uris.size,
            total = uris.size,
            currentUri = null,
            succeeded = succeeded,
            failed = failed,
            currentName = "",
        )
    }
}
