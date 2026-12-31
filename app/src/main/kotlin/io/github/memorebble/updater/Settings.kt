package io.github.memorebble.updater

import android.content.Context
import androidx.core.content.edit

/** What the app remembers. The watch can't be asked, so the installed version is the user's answer. */
class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("updater", Context.MODE_PRIVATE)

    val installedTag get() = prefs.getString("installedTag", null)
    val installedAt get() = prefs.getString("installedAt", null)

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

    /** The release handed to the Pebble app, until the user says how it went. */
    var handedOverTag: String?
        get() = prefs.getString("handedOverTag", null)
        set(value) = prefs.edit { putString("handedOverTag", value) }

    fun setInstalled(release: Release) = prefs.edit {
        putString("installedTag", release.tag)
        putString("installedAt", release.publishedAt)
        remove("handedOverTag")
    }

    /** The official firmware is back on the watch. The version just left isn't announced again. */
    fun setWentBack() = prefs.edit {
        putString("notifiedTag", installedTag)
        remove("installedTag")
        remove("installedAt")
        remove("handedOverTag")
    }
}
