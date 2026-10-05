package dev.jodie.frogcasino

import dev.jodie.frogcasino.storage.FileStorageBackend
import dev.jodie.frogcasino.storage.ReadResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FileStorageBackendTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val root get() = File(temp.root, "vault/✅ Toodle")
    private val backend get() = FileStorageBackend(root)

    @Test
    fun aMissingFileIsMissingNotAFailure() {
        assertEquals(ReadResult.Missing, backend.read("toodle_urgent.md"))
        assertEquals(ReadResult.Missing, backend.read("toodle_done/2026-09-09_urgent.md"))
    }

    @Test
    fun constructingABackendCreatesNothing() {
        backend.read("anything.md")
        backend.list("")

        assertEquals(emptyList<String>(), temp.root.list()!!.toList())
    }

    @Test
    fun writesCreateFoldersReplaceContentAndLeaveNoTempFiles() {
        backend.write("toodle_done/2026-09-09_urgent.md", "- [x] a\n").getOrThrow()
        backend.write("toodle_done/2026-09-09_urgent.md", "- [x] b ✅\n").getOrThrow()

        assertEquals(ReadResult.Content("- [x] b ✅\n"), backend.read("toodle_done/2026-09-09_urgent.md"))
        assertEquals(listOf("2026-09-09_urgent.md"), backend.list("toodle_done").getOrThrow())
        assertEquals(listOf("toodle_done"), backend.list("").getOrThrow())
    }

    @Test
    fun listingAMissingFolderIsEmpty() {
        assertEquals(emptyList<String>(), backend.list("toodle_done").getOrThrow())
    }

    @Test
    fun somethingThatIsNotAReadableFileIsAFailure() {
        backend.write("folder/file.md", "x").getOrThrow()

        assertTrue(backend.read("folder") is ReadResult.Failed)
        assertTrue(backend.write("folder", "x").isFailure)
        assertTrue(backend.list("folder/file.md").isFailure)
    }

    @Test
    fun theParentBackendReachesOneFolderUp() {
        File(root.parentFile, "frogpoints.md").apply { parentFile!!.mkdirs() }.writeText("7\n")

        assertEquals(ReadResult.Content("7\n"), backend.parent!!.read("frogpoints.md"))
        assertEquals(ReadResult.Missing, backend.read("frogpoints.md"))
    }
}
