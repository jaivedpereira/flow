/**
 * Flow — the two library pages.
 *
 * HomeTab is the landing page: a studio hero card with quick actions & stats,
 * followed by the most recent edits. PhotosTab is the full library with filters,
 * working sort order cycling, multi-select mode, albums, and project actions.
 */

package com.zyon.flow.ui

import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zyon.flow.R
import com.zyon.flow.edit.Album
import com.zyon.flow.edit.AlbumStore
import com.zyon.flow.edit.Project
import com.zyon.flow.ui.theme.FlowBlack
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowDanger
import com.zyon.flow.ui.theme.FlowElevated
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowSurface
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import com.zyon.flow.ui.theme.GlassTint
import com.zyon.flow.ui.theme.glass
import com.zyon.flow.ui.theme.glassControl

private enum class PhotoFilter { ALL, FAVOURITES, ALBUMS }

private enum class PhotoSort {
    RECENT,
    OLDEST,
    FAVOURITES,
    ;

    fun next(): PhotoSort = when (this) {
        RECENT -> OLDEST
        OLDEST -> FAVOURITES
        FAVOURITES -> RECENT
    }
}

// ================================================================ INÍCIO

@Composable
internal fun HomeTab(
    projects: List<Project>,
    thumbs: Map<Long, Bitmap>,
    albums: List<Album>,
    recipesCount: Int,
    onImport: () -> Unit,
    onBatch: () -> Unit,
    onOpen: (Project) -> Unit,
    onSeeAll: () -> Unit,
    onToggleFavorite: (Project) -> Unit,
    onDuplicate: (Project) -> Unit,
    onDelete: (Project) -> Unit,
    onAlbumsChanged: (List<Album>) -> Unit,
) {
    val context = LocalContext.current
    val recent = projects.take(6)
    val favCount = remember(projects) { projects.count { it.favorite } }
    var actionTarget by remember { mutableStateOf<Project?>(null) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // ---- hero
        item(span = { GridItemSpan(3) }) {
            HeroCard(
                cover = recent.firstOrNull()?.let { thumbs[it.id] },
                projectsCount = projects.size,
                favCount = favCount,
                recipesCount = recipesCount,
                onImport = onImport,
                onBatch = onBatch,
            )
        }

        // ---- section title
        item(span = { GridItemSpan(3) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.home_recent),
                    color = FlowText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.home_see_all),
                    color = if (projects.isNotEmpty()) FlowCream.copy(alpha = 0.85f) else FlowTextDim,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = projects.isNotEmpty(), onClick = onSeeAll)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }

        if (recent.isEmpty()) {
            item(span = { GridItemSpan(3) }) { EmptyLibrary(onImport) }
        } else {
            items(recent, key = { it.id }) { p ->
                val tag = p.lookTag()
                PhotoTile(
                    thumb = thumbs[p.id],
                    lookTag = tag ?: stringResource(R.string.lib_custom_look),
                    hasNamedLook = tag != null,
                    favorite = p.favorite,
                    compact = true,
                    modifier = Modifier.aspectRatio(1f),
                    onClick = { onOpen(p) },
                    onLongClick = { actionTarget = p },
                    onFavorite = { onToggleFavorite(p) },
                )
            }

            item(span = { GridItemSpan(3) }) {
                LibraryFooter(projects.size)
            }
        }
    }

    actionTarget?.let { target ->
        PhotoActionDialog(
            project = target,
            albums = albums,
            currentAlbum = null,
            onDismiss = { actionTarget = null },
            onToggleFavorite = {
                onToggleFavorite(target)
                actionTarget = null
            },
            onDuplicate = {
                onDuplicate(target)
                actionTarget = null
            },
            onAddToAlbum = { album ->
                onAlbumsChanged(AlbumStore.add(context, album.id, listOf(target.id)))
                actionTarget = null
            },
            onRemoveFromAlbum = null,
            onDelete = {
                actionTarget = null
                onDelete(target)
            },
        )
    }
}

