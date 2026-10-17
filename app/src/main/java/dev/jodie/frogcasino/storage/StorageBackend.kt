package dev.jodie.frogcasino.storage

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.writeText

fun Throwable.describe(): String = message ?: javaClass.simpleName

interface StorageBackend {
    /**
     * Null if there is no such file. A file that doesn't exist and a file that couldn't be read
     * must never be confused: only the first may be overwritten. A file that isn't valid UTF-8
     * counts as unreadable, since decoding it leniently and writing it back would corrupt it.
     */
    @Throws(IOException::class)
    fun read(path: String): String?

    @Throws(IOException::class)
    fun write(path: String, content: String)
}

class FileStorageBackend(private val root: File) : StorageBackend {

    private fun resolve(path: String): Path = root.toPath().resolve(path)

    private inline fun <T> accessing(verb: String, path: String, block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw IOException("Can't $verb $path: ${e.describe()}", e)
    } catch (e: SecurityException) {
        throw IOException("Can't $verb $path: ${e.describe()}", e)
    }

    override fun read(path: String): String? = accessing("read", path) {
        try {
            resolve(path).readBytes().decodeToString(throwOnInvalidSequence = true)
        } catch (e: NoSuchFileException) {
            null
        }
    }

    // Not androidx AtomicFile: its finishWrite() only logs when the final rename fails, so a
    // write that never landed would be reported as a success.
    override fun write(path: String, content: String): Unit = accessing("save", path) {
        val target = resolve(path)
        val temp = target.resolveSibling(".${target.name}.tmp")
        try {
            Files.createDirectories(target.parent)
            // SYNC, so the content is on disk before the rename makes it the file.
            temp.writeText(
                content,
                options = arrayOf(
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.SYNC,
                ),
            )
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: IOException) {
            runCatching { Files.deleteIfExists(temp) }
            throw e
        }
    }
}
