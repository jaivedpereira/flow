/**
 * Flow — about & local storage summary.
 *
 * What the app is, local storage & cache controls, technical details, and source
 * links. Version is read from PackageManager at runtime so it never drifts.
 */

package com.zyon.flow.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zyon.flow.R
import com.zyon.flow.edit.AlbumStore
import com.zyon.flow.edit.AppLanguage
import com.zyon.flow.edit.AppLocale
import com.zyon.flow.edit.MaskStore
import com.zyon.flow.edit.PhotoStore
import com.zyon.flow.edit.ProjectStore
import com.zyon.flow.edit.RecipeStore
import com.zyon.flow.ui.theme.FlowAccent
import com.zyon.flow.ui.theme.FlowBlack
import com.zyon.flow.ui.theme.FlowCream
import com.zyon.flow.ui.theme.FlowElevated
import com.zyon.flow.ui.theme.FlowLine
import com.zyon.flow.ui.theme.FlowSurface
import com.zyon.flow.ui.theme.FlowText
import com.zyon.flow.ui.theme.FlowTextDim
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private const val REPO_URL = "https://github.com/jaivedpereira/flow"
private const val RELEASES_URL = "https://github.com/jaivedpereira/flow/releases"

private data class StorageSummary(
    val projectsCount: Int = 0,
    val photosBytes: Long = 0L,
    val masksBytes: Long = 0L,
    val recipesCount: Int = 0,
    val albumsCount: Int = 0,
    val cacheBytes: Long = 0L,
)

@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeLanguage by remember { mutableStateOf(AppLocale.current(context)) }

    val version = remember {
        runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val code = if (Build.VERSION.SDK_INT >= 28) {
                info.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION")
                info.versionCode
            }
            "${info.versionName}  ·  build $code"
        }.getOrDefault("—")
    }

    var storage by remember { mutableStateOf(StorageSummary()) }
    var cacheMsg by remember { mutableStateOf<String?>(null) }

    suspend fun refreshStorage() {
        storage = withContext(Dispatchers.IO) { readStorageSummary(context) }
    }

    LaunchedEffect(Unit) { refreshStorage() }

    fun open(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FlowBlack)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // ---- header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(FlowElevated)
                    .border(1.dp, FlowLine, CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "←", color = FlowText, fontSize = 15.sp)
            }
            Spacer(Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.lib_about_title),
                color = FlowText,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(14.dp))
            BrandBlock(version)
            Spacer(Modifier.height(22.dp))
            LanguageBlock(
                selected = activeLanguage,
                onSelect = { lang ->
                    activeLanguage = lang
                    onSelectLanguage(lang)
                },
            )
            Spacer(Modifier.height(18.dp))
            StorageBlock(
                summary = storage,
                statusMessage = cacheMsg,
                onClearCache = {
                    scope.launch {
                        val freed = withContext(Dispatchers.IO) { cleanCacheAndOrphans(context) }
                        refreshStorage()
                        cacheMsg = if (freed > 0L) {
                            context.getString(R.string.lib_storage_cleared, formatBytes(freed))
                        } else {
                            context.getString(R.string.lib_storage_already_clean)
                        }
                    }
                },
            )
            Spacer(Modifier.height(18.dp))
            WhatItIs()
            Spacer(Modifier.height(18.dp))
            TechnicalBlock()
            Spacer(Modifier.height(18.dp))
            LinksBlock(
                onRepo = { open(REPO_URL) },
                onReleases = { open(RELEASES_URL) },
            )
            Spacer(Modifier.height(18.dp))
            PrivacyBlock()
            Spacer(Modifier.height(18.dp))
            Credits()
            Spacer(Modifier.height(30.dp))
        }
    }
}

// ---------------------------------------------------------------- blocks

@Composable
private fun BrandBlock(version: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF06050A))
                .border(1.dp, FlowLine, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center,
        ) {
            CubeMark(Color(0xFF06050A))
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = "flow",
            color = FlowText,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
        )
        Text(
            text = stringResource(R.string.lib_about_tagline),
            color = FlowTextDim,
            fontSize = 9.sp,
            letterSpacing = 1.6.sp,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = version,
            color = FlowTextDim.copy(alpha = 0.78f),
            fontSize = 10.sp,
            letterSpacing = 0.5.sp,
        )
    }
}

