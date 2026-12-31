package io.github.memorebble.updater

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

object PebbleApp {
    const val PACKAGE = "coredevices.coreapp"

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
