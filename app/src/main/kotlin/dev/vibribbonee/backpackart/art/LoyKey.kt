package dev.vibribbonee.backpackart.art

import android.content.Context
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * The fixed key LOY's apps sign their password requests with. It is not in this app: it is read, when first needed,
 * from LOY SPACE or LOY PLAY on this phone (an app's own install file can be read by any app), or from a LOY install
 * file the user picks. Only the one whose fingerprint matches [FINGERPRINT] is used, then kept on this phone.
 */
object LoyKey {
    /** LOY SPACE and LOY PLAY. */
    val APPS = listOf("com.yskd.loywf", "com.yskj.loy")
    private const val FINGERPRINT = "c3c49a236fa28817808388c426ac54daaf9b83a1a406c2bb7df5c60d01cf16e9"
    private val SCRIPT = Regex("assets/apps/[^/]+/www/app-service\\.js")
    private val FIELD = Regex("MD5_key\\s*:\\s*\"([A-Za-z0-9]{16,64})\"")

    /** The key kept on this phone, else read from a LOY app installed here and kept; null without one. Not on the main thread. */
    fun known(context: Context): String? {
        val store = dev.vibribbonee.backpackart.SettingsStore.get(context)
        store.now.loyKey.takeIf(::matches)?.let { return it }
        return fromInstalled(context)?.also { k -> store.update { it.copy(loyKey = k) } }
    }

    /** The key from a LOY app installed here, or null. */
    fun fromInstalled(context: Context): String? = APPS.firstNotNullOfOrNull { app ->
        runCatching {
            val info = context.packageManager.getApplicationInfo(app, 0)
            (listOf(info.sourceDir) + info.splitSourceDirs.orEmpty()).firstNotNullOfOrNull { path -> File(path).inputStream().use(::fromApk) }
        }.getOrNull()
    }

    /** The key in a LOY install file (an APK), or null when it holds none. */
    fun fromApk(apk: InputStream): String? {
        ZipInputStream(apk.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: return null
                if (!SCRIPT.matches(e.name)) continue
                find(String(zip.readBytes(), Charsets.UTF_8))?.let { return it }
            }
        }
    }

    /** The key written in LOY's script [text], checked by its fingerprint. */
    internal fun find(text: String): String? = FIELD.findAll(text).map { it.groupValues[1] }.firstOrNull(::matches)

    internal fun matches(key: String) = MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) } == FINGERPRINT
}
