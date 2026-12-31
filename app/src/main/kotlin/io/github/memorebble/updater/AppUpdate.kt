package io.github.memorebble.updater

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import java.io.File

/** Updates of this app. Android asks the user, and refuses files signed with another key. */
object AppUpdate {
    private const val TYPE = "application/vnd.android.package-archive"

    fun file(context: Context, release: Release): File =
        File(File(context.cacheDir, "app").apply { mkdirs() }, release.fileName)

    fun installedVersion(context: Context): String = installed(context).versionName.orEmpty()

    /** Throws unless [file] is the one published in [release] and a newer version of this app. */
    fun verify(context: Context, file: File, release: Release) {
        verifyDownload(file, release)
        val found = context.packageManager.getPackageArchiveInfo(file.path, 0)
            ?: throw BadFileException("not an app")
        if (found.packageName != context.packageName) throw BadFileException("another app")
        if ("v${found.versionName}" != release.tag) throw BadFileException("another version")
        if (PackageInfoCompat.getLongVersionCode(found) <=
            PackageInfoCompat.getLongVersionCode(installed(context))
        ) {
            throw BadFileException("not newer")
        }
    }

    /** Opens Android's installer. False if there is none. */
    fun open(context: Context, file: File): Boolean {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, TYPE)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    private fun installed(context: Context): PackageInfo =
        context.packageManager.getPackageInfo(context.packageName, 0)
}
