package dev.vibribbonee.backpackart

import android.content.Context
import androidx.core.content.edit
import dev.vibribbonee.backpackart.image.PanelPicture
import dev.vibribbonee.backpackart.image.Scaling
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What an LED panel does when nothing is playing. */
enum class MatrixIdle { OFF, OWN, CLOCK }

data class Settings(
    val enabled: Boolean = false,
    /** Covers of what is playing. Off, the backpack stays connected for pictures, games and the rest. */
    val albumArt: Boolean = true,
    val address: String? = null,
    /** Off disconnects the backpack and hides everything that is only for it. The choice of backpack is kept. */
    val backpacks: Boolean = true,
    val name: String? = null,
    val password: String = "",
    /** Cut the edges off instead of adding black bars when a cover is not square. */
    val crop: Boolean = true,
    val scaling: Scaling = Scaling.SHARP,
    /** 1.0 sends colours as they are; higher values darken mid-tones, which LEDs show too bright. */
    val gamma: Float = PanelPicture.LED_GAMMA,
    val showWhilePaused: Boolean = false,
    val findMissing: Boolean = false,
    val findAnimated: Boolean = false,
    val lastFmKey: String = "",
    /** The user's own GIPHY key. Empty: no GIF search, nothing sent to GIPHY. */
    val giphyKey: String = "",
    /** The user's own KLIPY key, the same way. */
    val klipyKey: String = "",
    /** Picture search on the free libraries the user agreed to; nothing is searched online before. */
    val pictureSearch: Boolean = false,
    /** LOY's own library, as a guest: made-up name the guest account uses, empty until the user turns it on. */
    val loyGuest: String = "",
    /** Never write to the backpack's storage for a moving picture: one too long to send as a preview is cut short. */
    val spareStorage: Boolean = false,
    /** How long each saved picture plays in turn, in seconds; 0 is once through. */
    val playSeconds: Int = 0,
    /** The how-to-play card on the phone; the backpack shows the rules either way. */
    val phoneHowTo: Boolean = true,
    /** Hot or cold: the signal right by the backpack, in dBm; how many dB weaker counts as cold; how much a new reading counts (lower is steadier). */
    val hotNear: Int = -45,
    val hotRange: Int = 35,
    val hotSteady: Float = 0.3f,
    /** The backpack goes back to its own pictures a minute after the phone is gone, instead of keeping the last for hours. */
    val safetyNet: Boolean = false,
    /** Saved programs that loop together, a line a group ([PlayGroups]). */
    val playGroups: String = "",
    /** Moves the heard beat earlier (below 0) or later, to make up for the delay from the microphone to the backpack. */
    val beatOffsetMs: Int = 0,
    /** The watch or strap the Heart light follows, and its name. */
    val heartWatch: String? = null,
    val heartWatchName: String = "",
    /** The password is kept on LOY's server too, so a new one (or none) is passed on there. */
    val loyKeepsPassword: Boolean = false,
    /** Pictures saved on the backpack also go to LOY's server, so other phones can get them back ([art.LoyLibrary.keepProgram]). */
    val loyKeepsPictures: Boolean = false,
    /** LOY's fixed key, read from LOY's app on this phone ([art.LoyKey]); empty until needed. */
    val loyKey: String = "",
    /** Signed in to the user's own LOY account: [loyGuest] is then its email or phone, and this the password's MD5, as LOY PLAY keeps it. */
    val loyPass: String = "",
    /** How many pictures this app has written to the backpack's storage, to keep an eye on its wear. */
    val storageWrites: Int = 0,
    /** Go dark when nothing is playing, instead of showing the default picture. */
    val blankWhenIdle: Boolean = false,
    /** Program number holding the user's own default picture, or null to return to whatever was playing. */
    val defaultSlot: Int? = null,
    /** What the backpack was playing before we first showed a cover, as "mode,index,id,id,...". */
    val normalPlayback: String? = null,
    /** The preview slot that is on show. Kept, as the backpack goes on showing it while this app restarts. */
    val slotOnShow: Int = 0,
    /** Programs holding animated covers, the one shown longest ago first. */
    val coverSlots: List<Int> = emptyList(),
    /** Package names of apps that have played something, so the user can pick from them. */
    val seenApps: Set<String> = emptySet(),
    /** Apps whose notifications briefly show their icon on the backpack. Never the message itself. */
    val flashApps: Set<String> = emptySet(),
    /** The user's answer per app. One in neither set has not been answered yet; [newAppsOn] decides for those. */
    val allowedApps: Set<String> = emptySet(),
    val ignoredApps: Set<String> = emptySet(),
    val newAppsOn: Boolean = false,
    /** Ask about a new app in the notification too, not only in the app. */
    val askInNotification: Boolean = true,
    /** Show songs a Pixel phone hears around it. */
    val nearby: Boolean = false,
    /** Show what is being cast on the same Wi-Fi. */
    val cast: Boolean = false,
    /** Make pale or dark covers use the panel's full range. */
    val autoContrast: Boolean = false,
    /** Show the time when nothing is playing. */
    val clockWhenIdle: Boolean = false,
    val clockColour: Int = 0xFFFFFF,
    val clockDate: Boolean = true,
    /** More frames per second for covers found online, which take longer to send. */
    val smoothCovers: Boolean = false,
    /** Let the brightness follow [day]. */
    val dayOn: Boolean = false,
    val day: DayBrightness = DayBrightness(DayBrightness.DAYLIGHT),
    /** Move [day]'s points with sunrise and sunset each day, at [sunAt] ("lat,lon", rounded). */
    val daySun: Boolean = false,
    val sunAt: String = "",
    /** The same for an LED panel. Most people only have a backpack. */
    val panels: Boolean = false,
    /** Address of an LED panel that shows covers too. */
    val matrix: String? = null,
    /** In percent. Panels have no say in this, they cannot be asked. */
    val matrixBrightness: Int = 50,
    val matrixIdle: MatrixIdle = MatrixIdle.OFF,
    /** Quarter turns clockwise. */
    val matrixTurns: Int = 0,
) {
    /** Today's brightness curve: [day], or with [daySun] its points moved to today's sun. */
    fun dayToday(date: java.time.LocalDate = java.time.LocalDate.now(), zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): DayBrightness {
        if (!daySun) return day
        val (lat, lon) = sunAt.split(',').mapNotNull { it.toDoubleOrNull() }.takeIf { it.size == 2 } ?: return day
        val offset = zone.rules.getOffset(date.atStartOfDay(zone).toInstant()).totalSeconds / 60
        val (rise, set) = DayBrightness.sun(date.dayOfYear, lat, lon, offset) ?: return day
        return day.copy(points = DayBrightness.withSun(rise, set))
    }

    /** The LED panel to connect to, if it is in use. */
    val activeMatrix get() = matrix.takeIf { panels }
    val activeBackpack get() = address.takeIf { backpacks }
    val hasDisplay get() = activeBackpack != null || activeMatrix != null
    fun follows(app: String) = app in allowedApps || (newAppsOn && app !in ignoredApps)
    fun asksAbout(app: String) = !newAppsOn && app !in allowedApps && app !in ignoredApps
    fun answer(app: String, on: Boolean) =
        if (on) copy(allowedApps = allowedApps + app, ignoredApps = ignoredApps - app)
        else copy(allowedApps = allowedApps - app, ignoredApps = ignoredApps + app)
}

