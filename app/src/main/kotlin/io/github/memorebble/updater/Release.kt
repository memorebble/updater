package io.github.memorebble.updater

import org.json.JSONArray
import org.json.JSONObject

/** Where the firmware comes from. Change [REPO] to move to another repository. */
object Source {
    const val REPO = "memorebble/memorebble-os"
    const val API = "https://api.github.com"
    const val DOWNLOADS = "https://github.com/$REPO/releases/download/"

    const val PRIVACY = "https://memorebble.github.io/privacy.html"
    const val CODE = "https://github.com/memorebble/updater"

    /** The only watch supported for now: the first Pebble Time 2 hardware. */
    const val HARDWARE = "obelix_pvt"

    const val MAX_FILE_BYTES = 32L * 1024 * 1024
}

data class Release(
    val tag: String,
    val notes: String,
    val publishedAt: String,
    val isTest: Boolean,
    val fileName: String,
    val url: String,
    val size: Long,
    val sha256: String,
)

/** Versions end in `-mrl`, and in `-memorebble` before build 14. */
private val TAG = Regex("""v\d+\.\d+\.\d+-(mrl|memorebble)[.\d]*""")
private val FILE = Regex("""memorebble_[A-Za-z0-9.\-]+_pvt_both_slots\.pbz""")
private val DIGEST = Regex("""sha256:([0-9a-f]{64})""")
private const val MAX_NOTES = 4000

/** Reads GitHub's list of releases, leaving out everything that isn't a complete Memorebble one. */
fun parseReleases(json: String): List<Release> {
    val list = JSONArray(json)
    return (0 until list.length()).mapNotNull { parseRelease(list.getJSONObject(it)) }
}

private fun parseRelease(json: JSONObject): Release? {
    val tag = json.optString("tag_name")
    if (json.optBoolean("draft") || !TAG.matches(tag)) return null
    val publishedAt = json.optString("published_at").takeIf { it.length == 20 } ?: return null
    val assets = json.optJSONArray("assets") ?: return null
    val file = (0 until assets.length()).map { assets.getJSONObject(it) }
        .singleOrNull { FILE.matches(it.optString("name")) } ?: return null
    val url = file.optString("browser_download_url")
    val size = file.optLong("size")
    val sha256 = DIGEST.matchEntire(file.optString("digest"))?.groupValues?.get(1) ?: return null
    if (!url.startsWith(Source.DOWNLOADS, ignoreCase = true)) return null
    if (size !in 1..Source.MAX_FILE_BYTES) return null
    return Release(
        tag = tag,
        notes = if (json.isNull("body")) "" else json.optString("body").trim().take(MAX_NOTES),
        publishedAt = publishedAt,
        isTest = json.optBoolean("prerelease"),
        fileName = file.getString("name"),
        url = url,
        size = size,
        sha256 = sha256,
    )
}

/**
 * The newest release that came out after the installed one. Goes by date, which GitHub gives in a
 * form that sorts as text, so version names never have to be compared.
 */
fun pickUpdate(releases: List<Release>, includeTests: Boolean, installedAt: String?): Release? =
    releases.filter { includeTests || !it.isTest }
        .maxByOrNull { it.publishedAt }
        ?.takeIf { installedAt == null || it.publishedAt > installedAt }
