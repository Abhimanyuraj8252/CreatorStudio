package studio.creator.app.media

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import studio.creator.core.model.Ids
import studio.creator.core.model.MediaAsset
import studio.creator.core.model.MediaKind
import studio.creator.core.project.ProjectRepository
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * Copies a selected content URI into the project's asset directory and probes it.
 * The URI permission is not kept: the project owns its private copy of the file.
 */
class ProjectMediaImporter(private val context: Context, private val repository: ProjectRepository) {

    private val resolver = context.contentResolver

    /**
     * Imports [uri] into project [projectId]. When the same bytes (SHA-256) are already in
     * [existingAssets], the copy is discarded and the existing asset is returned.
     */
    fun import(projectId: String, uri: Uri, existingAssets: List<MediaAsset>): MediaAsset {
        val (rawName, sizeHint) = queryMeta(uri)
        val displayName = cleanName(rawName)
        val mime = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: MediaProbe.guessMime(displayName)
        val kind = MediaProbe.kindFor(mime, displayName)
            ?: throw MediaProbeException("Unsupported file type: $displayName.")
        val extension = chooseExtension(displayName, mime, kind)
        val assetId = Ids.newId("ast")
        val relativePath = "media/$assetId.$extension"
        val target = repository.assetFile(projectId, relativePath)
            ?: throw IOException("Could not create a safe asset path.")
        val directory = target.parentFile ?: throw IOException("Could not create the asset directory.")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create the asset directory.")
        }
        val freeBytes = runCatching { StatFs(directory.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
        if (sizeHint > 0 && freeBytes < sizeHint + MIN_FREE_RESERVE_BYTES) {
            throw IOException("Not enough free storage for $displayName. Free some space and try again.")
        }

        val tmp = File(directory, "$assetId.part")
        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L
        try {
            val input = resolver.openInputStream(uri) ?: throw IOException("The selected file could not be opened.")
            input.use { source ->
                FileOutputStream(tmp).use { out ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        totalBytes += read
                        if (totalBytes > MAX_IMPORT_BYTES) {
                            throw IOException("$displayName is larger than the 8 GB import limit.")
                        }
                        digest.update(buffer, 0, read)
                        out.write(buffer, 0, read)
                    }
                    // No fsync here: the copy is renamed into place right away and a power loss
                    // during an import only loses a draft file. Sync on large videos made the
                    // import much slower.
                    out.flush()
                }
            }
            if (totalBytes == 0L) throw IOException("$displayName is empty.")
            val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
            existingAssets.firstOrNull { it.sha256 == sha256 }?.let { existing ->
                tmp.delete()
                return existing
            }
            moveIntoPlace(tmp, target)
            return try {
                MediaProbe.probe(
                    file = target,
                    mimeType = mime,
                    displayName = displayName,
                    relativePath = relativePath,
                    assetId = assetId,
                    sha256 = sha256,
                )
            } catch (e: Exception) {
                target.delete()
                throw e
            }
        } catch (e: Exception) {
            tmp.delete()
            if (target.exists() && target.length() == 0L) target.delete()
            throw e
        }
    }

    private fun moveIntoPlace(from: File, to: File) {
        if (from.renameTo(to)) return
        Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun chooseExtension(displayName: String, mime: String, kind: MediaKind): String {
        MediaProbe.extensionOf(displayName).takeIf { it.isNotEmpty() }?.let { return it }
        val fromMime = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.lowercase()
        if (!fromMime.isNullOrBlank()) return fromMime
        return when (kind) {
            MediaKind.VIDEO -> "mp4"
            MediaKind.AUDIO -> "m4a"
            MediaKind.IMAGE -> "jpg"
        }
    }

    private fun queryMeta(uri: Uri): Pair<String, Long> {
        var name: String? = null
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) name = cursor.getString(nameIndex)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
        }
        val fallback = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "Imported media"
        return (name?.takeIf { it.isNotBlank() } ?: fallback) to size
    }

    private fun cleanName(raw: String): String {
        val cleaned = raw.replace(Regex("[\\p{Cntrl}]"), " ").trim().take(80)
        return cleaned.ifBlank { "Imported media" }
    }

    companion object {
        const val MAX_IMPORT_BYTES = 8L * 1024 * 1024 * 1024
        private const val MIN_FREE_RESERVE_BYTES = 64L * 1024 * 1024
        private const val COPY_BUFFER_BYTES = 1024 * 1024
    }
}
