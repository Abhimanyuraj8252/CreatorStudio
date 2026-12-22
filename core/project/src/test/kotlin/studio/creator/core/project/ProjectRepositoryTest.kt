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
import studio.creator.core.model.EditorCommand
import studio.creator.core.model.OpResult
import studio.creator.core.model.Project
import studio.creator.core.model.ProjectFactory
import studio.creator.core.model.ProjectKind
import studio.creator.core.model.Rational
import studio.creator.core.model.RateParseResult
import studio.creator.core.model.SpeedSpec
import studio.creator.core.model.UndoStack
import studio.creator.core.model.parseRate
import java.io.File

class ProjectRepositoryTest {

    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var root: File
    private lateinit var repo: ProjectRepository

    @Before
    fun setUp() {
        root = temp.newFolder("studio")
        repo = ProjectRepository(root)
    }

    private fun sampleProject(name: String = "Sample"): Project =
        ProjectFactory.create(name, ProjectKind.VIDEO, Canvas(1080, 1920, Rational(30, 1)), nowEpochMs = 1_700_000_000_000L)

    private fun storedFile(id: String): File = File(root, "projects/$id.cstudio.json")

    @Test
    fun saveLoadRoundTripPreservesAllFields() {
        val base = sampleProject()
        val trackId = base.tracks.first().id
        val stack = UndoStack(base)
        assertTrue(stack.execute(EditorCommand.AddClip(trackId, ProjectFactory.starterClip(0L, 5_000_000L))) is OpResult.Ok)
        val clipId = stack.present.tracks.first().clips.first().id
        val rate = (parseRate("2.652") as RateParseResult.Positive).rate
        assertTrue(stack.execute(EditorCommand.SetSpeed(clipId, SpeedSpec.Constant(rate))) is OpResult.Ok)
        assertTrue(stack.execute(EditorCommand.AddTextClip(0L, "Hello \u0939\u093F\u0928\u094D\u0926\u0940")) is OpResult.Ok)
        val project = stack.present.copy(modifiedAtEpochMs = 1_700_000_123_456L)

        repo.save(project)
        val loaded = repo.load(project.id)
        assertNotNull(loaded)
        assertEquals(project, loaded)
        assertEquals(SpeedSpec.Constant(rate), loaded!!.findClip(clipId)!!.second.speed)
        assertEquals(ProjectKind.VIDEO, loaded.kind)
    }

    @Test
    fun corruptPrimaryFallsBackToBackup() {
        val project = sampleProject()
        repo.save(project)
        val edited = project.copy(name = "Edited")
        repo.save(edited) // creates .bak with the first version
        storedFile(project.id).writeText("{ not json")
        val recovered = repo.load(project.id)
        assertNotNull(recovered)
        assertEquals("Sample", recovered!!.name)
    }

    @Test
    fun autosaveRecoveryAfterSimulatedCrash() {
        val project = sampleProject()
        repo.commit(project)
        val crashed = project.copy(name = "Unsaved edit")
        repo.autosave(crashed)
        assertNotNull(repo.autosaveModifiedAt(project.id))
        assertEquals("Unsaved edit", repo.loadAutosave(project.id)!!.name)
        assertEquals("Sample", repo.load(project.id)!!.name)
        repo.commit(crashed)
        assertNull(repo.loadAutosave(project.id))
        assertEquals("Unsaved edit", repo.load(project.id)!!.name)
    }

    @Test
    fun listDuplicateTrashAndRestore() {
        val a = sampleProject("Alpha")
        val b = sampleProject("Beta")
        repo.save(a)
        repo.save(b)
        assertEquals(setOf("Alpha", "Beta"), repo.list().map { it.name }.toSet())

        val copy = repo.duplicate(a.id)!!
        assertTrue(copy.id != a.id)
        assertEquals("Alpha copy", copy.name)
        assertEquals(3, repo.list().size)

        assertTrue(repo.deleteToTrash(b.id))
        assertNull(repo.load(b.id))
        assertEquals(listOf("Beta"), repo.listTrash().map { it.name })
        assertTrue(repo.restoreFromTrash(b.id))
        assertNotNull(repo.load(b.id))
        assertTrue(repo.listTrash().isEmpty())
        assertFalse(repo.deleteToTrash("missing"))
    }

    @Test
    fun backupEnvelopeVerifiesChecksum() {
        val project = sampleProject("Backup me")
        val dest = File(root, "exports/backup.cstudio")
        repo.exportBackup(project, dest)
        assertEquals(project, repo.readBackup(dest))

        dest.writeText(dest.readText().replace("Backup me", "Hacked me"))
        assertNull(repo.readBackup(dest))
        dest.writeText("garbage")
        assertNull(repo.readBackup(dest))
    }

    @Test
    fun unknownFieldsAreIgnoredAndIdsAreValidated() {
        val project = sampleProject()
        repo.save(project)
        val file = storedFile(project.id)
        file.writeText(file.readText().dropLast(1) + ",\"futureField\":{\"x\":1}}")
        assertEquals(project.id, repo.load(project.id)?.id)

        var failed = false
        try {
            repo.load("../escape")
        } catch (e: IllegalArgumentException) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun serializedProjectIsStableJsonSchemaV1() {
        val project = sampleProject("Schema")
        val text = ProjectJson.encode(project)
        assertTrue(text.contains("\"schemaVersion\":1"))
        assertTrue(text.contains("\"kind\":\"VIDEO\""))
        assertEquals(project, ProjectJson.decode(text))
        // Text track names must survive unknown Unicode content.
        val withUnicode = project.copy(name = "\uD83C\uDFAC \u0939\u093F\u0928\u094D\u0926\u0940")
        assertEquals(withUnicode, ProjectJson.decode(ProjectJson.encode(withUnicode)))
    }
}
