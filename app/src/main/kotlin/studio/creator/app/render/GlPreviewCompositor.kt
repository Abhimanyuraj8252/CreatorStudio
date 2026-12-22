package studio.creator.app.render

import android.graphics.Bitmap
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import studio.creator.core.model.Canvas
import studio.creator.core.model.FrameLayer
import java.util.concurrent.Executors

/**
 * GPU preview compositor. Renders the render graph into an off-screen frame buffer on one
 * background GL thread and returns a bitmap for Compose. Returns null when OpenGL is not
 * usable, so the editor can fall back to the Compose preview path.
 */
class GlPreviewCompositor {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "gl-preview").apply { isDaemon = true }
    }
    private val dispatcher = executor.asCoroutineDispatcher()
    private var compositor: GlCompositor? = null
    private var unavailable = false

    suspend fun compose(
        canvas: Canvas,
        layers: List<FrameLayer>,
        frames: Map<String, Bitmap>,
        width: Int,
        height: Int,
    ): Bitmap? = withContext(dispatcher) {
        if (unavailable) return@withContext null
        try {
            val engine = compositor ?: GlCompositor().also { it.init(); compositor = it }
            engine.renderToBitmap(width, height, canvas, layers) { layer -> frames[layer.clipId] }
        } catch (_: OutOfMemoryError) {
            // Keep OpenGL usable; the next frame can succeed once memory is free.
            System.gc()
            null
        } catch (_: Exception) {
            unavailable = true
            closeInternal()
            null
        }
    }

    /** Frees the GL context on the GL thread; the next compose call starts a new context. */
    fun close() {
        if (executor.isShutdown) return
        unavailable = false
        runCatching { executor.execute { closeInternal() } }
    }

    /** True when OpenGL failed and the Compose fallback preview is in use. */
    val isUnavailable: Boolean get() = unavailable

    fun shutdown() {
        runCatching { executor.execute { closeInternal() } }
        runCatching { executor.shutdown() }
    }

    private fun closeInternal() {
        runCatching { compositor?.release() }
        compositor = null
    }
}