/** Settings that can be read and changed. */
interface Memory {
    val now: Settings
    fun update(change: (Settings) -> Settings)
}

class SettingsStore private constructor(context: Context) : Memory {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<Settings> = _flow
    override val now get() = _flow.value

    private fun load() = Settings().let { d ->
        Settings(
            enabled = prefs.getBoolean("enabled", d.enabled),
            albumArt = prefs.getBoolean("albumArt", true),
            address = prefs.getString("address", null),
            name = prefs.getString("name", null),
            password = prefs.getString("password", "").orEmpty(),
            crop = prefs.getBoolean("crop", d.crop),
            // "scaling" was saved by 0.1.0 whether or not it was chosen, so it would hide the new default.
            scaling = Scaling.entries.firstOrNull { it.name == prefs.getString("style", null) } ?: d.scaling,
            gamma = prefs.getFloat("gamma", d.gamma),
            showWhilePaused = prefs.getBoolean("showWhilePaused", d.showWhilePaused),
            findMissing = prefs.getBoolean("findMissing", d.findMissing),
            findAnimated = prefs.getBoolean("findAnimated", d.findAnimated),
            lastFmKey = prefs.getString("lastFmKey", "").orEmpty(),
            giphyKey = prefs.getString("giphyKey", "").orEmpty(),
            klipyKey = prefs.getString("klipyKey", "").orEmpty(),
            pictureSearch = prefs.getBoolean("pictureSearch", false),
            loyGuest = prefs.getString("loyGuest", "").orEmpty(),
            spareStorage = prefs.getBoolean("spareStorage", false),
            playSeconds = prefs.getInt("playSeconds", 0),
            phoneHowTo = prefs.getBoolean("phoneHowTo", true),
            hotNear = prefs.getInt("hotNear", -45), hotRange = prefs.getInt("hotRange", 35), hotSteady = prefs.getFloat("hotSteady", 0.3f),
            safetyNet = prefs.getBoolean("safetyNet", d.safetyNet), playGroups = prefs.getString("playGroups", "").orEmpty(), beatOffsetMs = prefs.getInt("beatOffsetMs", 0),
            heartWatch = prefs.getString("heartWatch", null), heartWatchName = prefs.getString("heartWatchName", "").orEmpty(),
            loyKeepsPassword = prefs.getBoolean("loyKeepsPassword", false), loyKeepsPictures = prefs.getBoolean("loyKeepsPictures", false),
            loyKey = prefs.getString("loyKey", "").orEmpty(), loyPass = prefs.getString("loyPass", "").orEmpty(),
            storageWrites = prefs.getInt("storageWrites", 0),
            blankWhenIdle = prefs.getBoolean("blankWhenIdle", d.blankWhenIdle),
            defaultSlot = prefs.getInt("defaultSlot", 0).takeIf { it > 0 },
            normalPlayback = prefs.getString("normalPlayback", null),
            slotOnShow = prefs.getInt("slotOnShow", d.slotOnShow),
            coverSlots = prefs.getString("coverSlots", "").orEmpty().split(',').mapNotNull { it.toIntOrNull() },
            seenApps = prefs.getStringSet("seenApps", null).orEmpty().toSet(),
            flashApps = prefs.getStringSet("flashApps", null).orEmpty().toSet(),
            allowedApps = prefs.getStringSet("allowedApps", null).orEmpty().toSet(),
            nearby = prefs.getBoolean("nearby", d.nearby),
            cast = prefs.getBoolean("cast", d.cast),
            clockWhenIdle = prefs.getBoolean("clockWhenIdle", d.clockWhenIdle),
            clockColour = prefs.getInt("clockColour", d.clockColour),
            clockDate = prefs.getBoolean("clockDate", d.clockDate),
            smoothCovers = prefs.getBoolean("smoothCovers", d.smoothCovers),
            dayOn = prefs.getBoolean("dayOn", d.dayOn),
            day = DayBrightness(
                DayBrightness.parse(prefs.getString("dayPoints", null)) ?: d.day.points,
                DayShape.entries.firstOrNull { it.name == prefs.getString("dayShape", null) } ?: d.day.shape,
            ),
            daySun = prefs.getBoolean("daySun", d.daySun),
            sunAt = prefs.getString("sunAt", d.sunAt) ?: d.sunAt,
            autoContrast = prefs.getBoolean("autoContrast", d.autoContrast),
            // Until 0.9.0 a chosen panel had a second switch of its own.
            panels = prefs.getBoolean("panels", prefs.contains("matrix")) && prefs.getBoolean("matrixOn", true),
            backpacks = prefs.getBoolean("backpacks", d.backpacks),
            matrix = prefs.getString("matrix", null),
            matrixBrightness = prefs.getInt("matrixBrightness", d.matrixBrightness),
            matrixIdle = MatrixIdle.entries.firstOrNull { it.name == prefs.getString("matrixIdle", null) } ?: d.matrixIdle,
            matrixTurns = prefs.getInt("matrixTurns", d.matrixTurns),
            askInNotification = prefs.getBoolean("notifyNewApps", d.askInNotification),
            newAppsOn = prefs.getBoolean("newAppsOn", d.newAppsOn),
            ignoredApps = prefs.getStringSet("ignoredApps", null).orEmpty().toSet(),
        )
    }

