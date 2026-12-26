/**
 * Flow — open-source photo editor.
 * Home lists projects; the editor applies colour cubes. Nothing leaves the device.
 */

package com.zyon.flow

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.IntentCompat
import com.zyon.flow.edit.AppLanguage
import com.zyon.flow.edit.AppLocale
import com.zyon.flow.edit.LatestPhoto
import com.zyon.flow.edit.PhotoStore
import com.zyon.flow.edit.Prefs
import com.zyon.flow.edit.Project
import com.zyon.flow.edit.ProjectStore
import com.zyon.flow.ui.AboutScreen
import com.zyon.flow.ui.BatchScreen
import com.zyon.flow.ui.EditorScreen
import com.zyon.flow.ui.HomeScreen
import com.zyon.flow.ui.OnboardingScreen
import com.zyon.flow.ui.theme.FlowCanvas
import com.zyon.flow.ui.theme.FlowTheme
import com.zyon.flow.ui.theme.LiquidMotion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var incomingUri by mutableStateOf<Uri?>(null)
    private var incomingSeq by mutableIntStateOf(0)
    private var editLatestSeq by mutableIntStateOf(0)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Prefs.bumpLaunch(this)
        if (savedInstanceState == null) {
            handleLaunchIntent(intent)
        }
        setContent {
            FlowApp(
                incomingUri = incomingUri,
                incomingSeq = incomingSeq,
                editLatestSeq = editLatestSeq,
                onIncomingHandled = { incomingUri = null },
                onSelectLanguage = { lang -> AppLocale.apply(this@MainActivity, lang) },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (intent?.action == LatestPhoto.ACTION_EDIT_LATEST) {
            editLatestSeq++
            return
        }
        extractImageUri(intent)?.let { uri ->
            incomingUri = uri
            incomingSeq++
        }
    }

    private fun extractImageUri(intent: Intent?): Uri? {
        if (intent == null) return null
        val type = intent.type
        if (type != null && !type.startsWith("image/")) return null
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
            Intent.ACTION_EDIT -> {
                intent.data
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
            else -> null
        }
    }
}

private sealed interface AppDestination {
    data object Onboarding : AppDestination
    data object Home : AppDestination
    data object Batch : AppDestination
    data object About : AppDestination
    data class Editor(
        val session: Int,
        val photoUri: Uri?,
        val project: Project?,
    ) : AppDestination
}

