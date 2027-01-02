package io.github.memorebble.updater

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    private fun parse(vararg json: String) = parseReleases(json.joinToString(",", "[", "]"))

    @Test
    fun readsARelease() {
        val release = parse(releaseJson(prerelease = true)).single()
        assertEquals(SAMPLE_TAG, release.tag)
        assertEquals("Smaller cards.\nNew timeline.", release.notes)
        assertTrue(release.isTest)
    }

    @Test
    fun readsOldAndNewVersionNames() {
        val tags = listOf("v4.48.5-mrl.14", "v4.48.5-mrl", "v4.48.5-memorebble.13", "v4.48.5-memorebble")
        assertEquals(tags, parse(*tags.map { releaseJson(tag = it) }.toTypedArray()).map { it.tag })
    }

    @Test
    fun ignoresEverythingElse() {
        assertEquals(
            emptyList<Release>(),
            parse(
                releaseJson(tag = "v4.48.4"),
                releaseJson(tag = "v4.48.4-rc1"),
                releaseJson(tag = "v4.48.5-mrlx"),
                releaseJson(draft = true),
                releaseJson(name = "normal_obelix_pvt_v4.48.4.pbz"),
                releaseJson(name = "memorebble_v4.48.5_pvt2_both_slots.pbz"),
                releaseJson(url = "https://example.com/memorebble_v4.48.5_pvt_both_slots.pbz"),
                releaseJson(url = Source.DOWNLOADS.replace("https", "http") + "x"),
                releaseJson(digest = "null"),
                releaseJson(size = 0),
                releaseJson(size = Source.MAX_FILE_BYTES + 1),
            ),
        )
        assertEquals(emptyList<Release>(), parse())
    }

    @Test
    fun picksTheHighestOfficialVersion() {
        fun official(vararg json: String) = parseOfficialReleases(json.joinToString(",", "[", "]"))
        val all = official(
            officialJson(tag = "v4.48.5"),
            officialJson(tag = "v4.48.10"),
            officialJson(tag = "v4.9.99"),
            officialJson(tag = "v4.50.0", prerelease = true),
            releaseJson(),
            officialJson(tag = "v4.49.0-rc1"),
            releaseJson(tag = "v4.49.1", url = "https://example.com/x", name = "normal_obelix_pvt_v4.49.1.pbz"),
            releaseJson(tag = "v4.49.2", url = Source.OFFICIAL_DOWNLOADS, name = "normal_obelix_pvt_v4.49.2_slot0.pbz"),
            releaseJson(tag = "v4.49.3", url = Source.OFFICIAL_DOWNLOADS, name = "normal_obelix_pvt2_v4.49.3.pbz"),
            releaseJson(tag = "v4.49.4", url = Source.OFFICIAL_DOWNLOADS, name = "recovery_obelix_pvt_v4.49.4.pbz"),
        )
        assertEquals(listOf("v4.48.5", "v4.48.10", "v4.9.99", "v4.50.0"), all.map { it.tag })
        assertEquals("v4.48.10", pickHighest(all)?.tag)
        assertNull(pickHighest(emptyList()))
    }

    @Test
    fun updatesTheAppOnlyToANewerVersion() {
        val file = ByteArray(3)
        val all = parseAppReleases(
            listOf(
                appJson(file, "0.4.9"),
                appJson(file, "0.4.10"),
                appJson(file, "0.5.0", prerelease = true),
                releaseJson(tag = "v0.6.0", url = Source.APP_DOWNLOADS, name = "memorebble-0.6.0.apk"),
                releaseJson(tag = "v0.6.1", url = Source.DOWNLOADS, name = "memorebble.apk"),
            ).joinToString(",", "[", "]")
        )
        assertEquals("0.4.10", pickAppUpdate(all, "0.4.9")?.version)
        assertNull(pickAppUpdate(all, "0.4.10"))
        assertNull(pickAppUpdate(all, "0.5.0"))
        assertNull(pickAppUpdate(emptyList(), "0.4.9"))
    }

    @Test
    fun rejectsAnswersThatAreNotAList() {
        assertThrows(JSONException::class.java) { parseReleases("{\"message\": \"no\"}") }
        assertThrows(JSONException::class.java) { parseReleases("<html>") }
    }

    @Test
    fun picksTheNewestByDate() {
        val old = releaseJson(tag = "v4.48.99-memorebble", publishedAt = "2026-12-27T10:00:00Z")
        val new = releaseJson(publishedAt = "2026-12-28T10:00:00Z")
        val test = releaseJson(
            tag = "v4.49.0-mrl.20", publishedAt = "2026-12-29T10:00:00Z", prerelease = true,
        )
        val all = parse(old, test, new)
        assertEquals(SAMPLE_TAG, pickUpdate(all, false, null)?.tag)
        assertEquals("v4.49.0-mrl.20", pickUpdate(all, true, null)?.tag)
        assertNull(pickUpdate(all, false, SAMPLE_TAG))
        // Going back to stable versions only never offers an older one.
        assertNull(pickUpdate(all, false, "v4.49.0-mrl.20"))
        assertEquals("a build that was never released", SAMPLE_TAG, pickUpdate(all, false, "v4.48.5-mrl.14a-dirty")?.tag)
        assertNull(pickUpdate(emptyList(), true, null))
    }
}
