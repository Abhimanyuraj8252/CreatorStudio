package studio.creator.core.project

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import studio.creator.core.model.Clip
import studio.creator.core.model.Project
import studio.creator.core.model.ProjectKind
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/** Serialization boundary of the project document. Unknown fields are ignored for forward compatibility. */
object ProjectJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    fun encode(project: Project): String = json.encodeToString(project)
    fun decode(text: String): Project = json.decodeFromString(text)
}

data class ProjectSummary(
    val id: String,
    val name: String,
    val kind: ProjectKind,
    val createdAtEpochMs: Long,
    val modifiedAtEpochMs: Long,
    val durationMicros: Long,
    val clipCount: Int,
    val sizeBytes: Long,
    val accentArgb: Long,
)

@Serializable
private data class BackupEnvelope(
    val format: String = FORMAT,
    val version: Int = 1,
    val sha256: String,
    val document: String,
) {
    companion object { const val FORMAT = "cstudio-project" }
}

/**
 * File-based project storage with atomic writes, a backup copy and an autosave slot.
 * Each project lives at projects/<id>.cstudio.json; the UI never touches files directly.
 */
class ProjectRepository(private val root: File) {

    private val projectsDir = File(root, "projects")
    private val trashDir = File(root, "trash")
    private val autosaveDir = File(root, "autosave")
    private val assetsRoot = File(root, "assets")
    private val trashAssetsRoot = File(trashDir, "assets")

    init {
        listOf(projectsDir, trashDir, autosaveDir, assetsRoot).forEach { it.mkdirs() }
    }

    /** Directory that holds the media files of one project. */
    fun assetsDir(projectId: String): File {
        requireSafeId(projectId)
        return File(assetsRoot, projectId)
    }

    /**
     * Resolves a project-relative asset path inside the project's asset directory.
     * Returns null when the path is invalid or would escape the directory.
     */
    fun assetFile(projectId: String, relativePath: String): File? {
        requireSafeId(projectId)
        if (!studio.creator.core.model.MediaAsset.isSafeRelativePath(relativePath)) return null
        val dir = assetsDir(projectId).canonicalFile
        val file = File(dir, relativePath).canonicalFile
        val prefix = dir.path + File.separator
        return if (file.path.startsWith(prefix)) file else null
    }

    fun save(project: Project): File {
        val target = projectFile(project.id)
        val backup = File(projectsDir, "${project.id}.bak")
        if (target.exists()) {
            target.copyTo(backup, overwrite = true)
        }
        writeAtomic(target, ProjectJson.encode(project))
        return target
    }

    fun load(id: String): Project? {
        requireSafeId(id)
        val primary = projectFile(id)
        decodeOrNull(primary)?.let { return it }
        val backup = File(projectsDir, "$id.bak")
        return decodeOrNull(backup)
    }

    fun list(): List<ProjectSummary> {
        val files = projectsDir.listFiles { f -> f.isFile && f.name.endsWith(SUFFIX) } ?: return emptyList()
        return files.mapNotNull { file ->
            val project = decodeOrNull(file) ?: return@mapNotNull null
            ProjectSummary(
                id = project.id,
                name = project.name,
                kind = project.kind,
                createdAtEpochMs = project.createdAtEpochMs,
                modifiedAtEpochMs = project.modifiedAtEpochMs,
                durationMicros = project.durationMicros,
                clipCount = project.tracks.sumOf { it.clips.size },
                sizeBytes = file.length(),
                accentArgb = project.tracks.firstOrNull()?.clips?.firstOrNull()?.colorArgb ?: 0xFF3D7BFF,
            )
        }.sortedByDescending { it.modifiedAtEpochMs }
    }

    /** Debounced autosave slot. It is kept separate from the main file until the edit is committed. */
    fun autosave(project: Project) {
        writeAtomic(autosaveFile(project.id), ProjectJson.encode(project))
    }

    fun autosaveModifiedAt(id: String): Long? {
        val file = autosaveFile(id)
        return if (file.exists()) file.lastModified() else null
    }

    fun loadAutosave(id: String): Project? = decodeOrNull(autosaveFile(id))

    fun clearAutosave(id: String) {
        autosaveFile(id).delete()
        File(autosaveDir, "$id.tmp").delete()
    }

    /** Saves the project and removes its autosave slot. */
    fun commit(project: Project): File {
        val file = save(project)
        clearAutosave(project.id)
        return file
    }

