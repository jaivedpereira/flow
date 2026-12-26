/**
 * Flow — persistent LRU disk cache for rendered project thumbnails.
 *
 * Lives under cacheDir/flow_thumbs with a 64 MB budget evicted oldest-touched
 * first. Keyed by "<projectId>_<updatedAt>.jpg" so any edit invalidates the
 * prior render automatically.
 */

package com.zyon.flow.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

object ThumbDiskCache {

    const val DIR_NAME = "flow_thumbs"
    const val MAX_BYTES: Long = 64L * 1024L * 1024L
    const val JPEG_QUALITY = 90

    fun dir(context: Context): File =
        File(context.cacheDir, DIR_NAME).apply { mkdirs() }

    /** Safe filename key for a project thumbnail at a specific edit timestamp. */
    fun keyFileName(projectId: Long, updatedAt: Long): String =
        "${projectId}_${updatedAt}.jpg"

    /** Parse a `<projectId>_<updatedAt>.jpg` filename, or null if unrelated. */
    fun parseKey(fileName: String): Pair<Long, Long>? {
        if (!fileName.endsWith(".jpg")) return null
        val stem = fileName.removeSuffix(".jpg")
        val sep = stem.indexOf('_')
        if (sep <= 0 || sep >= stem.lastIndex) return null
        val id = stem.substring(0, sep).toLongOrNull() ?: return null
        val stamp = stem.substring(sep + 1).toLongOrNull() ?: return null
        return id to stamp
    }

    /** Decode a cached thumbnail and refresh its mtime for LRU ordering. */
    fun get(context: Context, projectId: Long, updatedAt: Long): Bitmap? {
        val file = File(dir(context), keyFileName(projectId, updatedAt))
        if (!file.isFile || file.length() <= 0L) return null
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }.getOrNull()
        if (decoded != null) {
            runCatching { file.setLastModified(System.currentTimeMillis()) }
            return decoded
        }
        runCatching { file.delete() }
        return null
    }

    /** Atomically persist a rendered thumbnail at JPEG 90 and enforce the 64 MB LRU cap. */
    fun put(
        context: Context,
        projectId: Long,
        updatedAt: Long,
        bitmap: Bitmap,
        maxBytes: Long = MAX_BYTES,
    ): Boolean {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return false
        val folder = dir(context)
        val targetName = keyFileName(projectId, updatedAt)
        val target = File(folder, targetName)
        val tmp = File(folder, "${targetName}.tmp")
        val ok = runCatching {
            val wrote = tmp.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            if (!wrote || !tmp.exists() || tmp.length() <= 0L) {
                tmp.delete()
                false
            } else {
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                true
            }
        }.getOrDefault(false)
        if (!ok) {
            runCatching { tmp.delete() }
            return false
        }
        // Remove older cached timestamps for this same project immediately.
        val prefix = "${projectId}_"
        folder.listFiles()?.forEach { child ->
            if (child.isFile && child.name.startsWith(prefix) && child.name != targetName) {
                runCatching { child.delete() }
            }
        }
        evictToBudget(folder, maxBytes)
        return true
    }

    /** Remove files whose project no longer exists or has a newer updatedAt stamp. */
    fun prune(context: Context, validStamps: Map<Long, Long>): Long =
        pruneStale(dir(context), validStamps)

    /** Total bytes currently occupied by the disk thumbnail cache. */
    fun sizeBytes(context: Context): Long = dirSizeBytes(File(context.cacheDir, DIR_NAME))

    /** Delete all cached thumbnails and return bytes freed. */
    fun clear(context: Context): Long = clearDir(File(context.cacheDir, DIR_NAME))

    // ---- pure File helpers (JVM-testable without Android runtime) ----

    internal fun dirSizeBytes(folder: File): Long {
        if (!folder.exists() || !folder.isDirectory) return 0L
        return folder.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
    }

    internal fun clearDir(folder: File): Long {
        if (!folder.exists() || !folder.isDirectory) return 0L
        var freed = 0L
        folder.listFiles()?.forEach { child ->
            if (child.isFile) {
                val len = child.length()
                if (runCatching { child.delete() }.getOrDefault(false)) freed += len
            }
        }
        return freed
    }

    internal fun pruneStale(folder: File, validStamps: Map<Long, Long>): Long {
        if (!folder.exists() || !folder.isDirectory) return 0L
        var freed = 0L
        folder.listFiles()?.forEach { child ->
            if (!child.isFile) return@forEach
            val parsed = parseKey(child.name)
            val keep = parsed != null && validStamps[parsed.first] == parsed.second
            if (!keep) {
                val len = child.length()
                if (runCatching { child.delete() }.getOrDefault(false)) freed += len
            }
        }
        return freed
    }

    /**
     * Evict least-recently-modified files until folder size is at or below [maxBytes].
     * Returns bytes freed.
     */
    internal fun evictToBudget(folder: File, maxBytes: Long = MAX_BYTES): Long {
        if (!folder.exists() || !folder.isDirectory) return 0L
        val files = folder.listFiles()?.filter { it.isFile } ?: return 0L
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return 0L

        var freed = 0L
        val oldestFirst = files.sortedWith(compareBy<File> { it.lastModified() }.thenBy { it.name })
        for (f in oldestFirst) {
            if (total <= maxBytes) break
            val len = f.length()
            if (runCatching { f.delete() }.getOrDefault(false)) {
                total -= len
                freed += len
            }
        }
        return freed
    }
}
