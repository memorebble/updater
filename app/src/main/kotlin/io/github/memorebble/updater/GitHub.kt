package io.github.memorebble.updater

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class HttpException(val status: Int) : IOException("HTTP $status")

/** Reads the public releases. Needs no account or key. Blocking: call it off the main thread. */
open class GitHub(private val api: String = Source.API) {

    open fun releases(): List<Release> =
        parseReleases(list("$api/repos/${Source.REPO}/releases?per_page=30"))

    /** Fewer, as each of these has over a hundred files. */
    open fun officialReleases(): List<Release> =
        parseOfficialReleases(list("$api/repos/${Source.OFFICIAL_REPO}/releases?per_page=8"))

    open fun appReleases(): List<Release> =
        parseAppReleases(list("$api/repos/${Source.APP_REPO}/releases?per_page=10"))

    private fun list(url: String): String =
        get(url) { connection -> connection.inputStream.use { it.readBytes() }.decodeToString() }

    /** Downloads into a side file first, so [target] is only ever a complete file that [check] accepts. */
    open fun download(
        release: Release,
        target: File,
        check: (File) -> Unit = { verifyFirmware(it, release) },
        onProgress: (Float) -> Unit = {},
    ) {
        val partial = File(target.path + ".part")
        try {
            get(release.url) { connection ->
                connection.inputStream.use { input ->
                    partial.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            done += count
                            if (done > release.size) throw BadFileException("too long")
                            output.write(buffer, 0, count)
                            onProgress(done.toFloat() / release.size)
                        }
                    }
                }
            }
            check(partial)
            if (!partial.renameTo(target)) throw IOException("can't save the file")
        } finally {
            partial.delete()
        }
    }

    private fun <T> get(url: String, read: (HttpURLConnection) -> T): T {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", "memorebble-updater")
            if (connection.responseCode != 200) throw HttpException(connection.responseCode)
            return read(connection)
        } finally {
            connection.disconnect()
        }
    }
}
