package io.github.memorebble.updater

import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

const val SAMPLE_TAG = "v4.48.5-mrl.14"

fun bundle(
    tag: String = SAMPLE_TAG,
    hardware: String = Source.HARDWARE,
    type: String = "normal",
    slots: List<Int> = listOf(0, 1),
    declaredSize: Int = 5,
): ByteArray {
    val bytes = ByteArrayOutputStream()
    ZipOutputStream(bytes).use { zip ->
        for (slot in slots) {
            fun add(name: String, text: String) {
                zip.putNextEntry(ZipEntry("slot$slot/$name"))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            add("pebbleos.bin", "image")
            add("system_resources.pbpack", "pack")
            add(
                "manifest.json",
                """{"firmware": {"name": "pebbleos.bin", "type": "$type", "hwrev": "$hardware",
                "size": $declaredSize, "versionTag": "$tag", "slot": $slot},
                "resources": {"name": "system_resources.pbpack", "size": 4}}""",
            )
        }
    }
    return bytes.toByteArray()
}

fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

fun releaseJson(
    file: ByteArray = bundle(),
    tag: String = SAMPLE_TAG,
    publishedAt: String = "2026-12-28T10:00:00Z",
    prerelease: Boolean = false,
    draft: Boolean = false,
    name: String = "memorebble_v4.48.5-mrl.14_pvt_both_slots.pbz",
    url: String = "${Source.DOWNLOADS}$tag/$name",
    digest: String = "\"sha256:${sha256(file)}\"",
    size: Long = file.size.toLong(),
) = """{"tag_name": "$tag", "draft": $draft, "prerelease": $prerelease,
    "published_at": "$publishedAt", "body": "Smaller cards.\nNew timeline.", "assets": [
    {"name": "$name", "size": $size, "digest": $digest, "browser_download_url": "$url"},
    {"name": "notes.txt", "size": 3, "digest": null, "browser_download_url": "x"}]}"""

const val OFFICIAL_TAG = "v4.48.5"

fun officialJson(file: ByteArray = bundle(OFFICIAL_TAG), tag: String = OFFICIAL_TAG, prerelease: Boolean = false) =
    releaseJson(
        file, tag, prerelease = prerelease, name = "normal_obelix_pvt_$tag.pbz",
        url = "${Source.OFFICIAL_DOWNLOADS}$tag/normal_obelix_pvt_$tag.pbz",
    )

fun appJson(file: ByteArray, version: String = "99.0.0", prerelease: Boolean = false) = releaseJson(
    file, "v$version", prerelease = prerelease, name = "memorebble.apk",
    url = "${Source.APP_DOWNLOADS}v$version/memorebble.apk",
)

fun release(file: ByteArray = bundle()) = parseReleases("[${releaseJson(file)}]").single()
