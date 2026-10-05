package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.storage.ReadResult
import dev.jodie.frogcasino.storage.StorageBackend
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.LocalDate

object LocalDateSerializer : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

/**
 * What this device knows about checked todos that the markdown files can't express: the day each
 * one was completed, whether it has already paid out a spin, and how many spins are unspent.
 */
@Serializable
data class Ledger(
    val spinCredits: Int = 0,
    val entries: Map<String, Entry> = emptyMap(),
) {
    @Serializable
    data class Entry(
        @Serializable(with = LocalDateSerializer::class) val completedOn: LocalDate? = null,
        val rewarded: Boolean = false,
    )

    fun completionDate(priority: Priority, text: String): LocalDate? = entries[key(priority, text)]?.completedOn

    companion object {
        fun key(priority: Priority, text: String): String = "${priority.tag}:$text"
    }
}

interface LedgerStore {
    fun load(): Ledger

    @Throws(IOException::class)
    fun save(ledger: Ledger)
}

/** Keeps the ledger as JSON in app-private storage. */
class StorageLedgerStore(private val storage: StorageBackend) : LedgerStore {
    // A ledger that can't be read is started afresh: it only holds per-device bookkeeping, and
    // refusing to start over would lock the user out of earning spins for good.
    override fun load(): Ledger = when (val result = storage.read(FILE_NAME)) {
        is ReadResult.Content -> try {
            Json.decodeFromString<Ledger>(result.text)
        } catch (e: SerializationException) {
            Ledger()
        } catch (e: IllegalArgumentException) {
            Ledger()
        }
        ReadResult.Missing, is ReadResult.Failed -> Ledger()
    }

    override fun save(ledger: Ledger) {
        storage.write(FILE_NAME, Json.encodeToString(ledger)).getOrElse { throw IOException("Couldn't save the reward ledger", it) }
    }

    private companion object {
        const val FILE_NAME = "ledger.json"
    }
}

/** Blocking; call from an IO context. In-memory state is updated even when persisting throws. */
class RewardLedger(private val store: LedgerStore) {
    private val _state = MutableStateFlow(Ledger())
    val state: StateFlow<Ledger> = _state.asStateFlow()
    private var loaded = false

    @Synchronized
    fun load() {
        if (loaded) return
        _state.value = store.load()
        loaded = true
    }

    @Synchronized
    private fun update(transform: (Ledger) -> Ledger) {
        load()
        val updated = transform(_state.value)
        if (updated == _state.value) return
        _state.value = updated
        store.save(updated)
    }

    /** Records that the todo was completed on [today]. True if that earned a spin. */
    @Synchronized
    fun recordChecked(priority: Priority, text: String, today: LocalDate): Boolean {
        var earned = false
        update { ledger ->
            val key = Ledger.key(priority, text)
            val entry = ledger.entries[key] ?: Ledger.Entry()
            // Each todo pays out once, so unchecking and rechecking it earns nothing more.
            earned = priority.earnsSpin && !entry.rewarded
            ledger.copy(
                spinCredits = ledger.spinCredits + if (earned) 1 else 0,
                entries = ledger.entries + (key to Ledger.Entry(today, entry.rewarded || earned)),
            )
        }
        return earned
    }

    fun recordUnchecked(priority: Priority, text: String) = update { ledger ->
        val key = Ledger.key(priority, text)
        val entry = ledger.entries[key] ?: return@update ledger
        ledger.copy(entries = ledger.entries + (key to entry.copy(completedOn = null)))
    }

    fun forget(priority: Priority, texts: Collection<String>) = update { ledger ->
        ledger.copy(entries = ledger.entries - texts.map { Ledger.key(priority, it) }.toSet())
    }

    /** Drops entries for todos that no longer exist anywhere. */
    fun retainOnly(keys: Set<String>) = update { ledger ->
        ledger.copy(entries = ledger.entries.filterKeys { it in keys })
    }

    /** False if there was no spin to spend. */
    @Synchronized
    fun consumeSpinCredit(): Boolean {
        var consumed = false
        update { ledger ->
            consumed = ledger.spinCredits > 0
            if (consumed) ledger.copy(spinCredits = ledger.spinCredits - 1) else ledger
        }
        return consumed
    }
}
