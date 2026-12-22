package dev.vibribbonee.backpackart.art

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Only LOY's own key is taken, from where LOY's apps keep it. The real one is checked in [LoyLiveTest]. */
class LoyKeyTest {
    private fun apk(vararg files: Pair<String, String>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> for ((name, text) in files) { z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() } }
    }.toByteArray().inputStream()

    @Test fun anyOtherKeyIsRefused() {
        assertEquals(null, LoyKey.find("""state:{MD5_key:"AAAAbbbbCCCCddddEEEEffffGGGGhhhh",x:1}"""))
        assertEquals(null, LoyKey.find("nothing here"))
        assertEquals(false, LoyKey.matches(""))
    }

    @Test fun aFileWithoutLoysScriptHasNone() {
        assertEquals(null, LoyKey.fromApk(apk("assets/other.js" to "MD5_key:\"AAAAbbbbCCCCddddEEEEffffGGGGhhhh\"")))
        assertEquals(null, LoyKey.fromApk(apk("assets/apps/__UNI__X/www/app-service.js" to "MD5_key:\"AAAAbbbbCCCCddddEEEEffffGGGGhhhh\"")))
        assertEquals(null, LoyKey.fromApk("not a zip".byteInputStream()))
    }
}
