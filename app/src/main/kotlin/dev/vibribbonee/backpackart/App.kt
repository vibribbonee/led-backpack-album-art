package dev.vibribbonee.backpackart

import android.app.Application
import android.content.Context
import androidx.annotation.StringRes

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        context = this
    }

    internal companion object {
        lateinit var context: Context
            private set
    }
}

/**
 * Text from `res/values/strings.xml`, usable anywhere: screens, notifications and plain classes. Android starts the
 * app again when the language changes, so this always follows it.
 */
internal fun tr(@StringRes id: Int, vararg args: Any?): String =
    if (args.isEmpty()) App.context.getString(id) else App.context.getString(id, *args)
