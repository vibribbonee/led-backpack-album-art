package dev.vibribbonee.backpackart

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.vibribbonee.backpackart.ble.LinkState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** The main switch in Quick Settings. */
class SwitchTile : TileService() {
    private var scope: CoroutineScope? = null

    override fun onStartListening() {
        scope?.cancel()
        scope = MainScope().also { s ->
            s.launch { combine(SettingsStore.get(this@SwitchTile).flow, BackpackService.status, BackpackService.matrix) { a, b, m -> a to if (a.activeBackpack == null) m.link else b.link }.collect { (a, b) -> draw(a, b) } }
        }
    }

    override fun onStopListening() { scope?.cancel(); scope = null }
    override fun onDestroy() { scope?.cancel(); super.onDestroy() }

    override fun onClick() {
        val store = SettingsStore.get(this)
        // Choosing a display and allowing Bluetooth only work in the app.
        if (!store.now.hasDisplay || !BackpackService.canRun(this)) return openApp()
        store.update { it.copy(enabled = !it.enabled) }
        try {
            BackpackService.start(this)
        } catch (_: IllegalStateException) {
            openApp() // Android did not allow starting from here; the app starts it when it opens
        }
    }

    private fun draw(s: Settings, link: LinkState) {
        val tile = qsTile ?: return
        val on = s.enabled && s.hasDisplay
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = when {
            !s.hasDisplay -> tr(R.string.not_set_up)
            !on -> tr(R.string.off)
            link is LinkState.Ready -> tr(R.string.connected)
            link == LinkState.PasswordNeeded || link == LinkState.PasswordWrong -> tr(R.string.locked)
            else -> tr(R.string.searching)
        }
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
        else @Suppress("DEPRECATION") startActivityAndCollapse(intent)
    }
}
