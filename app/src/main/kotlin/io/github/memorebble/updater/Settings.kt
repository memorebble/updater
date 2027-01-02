package io.github.memorebble.updater

import android.content.Context
import androidx.core.content.edit

/** What the app remembers. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("updater", Context.MODE_PRIVATE)

    /** The firmware last seen on the watch, or the user's answer if the Pebble app doesn't tell. */
    var installedTag: String?
        get() = prefs.getString("installedTag", null)
        set(value) = prefs.edit { putString("installedTag", value) }

    /** The name of the watch last seen. */
    var watchName: String?
        get() = prefs.getString("watchName", null)
        set(value) = prefs.edit { putString("watchName", value) }

    var includeTests: Boolean
        get() = prefs.getBoolean("includeTests", false)
        set(value) = prefs.edit { putBoolean("includeTests", value) }

    /** The release already announced, so each one is announced once. */
    var notifiedTag: String?
        get() = prefs.getString("notifiedTag", null)
        set(value) = prefs.edit { putString("notifiedTag", value) }

    /** The same for versions of this app. */
    var notifiedAppTag: String?
        get() = prefs.getString("notifiedAppTag", null)
        set(value) = prefs.edit { putString("notifiedAppTag", value) }

    /** The release handed to the Pebble app, until it is on the watch or the user says how it went. */
    var handedOverTag: String?
        get() = prefs.getString("handedOverTag", null)
        set(value) = prefs.edit { putString("handedOverTag", value) }

    fun remember(watch: PebbleWatch) {
        installedTag = watch.version
        watchName = watch.name
    }
}
