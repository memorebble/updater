package io.github.memorebble.updater

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import java.io.File

object PebbleApp {
    const val PACKAGE = "coredevices.coreapp"

    fun isInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PACKAGE, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /** Brings the Pebble app to the front. */
    fun show(context: Context) {
        context.packageManager.getLaunchIntentForPackage(PACKAGE)?.let(context::startActivity)
    }

    fun firmwareFile(context: Context, release: Release): File =
        File(File(context.cacheDir, "firmware").apply { mkdirs() }, release.fileName)

    /** Opens the file in the Pebble app, which asks before it installs. False if it isn't there. */
    fun open(context: Context, file: File): Boolean {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/octet-stream")
            .setPackage(PACKAGE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}
