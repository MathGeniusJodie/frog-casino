package dev.jodie.frogcasino.storage

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** One per process, so every screen sees the same folder and a change to it reaches them all. */
class StorageManager private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("frog_casino_prefs", Context.MODE_PRIVATE)

    val defaultFolder = File(context.filesDir, "toodle")

    private val _folder = MutableStateFlow(prefs.getString(KEY_FOLDER, null)?.let(::File) ?: defaultFolder)
    val folder: StateFlow<File> = _folder.asStateFlow()

    fun select(folder: File) {
        prefs.edit { putString(KEY_FOLDER, folder.path) }
        _folder.value = folder
    }

    companion object {
        private const val KEY_FOLDER = "folder"

        @Volatile
        private var instance: StorageManager? = null

        fun get(context: Context): StorageManager = instance ?: synchronized(this) {
            instance ?: StorageManager(context.applicationContext).also { instance = it }
        }
    }
}
