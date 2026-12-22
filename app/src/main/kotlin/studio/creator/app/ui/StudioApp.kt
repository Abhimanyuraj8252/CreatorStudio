package studio.creator.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.activity.compose.BackHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun StudioApp(viewModel: StudioViewModel = viewModel()) {
    val editor by viewModel.editor.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val trash by viewModel.trash.collectAsStateWithLifecycle()
    var showProjects by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showAiScript by rememberSaveable { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) viewModel.flushOnStop()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = editor != null || showProjects || showSettings || showAiScript) {
        when {
            editor != null -> viewModel.closeEditor()
            showProjects -> showProjects = false
            showSettings -> showSettings = false
            else -> showAiScript = false
        }
    }

    val currentEditor = editor
    when {
        currentEditor != null -> EditorScreen(state = currentEditor, viewModel = viewModel)
        showProjects -> ProjectsScreen(
            projects = projects,
            trash = trash,
            viewModel = viewModel,
            onBack = { showProjects = false },
            onOpen = { id -> viewModel.openProject(id) },
        )
        showSettings -> SettingsScreen(
            projects = projects,
            trash = trash,
            viewModel = viewModel,
            onBack = { showSettings = false },
        )
        showAiScript -> AiScriptScreen(
            viewModel = viewModel,
            onBack = { showAiScript = false },
            onSettings = { showSettings = true },
        )
        else -> HomeScreen(
            projects = projects,
            onCreate = { kind, name, canvas -> viewModel.createProject(kind, name, canvas) },
            onOpen = { id -> viewModel.openProject(id) },
            onShowProjects = { showProjects = true },
            onSettings = { showSettings = true },
            onAiScript = { showAiScript = true },
            onDelete = { id -> viewModel.deleteProject(id) },
        )
    }
}
