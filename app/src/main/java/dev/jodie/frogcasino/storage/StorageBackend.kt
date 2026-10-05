package dev.jodie.frogcasino.storage

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText

/** A file that doesn't exist and a file that couldn't be read must never be confused: only the first may be overwritten. */
sealed interface ReadResult {
    data object Missing : ReadResult
    data class Content(val text: String) : ReadResult
    data class Failed(val cause: Exception) : ReadResult
}

/**
 * Blocking file access rooted at one directory. Paths are '/'-separated and relative to that
 * root. Callers are responsible for staying off the main thread.
 */
interface StorageBackend {
    val displayName: String

    fun read(path: String): ReadResult

    /** Creates the file and any missing parent directories. */
    fun write(path: String, content: String): Result<Unit>

    /** Names directly inside [dir] ("" for the root). A missing directory is an empty list. */
    fun list(dir: String): Result<List<String>>

    /** The directory containing this one, or null where that is out of reach. */
    val parent: StorageBackend?
}

class FileStorageBackend(private val root: File) : StorageBackend {

    override val displayName: String get() = root.absolutePath

    override val parent: StorageBackend? get() = root.absoluteFile.parentFile?.let(::FileStorageBackend)

    private fun resolve(path: String): Path = root.toPath().resolve(path)

    override fun read(path: String): ReadResult = try {
        ReadResult.Content(resolve(path).readText())
    } catch (e: NoSuchFileException) {
        ReadResult.Missing
    } catch (e: IOException) {
        ReadResult.Failed(e)
    } catch (e: SecurityException) {
        ReadResult.Failed(e)
    }

    // Not androidx AtomicFile: its finishWrite() only logs when the final rename fails, so a
    // write that never landed would be reported as a success.
    override fun write(path: String, content: String): Result<Unit> {
        val target = resolve(path)
        val temp = target.resolveSibling(".${target.name}.tmp")
        return try {
            Files.createDirectories(target.parent)
            FileChannel.open(
                temp,
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING,
            ).use { channel ->
                val bytes = ByteBuffer.wrap(content.toByteArray())
                while (bytes.hasRemaining()) channel.write(bytes)
                channel.force(true)
            }
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE)
            Result.success(Unit)
        } catch (e: IOException) {
            runCatching { Files.deleteIfExists(temp) }
            Result.failure(e)
        } catch (e: SecurityException) {
            Result.failure(e)
        }
    }

    override fun list(dir: String): Result<List<String>> = try {
        Result.success(resolve(dir).listDirectoryEntries().map { it.name })
    } catch (e: NoSuchFileException) {
        Result.success(emptyList())
    } catch (e: IOException) {
        Result.failure(e)
    } catch (e: SecurityException) {
        Result.failure(e)
    }
}

/** Stands in for a location that is configured but can't be used, so nothing is read as "empty". */
class UnavailableStorageBackend(override val displayName: String, private val reason: String) : StorageBackend {
    override val parent: StorageBackend? get() = null
    override fun read(path: String): ReadResult = ReadResult.Failed(IOException(reason))
    override fun write(path: String, content: String): Result<Unit> = Result.failure(IOException(reason))
    override fun list(dir: String): Result<List<String>> = Result.failure(IOException(reason))
}
