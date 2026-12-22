package studio.creator.app.media

import android.graphics.Bitmap
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import studio.creator.core.model.MediaAsset
import studio.creator.core.model.MediaKind
import studio.creator.core.project.ProjectRepository
import java.util.concurrent.Executors

/**
 * Loads preview frames for the active clip. All work runs on one background thread so the
 * cached video reader is never used from two threads at once.
 */
class PreviewFrameLoader(private val repository: ProjectRepository) {

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "preview-frame").apply { isDaemon = true }
    }
    private val dispatcher = executor.asCoroutineDispatcher()
    private val videoReader = VideoFrameReader()

    suspend fun load(projectId: String, asset: MediaAsset, atSourceMicros: Long, maxSizePx: Int): Bitmap? =
        withContext(dispatcher) {
            val file = repository.assetFile(projectId, asset.relativePath)?.takeIf { it.exists() } ?: return@withContext null
            when (asset.kind) {
                MediaKind.IMAGE -> FrameExtractor.decodeSampledImage(file, maxSizePx)
                MediaKind.VIDEO -> videoReader.frame(
                    file,
                    atSourceMicros.coerceIn(0L, asset.durationMicros.coerceAtLeast(0L)),
                    maxSizePx,
                    exact = true,
                )
                MediaKind.AUDIO -> null
            }
        }

    /** Releases the cached video reader on the loader thread without blocking the caller. */
    fun close() {
        if (!executor.isShutdown) {
            runCatching { executor.execute { videoReader.close() } }
        }
    }

    fun shutdown() {
        runCatching { executor.execute { videoReader.close() } }
        runCatching { executor.shutdown() }
    }
}