    fun duplicate(id: String, nowEpochMs: Long = System.currentTimeMillis()): Project? {
        val source = load(id) ?: return null
        var index = 1
        val existingNames = list().map { it.name }.toSet()
        var newName = "${source.name} copy"
        while (newName in existingNames) {
            index++
            newName = "${source.name} copy $index"
        }
        val copy = source.copy(
            id = "prj-${java.util.UUID.randomUUID().toString().take(8)}",
            name = newName,
            createdAtEpochMs = nowEpochMs,
            modifiedAtEpochMs = nowEpochMs,
        )
        save(copy)
        // Assets use project-relative paths, so copying the directory makes the copy self-contained.
        val sourceAssets = File(assetsRoot, id)
        if (sourceAssets.exists()) {
            sourceAssets.copyRecursively(File(assetsRoot, copy.id), overwrite = false)
        }
        return copy
    }

    fun deleteToTrash(id: String): Boolean {
        requireSafeId(id)
        val file = projectFile(id)
        if (!file.exists()) return false
        val dest = File(trashDir, "$id.cstudio.json")
        val moved = atomicMove(file, dest)
        File(projectsDir, "$id.bak").let { if (it.exists()) atomicMove(it, File(trashDir, "$id.bak")) }
        val assets = File(assetsRoot, id)
        if (assets.exists()) {
            trashAssetsRoot.mkdirs()
            atomicMove(assets, File(trashAssetsRoot, id))
        }
        clearAutosave(id)
        return moved
    }

    fun listTrash(): List<ProjectSummary> {
        val files = trashDir.listFiles { f -> f.isFile && f.name.endsWith(SUFFIX) } ?: return emptyList()
        return files.mapNotNull { file ->
            val project = decodeOrNull(file) ?: return@mapNotNull null
            ProjectSummary(
                id = project.id,
                name = project.name,
                kind = project.kind,
                createdAtEpochMs = project.createdAtEpochMs,
                modifiedAtEpochMs = project.modifiedAtEpochMs,
                durationMicros = project.durationMicros,
                clipCount = project.tracks.sumOf { it.clips.size },
                sizeBytes = file.length(),
                accentArgb = 0xFF6B7280,
            )
        }.sortedByDescending { it.modifiedAtEpochMs }
    }

    fun restoreFromTrash(id: String): Boolean {
        requireSafeId(id)
        val file = File(trashDir, "$id.cstudio.json")
        if (!file.exists()) return false
        val restored = atomicMove(file, projectFile(id))
        val trashedAssets = File(trashAssetsRoot, id)
        if (restored && trashedAssets.exists()) {
            assetsRoot.mkdirs()
            atomicMove(trashedAssets, File(assetsRoot, id))
        }
        return restored
    }

    fun purgeTrash(): Int {
        val files = trashDir.listFiles() ?: return 0
        var removed = 0
        files.filter { it.isFile }.forEach { if (it.delete()) removed++ }
        if (trashAssetsRoot.exists()) trashAssetsRoot.deleteRecursively()
        return removed
    }

    /** Writes a portable backup file with a SHA-256 checksum of the project document. */
    fun exportBackup(project: Project, destination: File): File {
        val document = ProjectJson.encode(project)
        val envelope = BackupEnvelope(sha256 = sha256(document), document = document)
        destination.parentFile?.mkdirs()
        writeAtomic(destination, ProjectJson.json.encodeToString(envelope))
        return destination
    }

    /** Reads a backup file. Returns null for corrupt files, checksum mismatch or wrong format. */
    fun readBackup(file: File): Project? {
        val envelope = try {
            ProjectJson.json.decodeFromString<BackupEnvelope>(file.readText())
        } catch (e: Exception) {
            return null
        }
        if (envelope.format != BackupEnvelope.FORMAT) return null
        if (envelope.sha256 != sha256(envelope.document)) return null
        return try {
            ProjectJson.decode(envelope.document)
        } catch (e: Exception) {
            null
        }
    }

    private fun decodeOrNull(file: File): Project? {
        if (!file.exists()) return null
        return try {
            ProjectJson.decode(file.readText())
        } catch (e: Exception) {
            null
        }
    }

    private fun projectFile(id: String) = File(projectsDir, "$id$SUFFIX")
    private fun autosaveFile(id: String) = File(autosaveDir, "$id.json")

    private fun requireSafeId(id: String) {
        require(SAFE_ID.matches(id)) { "Invalid project id" }
    }

    private fun writeAtomic(target: File, text: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.nameWithoutExtension}.tmp")
        FileOutputStream(tmp).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.flush()
            out.fd.sync()
        }
        atomicMove(tmp, target)
    }

    private fun atomicMove(from: File, to: File): Boolean {
        if (from.renameTo(to)) return true
        return try {
            java.nio.file.Files.move(from.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val SUFFIX = ".cstudio.json"
        private val SAFE_ID = Regex("^[A-Za-z0-9_-]{1,64}$")
    }
}
