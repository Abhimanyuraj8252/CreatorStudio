package studio.creator.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import studio.creator.app.ai.AiChatResult
import studio.creator.app.ai.AiClient
import studio.creator.app.ai.AiFetchResult
import studio.creator.app.ai.AiSettingsStore
import studio.creator.app.audio.PcmDecoder
import studio.creator.app.audio.PcmFile
import studio.creator.app.audio.PreviewAudioPlayer
import studio.creator.app.export.Mp4Exporter
import studio.creator.app.media.MediaCaches
import studio.creator.app.media.PreviewFrameLoader
import studio.creator.app.media.ProjectMediaImporter
import studio.creator.app.render.GlPreviewCompositor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.creator.core.model.AudioMixClip
import studio.creator.core.model.AudioPlanner
import studio.creator.core.model.Canvas
import studio.creator.core.model.Clip
import studio.creator.core.model.ClipKind
import studio.creator.core.model.EditorCommand
import studio.creator.core.model.EncodeSchedule
import studio.creator.core.model.EXPORT_SMART_DEFAULT
import studio.creator.core.model.ExportPlanner
import studio.creator.core.model.ExportSettings
import studio.creator.core.model.FramePlanner
import studio.creator.core.model.LookPreset
import studio.creator.core.model.MediaAsset
import studio.creator.core.model.MediaDefaults
import studio.creator.core.model.MediaKind
import studio.creator.core.model.Micros
import studio.creator.core.model.OpResult
import studio.creator.core.model.Project
import studio.creator.core.model.ProjectFactory
import studio.creator.core.model.ProjectKind
import studio.creator.core.model.Rational
import studio.creator.core.model.RateParseResult
import studio.creator.core.model.SpeedSpec
import studio.creator.core.model.TimeMaps
import studio.creator.core.model.TimelineOps
import studio.creator.core.model.Track
import studio.creator.core.model.TrackKind
import studio.creator.core.model.UndoStack
import studio.creator.core.model.ai.AiConfigOps
import studio.creator.core.model.ai.AiEditPlan
import studio.creator.core.model.ai.AiFeature
import studio.creator.core.model.ai.AiPrompts
import studio.creator.core.model.ai.AiProviderConfig
import studio.creator.core.model.ai.AiProviderPick
import studio.creator.core.model.ai.AiSettings
import studio.creator.core.model.ai.AiToolPrompts
import studio.creator.core.model.ai.AutoEditOps
import studio.creator.core.model.ai.CaptionPlanner
import studio.creator.core.model.ai.CaptionText
import studio.creator.core.model.parseRate
import studio.creator.core.project.ProjectRepository
import studio.creator.core.project.ProjectSummary
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.concurrent.ConcurrentHashMap

enum class EditorPanel { NONE, SPEED, AUDIO, LOOK, RATIO, TEXT, EXPORT }

data class EditorUiState(
    val project: Project,
    val selectedClipId: String? = null,
    val playheadMicros: Long = 0L,
    val playing: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val panel: EditorPanel = EditorPanel.NONE,
    val speedInput: String = "1",
    val speedReverse: Boolean = false,
    val speedError: String? = null,
    val stretchInput: String = "",
    val stretchError: String? = null,
    val textInput: String = "",
    val textDurationInput: String = "3",
    val volumeInput: String = "0",
    val fadeInInput: String = "0",
    val fadeOutInput: String = "0",
    val audioError: String? = null,
    val lookPreset: LookPreset = LookPreset.NONE,
    val lookBrightness: Float = 0f,
    val lookContrast: Float = 1f,
    val lookSaturation: Float = 1f,
    val lookWarmth: Float = 0f,
    val lookError: String? = null,
    val exportSettings: ExportSettings = EXPORT_SMART_DEFAULT,
    val exportBitrateInput: String = "6000",
    val exportAudioInput: String = "128",
    val exportTargetInput: String = "",
    val exportError: String? = null,
    val message: String? = null,
    val previewFrame: ImageBitmap? = null,
    val previewFrameClipId: String? = null,
    /** GPU-composited frame of all visible layers; null when the Compose fallback is used. */
    val renderedFrame: ImageBitmap? = null,
    val waveforms: Map<String, List<Float>> = emptyMap(),
    val importing: Boolean = false,
    val importStatus: String? = null,
    val exporting: Boolean = false,
    val exportProgress: Float = 0f,
    val exportStatus: String? = null,
    val exportResult: String? = null,
) {
    val selectedClip: Clip? get() = selectedClipId?.let { project.findClip(it)?.second }
    val selectedTrack: Track? get() = selectedClipId?.let { project.findClip(it)?.first }
    val durationMicros: Long get() = project.durationMicros
}

