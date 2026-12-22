package dev.vibribbonee.backpackart

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Every setting is read back and written: a new one left out of either is forgotten when the app restarts. */
class SettingsKeptTest {
    private val source = File("src/main/kotlin/dev/vibribbonee/backpackart/Settings.kt").readText()

    @Test fun everySettingIsLoadedAndSaved() {
        val start = source.indexOf("data class Settings(")
        val names = Regex("\\bval (\\w+)\\s*:").findAll(source.substring(start, source.indexOf("\n) {", start))).map { it.groupValues[1] }.toList()
        val store = source.substring(source.indexOf("class SettingsStore"))
        val load = store.substring(store.indexOf("private fun load()"))
        assertEquals("not read back", emptyList<String>(), names.filterNot { Regex("\\b$it\\s*=").containsMatchIn(load) })
        assertEquals("not written", emptyList<String>(), names.filterNot { "s.$it" in store })
        assertEquals(true, names.size > 40)
    }
}
