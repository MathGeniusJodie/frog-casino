package dev.jodie.frogcasino.storage

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.IOException

interface StorageBackend {
    fun readText(relativePath: String): String?
    fun writeText(relativePath: String, content: String): Boolean
    fun appendText(relativePath: String, content: String): Boolean
    fun exists(relativePath: String): Boolean
    fun listFiles(relativeDir: String): List<String>
    fun getDisplayName(): String
}

class FileStorageBackend(private val rootDir: File) : StorageBackend {
    init {
        rootDir.mkdirs()
    }

    private fun resolveFile(relativePath: String): File {
        return if (relativePath.startsWith("../")) {
            File(rootDir.parentFile ?: rootDir, relativePath.removePrefix("../"))
        } else {
            File(rootDir, relativePath)
        }
    }

    override fun readText(relativePath: String): String? {
        val file = resolveFile(relativePath)
        return if (file.exists() && file.isFile) {
            try {
                file.readText()
            } catch (e: Exception) {
                null
            }
        } else {
            null
        }
    }

    override fun writeText(relativePath: String, content: String): Boolean {
        val file = resolveFile(relativePath)
        return try {
            file.parentFile?.mkdirs()
            file.writeText(content)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    override fun appendText(relativePath: String, content: String): Boolean {
        val file = resolveFile(relativePath)
        return try {
            file.parentFile?.mkdirs()
            file.appendText(content)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    override fun exists(relativePath: String): Boolean {
        return resolveFile(relativePath).exists()
    }

    override fun listFiles(relativeDir: String): List<String> {
        val dir = resolveFile(relativeDir)
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.list()?.toList() ?: emptyList()
    }

    override fun getDisplayName(): String = rootDir.absolutePath
}

class SafStorageBackend(
    private val context: Context,
    private val treeUri: Uri
) : StorageBackend {

    private val rootDoc: DocumentFile?
        get() = DocumentFile.fromTreeUri(context, treeUri)

    private fun findOrCreateFile(relativePath: String, createIfMissing: Boolean): DocumentFile? {
        val root = rootDoc ?: return null
        val parts = relativePath.split("/").filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty()) return null

        var currentDir = root
        for (i in 0 until parts.size - 1) {
            val part = parts[i]
            var subDir = currentDir.findFile(part)
            if (subDir == null) {
                if (!createIfMissing) return null
                subDir = currentDir.createDirectory(part) ?: return null
            }
            currentDir = subDir
        }

        val fileName = parts.last()
        var targetFile = currentDir.findFile(fileName)
        if (targetFile == null && createIfMissing) {
            val mimeType = if (fileName.endsWith(".md")) "text/markdown" else "text/plain"
            targetFile = currentDir.createFile(mimeType, fileName)
        }
        return targetFile
    }

    override fun readText(relativePath: String): String? {
        val file = findOrCreateFile(relativePath, createIfMissing = false) ?: return null
        return try {
            context.contentResolver.openInputStream(file.uri)?.use { stream ->
                stream.bufferedReader().readText()
            }
        } catch (e: Exception) {
            null
        }
    }

    override fun writeText(relativePath: String, content: String): Boolean {
        val file = findOrCreateFile(relativePath, createIfMissing = true) ?: return false
        return try {
            context.contentResolver.openOutputStream(file.uri, "wt")?.use { stream ->
                stream.bufferedWriter().use { writer ->
                    writer.write(content)
                }
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    override fun appendText(relativePath: String, content: String): Boolean {
        val existing = readText(relativePath) ?: ""
        return writeText(relativePath, existing + content)
    }

    override fun exists(relativePath: String): Boolean {
        return findOrCreateFile(relativePath, createIfMissing = false)?.exists() == true
    }

    override fun listFiles(relativeDir: String): List<String> {
        val root = rootDoc ?: return emptyList()
        val parts = relativeDir.split("/").filter { it.isNotEmpty() && it != "." }
        var currentDir = root
        for (part in parts) {
            currentDir = currentDir.findFile(part) ?: return emptyList()
        }
        return currentDir.listFiles().mapNotNull { it.name }
    }

    override fun getDisplayName(): String {
        return rootDoc?.name ?: treeUri.toString()
    }
}
