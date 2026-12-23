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
 *
 * While the first frames of a session are drawn, [setInflight] is true. If the process stops
 * during that draw (a native driver crash cannot be caught), the next launch sees the marker
 * and switches to the safe preview.
 */
class GlPreviewCompositor(
    private val isEnabled: () -> Boolean = { true },
    private val setInflight: (Boolean) -> Unit = {},
    private val onEvent: (String) -> Unit = {},
) {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "gl-preview").apply { isDaemon = true }
    }
    private val dispatcher = executor.asCoroutineDispatcher()
    private var compositor: GlCompositor? = null
    private var unavailable = false
    private var rendersThisSession = 0

    suspend fun compose(
        canvas: Canvas,
        layers: List<FrameLayer>,
        frames: Map<String, Bitmap>,
        width: Int,
        height: Int,
    ): Bitmap? = withContext(dispatcher) {
        if (unavailable) return@withContext null
        if (!isEnabled()) return@withContext null
        val mark = rendersThisSession < 3
        if (mark) runCatching { setInflight(true) }
        try {
            val engine = compositor ?: GlCompositor().also { it.init(); compositor = it }
            val bitmap = engine.renderToBitmap(width, height, canvas, layers) { layer -> frames[layer.clipId] }
            rendersThisSession++
            bitmap
        } catch (_: OutOfMemoryError) {
            // Keep OpenGL usable; the next frame can succeed once memory is free.
            System.gc()
            onEvent("preview: out of memory while compositing")
            null
        } catch (e: Throwable) {
            // Any GPU or driver failure (Exception or Error) switches to the safe Compose preview.
            unavailable = true
            onEvent("preview: GPU path off (${e.javaClass.simpleName}: ${e.message})")
            closeInternal()
            null
        } finally {
            if (mark) runCatching { setInflight(false) }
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
