package dev.vibribbonee.backpackart

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import kotlin.concurrent.thread

/** A home-screen row of the newest library pictures: tap one to show it, ♪ for album art again. */
class PictureWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = update(context)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != SHOW) return
        val file = intent.getStringExtra(FILE)
        val pending = goAsync()
        thread {
            try {
                val store = SettingsStore.get(context)
                if (file == null) BackpackService.pin(null)
                else Library.get(context).read(file, 64, 64)?.let { BackpackService.pin(Pin.Picture(it)) }
                // A tap means "show it": connect if the switch was off.
                if (!store.now.enabled && store.now.hasDisplay) store.update { it.copy(enabled = true) }
                BackpackService.start(context)
            } finally { pending.finish() }
        }
    }

    companion object {
        private const val SHOW = "dev.vibribbonee.backpackart.WIDGET_SHOW"
        private const val FILE = "file"
        private val SLOTS = intArrayOf(R.id.widget_0, R.id.widget_1, R.id.widget_2, R.id.widget_3)

        /** Redraws every widget, e.g. after the library changed. */
        fun update(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, PictureWidget::class.java))
            if (ids.isEmpty()) return
            thread {
                val library = Library.get(context)
                val files = library.files.value.take(SLOTS.size)
                val views = RemoteViews(context.packageName, R.layout.widget_pictures)
                SLOTS.forEachIndexed { i, slot ->
                    val f = files.getOrNull(i)
                    val p = f?.let { library.read(it, 64, 64) }
                    if (f == null || p == null) { views.setViewVisibility(slot, android.view.View.GONE); return@forEachIndexed }
                    views.setViewVisibility(slot, android.view.View.VISIBLE)
                    views.setImageViewBitmap(slot, sharp(p.frames[0].rgb, p.width, p.height))
                    views.setOnClickPendingIntent(slot, tap(context, i + 1, f))
                }
                views.setOnClickPendingIntent(R.id.widget_music, tap(context, 0, null))
                manager.updateAppWidget(ids, views)
            }
        }

        private fun tap(context: Context, code: Int, file: String?) = PendingIntent.getBroadcast(
            context, code, Intent(context, PictureWidget::class.java).setAction(SHOW).putExtra(FILE, file),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        /** Each LED as a 4×4 block, so the home screen does not blur it. */
        private fun sharp(rgb: IntArray, w: Int, h: Int): Bitmap {
            val k = 4
            val big = IntArray(w * k * h * k) { i -> val x = i % (w * k) / k; val y = i / (w * k) / k; rgb[y * w + x] or (0xFF shl 24) }
            return Bitmap.createBitmap(big, w * k, h * k, Bitmap.Config.ARGB_8888)
        }
    }
}
