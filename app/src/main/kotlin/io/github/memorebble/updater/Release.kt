package io.github.memorebble.updater

import org.json.JSONArray
import org.json.JSONObject

/** Where the firmware comes from. Change [REPO] to move to another repository. */
object Source {
    const val REPO = "memorebble/memorebble-os"
    const val API = "https://api.github.com"
    const val DOWNLOADS = "https://github.com/$REPO/releases/download/"

    /** Where the way back comes from. */
    const val OFFICIAL_REPO = "coredevices/PebbleOS"
    const val OFFICIAL_DOWNLOADS = "https://github.com/$OFFICIAL_REPO/releases/download/"

    /** Where updates of this app come from. */
    const val APP_REPO = "memorebble/updater"
    const val APP_DOWNLOADS = "https://github.com/$APP_REPO/releases/download/"

    const val PRIVACY = "https://memorebble.github.io/privacy.html"
    const val CODE = "https://github.com/$APP_REPO"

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
) {
    /** The version as this app shows its own, without the `v`. */
    val version get() = tag.removePrefix("v")
}

/** Versions end in `-mrl`, and in `-memorebble` before build 14. */
private val TAG = Regex("""v\d+\.\d+\.\d+-(mrl|memorebble)[.\d]*""")
private val FILE = Regex("""memorebble_[A-Za-z0-9.\-]+_pvt_both_slots\.pbz""")
private val PLAIN_TAG = Regex("""v(\d{1,6})\.(\d{1,6})\.(\d{1,6})""")
private val OFFICIAL_FILE = Regex("""normal_${Source.HARDWARE}_v[\d.]+\.pbz""")
private val APP_FILE = Regex("""memorebble\.apk""")
private val DIGEST = Regex("""sha256:([0-9a-f]{64})""")
private const val MAX_NOTES = 4000

/** Reads GitHub's list of releases, leaving out everything that isn't a complete Memorebble one. */
fun parseReleases(json: String): List<Release> = parse(json, TAG, FILE, Source.DOWNLOADS)

/** The same for the official PebbleOS. */
fun parseOfficialReleases(json: String): List<Release> =
    parse(json, PLAIN_TAG, OFFICIAL_FILE, Source.OFFICIAL_DOWNLOADS)

/** The same for this app. */
fun parseAppReleases(json: String): List<Release> =
    parse(json, PLAIN_TAG, APP_FILE, Source.APP_DOWNLOADS)

private fun parse(json: String, tags: Regex, files: Regex, downloads: String): List<Release> {
    val list = JSONArray(json)
    return (0 until list.length())
        .mapNotNull { parseRelease(list.getJSONObject(it), tags, files, downloads) }
}

private fun parseRelease(json: JSONObject, tags: Regex, files: Regex, downloads: String): Release? {
    val tag = json.optString("tag_name")
    if (json.optBoolean("draft") || !tags.matches(tag)) return null
    val publishedAt = json.optString("published_at").takeIf { it.length == 20 } ?: return null
    val assets = json.optJSONArray("assets") ?: return null
    val file = (0 until assets.length()).map { assets.getJSONObject(it) }
        .singleOrNull { files.matches(it.optString("name")) } ?: return null
    val url = file.optString("browser_download_url")
    val size = file.optLong("size")
    val sha256 = DIGEST.matchEntire(file.optString("digest"))?.groupValues?.get(1) ?: return null
    if (!url.startsWith(downloads, ignoreCase = true)) return null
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
 * The newest release that came out after the installed one, or just the newest if [installed] isn't
 * one of them. Goes by date, which GitHub gives in a form that sorts as text, so version names never
 * have to be compared.
 */
fun pickUpdate(releases: List<Release>, includeTests: Boolean, installed: String?): Release? {
    val installedAt = releases.find { it.tag == installed }?.publishedAt
    return releases.filter { includeTests || !it.isTest }
        .maxByOrNull { it.publishedAt }
        ?.takeIf { installedAt == null || it.publishedAt > installedAt }
}

fun isOfficial(tag: String): Boolean = PLAIN_TAG.matches(tag)

/** Also true for builds that were never released. */
fun isMemorebble(tag: String): Boolean = "-mrl" in tag || "-memorebble" in tag

/** The highest version. Fixes for an older one can come out after a newer one. */
fun pickHighest(releases: List<Release>): Release? =
    releases.filter { !it.isTest }.maxWithOrNull(compareBy(byVersion) { it.tag })

/** The newest version of this app, if it is newer than [installed], such as `0.4.5`. */
fun pickAppUpdate(releases: List<Release>, installed: String): Release? =
    pickHighest(releases)?.takeIf { byVersion.compare(it.tag, "v$installed") > 0 }

private val byVersion = compareBy<String>({ versionPart(it, 1) }, { versionPart(it, 2) }, { versionPart(it, 3) })

private fun versionPart(tag: String, index: Int): Int =
    PLAIN_TAG.matchEntire(tag)?.groupValues?.get(index)?.toInt() ?: 0
