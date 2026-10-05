package dev.jodie.frogcasino.storage

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.FileNotFoundException
import java.io.IOException

/**
 * Storage Access Framework backend for a folder the user picked.
 *
 * Talks to DocumentsContract directly rather than through DocumentFile: DocumentFile.findFile()
 * issues one provider query per child to learn its name, which is far too slow in a vault with
 * thousands of files. Here a directory is listed with a single query and the result is cached.
 */
class SafStorageBackend(
    private val context: Context,
    private val treeUri: Uri,
) : StorageBackend {

    private class Child(val uri: Uri, val isDirectory: Boolean)
    private class Listing(val children: Map<String, Child>, val listedAt: Long)

    private val resolver get() = context.contentResolver
    private val rootUri: Uri =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
    private val listings = HashMap<Uri, Listing>()

    override val displayName: String get() = treeUri.lastPathSegment ?: treeUri.toString()

    /** A tree grant covers the picked folder and below, never its parent. */
    override val parent: StorageBackend? get() = null

    private fun listChildren(dir: Uri): Listing {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, DocumentsContract.getDocumentId(dir))
        val projection = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        val cursor = resolver.query(childrenUri, projection, null, null, null)
            ?: throw IOException("The storage provider returned nothing for $dir")
        val children = cursor.use {
            buildMap {
                while (it.moveToNext()) {
                    val name = it.getString(1) ?: continue
                    val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, it.getString(0))
                    put(name, Child(uri, it.getString(2) == Document.MIME_TYPE_DIR))
                }
            }
        }
        return Listing(children, SystemClock.elapsedRealtime()).also { listings[dir] = it }
    }

    /**
     * Looks [name] up in the cached listing of [dir]. On a miss the directory is listed again,
     * since another app may have created the file, unless it was listed a moment ago.
     */
    private fun child(dir: Uri, name: String): Child? {
        val cached = listings[dir] ?: return listChildren(dir).children[name]
        cached.children[name]?.let { return it }
        val isFresh = SystemClock.elapsedRealtime() - cached.listedAt < FRESH_MILLIS
        return if (isFresh) null else listChildren(dir).children[name]
    }

    private fun segments(path: String): List<String> = path.split('/').filter { it.isNotEmpty() }

    private fun find(path: String): Child? {
        var current = Child(rootUri, isDirectory = true)
        for (segment in segments(path)) {
            if (!current.isDirectory) return null
            current = child(current.uri, segment) ?: return null
        }
        return current
    }

    private fun create(dir: Uri, mimeType: String, name: String): Child {
        val uri = DocumentsContract.createDocument(resolver, dir, mimeType, name)
            ?: throw IOException("The storage provider refused to create $name")
        listings.remove(dir)
        // Providers may silently pick a different name, e.g. "name (1).md".
        val created = child(dir, name)
        if (created == null || created.uri != uri) {
            DocumentsContract.deleteDocument(resolver, uri)
            listings.remove(dir)
            throw IOException("The storage provider wouldn't create a file named $name")
        }
        return created
    }

    private fun readDocument(uri: Uri): String {
        val stream = resolver.openInputStream(uri) ?: throw IOException("The storage provider returned no data for $uri")
        return stream.use { it.readBytes().decodeToString() }
    }

    // Provider failures cross a process boundary and arrive as arbitrary RuntimeExceptions
    // (SecurityException, IllegalArgumentException, ...), hence the broad catches below.

    @Synchronized
    override fun read(path: String): ReadResult = try {
        val document = find(path)
        if (document == null) {
            ReadResult.Missing
        } else {
            try {
                ReadResult.Content(readDocument(document.uri))
            } catch (e: FileNotFoundException) {
                // The cached entry is stale: look again from scratch before calling it missing.
                listings.clear()
                find(path)?.let { ReadResult.Content(readDocument(it.uri)) } ?: ReadResult.Missing
            }
        }
    } catch (e: Exception) {
        ReadResult.Failed(e)
    }

    /**
     * Not atomic: SAF offers no way to rename over an existing document, so the file is
     * truncated and rewritten in place.
     */
    @Synchronized
    override fun write(path: String, content: String): Result<Unit> = try {
        val names = segments(path)
        var dir = rootUri
        for (name in names.dropLast(1)) {
            val existing = child(dir, name)
            if (existing != null && !existing.isDirectory) throw IOException("$name is not a folder")
            dir = (existing ?: create(dir, Document.MIME_TYPE_DIR, name)).uri
        }
        val fileName = names.last()
        val file = child(dir, fileName) ?: create(dir, MARKDOWN_MIME_TYPE, fileName)
        val stream = resolver.openOutputStream(file.uri, "wt")
            ?: throw IOException("The storage provider wouldn't open $fileName for writing")
        stream.use { it.write(content.toByteArray()) }
        Result.success(Unit)
    } catch (e: Exception) {
        listings.clear()
        Result.failure(e)
    }

    @Synchronized
    override fun list(dir: String): Result<List<String>> = try {
        val directory = find(dir)
        when {
            directory == null -> Result.success(emptyList())
            !directory.isDirectory -> Result.failure(IOException("$dir is not a folder"))
            else -> Result.success(listChildren(directory.uri).children.keys.toList())
        }
    } catch (e: Exception) {
        Result.failure(e)
    }

    private companion object {
        const val MARKDOWN_MIME_TYPE = "text/markdown"
        const val FRESH_MILLIS = 2_000L
    }
}
