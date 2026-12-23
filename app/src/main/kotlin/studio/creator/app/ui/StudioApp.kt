package studio.creator.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import studio.creator.app.CrashReporter

@Composable
fun StudioApp(viewModel: StudioViewModel = viewModel()) {
    val editor by viewModel.editor.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val trash by viewModel.trash.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(MainTab.HOME) }

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    // Shows the stack trace of the last crash, so a crash on a phone can be reported exactly.
    var crashReport by remember {
        val note = CrashReporter.consumeGpuAutoDisabledNote(context)
        val saved = CrashReporter.read(context)?.takeLast(12_000)
        mutableStateOf(
            when {
                saved == null -> note
                note == null -> saved
                else -> note + "\n\n" + saved
            }
        )
    }
    var crashCopied by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) viewModel.flushOnStop()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = editor != null || tab != MainTab.HOME) {
        when {
            editor != null -> viewModel.closeEditor()
            else -> tab = MainTab.HOME
        }
    }

    val currentEditor = editor
    when {
        currentEditor != null -> EditorScreen(state = currentEditor, viewModel = viewModel)
        tab == MainTab.PROJECTS -> ProjectsScreen(
            projects = projects,
            trash = trash,
            viewModel = viewModel,
            onNavigate = { tab = it },
            onOpen = { id -> viewModel.openProject(id) },
        )
        tab == MainTab.SETTINGS -> SettingsScreen(
            projects = projects,
            trash = trash,
            viewModel = viewModel,
            onNavigate = { tab = it },
        )
        tab == MainTab.AI -> AiToolsScreen(
            viewModel = viewModel,
            onNavigate = { tab = it },
        )
        else -> HomeScreen(
            projects = projects,
            onCreate = { kind, name, canvas -> viewModel.createProject(kind, name, canvas) },
            onCreateWithMedia = { kind, name, canvas, uris, fitCanvas ->
                viewModel.createProjectWithMedia(kind, name, canvas, uris, fitCanvas)
            },
            onOpen = { id -> viewModel.openProject(id) },
            onNavigate = { tab = it },
            onDelete = { id -> viewModel.deleteProject(id) },
        )
    }

    crashReport?.let { report ->
        AlertDialog(
            onDismissRequest = {
                CrashReporter.clear(context)
                crashReport = null
            },
            title = { Text("Last crash log") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "The app closed on the last run. Copy this text and send it to the developer to fix the cause.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        report,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(report))
                    crashCopied = true
                }) { Text(if (crashCopied) "Copied" else "Copy log") }
            },
            dismissButton = {
                TextButton(onClick = {
                    CrashReporter.clear(context)
                    crashReport = null
                }) { Text("Close") }
            },
        )
    }
}
