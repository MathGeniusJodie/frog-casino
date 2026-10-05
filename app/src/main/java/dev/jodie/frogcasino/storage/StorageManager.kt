package dev.jodie.frogcasino.storage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

sealed interface StorageConfig {
    data object Internal : StorageConfig
    data class Saf(val treeUri: Uri) : StorageConfig
    data class CustomPath(val path: String) : StorageConfig
}

class ActiveStorage(val config: StorageConfig, val backend: StorageBackend)

/** The single owner of where files live. Everything else reads [active]. */
class StorageManager(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("frog_casino_prefs", Context.MODE_PRIVATE)

    private val _active = MutableStateFlow(activate(readConfig()))
    val active: StateFlow<ActiveStorage> = _active.asStateFlow()

    /** Direct paths outside the app's own directories need all-files access (or the legacy storage permission before Android 11). */
    fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    /** Rebuilds the backend, picking up permissions granted or revoked while the app was away. */
    fun refresh() {
        _active.value = activate(_active.value.config)
    }

    /** Fails if a picked folder's permission can't be kept across restarts. */
    fun select(config: StorageConfig): Result<Unit> = runCatching {
        val previous = _active.value.config
        if (config is StorageConfig.Saf) {
            context.contentResolver.takePersistableUriPermission(config.treeUri, SAF_FLAGS)
        }
        if (previous is StorageConfig.Saf && previous != config) {
            // The grant may already be gone; there is nothing to do about that.
            runCatching { context.contentResolver.releasePersistableUriPermission(previous.treeUri, SAF_FLAGS) }
        }
        prefs.edit {
            when (config) {
                StorageConfig.Internal -> {
                    putString(KEY_STORAGE_TYPE, TYPE_INTERNAL)
                    remove(KEY_SAF_URI)
                    remove(KEY_CUSTOM_PATH)
                }
                is StorageConfig.Saf -> {
                    putString(KEY_STORAGE_TYPE, TYPE_SAF)
                    putString(KEY_SAF_URI, config.treeUri.toString())
                    remove(KEY_CUSTOM_PATH)
                }
                is StorageConfig.CustomPath -> {
                    putString(KEY_STORAGE_TYPE, TYPE_CUSTOM_PATH)
                    putString(KEY_CUSTOM_PATH, config.path)
                    remove(KEY_SAF_URI)
                }
            }
        }
        _active.value = activate(config)
    }

    private fun readConfig(): StorageConfig {
        val safUri = prefs.getString(KEY_SAF_URI, null)
        val customPath = prefs.getString(KEY_CUSTOM_PATH, null)
        return when (prefs.getString(KEY_STORAGE_TYPE, TYPE_INTERNAL)) {
            TYPE_SAF if safUri != null -> StorageConfig.Saf(safUri.toUri())
            TYPE_CUSTOM_PATH if !customPath.isNullOrBlank() -> StorageConfig.CustomPath(customPath)
            else -> StorageConfig.Internal
        }
    }

    private fun activate(config: StorageConfig): ActiveStorage {
        val backend = when (config) {
            StorageConfig.Internal -> FileStorageBackend(File(context.filesDir, "toodle"))
            is StorageConfig.Saf -> SafStorageBackend(context, config.treeUri)
            is StorageConfig.CustomPath ->
                if (hasAllFilesAccess()) {
                    FileStorageBackend(File(config.path))
                } else {
                    UnavailableStorageBackend(config.path, "All-files access hasn't been granted to Frog Casino")
                }
        }
        return ActiveStorage(config, backend)
    }

    private companion object {
        const val KEY_STORAGE_TYPE = "storage_type"
        const val KEY_SAF_URI = "saf_uri"
        const val KEY_CUSTOM_PATH = "custom_path"

        const val TYPE_INTERNAL = "internal"
        const val TYPE_SAF = "saf"
        const val TYPE_CUSTOM_PATH = "custom_path"

        const val SAF_FLAGS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
