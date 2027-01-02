package io.github.memorebble.updater

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The daily check. It only announces an update: downloading and installing stay with the user. */
class CheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val (releases, appReleases) = try {
            github.releases() to github.appReleases()
        } catch (_: IOException) {
            return@withContext if (runAttemptCount < 3) Result.retry() else Result.success()
        } catch (_: JSONException) {
            return@withContext Result.success()
        }
        val settings = Settings(applicationContext)
        PebbleLink.read(applicationContext).watch?.let(settings::remember)
        val update = pickUpdate(releases, settings.includeTests, settings.installedTag)
        if (update != null && update.tag != settings.notifiedTag &&
            announce(FIRMWARE, R.string.notification_title, update.tag)
        ) {
            settings.notifiedTag = update.tag
        }
        val installed = AppUpdate.installedVersion(applicationContext)
        val appUpdate = pickAppUpdate(appReleases, installed)
        if (appUpdate != null && appUpdate.tag != settings.notifiedAppTag &&
            announce(APP, R.string.app_update_notification, appUpdate.version)
        ) {
            settings.notifiedAppTag = appUpdate.tag
        }
        Result.success()
    }

    private fun announce(id: Int, title: Int, text: String): Boolean {
        val context = applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.channel_updates),
                NotificationManager.IMPORTANCE_DEFAULT,
            )
        )
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_twist)
            .setContentTitle(context.getString(title))
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id, notification)
        return true
    }

    companion object {
        private const val CHANNEL = "updates"
        private const val NAME = "daily-check"
        private const val FIRMWARE = 1
        private const val APP = 2

        /** Replaced in tests. */
        internal var github = GitHub()

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<CheckWorker>(1, TimeUnit.DAYS)
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
