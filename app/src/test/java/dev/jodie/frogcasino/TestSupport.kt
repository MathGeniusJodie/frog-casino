package dev.jodie.frogcasino

import dev.jodie.frogcasino.repository.DoneArchive
import dev.jodie.frogcasino.repository.SpinCredits
import dev.jodie.frogcasino.repository.ToodleRepository
import dev.jodie.frogcasino.repository.TwirlRepository
import dev.jodie.frogcasino.storage.StorageBackend
import kotlinx.coroutines.Dispatchers
import java.io.IOException
import java.time.LocalDate

/** In-memory storage whose reads and writes can be made to fail per path. */
class FakeStorageBackend : StorageBackend {
    val files = mutableMapOf<String, String>()
    val failingReads = mutableSetOf<String>()
    val failingWrites = mutableSetOf<String>()

    override fun read(path: String): String? {
        if (path in failingReads) throw IOException("read of $path failed")
        return files[path]
    }

    override fun write(path: String, content: String) {
        if (path in failingWrites) throw IOException("write of $path failed")
        files[path] = content
    }
}

/** The repositories wired to one fake backend, running everything on the calling thread. */
class TestApp(val storage: FakeStorageBackend = FakeStorageBackend()) {
    var today: LocalDate = LocalDate.of(2026, 9, 9) // a Wednesday

    /** The count [spins] last asked to have kept. */
    var savedSpins = 0
    val spins = SpinCredits(initial = 0) { savedSpins = it }
    val doneArchive = DoneArchive({ storage }, Dispatchers.Unconfined)
    val toodle = ToodleRepository({ storage }, doneArchive, spins, { today }, Dispatchers.Unconfined)
    val twirl = TwirlRepository({ storage }, spins, Dispatchers.Unconfined)
}
