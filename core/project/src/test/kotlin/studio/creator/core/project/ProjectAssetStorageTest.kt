package studio.creator.core.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import studio.creator.core.model.Canvas
import studio.creator.core.model.MediaAsset
import studio.creator.core.model.MediaKind
import studio.creator.core.model.ProjectFactory
import studio.creator.core.model.ProjectKind
import studio.creator.core.model.Rational
import java.io.File

class ProjectAssetStorageTest {

    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var root: File
    private lateinit var repo: ProjectRepository

    @Before
    fun setUp() {
        root = temp.newFolder("studio")
        repo = ProjectRepository(root)
    }

    private fun project() = ProjectFactory.create("Assets", ProjectKind.VIDEO, Canvas(1080, 1920, Rational(30, 1)), nowEpochMs = 1_700_000_000_000L)

    private fun writeAsset(projectId: String, relativePath: String, content: String): File {
        val file = repo.assetFile(projectId, relativePath)!!
        file.parentFile!!.mkdirs()
        file.writeText(content)
        return file
    }

    @Test
    fun assetFileStaysInsideProjectAssetDirectory() {
        val id = "prj-assets"
        val inside = repo.assetFile(id, "media/ast-1.mp4")
        assertNotNull(inside)
        assertTrue(inside!!.canonicalPath.startsWith(repo.assetsDir(id).canonicalPath + File.separator))

        assertNull(repo.assetFile(id, "../escape.mp4"))
        assertNull(repo.assetFile(id, "/etc/passwd"))
        assertNull(repo.assetFile(id, "media/../../escape.mp4"))
        assertNull(repo.assetFile(id, "media\\file.mp4"))
        assertNull(repo.assetFile(id, ""))
    }

    @Test
    fun duplicateCopiesAssetFilesAndTrashMovesThemBothWays() {
        val original = project()
        repo.save(original)
        val assetFile = writeAsset(original.id, "media/ast-1.mp4", "media-bytes")

        val copy = repo.duplicate(original.id)!!
        val copiedFile = File(repo.assetsDir(copy.id), "media/ast-1.mp4")
        assertTrue(copiedFile.exists())
        assertEquals("media-bytes", copiedFile.readText())
        // The copied project keeps the same relative asset path.
        assertEquals(assetFile.name, copiedFile.name)

        assertTrue(repo.deleteToTrash(original.id))
        assertFalse(repo.assetsDir(original.id).exists())
        assertTrue(File(root, "trash/assets/${original.id}/media/ast-1.mp4").exists())
        // The copy stays intact.
        assertTrue(copiedFile.exists())

        assertTrue(repo.restoreFromTrash(original.id))
        assertTrue(File(repo.assetsDir(original.id), "media/ast-1.mp4").exists())
        assertFalse(File(root, "trash/assets/${original.id}").exists())
    }

    @Test
    fun purgeTrashDeletesTrashedAssets() {
        val project = project()
        repo.save(project)
        writeAsset(project.id, "media/ast-1.wav", "audio")
        assertTrue(repo.deleteToTrash(project.id))
        assertTrue(File(root, "trash/assets/${project.id}").exists())

        assertEquals(1, repo.purgeTrash())
        assertFalse(File(root, "trash/assets").exists())
        assertTrue(repo.listTrash().isEmpty())
    }

    @Test
    fun projectWithAssetMetadataRoundTrips() {
        val asset = MediaAsset(
            id = "ast-1",
            kind = MediaKind.VIDEO,
            displayName = "Holiday.mp4",
            relativePath = "media/ast-1.mp4",
            mimeType = "video/mp4",
            sizeBytes = 42,
            sha256 = "ab".repeat(32),
            width = 1920,
            height = 1080,
            durationMicros = 6_500_000L,
            rotationDegrees = 90,
            videoCodec = "avc1",
            videoFrameRate = Rational(30, 1),
            hasVideo = true,
            hasAudio = true,
            audioCodec = "mp4a",
            audioSampleRate = 48_000,
            audioChannels = 2,
            bitrateBps = 4_000_000,
            importedAtEpochMs = 1_700_000_000_000L,
        )
        val project = project().copy(assets = listOf(asset))
        repo.commit(project)
        assertEquals(project, repo.load(project.id))
        assertEquals(asset, repo.load(project.id)!!.findAsset("ast-1"))
    }
}
