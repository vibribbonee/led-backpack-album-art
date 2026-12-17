package dev.vibribbonee.backpackart

import android.content.Context
import android.graphics.Bitmap
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Pictures
import dev.vibribbonee.backpackart.image.Scaling
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Copies of what is saved on the backpack. It cannot send pictures back, so only what this app saved has one, or what
 * the user added by hand. They are found by the key the backpack keeps with each program.
 */
class ProgramStore private constructor(context: Context) {
    private val root = File(context.filesDir, "programs")
    private val _changes = MutableStateFlow(0)
    /** Goes up whenever a copy is added or removed. */
    val changes: StateFlow<Int> = _changes

    private fun dir(backpack: String) =
        File(root, MessageDigest.getInstance("MD5").digest(backpack.toByteArray()).joinToString("") { "%02x".format(it) }).apply { mkdirs() }

    fun keep(backpack: String, key: String, p: PanelPicture) {
        val f = File(dir(backpack), key)
        f.writeBytes(file(p))
        _changes.update { it + 1 }
    }

    fun has(backpack: String, key: String) = File(dir(backpack), key).exists()

    fun read(backpack: String, key: String, width: Int, height: Int): PanelPicture? =
        runCatching { File(dir(backpack), key).readBytes() }.getOrNull()?.let { Pictures(width, height, false, Scaling.PIXEL).decode(it) }

    /** Forgets the copies of programs that are gone. */
    fun tidy(backpack: String, keys: Set<String>) {
        dir(backpack).listFiles().orEmpty().filter { it.name !in keys }.forEach { it.delete() }
    }

    companion object {
        /** A GIF when it moves, otherwise a PNG, which keeps every colour. */
        fun file(p: PanelPicture): ByteArray = if (p.animated) p.gif() else ByteArrayOutputStream().also { out ->
            val px = p.frames[0].rgb
            Bitmap.createBitmap(IntArray(px.size) { px[it] or (255 shl 24) }, p.width, p.height, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out)
        }.toByteArray()

        @Volatile private var instance: ProgramStore? = null
        fun get(context: Context) = instance ?: synchronized(this) { instance ?: ProgramStore(context.applicationContext).also { instance = it } }
    }
}
