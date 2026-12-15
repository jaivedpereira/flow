/**
 * Flow — photo store.
 *
 * Picker URIs (content://media/picker/…) are granted only to the activity that
 * received them. Once the app restarts the grant is gone, so reopening a saved
 * project threw SecurityException. The fix is to copy the photo into app storage
 * on import and keep working from our own file, which is also faster to decode
 * and survives the picker being replaced.
 */

package com.zyon.flow.edit

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

object PhotoStore {

    private fun dir(context: Context): File =
        File(context.filesDir, "photos").apply { mkdirs() }

    private fun keyOf(uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(uri.toString().toByteArray())
        return hash.joinToString("") { "%02x".format(it) }.take(24)
    }

    private fun isInsideStore(context: Context, file: File): Boolean = runCatching {
        val root = dir(context).canonicalPath + File.separator
        file.canonicalPath.startsWith(root)
    }.getOrDefault(false)

    /**
     * Copy a picked photo into internal storage and return its local URI.
     * Writes atomically through a temp file so interrupted copies never leave
     * corrupt files behind. Falls back to the original URI if the copy fails.
     */
    suspend fun import(context: Context, uri: Uri): Uri = withContext(Dispatchers.IO) {
        // Already stored in our private photos/ folder?
        if (uri.scheme == "file") {
            val f = uri.path?.let { File(it) }
            if (f != null && f.exists() && f.length() > 0 && isInsideStore(context, f)) {
                return@withContext uri
            }
        }
        val folder = dir(context)
        val key = keyOf(uri)
        val target = File(folder, "$key.jpg")
        if (target.exists() && target.length() > 0) return@withContext Uri.fromFile(target)

        val temp = File(folder, "$key.tmp")
        try {
            val copied = if (uri.scheme == "file") {
                val src = uri.path?.let { File(it) }
                if (src != null && src.exists()) {
                    src.inputStream().use { input ->
                        temp.outputStream().use { output -> input.copyTo(output) }
                    }
                    true
                } else {
                    false
                }
            } else {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                    true
                } ?: false
            }
            if (copied && temp.exists() && temp.length() > 0) {
                if (temp.renameTo(target)) {
                    Uri.fromFile(target)
                } else {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                    Uri.fromFile(target)
                }
            } else {
                temp.delete()
                uri
            }
        } catch (t: Throwable) {
            runCatching { temp.delete() }
            uri
        }
    }

    /**
     * Create an independent copy of an existing photo in private storage so a
     * duplicated project owns its own file and deleting one never breaks the other.
     */
    suspend fun duplicate(context: Context, stored: String): Uri? = withContext(Dispatchers.IO) {
        val uri = Uri.parse(stored)
        val folder = dir(context)
        val stamp = "dup_${System.currentTimeMillis()}_${keyOf(uri).take(8)}"
        val target = File(folder, "$stamp.jpg")
        val temp = File(folder, "$stamp.tmp")
        try {
            val copied = if (uri.scheme == "file") {
                val src = uri.path?.let { File(it) }
                if (src != null && src.exists()) {
                    src.inputStream().use { input ->
                        temp.outputStream().use { output -> input.copyTo(output) }
                    }
                    true
                } else {
                    false
                }
            } else {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                    true
                } ?: false
            }
            if (copied && temp.exists() && temp.length() > 0) {
                if (!temp.renameTo(target)) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                Uri.fromFile(target)
            } else {
                temp.delete()
                null
            }
        } catch (t: Throwable) {
            runCatching { temp.delete() }
            null
        }
    }

    /** True when the stored reference still points at something readable. */
    fun exists(stored: String): Boolean = runCatching {
        val u = Uri.parse(stored)
        if (u.scheme == "file") {
            u.path?.let { File(it).exists() } == true
        } else {
            false
        }
    }.getOrDefault(false)

    fun folderSize(context: Context): Long =
        dir(context).listFiles()?.sumOf { it.length() } ?: 0L

    fun count(context: Context): Int =
        dir(context).listFiles()?.count { it.isFile && !it.name.endsWith(".tmp") } ?: 0

    /**
     * Delete the app-local copy behind a project. Only touches files inside our
     * own photos/ folder, so a project pointing at an outside URI is left alone.
     */
    fun delete(context: Context, stored: String) {
        runCatching {
            val u = Uri.parse(stored)
            if (u.scheme != "file") return
            val path = u.path ?: return
            val f = File(path)
            if (isInsideStore(context, f) && f.exists()) f.delete()
        }
    }

    /**
     * Remove orphaned photo files (e.g. from abandoned imports or batch copies)
     * that are not referenced by any saved project. Returns bytes freed.
     */
    fun purgeOrphans(context: Context, activePhotoUris: Set<String>): Long {
        val activePaths = activePhotoUris.mapNotNull { stored ->
            runCatching {
                val u = Uri.parse(stored)
                if (u.scheme == "file") u.path?.let { File(it).canonicalPath } else null
            }.getOrNull()
        }.toSet()
        var freed = 0L
        dir(context).listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val path = runCatching { file.canonicalPath }.getOrNull() ?: return@forEach
            if (path !in activePaths) {
                val len = file.length()
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    freed += len
                }
            }
        }
        return freed
    }

    fun clear(context: Context) {
        dir(context).listFiles()?.forEach { it.delete() }
    }
}
