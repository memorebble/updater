package io.github.memorebble.updater

import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.net.toUri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withTimeoutOrNull

/** A connected watch, as the Pebble app describes it. */
data class PebbleWatch(
    val name: String,
    /** The code name of the model, such as `emery`. */
    val platform: String,
    /** The exact hardware, such as `obelix_pvt`. */
    val revision: String,
    /** The running firmware, such as `v4.48.5-mrl.16`. */
    val version: String,
) {
    /** Null if the Pebble app doesn't know the hardware. */
    val supported: Boolean?
        get() = when (revision) {
            Source.HARDWARE -> true
            "", "unk", "unknown" -> null
            else -> false
        }
}

/** What the Pebble app on this phone says about the watches. */
sealed interface Link {
    data object Looking : Link
    data object NoApp : Link

    /** The Pebble app is too old to tell, or doesn't answer. */
    data object NotShared : Link
    data class Watches(val connected: List<PebbleWatch>) : Link

    /** The watch an install would go to, if it is the only one and can run Memorebble. */
    val watch get() = (this as? Watches)?.connected?.singleOrNull()?.takeIf { it.supported != false }
}

/**
 * Reads the list of connected watches that the Pebble app shares with other apps (PebbleKit 2).
 * It also has the serial number, which isn't asked for.
 */
object PebbleLink {
    val uri: Uri = "content://${PebbleApp.PACKAGE}.pebblekit/connectedWatches".toUri()
    private val columns = arrayOf(
        "NAME", "PLATFORM", "REVISION", "FIRMWARE_VERSION_MAJOR", "FIRMWARE_VERSION_MINOR",
        "FIRMWARE_VERSION_PATCH", "FIRMWARE_VERSION_TAG",
    )
    private const val TIMEOUT_MS = 5_000L
    private const val MAX_TEXT = 60
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The answer can take long while the Pebble app starts, and waiting for it can't be interrupted. */
    suspend fun read(context: Context): Link {
        val answer = scope.async { query(context.applicationContext) }
        return withTimeoutOrNull(TIMEOUT_MS) { answer.await() } ?: Link.NotShared
    }

    /** Emits at the start and whenever a watch connects, disconnects or changes. */
    fun changes(context: Context): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        try {
            context.contentResolver.registerContentObserver(uri, false, observer)
        } catch (_: SecurityException) {
            // There is no Pebble app, or an old one.
        }
        trySend(Unit)
        awaitClose { context.contentResolver.unregisterContentObserver(observer) }
    }.conflate()

    private fun query(context: Context): Link {
        if (!PebbleApp.isInstalled(context)) return Link.NoApp
        return try {
            context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
                Link.Watches(generateSequence { cursor.takeIf { it.moveToNext() }?.let(::watch) }.toList())
            }
        } catch (_: RuntimeException) {
            // Whatever goes wrong in the Pebble app arrives here as its exception.
            null
        } ?: Link.NotShared
    }

    private fun watch(cursor: Cursor): PebbleWatch {
        fun text(column: Int) = cursor.getString(column).orEmpty().trim().take(MAX_TEXT)
        val version = (3..5).joinToString(".", "v") { "${cursor.getInt(it)}" }
        val suffix = text(6)
        return PebbleWatch(text(0), text(1), text(2), if (suffix.isEmpty()) version else "$version-$suffix")
    }
}