@Composable
private fun LanguageBlock(
    selected: AppLanguage,
    onSelect: (AppLanguage) -> Unit,
) {
    Card {
        SectionLabel(stringResource(R.string.lib_about_language_title))
        Text(
            text = stringResource(R.string.lib_about_language_hint),
            color = FlowTextDim,
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )
        Spacer(Modifier.height(12.dp))
        val rows = AppLanguage.entries.chunked(2)
        rows.forEachIndexed { rowIdx, pair ->
            if (rowIdx > 0) Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pair.forEach { lang ->
                    val isSelected = lang == selected
                    val label = if (lang == AppLanguage.SYSTEM) {
                        stringResource(R.string.lang_system)
                    } else {
                        lang.nativeName
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) FlowCream else FlowElevated)
                            .border(
                                1.dp,
                                if (isSelected) FlowCream else FlowLine,
                                RoundedCornerShape(10.dp),
                            )
                            .clickable { onSelect(lang) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected) Color.Black else FlowText,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        if (isSelected) {
                            Text(
                                text = "✓",
                                color = Color.Black,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StorageBlock(
    summary: StorageSummary,
    statusMessage: String?,
    onClearCache: () -> Unit,
) {
    Card {
        SectionLabel(stringResource(R.string.lib_about_storage_title))

        TechRow(stringResource(R.string.lib_storage_projects), "${summary.projectsCount}")
        TechRow(stringResource(R.string.lib_storage_photos), formatBytes(summary.photosBytes))
        TechRow(stringResource(R.string.lib_storage_masks), formatBytes(summary.masksBytes))
        TechRow(
            stringResource(R.string.lib_storage_library),
            "${summary.recipesCount} · ${summary.albumsCount}",
        )
        TechRow(stringResource(R.string.lib_storage_cache), formatBytes(summary.cacheBytes))

        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = statusMessage ?: "",
                color = FlowCream.copy(alpha = 0.85f),
                fontSize = 9.sp,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(FlowElevated)
                    .border(1.dp, FlowCream.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .clickable(onClick = onClearCache)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(
                    text = stringResource(R.string.lib_storage_clear_cache),
                    color = FlowCream,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                )
            }
        }
    }
}

@Composable
private fun WhatItIs() {
    Card {
        SectionLabel(stringResource(R.string.lib_about_what_title))
        Text(
            text = stringResource(R.string.lib_about_what_p1),
            color = FlowText,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.lib_about_what_p2),
            color = FlowTextDim,
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )
    }
}

@Composable
private fun TechnicalBlock() {
    Card {
        SectionLabel(stringResource(R.string.lib_about_tech_title))

        TechRow("Kotlin", "2.4")
        TechRow("Jetpack Compose", "Material 3")
        TechRow("minSdk · targetSdk", "26 · 36")
        TechRow(
            stringResource(R.string.lib_tech_luts_label),
            stringResource(R.string.lib_tech_luts_val),
        )
        TechRow(
            stringResource(R.string.lib_tech_pipeline_label),
            stringResource(R.string.lib_tech_pipeline_val),
        )
        TechRow(
            stringResource(R.string.lib_tech_layers_label),
            stringResource(R.string.lib_tech_layers_val),
        )
        TechRow(
            stringResource(R.string.lib_tech_masks_label),
            stringResource(R.string.lib_tech_masks_val),
        )
        TechRow(
            stringResource(R.string.lib_tech_export_label),
            stringResource(R.string.lib_tech_export_val),
        )
        TechRow(
            stringResource(R.string.lib_tech_network_label),
            stringResource(R.string.lib_tech_network_val),
        )

        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.lib_about_tech_note),
            color = FlowTextDim,
            fontSize = 10.sp,
            lineHeight = 15.sp,
        )
    }
}

@Composable
private fun TechRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = FlowTextDim,
            fontSize = 10.sp,
            modifier = Modifier.width(150.dp),
        )
        Text(
            text = value,
            color = FlowText,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun LinksBlock(onRepo: () -> Unit, onReleases: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LinkRow(
            label = stringResource(R.string.lib_about_source_label),
            detail = "github.com/jaivedpereira/flow",
            onClick = onRepo,
        )
        LinkRow(
            label = stringResource(R.string.lib_about_releases_label),
            detail = stringResource(R.string.lib_about_releases_detail),
            onClick = onReleases,
        )
    }
}

@Composable
private fun LinkRow(label: String, detail: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(FlowSurface)
            .border(1.dp, FlowLine, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                color = FlowText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = detail,
                color = FlowTextDim,
                fontSize = 9.sp,
            )
        }
        Text(text = "↗", color = FlowAccent, fontSize = 13.sp)
    }
}

@Composable
private fun PrivacyBlock() {
    Card {
        SectionLabel(stringResource(R.string.lib_about_privacy_title))
        Text(
            text = stringResource(R.string.lib_about_privacy_body),
            color = FlowText,
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )
    }
}

