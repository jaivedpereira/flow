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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.IntentCompat
import com.zyon.flow.edit.AppLanguage
import com.zyon.flow.edit.AppLocale
import com.zyon.flow.edit.PhotoStore
import com.zyon.flow.edit.Prefs
import com.zyon.flow.edit.Project
import com.zyon.flow.edit.ProjectStore
import com.zyon.flow.ui.AboutScreen
import com.zyon.flow.ui.BatchScreen
import com.zyon.flow.ui.EditorScreen
import com.zyon.flow.ui.HomeScreen
import com.zyon.flow.ui.OnboardingScreen
import com.zyon.flow.ui.theme.FlowTheme

class MainActivity : ComponentActivity() {
    private var incomingUri by mutableStateOf<Uri?>(null)
    private var incomingSeq by mutableIntStateOf(0)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Prefs.bumpLaunch(this)
        if (savedInstanceState == null) {
            extractImageUri(intent)?.let { uri ->
                incomingUri = uri
                incomingSeq++
            }
        }
        setContent {
            FlowApp(
                incomingUri = incomingUri,
                incomingSeq = incomingSeq,
                onIncomingHandled = { incomingUri = null },
                onSelectLanguage = { lang -> AppLocale.apply(this@MainActivity, lang) },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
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

@Composable
private fun FlowApp(
    incomingUri: Uri?,
    incomingSeq: Int,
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

        if (!onboarded) {
            OnboardingScreen(
                onDone = {
                    Prefs.setOnboarded(context)
                    onboarded = true
                },
                onSelectLanguage = onSelectLanguage,
            )
        } else if (inAbout) {
            AboutScreen(
                onBack = {
                    inAbout = false
                    homeRefresh++
                },
                onSelectLanguage = onSelectLanguage,
            )
        } else if (inBatch) {
            BatchScreen(onBack = {
                inBatch = false
                homeRefresh++
            })
        } else if (inEditor) {
            key(editorSession) {
                EditorScreen(
                    photoUri = editingUri,
                    initial = editingProject,
                    onBack = {
                        inEditor = false
                        editingUri = null
                        editingProject = null
                        homeRefresh++
                    },
                    onSaved = { homeRefresh++ },
                )
            }
        } else {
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
            )
        }
    }
}