@Composable
private fun HeroCard(
    cover: Bitmap?,
    projectsCount: Int,
    favCount: Int,
    recipesCount: Int,
    onImport: () -> Unit,
    onBatch: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(244.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF1A1722), Color(0xFF111017), Color(0xFF19151C)),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(24.dp)),
    ) {
        if (cover != null) {
            Image(
                bitmap = cover.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.34f),
                            0.50f to Color.Black.copy(alpha = 0.52f),
                            1f to Color.Black.copy(alpha = 0.86f),
                        ),
                    ),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(18.dp),
        ) {
            // top row: studio badge + quick library stats
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(FlowCream.copy(alpha = 0.16f))
                        .border(1.dp, FlowCream.copy(alpha = 0.30f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SparkGlyph(FlowCream)
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.hero_pill),
                        color = FlowCream,
                        fontSize = 7.sp,
                        letterSpacing = 1.4.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                if (projectsCount > 0 || recipesCount > 0) {
                    val statParts = buildList {
                        if (projectsCount > 0) add(stringResource(R.string.lib_stat_photos, projectsCount))
                        if (recipesCount > 0) add(stringResource(R.string.lib_stat_recipes, recipesCount))
                        if (favCount > 0 && size < 2) add(stringResource(R.string.lib_stat_favs, favCount))
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(FlowBlack.copy(alpha = 0.55f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = statParts.joinToString(" · "),
                            color = FlowText.copy(alpha = 0.85f),
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            Text(
                text = stringResource(R.string.hero_title),
                color = Color.White,
                fontSize = 23.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = stringResource(R.string.hero_sub),
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 11.sp,
            )
            Spacer(Modifier.height(14.dp))

            // quick action buttons: Import + Batch
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(FlowCream)
                        .clickable(onClick = onImport)
                        .padding(horizontal = 15.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.hero_cta),
                        color = FlowBlack,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.3.sp,
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "↗",
                        color = FlowBlack,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(FlowBlack.copy(alpha = 0.56f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                        .clickable(onClick = onBatch)
                        .padding(horizontal = 13.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BatchGlyph(FlowCream)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.lib_hero_batch),
                        color = FlowText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun SparkGlyph(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(9.dp)) {
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.5f, 0f)
            lineTo(size.width * 0.62f, size.height * 0.38f)
            lineTo(size.width, size.height * 0.5f)
            lineTo(size.width * 0.62f, size.height * 0.62f)
            lineTo(size.width * 0.5f, size.height)
            lineTo(size.width * 0.38f, size.height * 0.62f)
            lineTo(0f, size.height * 0.5f)
            lineTo(size.width * 0.38f, size.height * 0.38f)
            close()
        }
        drawPath(p, tint)
    }
}

// ================================================================ MINHAS FOTOS

@Composable
internal fun PhotosTab(
    projects: List<Project>,
    thumbs: Map<Long, Bitmap>,
    albums: List<Album>,
    onImport: () -> Unit,
    onOpen: (Project) -> Unit,
    onToggleFavorite: (Project) -> Unit,
    onDuplicate: (Project) -> Unit,
    onDelete: (Project) -> Unit,
    onDeleteMany: (List<Project>) -> Unit,
    onAlbumsChanged: (List<Album>) -> Unit,
) {
    val context = LocalContext.current
    var filter by remember { mutableStateOf(PhotoFilter.ALL) }
    var sort by remember { mutableStateOf(PhotoSort.RECENT) }
    var selectedAlbumId by remember { mutableStateOf<Long?>(null) }
    var creatingAlbum by remember { mutableStateOf(false) }
    var deletingAlbum by remember { mutableStateOf<Album?>(null) }
    var actionTarget by remember { mutableStateOf<Project?>(null) }

    // multi-select state
    var selecting by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    var bulkAlbumPicker by remember { mutableStateOf(false) }

    // Always look up the live Album so edits/removals never show stale contents.
    val selectedAlbum = remember(albums, selectedAlbumId) {
        albums.firstOrNull { it.id == selectedAlbumId }
    }
    val inAlbumGrid = filter == PhotoFilter.ALBUMS && selectedAlbum == null

    val favourites = remember(projects) { projects.filter { it.favorite } }
    val filtered = remember(projects, favourites, filter, selectedAlbum) {
        when (filter) {
            PhotoFilter.ALL -> projects
            PhotoFilter.FAVOURITES -> favourites
            PhotoFilter.ALBUMS -> selectedAlbum?.let { a -> projects.filter { it.id in a.projectIds } } ?: emptyList()
        }
    }
    val shown = remember(filtered, sort) {
        when (sort) {
            PhotoSort.RECENT -> filtered.sortedByDescending { it.updatedAt }
            PhotoSort.OLDEST -> filtered.sortedBy { it.updatedAt }
            PhotoSort.FAVOURITES -> filtered.sortedWith(
                compareByDescending<Project> { it.favorite }.thenByDescending { it.updatedAt },
            )
        }
    }

    // Keep selection ids valid if projects change
    val validSelectedIds = remember(selectedIds, shown) {
        val visibleSet = shown.map { it.id }.toSet()
        selectedIds.intersect(visibleSet)
    }

    fun exitSelection() {
        selecting = false
        selectedIds = emptySet()
    }

    Column(Modifier.fillMaxSize()) {
        // ---- title row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 22.dp, end = 18.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.nav_photos),
                    color = FlowText,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.photos_sub),
                    color = FlowTextDim,
                    fontSize = 10.sp,
                )
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .glassControl(shape = CircleShape, tint = GlassTint.CONTROL)
                    .clickable(onClick = onImport),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "+", color = FlowCream, fontSize = 19.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        // ---- filter pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            FilterPill(
                text = stringResource(R.string.filter_all) + " " + projects.size,
                active = filter == PhotoFilter.ALL,
                icon = null,
            ) {
                filter = PhotoFilter.ALL
                selectedAlbumId = null
                exitSelection()
            }
            FilterPill(
                text = stringResource(R.string.filter_fav) + " " + favourites.size,
                active = filter == PhotoFilter.FAVOURITES,
                icon = "♥",
            ) {
                filter = PhotoFilter.FAVOURITES
                selectedAlbumId = null
                exitSelection()
            }
            FilterPill(
                text = stringResource(R.string.filter_albums) + if (albums.isNotEmpty()) " ${albums.size}" else "",
                active = filter == PhotoFilter.ALBUMS,
                icon = "▤",
            ) {
                filter = PhotoFilter.ALBUMS
                selectedAlbumId = null
                exitSelection()
            }
        }

        // ---- album header bar when inside an album
        if (filter == PhotoFilter.ALBUMS && selectedAlbum != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 22.dp, end = 22.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(FlowElevated)
                        .border(1.dp, FlowLine, RoundedCornerShape(10.dp))
                        .clickable {
                            selectedAlbumId = null
                            exitSelection()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = "←", color = FlowCream, fontSize = 12.sp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = selectedAlbum.name,
                        color = FlowText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.lib_album_photos_count, shown.size),
                    color = FlowTextDim,
                    fontSize = 10.sp,
                )
            }
        }

        // ---- toolbar (sort + select)
        if (!inAlbumGrid) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val sortLabel = when (sort) {
                    PhotoSort.RECENT -> stringResource(R.string.sort_recent)
                    PhotoSort.OLDEST -> stringResource(R.string.lib_sort_oldest)
                    PhotoSort.FAVOURITES -> stringResource(R.string.lib_sort_favs)
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(FlowSurface)
                        .border(1.dp, FlowLine, RoundedCornerShape(8.dp))
                        .clickable { sort = sort.next() }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$sortLabel ▾",
                        color = FlowText.copy(alpha = 0.85f),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                if (shown.isNotEmpty()) {
                    Text(
                        text = stringResource(if (selecting) R.string.lib_select_done else R.string.select_mode),
                        color = if (selecting) FlowCream else FlowTextDim,
                        fontSize = 10.sp,
                        fontWeight = if (selecting) FontWeight.SemiBold else FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selecting) FlowCream.copy(alpha = 0.14f) else Color.Transparent)
                            .clickable {
                                if (selecting) exitSelection() else selecting = true
                            }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        } else {
            Spacer(Modifier.height(10.dp))
        }

        // ---- multi-select action bar
        if (selecting && !inAlbumGrid) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 22.dp, end = 22.dp, bottom = 10.dp)
                    .glassControl(shape = RoundedCornerShape(13.dp), tint = GlassTint.CONTROL)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.lib_selected_count, validSelectedIds.size),
                    color = FlowText,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = stringResource(R.string.lib_select_all),
                    color = FlowCream,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(FlowElevated)
                        .clickable {
                            selectedIds = if (validSelectedIds.size == shown.size) {
                                emptySet()
                            } else {
                                shown.map { it.id }.toSet()
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                )
                if (albums.isNotEmpty() && validSelectedIds.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.filter_albums),
                        color = FlowText,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(FlowElevated)
                            .clickable { bulkAlbumPicker = true }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
                if (validSelectedIds.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.delete),
                        color = FlowDanger,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(FlowDanger.copy(alpha = 0.14f))
                            .clickable { confirmBulkDelete = true }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
        }

        // ---- grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
            modifier = Modifier.weight(1f),
        ) {
            if (inAlbumGrid) {
                items(albums, key = { "alb_" + it.id }) { album ->
                    val members = projects.filter { it.id in album.projectIds }
                    val cover = members.firstOrNull()?.let { thumbs[it.id] }
                    AlbumTile(
                        album = album,
                        cover = cover,
                        count = members.size,
                        onClick = { selectedAlbumId = album.id },
                        onDelete = { deletingAlbum = album },
                    )
                }
                item(span = { GridItemSpan(2) }) {
                    CreateAlbumCard(hasExisting = albums.isNotEmpty()) { creatingAlbum = true }
                }
                if (albums.isEmpty()) {
                    item(span = { GridItemSpan(2) }) {
                        Text(
                            text = stringResource(R.string.albums_hint),
                            color = FlowTextDim,
                            fontSize = 9.sp,
                            modifier = Modifier.padding(vertical = 6.dp),
                        )
                    }
                }
            } else {
                if (shown.isEmpty()) {
                    item(span = { GridItemSpan(2) }) {
                        Text(
                            text = stringResource(
                                if (selectedAlbum != null) R.string.lib_album_empty else R.string.photos_empty,
                            ),
                            color = FlowTextDim,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(vertical = 30.dp),
                        )
                    }
                }
                items(shown, key = { it.id }) { p ->
                    val tag = p.lookTag()
                    val isSelected = p.id in validSelectedIds
                    PhotoTile(
                        thumb = thumbs[p.id],
                        lookTag = tag ?: stringResource(R.string.lib_custom_look),
                        hasNamedLook = tag != null,
                        favorite = p.favorite,
                        compact = false,
                        selectable = selecting,
                        selected = isSelected,
                        modifier = Modifier.aspectRatio(0.86f),
                        onClick = {
                            if (selecting) {
                                selectedIds = if (isSelected) selectedIds - p.id else selectedIds + p.id
                            } else {
                                onOpen(p)
                            }
                        },
                        onLongClick = {
                            if (!selecting) actionTarget = p
                        },
                        onFavorite = if (selecting) null else {
                            { onToggleFavorite(p) }
                        },
                    )
                }

                if (shown.isNotEmpty()) {
                    item(span = { GridItemSpan(2) }) {
                        LibraryFooter(shown.size)
                    }
                }
            }
        }
    }

    actionTarget?.let { target ->
        PhotoActionDialog(
            project = target,
            albums = albums,
            currentAlbum = selectedAlbum,
            onDismiss = { actionTarget = null },
            onToggleFavorite = {
                onToggleFavorite(target)
                actionTarget = null
            },
            onDuplicate = {
                onDuplicate(target)
                actionTarget = null
            },
            onAddToAlbum = { album ->
                onAlbumsChanged(AlbumStore.add(context, album.id, listOf(target.id)))
                actionTarget = null
            },
            onRemoveFromAlbum = selectedAlbum?.let { album ->
                {
                    onAlbumsChanged(AlbumStore.remove(context, album.id, listOf(target.id)))
                    actionTarget = null
                }
            },
            onDelete = {
                actionTarget = null
                onDelete(target)
            },
        )
    }

    if (creatingAlbum) {
        AlbumNameDialog(
            onCreate = { name ->
                onAlbumsChanged(AlbumStore.create(context, name))
                creatingAlbum = false
            },
            onDismiss = { creatingAlbum = false },
        )
    }

    deletingAlbum?.let { album ->
        ConfirmDialog(
            title = stringResource(R.string.lib_album_delete_q, album.name),
            body = stringResource(R.string.lib_album_delete_body),
            confirmLabel = stringResource(R.string.delete),
            onDismiss = { deletingAlbum = null },
            onConfirm = {
                if (selectedAlbumId == album.id) selectedAlbumId = null
                onAlbumsChanged(AlbumStore.delete(context, album.id))
                deletingAlbum = null
            },
        )
    }

    if (confirmBulkDelete && validSelectedIds.isNotEmpty()) {
        val targets = shown.filter { it.id in validSelectedIds }
        ConfirmDialog(
            title = stringResource(R.string.lib_select_delete_q, targets.size),
            body = stringResource(R.string.delete_photo_body),
            confirmLabel = stringResource(R.string.delete),
            onDismiss = { confirmBulkDelete = false },
            onConfirm = {
                confirmBulkDelete = false
                exitSelection()
                onDeleteMany(targets)
            },
        )
    }

    if (bulkAlbumPicker && validSelectedIds.isNotEmpty()) {
        Dialog(onDismissRequest = { bulkAlbumPicker = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glass(shape = RoundedCornerShape(20.dp), tint = GlassTint.PANEL, elevation = 16.dp)
                    .padding(18.dp),
            ) {
                Text(
                    text = stringResource(R.string.add_to_album),
                    color = FlowTextDim,
                    fontSize = 8.sp,
                    letterSpacing = 1.2.sp,
                )
                Spacer(Modifier.height(10.dp))
                albums.forEach { album ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(FlowElevated)
                            .clickable {
                                onAlbumsChanged(AlbumStore.add(context, album.id, validSelectedIds))
                                bulkAlbumPicker = false
                                exitSelection()
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text = "▤", color = FlowCream.copy(alpha = 0.8f), fontSize = 11.sp)
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = album.name,
                            color = FlowText,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

// ================================================================ pieces

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoTile(
    thumb: Bitmap?,
    lookTag: String,
    hasNamedLook: Boolean,
    favorite: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
    selectable: Boolean = false,
    selected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFavorite: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(FlowElevated)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) FlowCream else Color.White.copy(alpha = 0.08f),
                shape = shape,
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        if (thumb != null) {
            Image(
                bitmap = thumb.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // subtle bottom gradient so the look tag stays readable over bright photos
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(if (compact) 34.dp else 44.dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.65f),
                    ),
                ),
        )

        // cube / look tag pill
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(if (compact) 5.dp else 7.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(FlowBlack.copy(alpha = 0.68f))
                .border(
                    0.5.dp,
                    if (hasNamedLook) FlowCream.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.14f),
                    RoundedCornerShape(6.dp),
                )
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (hasNamedLook) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(FlowCream),
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = lookTag,
                color = if (hasNamedLook) FlowCream else Color.White.copy(alpha = 0.85f),
                fontSize = if (compact) 7.sp else 8.sp,
                fontWeight = if (hasNamedLook) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // selection checkbox OR favourite indicator
        if (selectable) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (selected) FlowCream else FlowBlack.copy(alpha = 0.55f))
                    .border(
                        1.dp,
                        if (selected) FlowCream else Color.White.copy(alpha = 0.55f),
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Text(
                        text = "✓",
                        color = FlowBlack,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        } else if (onFavorite != null) {
            val showHeart = !compact || favorite
            if (showHeart) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(if (compact) 5.dp else 6.dp)
                        .size(if (compact) 20.dp else 24.dp)
                        .clip(CircleShape)
                        .background(FlowBlack.copy(alpha = 0.58f))
                        .clickable(onClick = onFavorite),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (favorite) "♥" else "♡",
                        color = if (favorite) Color(0xFFFF6B8A) else Color.White.copy(alpha = 0.82f),
                        fontSize = if (compact) 10.sp else 11.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterPill(
    text: String,
    active: Boolean,
    icon: String?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .glassControl(
                shape = RoundedCornerShape(18.dp),
                tint = if (active) GlassTint.ACTIVE else GlassTint.PANEL,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Text(
                text = icon,
                color = if (active) FlowCream else FlowTextDim,
                fontSize = 9.sp,
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = text,
            color = if (active) FlowCream else FlowTextDim,
            fontSize = 9.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun AlbumTile(
    album: Album,
    cover: Bitmap?,
    count: Int,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(FlowElevated)
            .border(1.dp, FlowLine, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .background(FlowSurface),
            contentAlignment = Alignment.Center,
        ) {
            if (cover != null) {
                Image(
                    bitmap = cover.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(text = "▤", color = FlowCream.copy(alpha = 0.45f), fontSize = 24.sp)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(FlowBlack.copy(alpha = 0.62f))
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "×", color = FlowTextDim, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = album.name,
                color = FlowText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.lib_album_photos_count, count),
                color = FlowTextDim,
                fontSize = 9.sp,
            )
        }
    }
}

@Composable
private fun CreateAlbumCard(hasExisting: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(FlowElevated)
            .border(1.dp, FlowLine, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(if (hasExisting) R.string.lib_new_album else R.string.album_create),
                color = FlowText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.album_create_sub),
                color = FlowTextDim,
                fontSize = 9.sp,
            )
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .glassControl(shape = CircleShape, tint = GlassTint.CONTROL),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "+", color = FlowCream, fontSize = 16.sp)
        }
    }
}

@Composable
private fun LibraryFooter(count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = count.toString() + " " + stringResource(R.string.photos_footer),
            color = FlowTextDim.copy(alpha = 0.75f),
            fontSize = 9.sp,
        )
    }
}