/** State of the AI tools screen: Script, Captions and Auto edit share one flow. */
data class AiToolState(
    val mode: AiFeature = AiFeature.SCRIPT,
    val input: String = "",
    val durationInput: String = "30",
    val busy: Boolean = false,
    val result: String? = null,
    val status: String? = null,
    val error: String? = null,
    /** Number of parsed caption lines or edit beats in [result]. */
    val parsedCount: Int = 0,
    val parsedLabel: String = "",
    val targetProjectId: String? = null,
    val applying: Boolean = false,
    val applyMessage: String? = null,
)

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ProjectRepository(File(application.filesDir, "studio"))
    private val mediaImporter = ProjectMediaImporter(application, repository)
    private val mediaCaches = MediaCaches(File(application.filesDir, "studio/media_cache"))
    private val frameLoader = PreviewFrameLoader(repository)
    private val previewCompositor = GlPreviewCompositor()
    private val previewAudioPlayer = PreviewAudioPlayer()
    private val previewAudioDir = File(application.cacheDir, "preview_audio")
    private val previewPcm = ConcurrentHashMap<String, PcmFile>()

    private val _projects = MutableStateFlow<List<ProjectSummary>>(emptyList())
    val projects: StateFlow<List<ProjectSummary>> = _projects.asStateFlow()

    private val _trash = MutableStateFlow<List<ProjectSummary>>(emptyList())
    val trash: StateFlow<List<ProjectSummary>> = _trash.asStateFlow()

    private val aiStore = AiSettingsStore(File(application.filesDir, "studio/ai/providers.json"))
    private val _aiSettings = MutableStateFlow(AiSettings())
    val aiSettings: StateFlow<AiSettings> = _aiSettings.asStateFlow()
    private val _aiBusyIds = MutableStateFlow<Set<String>>(emptySet())
    val aiBusyIds: StateFlow<Set<String>> = _aiBusyIds.asStateFlow()
    private val _aiMessage = MutableStateFlow<String?>(null)
    val aiMessage: StateFlow<String?> = _aiMessage.asStateFlow()
    private val _aiTool = MutableStateFlow(AiToolState())
    val aiTool: StateFlow<AiToolState> = _aiTool.asStateFlow()

    private val _editor = MutableStateFlow<EditorUiState?>(null)
    val editor: StateFlow<EditorUiState?> = _editor.asStateFlow()

    private var history: UndoStack? = null
    private var autosaveJob: Job? = null
    private var playbackJob: Job? = null
    private var audioJob: Job? = null
    private var previewJob: Job? = null
    private var exportJob: Job? = null
    private var aiToolJob: Job? = null
    private var mediaCacheJob: Job? = null

    init {
        refreshProjects()
        viewModelScope.launch {
            _aiSettings.value = withContext(Dispatchers.IO) { aiStore.load() }
        }
    }

    // ---------------------------------------------------------------- projects

    fun refreshProjects() {
        viewModelScope.launch {
            val (active, deleted) = withContext(Dispatchers.IO) { repository.list() to repository.listTrash() }
            _projects.value = active
            _trash.value = deleted
        }
    }

    fun createProject(kind: ProjectKind, name: String, canvas: Canvas) {
        viewModelScope.launch {
            val created = withContext(Dispatchers.IO) {
                val blank = ProjectFactory.create(name, kind, canvas, nowEpochMs = System.currentTimeMillis())
                val track = blank.tracks.first()
                val withClip = (TimelineOps.addClip(blank, track.id, ProjectFactory.starterClip(0L, 5_000_000L)) as OpResult.Ok).project
                repository.commit(withClip)
                withClip
            }
            _projects.value = withContext(Dispatchers.IO) { repository.list() }
            openEditor(created.id)
        }
    }

    /**
     * Starts a project from the media the user picked, without asking for an aspect ratio first.
     * The canvas fits the first video or photo when [fitCanvas] is true; the ratio can always be
     * changed later in the editor with the Ratio tool.
     */
    fun createProjectWithMedia(
        kind: ProjectKind,
        name: String?,
        canvas: Canvas?,
        uris: List<Uri>,
        fitCanvas: Boolean = true,
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val created = withContext(Dispatchers.IO) {
                val index = repository.list().count { it.kind == kind } + 1
                val title = name?.trim()?.takeIf { it.isNotEmpty() } ?: defaultProjectName(kind, index)
                val blank = ProjectFactory.create(
                    name = title,
                    kind = kind,
                    canvas = canvas ?: Canvas(1080, 1920, Rational(30, 1)),
                    nowEpochMs = System.currentTimeMillis(),
                )
                repository.commit(blank)
                blank
            }
            _projects.value = withContext(Dispatchers.IO) { repository.list() }
            openEditor(created.id)
            if (_editor.value?.project?.id == created.id) {
                importMediaInternal(uris, fitCanvasToFirstMedia = fitCanvas)
            }
        }
    }

    private fun defaultProjectName(kind: ProjectKind, index: Int): String = when (kind) {
        ProjectKind.VIDEO -> "Video $index"
        ProjectKind.PHOTO -> "Photo edit $index"
        ProjectKind.AUDIO -> "Audio project $index"
        ProjectKind.MOTION -> "Motion graphics $index"
    }

    fun openProject(id: String) {
        viewModelScope.launch { openEditor(id) }
    }

    private suspend fun openEditor(id: String) {
        run {
            val loaded = withContext(Dispatchers.IO) {
                val saved = repository.load(id) ?: return@withContext null
                val autosave = repository.loadAutosave(id)
                val autosaveTime = repository.autosaveModifiedAt(id) ?: 0L
                val chosen = if (autosave != null && autosaveTime > saved.modifiedAtEpochMs && autosave.id == saved.id) {
                    autosave to "Recovered unsaved changes from autosave."
                } else {
                    saved to null
                }
                val waveforms = chosen.first.assets
                    .filter { it.hasAudio }
                    .mapNotNull { asset -> mediaCaches.loadWaveform(asset.id)?.let { asset.id to it } }
                    .toMap()
                Triple(chosen.first, chosen.second, waveforms)
            }
            if (loaded == null) {
                _projects.value = withContext(Dispatchers.IO) { repository.list() }
                return@run
            }
            val (project, message, waveforms) = loaded
            stopPlayback()
            previewJob?.cancel()
            history = UndoStack(project)
            val (exportWidth, exportHeight) = smartExportSize(project.canvas)
            val exportBps = ExportPlanner.smartBitrateBps(exportWidth, exportHeight, project.canvas.fps)
            _editor.value = EditorUiState(
                project = project,
                selectedClipId = project.tracks.flatMap { it.clips }.firstOrNull()?.id,
                playheadMicros = 0L,
                panel = EditorPanel.NONE,
                message = message,
                waveforms = waveforms,
                exportSettings = EXPORT_SMART_DEFAULT.copy(
                    width = exportWidth,
                    height = exportHeight,
                    fps = project.canvas.fps,
                    videoBitrateBps = exportBps,
                ),
                exportBitrateInput = (exportBps / 1000).toString(),
            )
            refreshPreviewFrame()
        }
    }

    /** Saves and closes the editor. */
    fun closeEditor() {
        previewJob?.cancel()
        exportJob?.cancel()
        mediaCacheJob?.cancel()
        stopPlayback()
        stopAudio()
        previewPcm.clear()
        frameLoader.close()
        previewCompositor.close()
        commitNow()
        _editor.value = null
        refreshProjects()
    }

    /** Called when the app goes to the background: persist the current revision immediately. */
    fun flushOnStop() {
        val state = _editor.value ?: return
        autosaveJob?.cancel()
        runCatching { repository.autosave(state.project) }
    }

    private fun commitNow() {
        autosaveJob?.cancel()
        val project = history?.present ?: _editor.value?.project ?: return
        runCatching { repository.commit(project) }
    }

    fun duplicateProject(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.duplicate(id) }
            refreshProjects()
        }
    }

    fun renameProject(id: String, newName: String) {
        viewModelScope.launch {
            val error = withContext(Dispatchers.IO) {
                val project = repository.load(id) ?: return@withContext "Project not found."
                val result = TimelineOps.renameProject(project, newName)
                if (result is OpResult.Ok) {
                    repository.commit(result.project)
                    null
                } else (result as OpResult.Error).message
            }
            refreshProjects()
            if (error != null) notify(error)
        }
    }

    fun deleteProject(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.deleteToTrash(id) }
            refreshProjects()
        }
    }

    fun restoreProject(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.restoreFromTrash(id) }
            refreshProjects()
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repository.purgeTrash() }
            refreshProjects()
        }
    }

    // ---------------------------------------------------------------- AI providers

    private fun persistAi(settings: AiSettings) {
        _aiSettings.value = settings
        viewModelScope.launch(Dispatchers.IO) { runCatching { aiStore.save(settings) } }
    }

    fun clearAiMessage() {
        _aiMessage.value = null
    }

    fun saveAiProvider(provider: AiProviderConfig) {
        persistAi(AiConfigOps.upsert(_aiSettings.value, provider))
        _aiMessage.value = "Saved ${provider.name}."
    }

    fun deleteAiProvider(id: String) {
        val name = _aiSettings.value.providers.firstOrNull { it.id == id }?.name
        persistAi(AiConfigOps.remove(_aiSettings.value, id))
        _aiMessage.value = if (name != null) "Deleted $name." else null
    }

    fun setAiProviderEnabled(id: String, enabled: Boolean) {
        persistAi(AiConfigOps.setEnabled(_aiSettings.value, id, enabled))
    }

    fun assignAiModel(providerId: String, feature: AiFeature, model: String) {
        val name = _aiSettings.value.providers.firstOrNull { it.id == providerId }?.name ?: return
        persistAi(AiConfigOps.assignModel(_aiSettings.value, providerId, feature, model))
        _aiMessage.value = "$name: ${feature.label} model set to $model."
    }

    /**
     * Loads the live model list from the provider. Keys are tried in order; a key that returns
     * 401, 403, 408, 429 or a 5xx is skipped and the next key is used.
     */
    fun refreshAiModels(providerId: String) {
        val provider = _aiSettings.value.providers.firstOrNull { it.id == providerId } ?: return
        val problem = AiConfigOps.validate(provider)
        if (problem != null) {
            _aiMessage.value = problem
            return
        }
        if (providerId in _aiBusyIds.value) return
        _aiBusyIds.update { it + providerId }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { AiClient.fetchModels(provider) }
            when (result) {
                is AiFetchResult.Success -> {
                    persistAi(AiConfigOps.updateModels(_aiSettings.value, providerId, result.models, System.currentTimeMillis()))
                    val via = if (result.attempts.size > 1) " Keys tried: " + result.attempts.joinToString("; ") + "." else ""
                    _aiMessage.value = "Loaded ${result.models.size} models from ${provider.name}.$via"
                }
                is AiFetchResult.Failure -> {
                    val tried = if (result.attempts.size > 1) " Tried: " + result.attempts.joinToString("; ") + "." else ""
                    _aiMessage.value = "Could not load models from ${provider.name}: ${result.message}$tried"
                }
            }
            _aiBusyIds.update { it - providerId }
        }
    }

    // ---------------------------------------------------------------- AI tools (script, captions, auto edit)

    fun setAiToolMode(mode: AiFeature) = _aiTool.update {
        it.copy(mode = mode, result = null, status = null, error = null, parsedCount = 0, parsedLabel = "", applyMessage = null)
    }

    fun updateAiToolInput(value: String) = _aiTool.update { it.copy(input = value, error = null) }
    fun updateAiToolDuration(value: String) = _aiTool.update { it.copy(durationInput = value.filter { ch -> ch.isDigit() }.take(6), error = null) }
    fun selectAiToolProject(id: String) = _aiTool.update { it.copy(targetProjectId = id, applyMessage = null) }

    fun clearAiTool() = _aiTool.update { it.copy(result = null, status = null, error = null, parsedCount = 0, parsedLabel = "", applyMessage = null) }

    private fun aiToolMissingInput(mode: AiFeature): String = when (mode) {
        AiFeature.SCRIPT -> "Enter a topic for the script."
        AiFeature.CAPTIONS -> "Paste a script or text to split into captions."
        AiFeature.AUTO_EDIT -> "Describe your footage or the edit you want."
        AiFeature.DEFAULT -> "Pick a tool."
    }

    /** Reads the reply into caption lines or edit beats and returns a count and a short label. */
    private fun parseToolOutput(mode: AiFeature, reply: String, totalMicros: Long): Pair<Int, String> = when (mode) {
        AiFeature.AUTO_EDIT -> {
            val steps = AiEditPlan.parse(reply, totalMicros)
            val withText = steps.count { it.text.isNotBlank() }
            steps.size to "${steps.size} edit beats parsed ($withText with text, ${totalMicros / 1_000_000L} s plan)"
        }
        AiFeature.CAPTIONS -> {
            val cues = CaptionPlanner.cues(CaptionText.parseLines(reply), totalMicros)
            cues.size to "${cues.size} captions ready for the timeline"
        }
        AiFeature.SCRIPT -> {
            val lines = CaptionPlanner.cues(CaptionText.parseLines(reply, stripBrackets = true), totalMicros)
            lines.size to "${lines.size} script lines ready for the timeline"
        }
        AiFeature.DEFAULT -> 0 to ""
    }

    /**
     * Runs the selected AI tool (script, captions or auto-edit plan) with the provider and model
     * picked for that feature. The chat call uses the same next-key failover as the model list.
     */
    fun generateAiTool() {
        val state = _aiTool.value
        if (state.busy) return
        val mode = state.mode
        val input = state.input.trim()
        if (mode == AiFeature.DEFAULT || input.isEmpty()) {
            _aiTool.update { it.copy(error = aiToolMissingInput(mode)) }
            return
        }
        val minSeconds = if (mode == AiFeature.CAPTIONS) 1 else 5
        val seconds = state.durationInput.trim().toIntOrNull()
        if (seconds == null || seconds !in minSeconds..86_400) {
            _aiTool.update { it.copy(error = "Length must be between $minSeconds and 86400 seconds.") }
            return
        }
        val pick = AiProviderPick.pick(_aiSettings.value, mode)
        if (pick == null) {
            _aiTool.update { it.copy(error = "No AI provider is ready for ${mode.label}. Add a provider with a model in Settings → AI providers.") }
            return
        }
        val prompt = when (mode) {
            AiFeature.SCRIPT -> AiPrompts.script(input, seconds)
            AiFeature.CAPTIONS -> AiToolPrompts.captions(input)
            AiFeature.AUTO_EDIT -> AiToolPrompts.autoEdit(input, seconds)
            AiFeature.DEFAULT -> return
        }
        val verb = when (mode) {
            AiFeature.SCRIPT -> "Writing"
            AiFeature.CAPTIONS -> "Making captions"
            AiFeature.AUTO_EDIT -> "Planning the edit"
            AiFeature.DEFAULT -> "Working"
        }
        _aiTool.update {
            it.copy(
                busy = true,
                result = null,
                error = null,
                status = "$verb with ${pick.provider.name} · ${pick.model}…",
                parsedCount = 0,
                parsedLabel = "",
                applyMessage = null,
            )
        }
        aiToolJob?.cancel()
        aiToolJob = viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                AiClient.chat(pick.provider, pick.model, prompt.system, prompt.user)
            }
            when (outcome) {
                is AiChatResult.Success -> {
                    val totalMicros = seconds.toLong() * 1_000_000L
                    val (count, label) = parseToolOutput(mode, outcome.text, totalMicros)
                    val tried = if (outcome.attempts.size > 1) {
                        " Key ${outcome.usedKeyIndex + 1} worked. Tried: " + outcome.attempts.joinToString("; ") + "."
                    } else ""
                    val note = if (count == 0) " The reply could not be read as ${mode.label.lowercase()} lines. Check the text and try again." else ""
                    _aiTool.update {
                        it.copy(
                            busy = false,
                            result = outcome.text,
                            error = null,
                            status = "Done with ${pick.provider.name} · ${pick.model}. $label.$note$tried",
                            parsedCount = count,
                            parsedLabel = label,
                        )
                    }
                }
                is AiChatResult.Failure -> {
                    val tried = if (outcome.attempts.size > 1) " Tried: " + outcome.attempts.joinToString("; ") + "." else ""
                    _aiTool.update {
                        it.copy(
                            busy = false,
                            result = null,
                            status = null,
                            error = "${pick.provider.name}: ${outcome.message}$tried",
                        )
                    }
                }
            }
        }
    }

    /**
     * Adds the tool result to the selected project as one saved edit: captions/script lines become
     * timed text clips, and an auto-edit plan also cuts video clips at the beat boundaries.
     */
    fun applyAiToolResult() {
        val state = _aiTool.value
        if (state.applying) return
        val reply = state.result ?: return
        val mode = state.mode
        val projectId = state.targetProjectId ?: _projects.value.firstOrNull()?.id
        if (projectId == null) {
            _aiTool.update { it.copy(applyMessage = "Create a project first. Then apply the result to it.") }
            return
        }
        val seconds = (state.durationInput.trim().toIntOrNull() ?: 30).coerceIn(1, 86_400)
        _aiTool.update { it.copy(applying = true, applyMessage = null) }
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) {
                val project = repository.load(projectId) ?: return@withContext "Project not found."
                val requested = seconds.toLong() * 1_000_000L
                val total = if (mode == AiFeature.AUTO_EDIT) maxOf(requested, project.durationMicros) else requested
                val added: Int
                val outcome: OpResult = when (mode) {
                    AiFeature.AUTO_EDIT -> {
                        val steps = AiEditPlan.parse(reply, total)
                        added = steps.count { it.text.isNotBlank() }
                        AutoEditOps.apply(project, steps, addCuts = true)
                    }
                    AiFeature.CAPTIONS -> {
                        val cues = CaptionPlanner.cues(CaptionText.parseLines(reply), total)
                        added = cues.size
                        AutoEditOps.addCaptions(project, cues)
                    }
                    AiFeature.SCRIPT -> {
                        val cues = CaptionPlanner.cues(CaptionText.parseLines(reply, stripBrackets = true), total)
                        added = cues.size
                        AutoEditOps.addCaptions(project, cues)
                    }
                    AiFeature.DEFAULT -> {
                        added = 0
                        OpResult.Error("Pick a tool.")
                    }
                }
                when (outcome) {
                    is OpResult.Error -> outcome.message
                    is OpResult.Ok -> runCatching { repository.commit(outcome.project) }.fold(
                        onSuccess = {
                            if (mode == AiFeature.AUTO_EDIT) "Added $added text clips and cut video clips in \"${outcome.project.name}\"."
                            else "Added $added text clips to \"${outcome.project.name}\"."
                        },
                        onFailure = { "Could not save the project: ${it.message ?: "unknown error"}" },
                    )
                }
            }
            _aiTool.update { it.copy(applying = false, applyMessage = message) }
            refreshProjects()
        }
    }

    // ---------------------------------------------------------------- editing

    private fun update(transform: (EditorUiState) -> EditorUiState) {
        _editor.update { state -> state?.let(transform) }
    }

    private fun notify(text: String) = update { it.copy(message = text) }

    fun dismissMessage() = update { it.copy(message = null) }

    private fun applyCommand(command: EditorCommand, selectClipId: String? = null) {
        val stack = history ?: return
        when (val result = stack.execute(command)) {
            is OpResult.Error -> notify(result.message)
            is OpResult.Ok -> onProjectChanged(command.label, result.project, selectClipId)
        }
    }

    private fun onProjectChanged(label: String, project: Project, selectClipId: String? = null) {
        if (_editor.value?.playing == true) stopPlayback()
        val stack = history ?: return
        val previous = _editor.value
        val selected = selectClipId ?: previous?.selectedClipId?.takeIf { project.findClip(it) != null }
        update { state ->
            state.copy(
                project = project,
                selectedClipId = selected,
                playheadMicros = state.playheadMicros.coerceIn(0L, project.durationMicros),
                canUndo = stack.canUndo,
                canRedo = stack.canRedo,
                message = label,
            )
        }
        scheduleAutosave(project)
        refreshPreviewFrame()
    }

    private fun scheduleAutosave(project: Project) {
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(600)
            withContext(Dispatchers.IO) { runCatching { repository.autosave(project) } }
        }
    }

    fun undo() {
        if (_editor.value?.playing == true) stopPlayback()
        val stack = history ?: return
        if (stack.undo()) {
            val project = stack.present
            update { it.copy(project = project, canUndo = stack.canUndo, canRedo = stack.canRedo, playheadMicros = it.playheadMicros.coerceIn(0L, project.durationMicros), selectedClipId = it.selectedClipId?.takeIf { id -> project.findClip(id) != null }, message = "Undo") }
            scheduleAutosave(project)
            refreshPreviewFrame()
        }
    }

    fun redo() {
        if (_editor.value?.playing == true) stopPlayback()
        val stack = history ?: return
        if (stack.redo()) {
            val project = stack.present
            update { it.copy(project = project, canUndo = stack.canUndo, canRedo = stack.canRedo, playheadMicros = it.playheadMicros.coerceIn(0L, project.durationMicros), selectedClipId = it.selectedClipId?.takeIf { id -> project.findClip(id) != null }, message = "Redo") }
            scheduleAutosave(project)
            refreshPreviewFrame()
        }
    }

    // ---------------------------------------------------------------- playback

    fun setPlayhead(timeMicros: Long) {
        val state = _editor.value ?: return
        if (state.playing) stopPlayback()
        update { it.copy(playheadMicros = timeMicros.coerceIn(0L, state.project.durationMicros)) }
        refreshPreviewFrame()
    }

    fun stepFrame(direction: Int) {
        val state = _editor.value ?: return
        stopPlayback()
        val fps = state.project.canvas.fps
        val frameMicros = Rational.mulDivRound(Micros.PER_SECOND, fps.denominator, fps.numerator)
        val target = state.playheadMicros + direction * frameMicros
        setPlayhead(target)
    }

    fun togglePlay() {
        val state = _editor.value ?: return
        if (state.playing) {
            stopPlayback()
            return
        }
        if (state.project.durationMicros <= 0L) {
            notify("Add a clip to play the timeline.")
            return
        }
        val project = state.project
        val start = if (state.playheadMicros >= project.durationMicros) 0L else state.playheadMicros
        update { it.copy(playing = true, playheadMicros = start) }
        refreshPreviewFrame()
        playbackJob?.cancel()
        playbackJob = viewModelScope.launch {
            var last = System.nanoTime()
            while (isActive) {
                delay(16)
                val now = System.nanoTime()
                val elapsedMicros = (now - last) / 1000
                last = now
                val current = _editor.value ?: break
                if (!current.playing) break
                val next = current.playheadMicros + elapsedMicros
                if (next >= current.project.durationMicros) {
                    update { it.copy(playheadMicros = current.project.durationMicros, playing = false) }
                    refreshPreviewFrame()
                    break
                }
                update { it.copy(playheadMicros = next) }
                refreshPreviewFrame()
            }
            stopAudio()
        }
        startPreviewAudio(project)
    }

    private fun stopPlayback() {
        playbackJob?.cancel()
        playbackJob = null
        stopAudio()
        update { it.copy(playing = false) }
    }

    private fun stopAudio() {
        audioJob?.cancel()
        audioJob = null
    }

    /**
     * Starts preview sound for [project]. Clips are decoded and cached first; playback then starts
     * at the current playhead so sound stays aligned with the timeline when decoding took time.
     */
    private fun startPreviewAudio(project: Project) {
        stopAudio()
        val mixPlan = AudioPlanner.mixClips(project)
        if (mixPlan.isEmpty()) return
        val projectId = project.id
        audioJob = viewModelScope.launch {
            val clips = preparePreviewAudio(projectId, mixPlan)
            if (clips.isEmpty()) return@launch
            val state = _editor.value ?: return@launch
            if (!state.playing || state.project.id != projectId) return@launch
            val sampleRate = EncodeSchedule.OUTPUT_SAMPLE_RATE
            val startFrame = EncodeSchedule.pcmSamplesForDuration(state.playheadMicros, sampleRate)
            val totalFrames = EncodeSchedule.pcmSamplesForDuration(state.project.durationMicros, sampleRate)
            if (startFrame >= totalFrames) return@launch
            previewAudioPlayer.play(clips, startFrame, totalFrames - startFrame)
        }
    }

    private suspend fun preparePreviewAudio(projectId: String, mixPlan: List<AudioMixClip>): List<Pair<Clip, PcmFile>> =
        withContext(Dispatchers.IO) {
            previewAudioDir.mkdirs()
            val prepared = ArrayList<Pair<Clip, PcmFile>>()
            for (mix in mixPlan) {
                val assetId = mix.asset.id
                val pcm = previewPcm[assetId] ?: run {
                    val source = repository.assetFile(projectId, mix.asset.relativePath)?.takeIf { it.exists() }
                    val target = File(previewAudioDir, "$assetId.raw")
                    val decoded = if (source == null) null else {
                        runCatching { PcmDecoder.decode(source, target) }.getOrNull()?.takeIf { it.frames > 0 }
                    }
                    if (decoded == null) target.delete() else previewPcm[assetId] = decoded
                    decoded
                }
                if (pcm != null) prepared += mix.clip to pcm
            }
            prepared
        }

    // ---------------------------------------------------------------- media import and preview frames

    /** Imports picked content URIs: copies files, probes them, and adds one clip per file. */
    fun importMedia(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch { importMediaInternal(uris) }
    }

    /**
     * Import is split in two phases so a video appears fast: first copy and probe the files, then
     * add every clip at once. Thumbnails and waveforms are built afterwards in the background;
     * the timeline does not wait for them.
     */
    private suspend fun importMediaInternal(uris: List<Uri>, fitCanvasToFirstMedia: Boolean = false) {
        val state = _editor.value ?: return
        if (uris.isEmpty()) return
        if (state.importing) {
            notify("An import is already running. Wait for it to finish.")
            return
        }
        val projectId = state.project.id
        update { it.copy(importing = true, importStatus = "Copying 0 of ${uris.size}…") }
        val imported = ArrayList<MediaAsset>()
        val errors = ArrayList<String>()
        val knownAssets = state.project.assets.toMutableList()
        withContext(Dispatchers.IO) {
            uris.forEachIndexed { index, uri ->
                update { current -> current.copy(importStatus = "Copying ${index + 1} of ${uris.size}…") }
                runCatching { mediaImporter.import(projectId, uri, knownAssets) }
                    .onSuccess { asset ->
                        imported += asset
                        if (knownAssets.none { it.id == asset.id }) knownAssets += asset
                    }
                    .onFailure { error -> errors += (error.message ?: "Import failed.") }
            }
        }
        val stack = history
        if (stack == null || _editor.value?.project?.id != projectId) {
            update { it.copy(importing = false, importStatus = null) }
            return
        }
        val beforeIds = stack.present.tracks.flatMap { it.clips }.map { it.id }.toSet()
        val startAt = _editor.value?.playheadMicros ?: 0L
        var cursor = startAt
        var importedClips = 0

        // A project started from the picker fits its canvas to the first video or photo.
        if (fitCanvasToFirstMedia && imported.isNotEmpty() && stack.present.tracks.all { it.clips.isEmpty() }) {
            val fitted = fittedCanvas(imported.first(), stack.present.canvas)
            if (fitted.width != stack.present.canvas.width || fitted.height != stack.present.canvas.height) {
                when (val result = stack.execute(EditorCommand.SetCanvas(fitted.width, fitted.height))) {
                    is OpResult.Ok -> {
                        onProjectChanged("Canvas fitted to media", result.project)
                        resetExportForCanvas(fitted)
                    }
                    is OpResult.Error -> notify(result.message)
                }
            }
        }

        for (asset in imported) {
            val duration = if (asset.kind == MediaKind.IMAGE) MediaDefaults.STILL_CLIP_DURATION_MICROS else asset.durationMicros
            when (val result = stack.execute(EditorCommand.ImportMedia(asset, atMicros = cursor))) {
                is OpResult.Error -> errors += "${asset.displayName}: ${result.message}"
                is OpResult.Ok -> {
                    importedClips++
                    cursor += duration
                }
            }
        }
        if (importedClips > 0) {
            val finalProject = stack.present
            val newClips = finalProject.tracks.flatMap { it.clips }.filter { it.id !in beforeIds }
            val selected = newClips.maxByOrNull { it.timelineStartMicros }?.id
            update { current ->
                current.copy(
                    selectedClipId = selected ?: current.selectedClipId,
                    playheadMicros = startAt.coerceIn(0L, finalProject.durationMicros),
                    importing = false,
                    importStatus = null,
                )
            }
            onProjectChanged("Imported $importedClips ${if (importedClips == 1) "file" else "files"}", finalProject, selected)
            if (selected != null) selectClip(selected)
            buildMediaCachesInBackground(projectId, imported)
        } else {
            update { it.copy(importing = false, importStatus = null) }
        }
        if (errors.isNotEmpty()) {
            val prefix = if (importedClips > 0) "Imported $importedClips. Some files were skipped: " else "Import failed: "
            notify((prefix + errors.joinToString("; ")).take(240))
        } else {
            notify("Imported $importedClips ${if (importedClips == 1) "file" else "files"}.")
        }
    }

    /** Builds thumbnails and waveform peaks without blocking the timeline. */
    private fun buildMediaCachesInBackground(projectId: String, assets: List<MediaAsset>) {
        if (assets.isEmpty()) return
        mediaCacheJob?.cancel()
        mediaCacheJob = viewModelScope.launch {
            for (asset in assets) {
                val peaks = withContext(Dispatchers.IO) {
                    runCatching { mediaCaches.ensureThumbnail(projectId, asset, repository) }
                    if (asset.hasAudio) {
                        runCatching { mediaCaches.ensureWaveform(projectId, asset, repository) }
                        mediaCaches.loadWaveform(asset.id)
                    } else null
                }
                if (peaks != null) {
                    update { current ->
                        if (current.project.id == projectId) current.copy(waveforms = current.waveforms + (asset.id to peaks))
                        else current
                    }
                }
            }
        }
    }

    /** Picks a canvas with the same orientation as the first imported video or photo. */
    private fun fittedCanvas(asset: MediaAsset, current: Canvas): Canvas {
        val width = asset.orientedWidth
        val height = asset.orientedHeight
        if (width <= 0 || height <= 0) return current
        val aspect = width.toFloat() / height.toFloat()
        val (targetWidth, targetHeight) = when {
            aspect > 1.15f -> 1920 to 1080
            aspect < 0.87f -> 1080 to 1920
            else -> 1080 to 1080
        }
        return current.copy(width = targetWidth, height = targetHeight)
    }

    /** Changes the canvas shape as one undoable edit. Clips keep their timing and content. */
    fun applyCanvasPreset(width: Int, height: Int) {
        val state = _editor.value ?: return
        val canvas = state.project.canvas
        if (canvas.width == width && canvas.height == height) return
        val result = EditorCommand.SetCanvas(width, height).apply(state.project)
        when (result) {
            is OpResult.Error -> notify(result.message)
            is OpResult.Ok -> {
                history?.commit("Change aspect ratio", result.project)
                onProjectChanged("Canvas changed to $width × $height (${aspectLabel(width, height)})", result.project)
                resetExportForCanvas(result.project.canvas)
            }
        }
    }

    /** Fits the export plan to a new canvas so the export never keeps the old shape. */
    private fun resetExportForCanvas(canvas: Canvas) {
        val (exportWidth, exportHeight) = smartExportSize(canvas)
        update { current ->
            val codec = current.exportSettings.videoCodec
            val bps = ExportPlanner.smartBitrateBps(exportWidth, exportHeight, canvas.fps, codec)
            current.copy(
                exportSettings = current.exportSettings.copy(
                    width = exportWidth,
                    height = exportHeight,
                    fps = canvas.fps,
                    videoBitrateBps = bps,
                ),
                exportBitrateInput = (bps / 1000).toString(),
                exportError = null,
            )
        }
    }

    /** Export size for a canvas: the canvas itself, or scaled to a 1080 px short side. */
    private fun smartExportSize(canvas: Canvas): Pair<Int, Int> {
        val shortSide = minOf(canvas.width, canvas.height)
        if (shortSide <= 1080) return canvas.width to canvas.height
        val scale = 1080.0 / shortSide
        val width = ((canvas.width * scale).toInt() / 2 * 2).coerceAtLeast(2)
        val height = ((canvas.height * scale).toInt() / 2 * 2).coerceAtLeast(2)
        return width to height
    }

    private fun aspectLabel(width: Int, height: Int): String {
        val ratio = width.toFloat() / height.toFloat()
        val known = listOf("9:16" to 9f / 16f, "16:9" to 16f / 9f, "1:1" to 1f, "4:5" to 4f / 5f, "5:4" to 5f / 4f, "4:3" to 4f / 3f, "3:4" to 3f / 4f, "21:9" to 21f / 9f, "3:2" to 1.5f, "2:3" to 2f / 3f)
        return known.firstOrNull { (_, value) -> kotlin.math.abs(value - ratio) < 0.02f }?.first
            ?: String.format(java.util.Locale.US, "%.2f:1", ratio)
    }

    /** Requests a preview frame: GPU composite when OpenGL works, Compose fallback otherwise. */
    private fun refreshPreviewFrame() {
        val state = _editor.value ?: return
        val time = state.playheadMicros
        val project = state.project
        val layers = FramePlanner.layersAt(project, time)
        val drawable = layers.filter { it.kind != ClipKind.AUDIO }
        if (drawable.isEmpty()) {
            previewJob?.cancel()
            if (state.previewFrame != null || state.previewFrameClipId != null || state.renderedFrame != null) {
                update { it.copy(previewFrame = null, previewFrameClipId = null, renderedFrame = null) }
            }
            return
        }
        val visual = drawable.filter {
            (it.kind == ClipKind.VIDEO || it.kind == ClipKind.IMAGE) && it.assetId?.let { id -> project.findAsset(id) } != null
        }
        if (state.playing && previewJob?.isActive == true) return
        val topClipId = visual.lastOrNull()?.clipId
        val projectId = project.id
        val wasPlaying = state.playing
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            if (!wasPlaying) delay(25)
            val frames = HashMap<String, Bitmap>()
            var composite: Bitmap? = null
            var keepClipId: String? = null
            var shownInState = false
            try {
                for (layer in visual) {
                    val asset = project.findAsset(layer.assetId!!) ?: continue
                    val bitmap = frameLoader.load(projectId, asset, layer.sourceMicros, PREVIEW_MAX_SIZE_PX)
                    if (bitmap != null) frames[layer.clipId] = bitmap
                }
                val renderSize = previewRenderSize(project.canvas)
                composite = previewCompositor.compose(project.canvas, layers, frames, renderSize.first, renderSize.second)
                val current = _editor.value
                val stillActive = current != null && current.project.id == projectId && current.playheadMicros == time
                val shown = composite
                if (stillActive) {
                    update {
                        it.copy(
                            previewFrame = topClipId?.let { frames[it] }?.asImageBitmap(),
                            previewFrameClipId = topClipId,
                            renderedFrame = shown?.asImageBitmap(),
                        )
                    }
                    // The composite is now owned by the UI state and must not be recycled here.
                    shownInState = shown != null
                    // Without the GPU path the top source frame stays visible in the Compose fallback.
                    if (shown == null) keepClipId = topClipId
                }
            } finally {
                // Source frames are never drawn directly after this point, except the fallback frame.
                frames.forEach { (clipId, bitmap) ->
                    if (clipId != keepClipId) runCatching { bitmap.recycle() }
                }
                // A composite that did not reach the UI state is ours to free; a displayed one is not.
                if (!shownInState) runCatching { composite?.recycle() }
            }
        }
    }

    /** Preview render size: the canvas scaled down so the longest side fits 720 px, with even sides. */
    private fun previewRenderSize(canvas: Canvas): Pair<Int, Int> {
        val longest = maxOf(canvas.width, canvas.height)
        val scale = minOf(1f, PREVIEW_MAX_SIZE_PX.toFloat() / longest)
        val width = ((canvas.width * scale).toInt() / 2 * 2).coerceAtLeast(2)
        val height = ((canvas.height * scale).toInt() / 2 * 2).coerceAtLeast(2)
        return width to height
    }

    fun selectClip(clipId: String?) {
        update { state ->
            val clip = clipId?.let { state.project.findClip(it)?.second }
            state.copy(
                selectedClipId = clipId,
                speedInput = clip?.let { defaultSpeedText(it.speed) } ?: state.speedInput,
                speedReverse = clip?.speed is SpeedSpec.Reverse,
                speedError = null,
                stretchError = null,
                stretchInput = clip?.let { formatSeconds(it.timelineDurationMicros) } ?: state.stretchInput,
                volumeInput = clip?.let { formatDecibels(it.volumeDb) } ?: state.volumeInput,
                fadeInInput = clip?.let { formatSeconds(it.fadeInMicros) } ?: state.fadeInInput,
                fadeOutInput = clip?.let { formatSeconds(it.fadeOutMicros) } ?: state.fadeOutInput,
                audioError = null,
                lookPreset = clip?.look ?: state.lookPreset,
                lookBrightness = clip?.brightness ?: state.lookBrightness,
                lookContrast = clip?.contrast ?: state.lookContrast,
                lookSaturation = clip?.saturation ?: state.lookSaturation,
                lookWarmth = clip?.warmth ?: state.lookWarmth,
                lookError = null,
            )
        }
    }

    private fun defaultSpeedText(speed: SpeedSpec): String = when (speed) {
        is SpeedSpec.Constant -> speed.rate.toDisplayString()
        is SpeedSpec.Reverse -> speed.rate.toDisplayString()
        is SpeedSpec.Hold -> "0"
        is SpeedSpec.Ramp -> TimeMaps.rampRateAt(speed, 0L).toDisplayString()
    }

    private fun formatSeconds(micros: Long): String =
        BigDecimal.valueOf(micros).divide(BigDecimal.valueOf(1_000_000L), 6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    private fun formatDecibels(db: Float): String =
        BigDecimal.valueOf(db.toDouble()).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    // ---------------------------------------------------------------- toolbar actions

    fun splitAtPlayhead() {
        val state = _editor.value ?: return
        val time = state.playheadMicros
        val target = state.selectedClip?.takeIf { it.containsTimelineTime(time) }
            ?: state.project.visibleClipsAt(time).firstOrNull { it.kind != studio.creator.core.model.ClipKind.TEXT }
            ?: run { notify("Move the playhead over a clip to split it."); return }
        val beforeIds = state.project.tracks.flatMap { it.clips }.map { it.id }.toSet()
        applyCommand(EditorCommand.SplitClip(target.id, time))
        // Select the new right-hand part after the split.
        val after = _editor.value?.project ?: return
        val right = after.tracks.flatMap { it.clips }.firstOrNull { it.id !in beforeIds && it.timelineStartMicros == time }
        if (right != null) selectClip(right.id)
    }

    fun addColorClip() {
        val state = _editor.value ?: return
        val track = state.project.tracks.firstOrNull { it.kind == TrackKind.VIDEO } ?: run {
            addTrack(TrackKind.VIDEO)
            _editor.value?.project?.tracks?.lastOrNull { it.kind == TrackKind.VIDEO } ?: return
        }
        val clip = ProjectFactory.starterClip(state.playheadMicros, 4_000_000L)
        applyCommand(EditorCommand.AddClip(track.id, clip), selectClipId = clip.id)
    }

    fun addTrack(kind: TrackKind) {
        applyCommand(EditorCommand.AddTrack(kind, ""))
    }

    fun duplicateSelected() {
        val clip = _editor.value?.selectedClip ?: run { notify("Select a clip first."); return }
        applyCommand(EditorCommand.DuplicateClip(clip.id))
    }

    fun deleteSelected() {
        val clip = _editor.value?.selectedClip ?: run { notify("Select a clip first."); return }
        applyCommand(EditorCommand.RemoveClip(clip.id))
        update { it.copy(selectedClipId = null) }
    }

    fun moveClip(clipId: String, newStartMicros: Long) {
        applyCommand(EditorCommand.MoveClip(clipId, newStartMicros.coerceAtLeast(0L)))
    }

    // ---------------------------------------------------------------- speed panel

    fun setPanel(panel: EditorPanel) {
        update { state ->
            if (state.panel == panel) state.copy(panel = EditorPanel.NONE)
            else state.copy(panel = panel, speedError = null, stretchError = null, audioError = null, lookError = null, exportError = null)
        }
    }

    fun updateSpeedInput(value: String) = update { it.copy(speedInput = value, speedError = null) }
    fun setSpeedReverse(reverse: Boolean) = update { it.copy(speedReverse = reverse, speedError = null) }
    fun updateStretchInput(value: String) = update { it.copy(stretchInput = value, stretchError = null) }

    fun applyPresetSpeed(preset: String) {
        update { it.copy(speedInput = preset, speedError = null) }
        applySpeed()
    }

    fun applySpeed() {
        val state = _editor.value ?: return
        val clip = state.selectedClip ?: run { notify("Select a clip first."); return }
        when (val parsed = parseRate(state.speedInput)) {
            is RateParseResult.Invalid -> update { it.copy(speedError = parsed.message) }
            RateParseResult.Zero -> {
                val offsetInClip = (state.playheadMicros - clip.timelineStartMicros).coerceIn(0L, clip.timelineDurationMicros)
                val sourceOffset = if (clip.containsTimelineTime(state.playheadMicros)) {
                    TimeMaps.sourceAt(clip, offsetInClip) - clip.sourceInMicros
                } else 0L
                applyCommand(EditorCommand.SetSpeed(clip.id, SpeedSpec.Hold(sourceOffset.coerceAtLeast(0L))))
                update { it.copy(speedError = null) }
            }
            is RateParseResult.Positive -> {
                val speed = if (state.speedReverse) SpeedSpec.Reverse(parsed.rate) else SpeedSpec.Constant(parsed.rate)
                applyCommand(EditorCommand.SetSpeed(clip.id, speed))
                update { it.copy(speedError = null) }
            }
        }
    }

    fun resetSpeed() {
        val clip = _editor.value?.selectedClip ?: run { notify("Select a clip first."); return }
        applyCommand(EditorCommand.SetSpeed(clip.id, SpeedSpec.Constant(Rational.ONE)))
        update { it.copy(speedInput = "1", speedReverse = false, speedError = null) }
    }

    fun applyStretch() {
        val state = _editor.value ?: return
        val clip = state.selectedClip ?: run { notify("Select a clip first."); return }
        val seconds = state.stretchInput.trim().toBigDecimalOrNull()
        if (seconds == null || seconds.signum() <= 0) {
            update { it.copy(stretchError = "Enter a positive duration in seconds, for example 4.25.") }
            return
        }
        val micros = seconds.multiply(BigDecimal.valueOf(1_000_000L)).setScale(0, RoundingMode.HALF_UP).toLong()
        if (micros < 1_000L) {
            update { it.copy(stretchError = "Target duration is too short.") }
            return
        }
        val result = TimelineOps.stretchToDuration(state.project, clip.id, micros)
        when (result) {
            is OpResult.Error -> update { it.copy(stretchError = result.message) }
            is OpResult.Ok -> {
                history?.commit("Stretch clip", result.project)
                onProjectChanged("Stretch clip", result.project)
                update { it.copy(stretchError = null, speedInput = formatSeconds(micros)) }
            }
        }
    }

    // ---------------------------------------------------------------- audio panel

    fun updateVolumeInput(value: String) = update { it.copy(volumeInput = value, audioError = null) }
    fun updateFadeInInput(value: String) = update { it.copy(fadeInInput = value, audioError = null) }
    fun updateFadeOutInput(value: String) = update { it.copy(fadeOutInput = value, audioError = null) }

    /** Applies clip gain and fades as one undoable edit; preview and export share the same mixer. */
    fun applyClipAudio() {
        val state = _editor.value ?: return
        val clip = state.selectedClip ?: run { notify("Select a clip first."); return }
        if (clip.kind != ClipKind.AUDIO && clip.kind != ClipKind.VIDEO) {
            update { it.copy(audioError = "This clip has no sound. Select an audio clip or a video clip.") }
            return
        }
        val volume = state.volumeInput.trim().toFloatOrNull()
        if (volume == null || !volume.isFinite()) {
            update { it.copy(audioError = "Enter volume in dB, for example -6.") }
            return
        }
        val fadeInSeconds = state.fadeInInput.trim().ifEmpty { "0" }.toBigDecimalOrNull()
        val fadeOutSeconds = state.fadeOutInput.trim().ifEmpty { "0" }.toBigDecimalOrNull()
        if (fadeInSeconds == null || fadeOutSeconds == null || fadeInSeconds.signum() < 0 || fadeOutSeconds.signum() < 0) {
            update { it.copy(audioError = "Fade in and fade out must be zero or more seconds, for example 0.5.") }
            return
        }
        if (fadeInSeconds > MAX_FADE_SECONDS || fadeOutSeconds > MAX_FADE_SECONDS) {
            update { it.copy(audioError = "Fades longer than 24 hours are not supported.") }
            return
        }
        val fadeIn = fadeInSeconds.multiply(BigDecimal.valueOf(1_000_000L)).setScale(0, RoundingMode.HALF_UP).toLong()
        val fadeOut = fadeOutSeconds.multiply(BigDecimal.valueOf(1_000_000L)).setScale(0, RoundingMode.HALF_UP).toLong()
        when (val result = EditorCommand.SetClipAudio(clip.id, volume, fadeIn, fadeOut).apply(state.project)) {
            is OpResult.Error -> update { it.copy(audioError = result.message) }
            is OpResult.Ok -> {
                history?.commit("Clip audio", result.project)
                onProjectChanged("Clip audio", result.project)
                update { it.copy(audioError = null) }
            }
        }
    }

    // ---------------------------------------------------------------- look panel

    fun setLookPreset(preset: LookPreset) = update { it.copy(lookPreset = preset, lookError = null) }
    fun updateLookBrightness(value: Float) = update { it.copy(lookBrightness = value, lookError = null) }
    fun updateLookContrast(value: Float) = update { it.copy(lookContrast = value, lookError = null) }
    fun updateLookSaturation(value: Float) = update { it.copy(lookSaturation = value, lookError = null) }
    fun updateLookWarmth(value: Float) = update { it.copy(lookWarmth = value, lookError = null) }

    /** Clears the sliders and preset in the panel only; the stored clip look changes after Apply. */
    fun resetLookInputs() = update {
        it.copy(
            lookPreset = LookPreset.NONE,
            lookBrightness = 0f,
            lookContrast = 1f,
            lookSaturation = 1f,
            lookWarmth = 0f,
            lookError = null,
        )
    }

    /** Applies the chosen preset and adjustments to the selected photo or video clip as one undoable edit. */
    fun applyClipLook() {
        val state = _editor.value ?: return
        val clip = state.selectedClip ?: run { notify("Select a clip first."); return }
        if (clip.kind != ClipKind.VIDEO && clip.kind != ClipKind.IMAGE) {
            update { it.copy(lookError = "Looks apply to photo and video clips. Select a photo or video clip.") }
            return
        }
        val command = EditorCommand.SetClipLook(
            clipId = clip.id,
            preset = state.lookPreset,
            brightness = state.lookBrightness,
            contrast = state.lookContrast,
            saturation = state.lookSaturation,
            warmth = state.lookWarmth,
        )
        when (val result = command.apply(state.project)) {
            is OpResult.Error -> update { it.copy(lookError = result.message) }
            is OpResult.Ok -> {
                history?.commit("Clip look", result.project)
                onProjectChanged("Clip look", result.project)
                update { it.copy(lookError = null) }
            }
        }
    }

    // ---------------------------------------------------------------- text panel

    fun updateTextInput(value: String) = update { it.copy(textInput = value) }
    fun updateTextDurationInput(value: String) = update { it.copy(textDurationInput = value) }

    fun addTextAtPlayhead() {
        val state = _editor.value ?: return
        val text = state.textInput.trim()
        if (text.isEmpty()) {
            notify("Type some text first.")
            return
        }
        val seconds = state.textDurationInput.trim().toBigDecimalOrNull()
        if (seconds == null || seconds.signum() <= 0) {
            notify("Text duration must be a positive number of seconds.")
            return
        }
        val micros = seconds.multiply(BigDecimal.valueOf(1_000_000L)).setScale(0, RoundingMode.HALF_UP).toLong().coerceAtLeast(500_000L)
        val result = TimelineOps.addTextClip(state.project, state.playheadMicros, text, micros)
        when (result) {
            is OpResult.Error -> notify(result.message)
            is OpResult.Ok -> {
                history?.commit("Add text", result.project)
                val newClip = result.project.tracks.flatMap { it.clips }.lastOrNull { it.text == text }
                onProjectChanged("Add text", result.project, selectClipId = newClip?.id)
                update { it.copy(textInput = "") }
            }
        }
    }

    // ---------------------------------------------------------------- export panel

    fun updateExportBitrate(value: String) {
        update { it.copy(exportBitrateInput = value.filter { ch -> ch.isDigit() }, exportError = null) }
        applyExportInputs()
    }

    fun updateExportAudio(value: String) {
        update { it.copy(exportAudioInput = value.filter { ch -> ch.isDigit() }, exportError = null) }
        applyExportInputs()
    }
    fun updateExportTarget(value: String) = update { it.copy(exportTargetInput = value.filter { ch -> ch.isDigit() || ch == '.' }, exportError = null) }

    fun setExportCodec(codec: studio.creator.core.model.VideoCodec) {
        update { state -> state.copy(exportSettings = state.exportSettings.copy(videoCodec = codec)) }
        applyExportInputs()
    }

    fun setExportResolution(width: Int, height: Int) {
        update { state -> state.copy(exportSettings = state.exportSettings.copy(width = width, height = height)) }
        applyExportInputs()
    }

    fun applySmartBitrate() {
        val state = _editor.value ?: return
        val settings = state.exportSettings
        val bps = studio.creator.core.model.ExportPlanner.smartBitrateBps(settings.width, settings.height, state.project.canvas.fps, settings.videoCodec)
        update { it.copy(exportBitrateInput = (bps / 1000).toString(), exportError = null) }
        applyExportInputs()
    }

    fun fitExportToTarget() {
        val state = _editor.value ?: return
        val duration = state.project.durationMicros
        if (duration <= 0L) { update { it.copy(exportError = "The timeline is empty.") }; return }
        val targetMb = state.exportTargetInput.trim().toBigDecimalOrNull()
        if (targetMb == null || targetMb.signum() <= 0) {
            update { it.copy(exportError = "Enter a target size in MB, for example 25.") }
            return
        }
        val targetBytes = targetMb.multiply(BigDecimal.valueOf(1_000_000L)).setScale(0, RoundingMode.HALF_UP).toLong()
        val bps = studio.creator.core.model.ExportPlanner.videoBitrateForTargetBytes(duration, state.exportSettings, targetBytes)
        if (bps == null) {
            update { it.copy(exportError = "That target is too small for this duration and audio bitrate. Increase the target size.") }
        } else {
            update { it.copy(exportBitrateInput = (bps / 1000).toString(), exportError = null, message = "Video bitrate set for target size.") }
            applyExportInputs()
        }
    }

    /** Parses the numeric export fields and reports problems without throwing. */
    fun applyExportInputs() {
        val state = _editor.value ?: return
        val videoKbps = state.exportBitrateInput.toLongOrNull()
        val audioKbps = state.exportAudioInput.toLongOrNull()
        if (videoKbps == null || videoKbps < 100L || videoKbps > 200_000L) {
            update { it.copy(exportError = "Video bitrate must be between 100 and 200000 kbps.") }
            return
        }
        if (audioKbps == null || audioKbps < 32L || audioKbps > 512L) {
            update { it.copy(exportError = "Audio bitrate must be between 32 and 512 kbps.") }
            return
        }
        val settings = state.exportSettings.copy(videoBitrateBps = (videoKbps * 1000L).toInt(), audioBitrateBps = (audioKbps * 1000L).toInt())
        update { it.copy(exportSettings = settings, exportError = null) }
    }

    // ---------------------------------------------------------------- export

    fun startExport() {
        val state = _editor.value ?: return
        if (state.exporting) return
        val project = state.project
        val settings = state.exportSettings.copy(fps = project.canvas.fps)
        ExportPlanner.validateForEncoding(settings, project.durationMicros)?.let { error ->
            update { it.copy(exportError = error) }
            return
        }
        val app = getApplication<Application>()
        val workDir = File(app.cacheDir, "exports")
        stopPlayback()
        update {
            it.copy(
                exporting = true,
                exportProgress = 0f,
                exportStatus = "Preparing export…",
                exportResult = null,
                exportError = null,
            )
        }
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            try {
                val exporter = Mp4Exporter(app, repository, workDir)
                val result = withContext(Dispatchers.IO) {
                    exporter.export(project, settings) { progress ->
                        update { it.copy(exportProgress = progress.fraction, exportStatus = progress.stage) }
                    }
                }
                update {
                    it.copy(
                        exporting = false,
                        exportProgress = 1f,
                        exportStatus = null,
                        exportResult = "Saved ${result.output.displayName} to ${result.output.location} (${ExportPlanner.formatMegabytes(result.output.sizeBytes)}).",
                    )
                }
                notify("Exported ${result.output.displayName}")
            } catch (e: CancellationException) {
                update { it.copy(exporting = false, exportProgress = 0f, exportStatus = null, message = "Export cancelled.") }
                throw e
            } catch (e: Exception) {
                update {
                    it.copy(
                        exporting = false,
                        exportProgress = 0f,
                        exportStatus = null,
                        exportError = e.message ?: "Export failed.",
                    )
                }
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
    }

    override fun onCleared() {
        autosaveJob?.cancel()
        playbackJob?.cancel()
        audioJob?.cancel()
        previewJob?.cancel()
        exportJob?.cancel()
        aiToolJob?.cancel()
        mediaCacheJob?.cancel()
        previewAudioPlayer.shutdown()
        previewPcm.clear()
        frameLoader.shutdown()
        previewCompositor.shutdown()
        commitNow()
        super.onCleared()
    }

    companion object {
        private const val PREVIEW_MAX_SIZE_PX = 720
        private val MAX_FADE_SECONDS = java.math.BigDecimal(86_400)
    }
}
