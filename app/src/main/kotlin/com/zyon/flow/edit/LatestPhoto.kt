/**
 * Flow — quick lookup for the device's newest photo.
 *
 * Queries MediaStore sorted by DATE_ADDED descending with a 1-row limit so
 * "Edit latest" and the launcher shortcut open straight into the editor.
 */

package com.zyon.flow.edit

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.core.content.ContextCompat

object LatestPhoto {

    const val ACTION_EDIT_LATEST = "com.zyon.flow.ACTION_EDIT_LATEST"

    /** Runtime permission needed to query the gallery on this API level. */
    fun requiredPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }

    /** True when full or Android 14+ user-selected image read permission is granted. */
    fun hasPermission(context: Context): Boolean {
        val primary = ContextCompat.checkSelfPermission(context, requiredPermission()) ==
            PackageManager.PERMISSION_GRANTED
        if (primary) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            ) == PackageManager.PERMISSION_GRANTED
        }
        return false
    }

    /**
     * Return the content URI of the most recently added image in MediaStore,
     * or null if permission is missing, the gallery is empty, or the query fails.
     */
    fun findLatestUri(context: Context): Uri? = runCatching {
        val projection = arrayOf(MediaStore.Images.Media._ID)
        val queryArgs = Bundle().apply {
            putStringArray(
                ContentResolver.QUERY_ARG_SORT_COLUMNS,
                arrayOf(MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media._ID),
            )
            putInt(
                ContentResolver.QUERY_ARG_SORT_DIRECTION,
                ContentResolver.QUERY_SORT_DIRECTION_DESCENDING,
            )
            putInt(ContentResolver.QUERY_ARG_LIMIT, 1)
        }
        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            queryArgs,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val id = cursor.getLong(0)
                ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
            } else {
                null
            }
        }
    }.getOrNull()
}