@Composable
private fun FlowApp(
    incomingUri: Uri?,
    incomingSeq: Int,
    editLatestSeq: Int,
    onIncomingHandled: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
) {
    val context = LocalContext.current
    FlowTheme {
        var onboarded by remember { mutableStateOf(Prefs.hasOnboarded(context)) }
        var editingUri by remember { mutableStateOf<Uri?>(null) }
        var editingProject by remember { mutableStateOf<Project?>(null) }
        var editorSession by remember { mutableIntStateOf(0) }
        var inEditor by remember { mutableStateOf(false) }
        var inBatch by rememberSaveable { mutableStateOf(false) }
        var inAbout by rememberSaveable { mutableStateOf(false) }
        var homeRefresh by remember { mutableIntStateOf(0) }
        var homeNotice by remember { mutableStateOf<String?>(null) }
        var homeNoticeSeq by remember { mutableIntStateOf(0) }

        // Open shared / "Edit in Flow" images straight in the editor.
        // Keyed ONLY on incomingSeq so clearing incomingUri does not cancel the import coroutine.
        LaunchedEffect(incomingSeq) {
            if (incomingSeq == 0) return@LaunchedEffect
            val uri = incomingUri ?: return@LaunchedEffect
            onIncomingHandled()
            val local = PhotoStore.import(context, uri)
            if (!onboarded) {
                Prefs.setOnboarded(context)
                onboarded = true
            }
            editingUri = local
            editingProject = null
            editorSession++
            inAbout = false
            inBatch = false
            inEditor = true
        }

        // Launcher shortcut ("Edit latest photo"): open newest gallery image directly,
        // or fall back gracefully to Home if permission is missing or no photo exists.
        LaunchedEffect(editLatestSeq) {
            if (editLatestSeq == 0) return@LaunchedEffect
            if (!LatestPhoto.hasPermission(context)) {
                inAbout = false
                inBatch = false
                inEditor = false
                homeNotice = context.getString(R.string.v19_edit_latest_perm_denied)
                homeNoticeSeq++
                return@LaunchedEffect
            }
            val latestUri = withContext(Dispatchers.IO) { LatestPhoto.findLatestUri(context) }
            if (latestUri == null) {
                inAbout = false
                inBatch = false
                inEditor = false
                homeNotice = context.getString(R.string.v19_edit_latest_empty)
                homeNoticeSeq++
                return@LaunchedEffect
            }
            val local = PhotoStore.import(context, latestUri)
            if (!onboarded) {
                Prefs.setOnboarded(context)
                onboarded = true
            }
            editingUri = local
            editingProject = null
            editorSession++
            inAbout = false
            inBatch = false
            inEditor = true
        }

        BackHandler(enabled = inEditor) {
            inEditor = false
            editingUri = null
            editingProject = null
            homeRefresh++
        }

        BackHandler(enabled = inBatch) {
            inBatch = false
            homeRefresh++
        }

        BackHandler(enabled = inAbout) {
            inAbout = false
            homeRefresh++
        }

        val destination: AppDestination = when {
            !onboarded -> AppDestination.Onboarding
            inAbout -> AppDestination.About
            inBatch -> AppDestination.Batch
            inEditor -> AppDestination.Editor(
                session = editorSession,
                photoUri = editingUri,
                project = editingProject,
            )
            else -> AppDestination.Home
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(FlowCanvas),
        ) {
            AnimatedContent(
                targetState = destination,
                modifier = Modifier.fillMaxSize(),
                contentKey = { dest ->
                    when (dest) {
                        is AppDestination.Editor -> "editor_${dest.session}"
                        AppDestination.Onboarding -> "onboarding"
                        AppDestination.About -> "about"
                        AppDestination.Batch -> "batch"
                        AppDestination.Home -> "home"
                    }
                },
                transitionSpec = {
                    val fastFade = LiquidMotion.FastFadeDurationMs
                    val stdFade = LiquidMotion.StandardFadeDurationMs
                    val spec = when {
                        initialState is AppDestination.Onboarding && targetState is AppDestination.Home -> {
                            (fadeIn(tween(260)) + scaleIn(
                                initialScale = 0.96f,
                                animationSpec = LiquidMotion.expandSpec(),
                            )) togetherWith (fadeOut(tween(fastFade)) + scaleOut(
                                targetScale = 1.03f,
                                animationSpec = LiquidMotion.collapseSpec(),
                            ))
                        }
                        targetState is AppDestination.Editor && initialState !is AppDestination.Editor -> {
                            (fadeIn(tween(stdFade)) + scaleIn(
                                initialScale = 0.96f,
                                animationSpec = LiquidMotion.expandSpec(),
                            )) togetherWith (fadeOut(tween(fastFade)) + scaleOut(
                                targetScale = 0.98f,
                                animationSpec = LiquidMotion.collapseSpec(),
                            ))
                        }
                        initialState is AppDestination.Editor && targetState is AppDestination.Home -> {
                            (fadeIn(tween(fastFade)) + scaleIn(
                                initialScale = 0.98f,
                                animationSpec = LiquidMotion.collapseSpec(),
                            )) togetherWith (fadeOut(tween(fastFade)) + scaleOut(
                                targetScale = 0.96f,
                                animationSpec = LiquidMotion.collapseSpec(),
                            ))
                        }
                        initialState is AppDestination.Home &&
                            (targetState is AppDestination.Batch || targetState is AppDestination.About) -> {
                            (slideInHorizontally(animationSpec = LiquidMotion.NavigationSpring) { it / 7 } +
                                fadeIn(tween(stdFade))) togetherWith
                                (slideOutHorizontally(animationSpec = LiquidMotion.NavigationSpring) { -it / 10 } +
                                    fadeOut(tween(fastFade)))
                        }
                        (initialState is AppDestination.Batch || initialState is AppDestination.About) &&
                            targetState is AppDestination.Home -> {
                            (slideInHorizontally(animationSpec = LiquidMotion.NavigationSpring) { -it / 10 } +
                                fadeIn(tween(fastFade))) togetherWith
                                (slideOutHorizontally(animationSpec = LiquidMotion.NavigationSpring) { it / 7 } +
                                    fadeOut(tween(fastFade)))
                        }
                        else -> {
                            fadeIn(tween(stdFade)) togetherWith fadeOut(tween(fastFade))
                        }
                    }
                    spec.using(SizeTransform(clip = false))
                },
                label = "flowNavigation",
            ) { dest ->
                when (dest) {
                    AppDestination.Onboarding -> {
                        OnboardingScreen(
                            onDone = {
                                Prefs.setOnboarded(context)
                                onboarded = true
                            },
                            onSelectLanguage = onSelectLanguage,
                        )
                    }
                    AppDestination.About -> {
                        AboutScreen(
                            onBack = {
                                inAbout = false
                                homeRefresh++
                            },
                            onSelectLanguage = onSelectLanguage,
                        )
                    }
                    AppDestination.Batch -> {
                        BatchScreen(
                            onBack = {
                                inBatch = false
                                homeRefresh++
                            },
                        )
                    }
                    is AppDestination.Editor -> {
                        key(dest.session) {
                            EditorScreen(
                                photoUri = dest.photoUri,
                                initial = dest.project,
                                onBack = {
                                    inEditor = false
                                    editingUri = null
                                    editingProject = null
                                    homeRefresh++
                                },
                                onSaved = { homeRefresh++ },
                            )
                        }
                    }
                    AppDestination.Home -> {
                        HomeScreen(
                            onOpenPhoto = { uri, project ->
                                editingUri = uri
                                editingProject = project
                                editorSession++
                                inEditor = true
                            },
                            onOpenBatch = { inBatch = true },
                            onOpenAbout = { inAbout = true },
                            onDeleteProject = { project ->
                                val remaining = ProjectStore.remove(context, project.id)
                                if (remaining.none { it.photoUri == project.photoUri }) {
                                    PhotoStore.delete(context, project.photoUri)
                                }
                                homeRefresh++
                            },
                            refreshKey = homeRefresh,
                            externalToast = homeNotice,
                            externalToastSeq = homeNoticeSeq,
                        )
                    }
                }
            }
        }
    }
}