    @Synchronized
    override fun update(change: (Settings) -> Settings) {
        val s = change(_flow.value)
        prefs.edit {
            putBoolean("enabled", s.enabled); putBoolean("albumArt", s.albumArt); putString("address", s.address); putString("name", s.name)
            putString("password", s.password); putBoolean("crop", s.crop); remove("scaling"); putString("style", s.scaling.name); putFloat("gamma", s.gamma)
            putBoolean("showWhilePaused", s.showWhilePaused); putBoolean("blankWhenIdle", s.blankWhenIdle)
            putBoolean("findMissing", s.findMissing); putBoolean("findAnimated", s.findAnimated)
            putString("lastFmKey", s.lastFmKey); putString("giphyKey", s.giphyKey); putString("klipyKey", s.klipyKey); putBoolean("pictureSearch", s.pictureSearch); putString("loyGuest", s.loyGuest); putBoolean("spareStorage", s.spareStorage); putInt("playSeconds", s.playSeconds); putBoolean("phoneHowTo", s.phoneHowTo); putInt("hotNear", s.hotNear); putInt("hotRange", s.hotRange); putFloat("hotSteady", s.hotSteady); putInt("storageWrites", s.storageWrites); putInt("defaultSlot", s.defaultSlot ?: 0)
            putString("normalPlayback", s.normalPlayback); putInt("slotOnShow", s.slotOnShow)
            putString("coverSlots", s.coverSlots.joinToString(",")); putBoolean("safetyNet", s.safetyNet); putString("playGroups", s.playGroups); putInt("beatOffsetMs", s.beatOffsetMs); putString("heartWatch", s.heartWatch); putString("heartWatchName", s.heartWatchName); putBoolean("loyKeepsPassword", s.loyKeepsPassword); putBoolean("loyKeepsPictures", s.loyKeepsPictures); putString("loyKey", s.loyKey); putString("loyPass", s.loyPass)
            putStringSet("seenApps", s.seenApps); putStringSet("flashApps", s.flashApps); putStringSet("ignoredApps", s.ignoredApps)
            putBoolean("nearby", s.nearby); putBoolean("cast", s.cast); putBoolean("autoContrast", s.autoContrast)
            putBoolean("clockWhenIdle", s.clockWhenIdle); putInt("clockColour", s.clockColour); putBoolean("clockDate", s.clockDate)
            putBoolean("smoothCovers", s.smoothCovers); putBoolean("dayOn", s.dayOn)
            putString("dayPoints", s.day.text()); putString("dayShape", s.day.shape.name)
            putBoolean("daySun", s.daySun); putString("sunAt", s.sunAt)
            putBoolean("panels", s.panels); putBoolean("backpacks", s.backpacks)
            putString("matrix", s.matrix); remove("matrixOn"); putInt("matrixBrightness", s.matrixBrightness)
            putString("matrixIdle", s.matrixIdle.name); putInt("matrixTurns", s.matrixTurns)
            putStringSet("allowedApps", s.allowedApps); putBoolean("newAppsOn", s.newAppsOn); putBoolean("notifyNewApps", s.askInNotification)
        }
        _flow.value = s
    }

    companion object {
        @Volatile private var instance: SettingsStore? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: SettingsStore(context.applicationContext).also { instance = it }
        }
    }
}

/** LOY's library as this user: their own account when signed in, else their made-up guest. */
fun Settings.loy() = dev.vibribbonee.backpackart.art.LoyLibrary(loyGuest, loyPass.ifEmpty { dev.vibribbonee.backpackart.art.LoyLibrary.md5(loyGuest) })
