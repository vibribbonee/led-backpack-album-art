package dev.vibribbonee.backpackart

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import androidx.core.content.edit
import dev.vibribbonee.backpackart.ble.LinkState
import dev.vibribbonee.backpackart.image.PanelPicture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Something only the user knows. CHARGED: the backpack is back after a while. GONE: it disappeared while it was getting low. */
enum class PowerQuestion { CHARGED, GONE, PHONE }

/** Keeps the [Battery] estimate up to date while the backpack is connected. Independent of the rest: off unless asked for. */
class BatteryTracker private constructor(private val context: Context) {
    private val prefs = context.getSharedPreferences("battery", Context.MODE_PRIVATE)
    private val _battery = MutableStateFlow(load())
    val battery: StateFlow<Battery> = _battery
    private val _question = MutableStateFlow(PowerQuestion.entries.firstOrNull { it.name == prefs.getString("question", null) && it != PowerQuestion.PHONE })
    val question: StateFlow<PowerQuestion?> = _question
    private val _watts = MutableStateFlow<Float?>(null)
    /** What the panel should use now by the formula. Null while it is not connected. */
    val watts: StateFlow<Float?> = _watts

    /** Connected, and how hard it works. */
    private data class Use(val link: LinkState.Ready?, val light: Float)
    private val manager = context.getSystemService(BatteryManager::class.java)

    fun change(how: (Battery) -> Battery) { _battery.update(how); save() }
    fun tell(level: Float) { change { it.tell(level) }; ask(null) }

    /** The answer to [question]: for PHONE whether it charges from the same power bank, and whether that always goes. */
    fun answerPhone(same: Boolean, always: Boolean) {
        if (always) change { it.copy(phoneToo = same) }
        fromBank = same
        ask(null)
    }
    fun dismiss() = ask(null)

    private fun ask(q: PowerQuestion?) { _question.value = q; prefs.edit { putString("question", q?.name) } }

    // For the time the phone is on a charger now.
    private var fromBank: Boolean? = null
    private var charge: Long? = null
    private var waiting = 0f // what it took before the user answered

    /** Runs as long as the service does. */
    suspend fun run(status: Flow<Status>) {
        var known: PanelPicture? = null; var light = 0f
        var was: LinkState.Ready? = null
        combine(status, _battery) { s, b ->
            // Off is the user's own doing, so nothing to ask about.
            if (!b.on || s.link == LinkState.Off) return@combine null
            val ready = s.link as? LinkState.Ready
            if (ready == null) return@combine Use(null, 0f)
            val p = s.picture
            if (p != null && p !== known) { light = withContext(Dispatchers.Default) { Battery.light(p) }; known = p }
            Use(ready, when {
                !ready.on || s.showing == Showing.BLANK -> 0f
                p == null -> Battery.USUAL_LIGHT
                else -> light
            })
        }.distinctUntilChanged().collectLatest { use ->
            val ready = use?.link
            if (use == null) { was = null; _watts.value = null; return@collectLatest }
            if (ready == null) { _watts.value = null; if (was != null) { gone(); was = null }; return@collectLatest }
            if (was == null) back()
            was = ready
            val watts = Battery.watts(ready.brightness, use.light)
            _watts.value = watts
            var since = SystemClock.elapsedRealtime()
            // Counted afterwards, so it is right even when the phone slept in between.
            fun count() {
                val now = SystemClock.elapsedRealtime()
                change { it.drained(watts, (now - since) / 3_600_000f) }
                since = now
                prefs.edit { putLong("seen", System.currentTimeMillis()) }
            }
            try {
                while (true) { phone(); warnIfLow(); delay(60_000); count() }
            } finally { count() }
        }
    }

    private fun back() {
        val away = System.currentTimeMillis() - prefs.getLong("seen", 0)
        val b = _battery.value
        if (_question.value == PowerQuestion.GONE) ask(null) // so it was not empty, or it is charged now
        if (b.told == null || (away > AWAY && (b.level ?: 1f) < 0.9f)) ask(PowerQuestion.CHARGED)
    }

    private suspend fun gone() {
        delay(120_000) // not for a short walk away
        if ((_battery.value.level ?: 1f) < 0.5f) ask(PowerQuestion.GONE)
    }

    /** Measures what goes into the phone's own battery. */
    private fun phone() {
        val state = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        // Wireless chargers do not get carried around.
        val plugged = state?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)?.let { it == BatteryManager.BATTERY_PLUGGED_AC || it == BatteryManager.BATTERY_PLUGGED_USB } == true
        val choice = _battery.value.phoneToo ?: fromBank
        if (!plugged || choice == false) {
            if (!plugged) { fromBank = null; if (_question.value == PowerQuestion.PHONE) ask(null) }
            charge = null; waiting = 0f
            return
        }
        val now = manager.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).takeIf { it > 0 } ?: return
        val took = charge?.let { (now - it).coerceAtLeast(0) } ?: 0
        charge = now
        waiting += took / 1_000_000f * 3.85f
        if (choice == true) { val wh = waiting; waiting = 0f; if (wh > 0) change { it.chargedPhone(wh) } }
        else if (waiting > 0.2f && _question.value == null) ask(PowerQuestion.PHONE)
    }

    private fun warnIfLow() {
        val at = _battery.value.warning() ?: return
        val left = _battery.value.level ?: return
        change { it.copy(warned = at) }
        val notes = context.getSystemService(NotificationManager::class.java)
        notes.createNotificationChannel(NotificationChannel(CHANNEL, tr(R.string.power_bank_low), NotificationManager.IMPORTANCE_DEFAULT))
        notes.notify(2, Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_backpack)
            .setContentTitle(tr(R.string.backpack_power_bank_about, (left * 100).roundToInt())).setContentText(tr(R.string.this_is_an_estimate))
            .setContentIntent(PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true).build())
    }

    private fun load() = Battery().let { d ->
        Battery(
            on = prefs.getBoolean("on", d.on), mah = prefs.getInt("mah", d.mah), told = prefs.getFloat("told", -1f).takeIf { it >= 0 },
            used = prefs.getFloat("used", 0f), hours = prefs.getFloat("hours", 0f), phone = prefs.getFloat("phone", 0f), scale = prefs.getFloat("scale", 1f), learned = prefs.getInt("learned", 0),
            phoneToo = if (prefs.contains("phoneToo")) prefs.getBoolean("phoneToo", false) else null,
            warn = prefs.getBoolean("warn", d.warn), warned = prefs.getFloat("warned", 1f),
        )
    }

    @Synchronized
    private fun save() = _battery.value.let { b ->
        prefs.edit {
            putBoolean("on", b.on); putInt("mah", b.mah); putFloat("told", b.told ?: -1f); putFloat("used", b.used); putFloat("hours", b.hours); putFloat("phone", b.phone)
            putFloat("scale", b.scale); putInt("learned", b.learned); putBoolean("warn", b.warn); putFloat("warned", b.warned)
            if (b.phoneToo == null) remove("phoneToo") else putBoolean("phoneToo", b.phoneToo)
        }
    }

    companion object {
        private const val CHANNEL = "power"
        private const val AWAY = 3 * 3_600_000L
        @Volatile private var instance: BatteryTracker? = null
        fun get(context: Context) = instance ?: synchronized(this) { instance ?: BatteryTracker(context.applicationContext).also { instance = it } }
    }
}
