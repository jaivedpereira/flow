/**
 * Flow — albums.
 *
 * An album is a name and a set of project ids. Deliberately not a folder: photos
 * live in the library and an album only references them, so deleting an album
 * never touches a photo and one photo can sit in several albums.
 */

package com.zyon.flow.edit

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Album(
    val id: Long,
    val name: String,
    val projectIds: Set<Long> = emptySet(),
    val createdAt: Long = System.currentTimeMillis(),
)

object AlbumStore {

    private fun file(context: Context) = File(context.filesDir, "albums.json")

    fun load(context: Context): List<Album> {
        val f = file(context)
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val ids = o.optJSONArray("ids") ?: JSONArray()
                Album(
                    id = o.optLong("id", 0L),
                    name = o.optString("name", "Album"),
                    projectIds = (0 until ids.length()).map { ids.optLong(it, 0L) }.toSet(),
                    createdAt = o.optLong("createdAt", 0L),
                )
            }
        }.getOrDefault(emptyList())
    }

    fun save(context: Context, albums: List<Album>) {
        val arr = JSONArray()
        albums.forEach { a ->
            arr.put(
                JSONObject().apply {
                    put("id", a.id)
                    put("name", a.name)
                    put("createdAt", a.createdAt)
                    put("ids", JSONArray().apply { a.projectIds.forEach { put(it) } })
                },
            )
        }
        runCatching { file(context).writeText(arr.toString()) }
    }

    fun create(context: Context, name: String): List<Album> {
        val current = load(context)
        var id = System.currentTimeMillis()
        while (current.any { it.id == id }) id++
        val albums = current + Album(id = id, name = name.trim().ifBlank { "Album" })
        save(context, albums)
        return albums
    }

    fun delete(context: Context, id: Long): List<Album> {
        val albums = load(context).filterNot { it.id == id }
        save(context, albums)
        return albums
    }

    fun add(context: Context, albumId: Long, projectIds: Collection<Long>): List<Album> {
        val albums = load(context).map {
            if (it.id == albumId) it.copy(projectIds = it.projectIds + projectIds) else it
        }
        save(context, albums)
        return albums
    }

    fun remove(context: Context, albumId: Long, projectIds: Collection<Long>): List<Album> {
        val toRemove = projectIds.toSet()
        val albums = load(context).map {
            if (it.id == albumId) it.copy(projectIds = it.projectIds - toRemove) else it
        }
        save(context, albums)
        return albums
    }

    /** Remove deleted project ids from every album so stale references never linger. */
    fun pruneProject(context: Context, projectId: Long): List<Album> =
        pruneProjects(context, listOf(projectId))

    fun pruneProjects(context: Context, projectIds: Collection<Long>): List<Album> {
        if (projectIds.isEmpty()) return load(context)
        val drop = projectIds.toSet()
        val current = load(context)
        var changed = false
        val next = current.map { album ->
            val filtered = album.projectIds - drop
            if (filtered.size != album.projectIds.size) {
                changed = true
                album.copy(projectIds = filtered)
            } else {
                album
            }
        }
        if (changed) save(context, next)
        return next
    }
}
