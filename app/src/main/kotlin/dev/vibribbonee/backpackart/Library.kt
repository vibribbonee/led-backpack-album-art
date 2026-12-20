package dev.vibribbonee.backpackart

import android.content.Context
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Pictures
import dev.vibribbonee.backpackart.image.Scaling
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Pictures the user made or picked and wants to use again. They stay on the phone and need no room on the backpack. */
class Library private constructor(private val context: Context) {
    private val dir = File(context.filesDir, "library").apply { mkdirs() }
    private val _files = MutableStateFlow(list())
    /** Newest first. */
    val files: StateFlow<List<String>> = _files

    private fun list() = dir.list().orEmpty().sortedDescending()

    @Synchronized
    fun add(p: PanelPicture) {
        val data = ProgramStore.file(p)
        if (_files.value.any { runCatching { File(dir, it).readBytes().contentEquals(data) }.getOrDefault(false) }) return
        File(dir, System.currentTimeMillis().toString()).writeBytes(data)
        _files.value = list()
        PictureWidget.update(context)
    }

    fun read(file: String, width: Int, height: Int): PanelPicture? =
        runCatching { File(dir, file).readBytes() }.getOrNull()?.let { Pictures(width, height, false, Scaling.PIXEL).decode(it) }

    @Synchronized
    fun remove(file: String) { File(dir, file).delete(); _files.value = list(); PictureWidget.update(context) }

    companion object {
        @Volatile private var instance: Library? = null
        fun get(context: Context) = instance ?: synchronized(this) { instance ?: Library(context.applicationContext).also { instance = it } }
    }
}
