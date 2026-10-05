package dev.jodie.frogcasino

import dev.jodie.frogcasino.storage.FileStorageBackend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class FileStorageBackendTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val root get() = File(temp.root, "vault/✅ Toodle")
    private val backend get() = FileStorageBackend(root)

    @Test
    fun aMissingFileIsMissingNotAFailure() {
        assertNull(backend.read("toodle_urgent.md"))
        assertNull(backend.read("toodle_done/2026-09-09_urgent.md"))
    }

    @Test
    fun constructingABackendCreatesNothing() {
        backend.read("anything.md")

        assertEquals(emptyList<String>(), temp.root.list()!!.toList())
    }

    @Test
    fun writesCreateFoldersReplaceContentAndLeaveNoTempFiles() {
        backend.write("toodle_done/2026-09-09_urgent.md", "- [x] a\n")
        backend.write("toodle_done/2026-09-09_urgent.md", "- [x] b ✅\n")

        assertEquals("- [x] b ✅\n", backend.read("toodle_done/2026-09-09_urgent.md"))
        assertEquals(listOf("2026-09-09_urgent.md"), File(root, "toodle_done").list()!!.toList())
    }

    @Test
    fun somethingThatIsNotAReadableFileIsAFailure() {
        backend.write("folder/file.md", "x")

        assertThrows(IOException::class.java) { backend.read("folder") }
        assertThrows(IOException::class.java) { backend.write("folder", "x") }
    }

    @Test
    fun aFileThatIsNotValidUtf8IsAFailureRatherThanReadLossily() {
        root.mkdirs()
        File(root, "latin1.md").writeBytes("- [ ] caf\u00e9\n".toByteArray(Charsets.ISO_8859_1))

        assertThrows(IOException::class.java) { backend.read("latin1.md") }
    }
}