@Composable
private fun Credits() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "MIT License",
            color = FlowTextDim,
            fontSize = 9.sp,
            letterSpacing = 1.sp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.lib_about_made_by),
            color = FlowTextDim.copy(alpha = 0.6f),
            fontSize = 9.sp,
        )
    }
}

// ---------------------------------------------------------------- storage helpers

private fun readStorageSummary(context: Context): StorageSummary {
    val projects = ProjectStore.load(context)
    return StorageSummary(
        projectsCount = projects.size,
        photosBytes = PhotoStore.folderSize(context),
        masksBytes = MaskStore.folderSize(context),
        recipesCount = RecipeStore.load(context).size,
        albumsCount = AlbumStore.load(context).size,
        cacheBytes = dirSize(context.cacheDir),
    )
}

private fun cleanCacheAndOrphans(context: Context): Long {
    var freed = clearDir(context.cacheDir)
    val activeUris = ProjectStore.load(context).map { it.photoUri }.toSet()
    freed += PhotoStore.purgeOrphans(context, activeUris)
    return freed
}

private fun dirSize(file: File?): Long {
    if (file == null || !file.exists()) return 0L
    if (file.isFile) return file.length()
    return file.listFiles()?.sumOf { dirSize(it) } ?: 0L
}

private fun clearDir(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    var freed = 0L
    dir.listFiles()?.forEach { child ->
        if (child.isDirectory) {
            freed += clearDir(child)
            runCatching { child.delete() }
        } else {
            val len = child.length()
            if (runCatching { child.delete() }.getOrDefault(false)) freed += len
        }
    }
    return freed
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb.coerceAtLeast(1.0))
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}

// ---------------------------------------------------------------- atoms

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(FlowSurface)
            .border(1.dp, FlowLine, RoundedCornerShape(16.dp))
            .padding(16.dp),
        content = content,
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = FlowTextDim,
        fontSize = 8.sp,
        letterSpacing = 1.5.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(bottom = 10.dp),
    )
}

/**
 * The launcher icon, drawn at runtime.
 *
 * Same geometry as res/drawable/ic_launcher_foreground.xml: an isometric cube with
 * two dark faces, five LUT gradient bands across the top face, and a hairline rim
 * in #786060.
 */
@Composable
private fun CubeMark(@Suppress("UNUSED_PARAMETER") tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(30.dp)) {
        val s = size.minDimension
        val u = s / 108f

        fun poly(vararg pts: Pair<Float, Float>): androidx.compose.ui.graphics.Path =
            androidx.compose.ui.graphics.Path().apply {
                pts.forEachIndexed { i, (x, y) ->
                    if (i == 0) moveTo(x * u, y * u) else lineTo(x * u, y * u)
                }
                close()
            }

        // ---- the two side faces
        drawPath(
            poly(54f to 54f, 54f to 90f, 22.823f to 72f, 22.823f to 36f),
            Color(0xFF181222),
        )
        drawPath(
            poly(54f to 54f, 54f to 90f, 85.177f to 72f, 85.177f to 36f),
            Color(0xFF2E1C20),
        )

        // ---- the LUT bands, back to front
        val bands = listOf(
            Color(0xFFF7E2CE) to poly(54f to 54f, 22.823f to 36f, 29.058f to 32.4f, 60.235f to 50.4f),
            Color(0xFFF0B296) to poly(60.235f to 50.4f, 29.058f to 32.4f, 35.294f to 28.8f, 66.471f to 46.8f),
            Color(0xFFD67A68) to poly(66.471f to 46.8f, 35.294f to 28.8f, 41.529f to 25.2f, 72.706f to 43.2f),
            Color(0xFF965268) to poly(72.706f to 43.2f, 41.529f to 25.2f, 47.765f to 21.6f, 78.942f to 39.6f),
            Color(0xFF563A6C) to poly(78.942f to 39.6f, 47.765f to 21.6f, 54f to 18f, 85.177f to 36f),
        )
        bands.forEach { (color, path) -> drawPath(path, color) }

        // ---- rim
        val rim = Color(0xFF786060)
        val w = 1.15f * u
        listOf(
            poly(54f to 54f, 22.823f to 36f, 54f to 18f, 85.177f to 36f),
            poly(54f to 54f, 54f to 90f, 22.823f to 72f, 22.823f to 36f),
            poly(54f to 54f, 54f to 90f, 85.177f to 72f, 85.177f to 36f),
        ).forEach { path ->
            drawPath(
                path,
                rim,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = w,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round,
                ),
            )
        }
    }
}
