package dev.jodie.frogcasino

import dev.jodie.frogcasino.repository.DoneArchive
import dev.jodie.frogcasino.repository.Ledger
import dev.jodie.frogcasino.repository.LedgerStore
import dev.jodie.frogcasino.repository.RewardLedger
import dev.jodie.frogcasino.repository.ToodleRepository
import dev.jodie.frogcasino.repository.TwirlRepository
import dev.jodie.frogcasino.storage.ReadResult
import dev.jodie.frogcasino.storage.StorageBackend
import kotlinx.coroutines.Dispatchers
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** In-memory storage whose reads and writes can be made to fail per path. */
class FakeStorageBackend(override val parent: FakeStorageBackend? = null) : StorageBackend {
    val files = mutableMapOf<String, String>()
    val failingReads = mutableSetOf<String>()
    val failingWrites = mutableSetOf<String>()
    var failListing = false

    override val displayName = "fake"

    override fun read(path: String): ReadResult = when {
        path in failingReads -> ReadResult.Failed(IOException("read of $path failed"))
        else -> files[path]?.let(ReadResult::Content) ?: ReadResult.Missing
    }

    override fun write(path: String, content: String): Result<Unit> {
        if (path in failingWrites) return Result.failure(IOException("write of $path failed"))
        files[path] = content
        return Result.success(Unit)
    }

    override fun list(dir: String): Result<List<String>> {
        if (failListing) return Result.failure(IOException("listing failed"))
        val prefix = if (dir.isEmpty()) "" else "$dir/"
        return Result.success(files.keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix).substringBefore('/') }.distinct())
    }
}

class FakeLedgerStore(var saved: Ledger = Ledger()) : LedgerStore {
    override fun load(): Ledger = saved
    override fun save(ledger: Ledger) {
        saved = ledger
    }
}

class MutableClock(var date: LocalDate) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = this
    override fun instant(): Instant = date.atTime(12, 0).toInstant(ZoneOffset.UTC)
}

/** The repositories wired to one fake backend, running everything on the calling thread. */
class TestApp(
    val storage: FakeStorageBackend = FakeStorageBackend(),
    val clock: MutableClock = MutableClock(LocalDate.of(2026, 9, 9)), // a Wednesday
) {
    val ledgerStore = FakeLedgerStore()
    val ledger = RewardLedger(ledgerStore)
    val doneArchive = DoneArchive({ storage }, Dispatchers.Unconfined)
    val toodle = ToodleRepository({ storage }, doneArchive, ledger, clock, Dispatchers.Unconfined)
    val twirl = TwirlRepository({ storage }, ledger, Dispatchers.Unconfined)
}
