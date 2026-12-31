package io.github.memorebble.updater

import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipFile

/** The downloaded file is damaged, or isn't the right one. */
class BadFileException(message: String) : IOException(message)

private const val MAX_MANIFEST_BYTES = 64 * 1024

/** Throws unless [file] is exactly the one published in [release] and fits the supported watch. */
fun verifyFirmware(file: File, release: Release) {
    verifyDownload(file, release)
    try {
        ZipFile(file).use { zip -> for (slot in 0..1) verifySlot(zip, slot, release.tag) }
    } catch (e: BadFileException) {
        throw e
    } catch (e: IOException) {
        throw BadFileException("not a firmware file: ${e.message}")
    } catch (e: JSONException) {
        throw BadFileException("bad manifest: ${e.message}")
    }
}

/** Throws unless [file] is exactly the one published in [release]. */
fun verifyDownload(file: File, release: Release) {
    if (file.length() != release.size) throw BadFileException("wrong size")
    if (sha256(file) != release.sha256) throw BadFileException("wrong checksum")
}

private fun verifySlot(zip: ZipFile, slot: Int, tag: String) {
    val entry = zip.getEntry("slot$slot/manifest.json")
        ?: throw BadFileException("slot $slot is missing")
    if (entry.size !in 1..MAX_MANIFEST_BYTES) throw BadFileException("bad manifest size")
    val manifest = JSONObject(zip.getInputStream(entry).use { it.readBytes() }.decodeToString())
    val firmware = manifest.getJSONObject("firmware")
    fun expect(what: String, actual: Any, wanted: Any) {
        if (actual != wanted) throw BadFileException("slot $slot: $what is $actual, not $wanted")
    }
    expect("type", firmware.getString("type"), "normal")
    expect("hardware", firmware.getString("hwrev"), Source.HARDWARE)
    expect("slot", firmware.getInt("slot"), slot)
    expect("version", firmware.getString("versionTag"), tag)
    for (part in listOf(firmware, manifest.getJSONObject("resources"))) {
        val name = part.getString("name")
        val size = zip.getEntry("slot$slot/$name")?.size
            ?: throw BadFileException("slot $slot: $name is missing")
        expect("size of $name", size, part.getLong("size"))
    }
}

private fun sha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
