package dev.jodie.frogcasino

import dev.jodie.frogcasino.repository.TwirlRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class TwirlRepositoryTest {

    @Test
    fun testLoadAndSaveTotal() {
        val storage = MockStorageBackend()
        storage.writeText("frogpoints.md", "42\n")

        val repo = TwirlRepository(storage)
        assertEquals(42L, repo.frogpoints.value)

        repo.executeSpin(segmentIndex = 0) // Segment 0 = 1 point
        assertEquals(43L, repo.frogpoints.value)
        assertEquals("43\n", storage.readText("frogpoints.md"))

        repo.executeSpin(segmentIndex = 5) // Segment 5 = 100 points
        assertEquals(143L, repo.frogpoints.value)
        assertEquals("143\n", storage.readText("frogpoints.md"))
    }
}
