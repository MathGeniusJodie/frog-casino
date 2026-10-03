package dev.jodie.frogcasino.storage

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

class StorageManager(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("frog_casino_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_STORAGE_TYPE = "storage_type"
        private const val KEY_SAF_URI = "saf_uri"
        private const val KEY_CUSTOM_PATH = "custom_path"

        const val TYPE_INTERNAL = "internal"
        const val TYPE_SAF = "saf"
        const val TYPE_CUSTOM_PATH = "custom_path"
    }

    private val _currentBackend = MutableStateFlow<StorageBackend>(createDefaultBackend())
    val currentBackend: StateFlow<StorageBackend> = _currentBackend.asStateFlow()

    init {
        loadConfiguredBackend()
    }

    fun getStorageType(): String = prefs.getString(KEY_STORAGE_TYPE, TYPE_INTERNAL) ?: TYPE_INTERNAL
    fun getSafUri(): String? = prefs.getString(KEY_SAF_URI, null)
    fun getCustomPath(): String? = prefs.getString(KEY_CUSTOM_PATH, null)

    private fun createDefaultBackend(): StorageBackend {
        val dir = File(context.filesDir, "toodle")
        return FileStorageBackend(dir)
    }

    fun loadConfiguredBackend() {
        val type = getStorageType()
        val backend = when (type) {
            TYPE_SAF -> {
                val uriStr = getSafUri()
                if (uriStr != null) {
                    try {
                        val uri = Uri.parse(uriStr)
                        SafStorageBackend(context, uri)
                    } catch (e: Exception) {
                        createDefaultBackend()
                    }
                } else {
                    createDefaultBackend()
                }
            }
            TYPE_CUSTOM_PATH -> {
                val path = getCustomPath()
                if (path != null && path.isNotBlank()) {
                    FileStorageBackend(File(path))
                } else {
                    createDefaultBackend()
                }
            }
            else -> createDefaultBackend()
        }
        _currentBackend.value = backend
    }

    fun setSafUri(uri: Uri) {
        prefs.edit()
            .putString(KEY_STORAGE_TYPE, TYPE_SAF)
            .putString(KEY_SAF_URI, uri.toString())
            .apply()
        loadConfiguredBackend()
    }

    fun setCustomPath(path: String) {
        prefs.edit()
            .putString(KEY_STORAGE_TYPE, TYPE_CUSTOM_PATH)
            .putString(KEY_CUSTOM_PATH, path)
            .apply()
        loadConfiguredBackend()
    }

    fun resetToInternal() {
        prefs.edit()
            .putString(KEY_STORAGE_TYPE, TYPE_INTERNAL)
            .remove(KEY_SAF_URI)
            .remove(KEY_CUSTOM_PATH)
            .apply()
        loadConfiguredBackend()
    }
}