@Composable
private fun EmptyLibrary(onImport: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.home_empty_title),
            color = FlowText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.home_empty_body),
            color = FlowTextDim,
            fontSize = 10.sp,
        )
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .glassControl(shape = RoundedCornerShape(11.dp), tint = GlassTint.ACTIVE)
                .clickable(onClick = onImport)
                .padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            Text(
                text = stringResource(R.string.home_new_photo),
                color = FlowCream,
                fontSize = 10.sp,
                letterSpacing = 1.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/**
 * Long-press actions for a project: favorite, duplicate, manage album membership, or delete.
 */
@Composable
private fun PhotoActionDialog(
    project: Project,
    albums: List<Album>,
    currentAlbum: Album?,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDuplicate: () -> Unit,
    onAddToAlbum: (Album) -> Unit,
    onRemoveFromAlbum: (() -> Unit)?,
    onDelete: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glass(shape = RoundedCornerShape(20.dp), tint = GlassTint.PANEL, elevation = 16.dp)
                .padding(18.dp),
        ) {
            // quick actions
            DialogActionRow(
                icon = if (project.favorite) "♥" else "♡",
                iconTint = if (project.favorite) Color(0xFFFF6B8A) else FlowCream,
                label = stringResource(
                    if (project.favorite) R.string.lib_action_unfavorite else R.string.lib_action_favorite,
                ),
                onClick = onToggleFavorite,
            )
            Spacer(Modifier.height(6.dp))
            DialogActionRow(
                icon = "⧉",
                iconTint = FlowCream,
                label = stringResource(R.string.lib_action_duplicate),
                onClick = onDuplicate,
            )

            if (currentAlbum != null && onRemoveFromAlbum != null) {
                Spacer(Modifier.height(6.dp))
                DialogActionRow(
                    icon = "−",
                    iconTint = FlowTextDim,
                    label = stringResource(R.string.lib_action_remove_album),
                    onClick = onRemoveFromAlbum,
                )
            }

            val availableAlbums = albums.filter { it.id != currentAlbum?.id }
            if (availableAlbums.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.add_to_album),
                    color = FlowTextDim,
                    fontSize = 8.sp,
                    letterSpacing = 1.2.sp,
                )
                Spacer(Modifier.height(6.dp))
                availableAlbums.forEach { album ->
                    DialogActionRow(
                        icon = "▤",
                        iconTint = FlowCream.copy(alpha = 0.8f),
                        label = album.name,
                        onClick = { onAddToAlbum(album) },
                    )
                    Spacer(Modifier.height(4.dp))
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.delete_photo_q),
                color = FlowText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.delete_photo_body),
                color = FlowTextDim,
                fontSize = 9.sp,
            )
            Spacer(Modifier.height(14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .glassControl(shape = RoundedCornerShape(11.dp), tint = GlassTint.PANEL)
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.cancel), color = FlowTextDim, fontSize = 11.sp)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(FlowDanger.copy(alpha = 0.16f))
                        .border(1.dp, FlowDanger.copy(alpha = 0.45f), RoundedCornerShape(11.dp))
                        .clickable(onClick = onDelete)
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.delete),
                        color = FlowDanger,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun DialogActionRow(
    icon: String,
    iconTint: Color,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(FlowElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = icon, color = iconTint, fontSize = 12.sp)
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            color = FlowText,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glass(shape = RoundedCornerShape(20.dp), tint = GlassTint.PANEL, elevation = 16.dp)
                .padding(18.dp),
        ) {
            Text(
                text = title,
                color = FlowText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = body,
                color = FlowTextDim,
                fontSize = 10.sp,
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .glassControl(shape = RoundedCornerShape(11.dp), tint = GlassTint.PANEL)
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.cancel), color = FlowTextDim, fontSize = 11.sp)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(FlowDanger.copy(alpha = 0.16f))
                        .border(1.dp, FlowDanger.copy(alpha = 0.45f), RoundedCornerShape(11.dp))
                        .clickable(onClick = onConfirm)
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = confirmLabel,
                        color = FlowDanger,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumNameDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .glass(shape = RoundedCornerShape(20.dp), tint = GlassTint.PANEL, elevation = 16.dp)
                .padding(18.dp),
        ) {
            Text(
                text = stringResource(R.string.album_name),
                color = FlowText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = FlowText, fontSize = 13.sp),
                colors = TextFieldDefaults.colors(
                    focusedTextColor = FlowText,
                    unfocusedTextColor = FlowText,
                    focusedContainerColor = FlowElevated,
                    unfocusedContainerColor = FlowElevated,
                    focusedIndicatorColor = FlowCream,
                    unfocusedIndicatorColor = FlowLine,
                    cursorColor = FlowCream,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .glassControl(shape = RoundedCornerShape(11.dp), tint = GlassTint.PANEL)
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.cancel), color = FlowTextDim, fontSize = 11.sp)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .glassControl(shape = RoundedCornerShape(11.dp), tint = GlassTint.ACTIVE)
                        .clickable { onCreate(name) }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.album_create_do), color = FlowCream, fontSize = 11.sp)
                }
            }
        }
    }
}
