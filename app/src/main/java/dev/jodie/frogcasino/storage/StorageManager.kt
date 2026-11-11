package dev.jodie.frogcasino.storage

import android.content.Context
import android.os.Environment
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** There is one, owned by FrogCasinoApp, so every screen sees the same folder. */
class StorageManager(context: Context) {
    private val prefs = context.getSharedPreferences("frog_casino_prefs", Context.MODE_PRIVATE)

    /** The synced vault folder, so the files reach other devices. Needs all-files access. */
    val defaultFolder = File(
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
        "RemoteVault/✅ Toodle"
    )

    private val _folder = MutableStateFlow(prefs.getString(KEY_FOLDER, null)?.let(::File) ?: defaultFolder)
    val folder: StateFlow<File> = _folder.asStateFlow()

    /** The current folder, fixed for as long as the caller keeps it. */
    fun backend(): StorageBackend = FileStorageBackend(folder.value)

    fun select(folder: File) {
        prefs.edit { putString(KEY_FOLDER, folder.path) }
        _folder.value = folder
    }

    private companion object {
        const val KEY_FOLDER = "folder"
    }
}
