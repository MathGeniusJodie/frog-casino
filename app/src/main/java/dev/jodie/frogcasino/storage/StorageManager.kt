package dev.jodie.frogcasino.storage

import android.content.Context
import android.os.Environment
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** The single owner of where files live. Everything else reads [folder]. */
class StorageManager(context: Context) {
    private val prefs = context.getSharedPreferences("frog_casino_prefs", Context.MODE_PRIVATE)

    /** Used until another folder is chosen. It is the app's own, so it needs no permission. */
    val defaultFolder = File(context.filesDir, "toodle")

    private val _folder = MutableStateFlow(prefs.getString(KEY_FOLDER, null)?.let(::File) ?: defaultFolder)
    val folder: StateFlow<File> = _folder.asStateFlow()

    /** A folder outside the app's own directories needs all-files access. */
    fun hasAllFilesAccess(): Boolean = Environment.isExternalStorageManager()

    fun select(folder: File) {
        prefs.edit { putString(KEY_FOLDER, folder.path) }
        _folder.value = folder
    }

    private companion object {
        const val KEY_FOLDER = "folder"
    }
}
