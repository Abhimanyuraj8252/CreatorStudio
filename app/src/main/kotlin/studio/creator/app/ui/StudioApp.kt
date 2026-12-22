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
    var tab by rememberSaveable { mutableStateOf(MainTab.HOME) }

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
}
