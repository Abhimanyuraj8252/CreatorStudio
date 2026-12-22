package studio.creator.app.media

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import java.io.Closeable
import java.io.File

/** Reuses one MediaMetadataRetriever so repeated frame reads do not reopen the video file. Use from one thread only. */
class VideoFrameReader : Closeable {
    private var retriever: MediaMetadataRetriever? = null
    private var path: String? = null

    fun frame(file: File, atMicros: Long, maxSizePx: Int, exact: Boolean = true): Bitmap? {
        try {
            if (retriever == null || path != file.absolutePath) {
                close()
                retriever = MediaMetadataRetriever().also { it.setDataSource(file.absolutePath) }
                path = file.absolutePath
            }
            val option = if (exact) MediaMetadataRetriever.OPTION_CLOSEST else MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            val bitmap = retriever?.getFrameAtTime(atMicros.coerceAtLeast(0L), option) ?: return null
            return FrameExtractor.scaleDown(bitmap, maxSizePx)
        } catch (_: Exception) {
            close()
            return null
        }
    }

    override fun close() {
        runCatching { retriever?.release() }
        retriever = null
        path = null
    }
}
