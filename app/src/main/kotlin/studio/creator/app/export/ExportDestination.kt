package studio.creator.app.export

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportOutput(val displayName: String, val location: String, val sizeBytes: Long)

object ExportDestination {
    /**
     * Moves a finished MP4 [source] to the device gallery on Android 10+ (Movies/Creator Studio),
     * or to the app's external Movies folder on older versions. Deletes [source] on success.
     */
    fun publish(context: Context, source: File, displayName: String): ExportOutput {
        val size = source.length()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Creator Studio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values) ?: throw ExportException("Could not create the gallery file.")
            try {
                val output = resolver.openOutputStream(uri) ?: throw ExportException("Could not open the gallery file for writing.")
                output.use { out -> source.inputStream().use { input -> input.copyTo(out) } }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
            source.delete()
            return ExportOutput(displayName, "Movies/Creator Studio/$displayName", size)
        }
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        dir.mkdirs()
        val target = File(dir, displayName)
        source.inputStream().use { input -> target.outputStream().use { out -> input.copyTo(out) } }
        source.delete()
        return ExportOutput(displayName, target.absolutePath, size)
    }

    /**
     * Moves a finished M4A [source] to the device music library on Android 10+ (Music/Creator Studio),
     * or to the app's external Music folder on older versions. Deletes [source] on success.
     */
    fun publishAudio(context: Context, source: File, displayName: String): ExportOutput {
        val size = source.length()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Creator Studio")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values) ?: throw ExportException("Could not create the music file.")
            try {
                val output = resolver.openOutputStream(uri) ?: throw ExportException("Could not open the music file for writing.")
                output.use { out -> source.inputStream().use { input -> input.copyTo(out) } }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
            source.delete()
            return ExportOutput(displayName, "Music/Creator Studio/$displayName", size)
        }
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
        dir.mkdirs()
        val target = File(dir, displayName)
        source.inputStream().use { input -> target.outputStream().use { out -> input.copyTo(out) } }
        source.delete()
        return ExportOutput(displayName, target.absolutePath, size)
    }

    /** Name for an audio-only export: <project>-audio-yyyyMMdd-HHmmss.m4a */
    fun newAudioDisplayName(projectName: String, nowMs: Long = System.currentTimeMillis()): String {
        val base = safeBase(projectName)
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(nowMs))
        return "$base-audio-$stamp.m4a"
    }

    private fun safeBase(projectName: String): String = projectName.trim()
        .map { if (it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_') it else '_' }
        .joinToString("")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(40)
        .ifBlank { "Export" }

    fun newDisplayName(projectName: String, nowMs: Long = System.currentTimeMillis()): String {
        val base = projectName.trim()
            .map { if (it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_') it else '_' }
            .joinToString("")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(40)
            .ifBlank { "Export" }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(nowMs))
        return "$base-$stamp.mp4"
    }
}
