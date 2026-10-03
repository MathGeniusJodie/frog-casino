package dev.jodie.frogcasino

import dev.jodie.frogcasino.storage.StorageBackend

class MockStorageBackend : StorageBackend {
    val files = mutableMapOf<String, String>()

    override fun readText(relativePath: String): String? = files[relativePath]

    override fun writeText(relativePath: String, content: String): Boolean {
        files[relativePath] = content
        return true
    }

    override fun appendText(relativePath: String, content: String): Boolean {
        val existing = files[relativePath] ?: ""
        files[relativePath] = existing + content
        return true
    }

    override fun exists(relativePath: String): Boolean = files.containsKey(relativePath)

    override fun listFiles(relativeDir: String): List<String> {
        val prefix = if (relativeDir.isEmpty()) "" else "$relativeDir/"
        return files.keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }
    }

    override fun getDisplayName(): String = "MockStorage"
}
