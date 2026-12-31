package io.github.memorebble.updater

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.FileProvider
import androidx.core.content.res.use
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker.Result
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private class FakeGitHub(
    var json: String = "[]",
    var file: ByteArray = bundle(),
    var error: IOException? = null,
) : GitHub() {
    var downloads = 0
    var official = "[]"

    override fun officialReleases(): List<Release> {
        error?.let { throw it }
        return parseOfficialReleases(official)
    }

    override fun releases(): List<Release> {
        error?.let { throw it }
        return parseReleases(json)
    }

    var app = "[]"

    override fun appReleases(): List<Release> {
        error?.let { throw it }
        return parseAppReleases(app)
    }

    override fun download(
        release: Release, target: File, check: (File) -> Unit, onProgress: (Float) -> Unit,
    ) {
        error?.let { throw it }
        downloads++
        target.writeBytes(file)
        try {
            check(target)
        } catch (e: BadFileException) {
            target.delete()
            throw e
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h860dp-xhdpi")
class AppTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val github = FakeGitHub()
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        override fun before() {
            WorkManagerTestInitHelper.initializeTestWorkManager(app)
            CheckWorker.github = github
            // It remembers the folder of the first test, which each test has its own of.
            val cache = FileProvider::class.java.getDeclaredField("sCache")
            cache.isAccessible = true
            (cache.get(null) as MutableMap<*, *>).clear()
        }
    }).around(compose)

    @Before
    fun installPebbleApp() {
        val component = ComponentName(PebbleApp.PACKAGE, "FileOpenActivity")
        shadowOf(app.packageManager).addActivityIfNotPresent(component)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_VIEW, "application/octet-stream").apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("content")
            },
        )
        shadowOf(app).checkActivities(true)
    }

    private fun text(id: Int, vararg args: Any) = compose.onNodeWithText(app.getString(id, *args))

    private fun tap(id: Int) {
        val node = text(id)
        // What is pinned to the bottom can't be scrolled to.
        if (node.fetchSemanticsNode().inScrollable()) node.performScrollTo()
        node.performClick()
        settle()
    }

    private fun SemanticsNode.inScrollable(): Boolean = generateSequence(parent) { it.parent }
        .any { SemanticsActions.ScrollBy in it.config }

    /** Waits until the background work is over. */
    private fun settle() = compose.waitUntil(10_000) {
        shadowOf(Looper.getMainLooper()).idle()
        listOf(
            app.getString(R.string.checking), app.getString(R.string.downloading),
            app.getString(R.string.app_update_loading, "99.0.0"),
        ).none {
            compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun screenshot(name: String) {
        val folder = File("build/screenshots").apply { mkdirs() }
        compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
            File(folder, "$name.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    private fun openedFile(): Intent? = generateSequence { shadowOf(app).nextStartedActivity }
        .firstOrNull { it.`package` == PebbleApp.PACKAGE }

    private fun check(json: String) {
        settle()
        github.json = json
        tap(R.string.check)
    }

    private fun openSettings() =
        compose.onNodeWithContentDescription(app.getString(R.string.settings)).performClick()

    private fun startInstall() {
        tap(R.string.install)
        tap(R.string.confirm_yes)
    }

    @Test
    fun saysWhenThereIsNoRelease() {
        settle()
        text(R.string.no_release).assertExists()
        screenshot("1-no-release")
    }

    @Test
    fun handsTheFileToThePebbleApp() {
        check("[${releaseJson(github.file, prerelease = false)}]")
        screenshot("2-update")
        tap(R.string.install)
        assertNull(openedFile())
        screenshot("3-confirm")
        tap(R.string.confirm_yes)

        val intent = checkNotNull(openedFile())
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("application/octet-stream", intent.type)
        assertEquals("memorebble_v4.48.5-mrl.14_pvt_both_slots.pbz", intent.data?.lastPathSegment)
        assertEquals(
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
            intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
        assertArrayEquals(
            github.file,
            app.contentResolver.openInputStream(intent.data!!)!!.use { it.readBytes() },
        )
        screenshot("4-result")

        tap(R.string.result_no)
        startInstall()
        assertEquals("the checked file is used again", 1, github.downloads)
        tap(R.string.result_yes)
        text(R.string.up_to_date).assertExists()
        assertEquals(SAMPLE_TAG, Settings(app).installedTag)
        screenshot("6-up-to-date")
    }

    /** Android reads the file, so here it is told what to find in it. */
    private fun offerApp(name: String = app.packageName, version: String = "99.0.0", code: Long = 999) {
        github.file = "app".toByteArray()
        github.app = "[${appJson(github.file)}]"
        val folder = File(app.cacheDir, "app").apply { mkdirs() }
        val info = PackageInfo().apply {
            packageName = name
            versionName = version
            longVersionCode = code
        }
        shadowOf(app.packageManager).setPackageArchiveInfo("$folder/memorebble.apk", info)
        shadowOf(app).checkActivities(false)
    }

    private fun installer(): Intent? = generateSequence { shadowOf(app).nextStartedActivity }
        .firstOrNull { it.type == "application/vnd.android.package-archive" }

    @Test
    fun updatesItself() {
        // The check at the start shouldn't find it yet.
        settle()
        offerApp()
        val firmware = "[${releaseJson(bundle())}]"
        text(R.string.app_update_button).assertDoesNotExist()
        check(firmware)
        text(R.string.app_update, "99.0.0").assertExists()
        screenshot("16-app-update")
        assertEquals("nothing is downloaded by itself", 0, github.downloads)
        tap(R.string.app_update_button)
        val intent = checkNotNull(installer())
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertArrayEquals(
            github.file, app.contentResolver.openInputStream(intent.data!!)!!.use { it.readBytes() },
        )

        openSettings()
        screenshot("17-settings-app-update")
        tap(R.string.app_update_setting)
        checkNotNull(installer())
        assertEquals("the checked file is used again", 1, github.downloads)
        github.app = "[]"
        openSettings()
        tap(R.string.already_installed)
        tap(R.string.check)
        text(R.string.app_update_button).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-night-xhdpi")
    fun showsTheAppUpdateOnASmallDarkScreen() {
        offerApp()
        check("[]")
        screenshot("18-app-update-small-dark")
        github.error = IOException()
        tap(R.string.app_update_button)
        text(R.string.problem_offline).assertExists()
        screenshot("19-app-update-problem")
        github.error = null
        tap(R.string.app_update_button)
        checkNotNull(installer())
        text(R.string.problem_offline).assertDoesNotExist()
    }

    private fun refusesTheAppUpdate() {
        check("[]")
        tap(R.string.app_update_button)
        text(R.string.problem_app_file).assertExists()
        assertNull(installer())
    }

    @Test
    fun neverOpensAnotherApp() {
        offerApp(name = "com.example")
        refusesTheAppUpdate()
    }

    @Test
    fun neverOpensAnotherVersion() {
        offerApp(version = "98.0.0")
        refusesTheAppUpdate()
    }

    @Test
    fun neverOpensAnOlderApp() {
        offerApp(code = 1)
        refusesTheAppUpdate()
    }

    @Test
    fun neverOpensADamagedApp() {
        offerApp()
        github.file = "apq".toByteArray()
        refusesTheAppUpdate()
    }

    @Test
    fun announcesEachAppVersionOnce() {
        offerApp()
        val manager = app.getSystemService(NotificationManager::class.java)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        github.json = "[${releaseJson()}]"
        runWorker()
        assertEquals("one for the firmware, one for the app", 2, shadowOf(manager).size())
        manager.cancelAll()
        runWorker()
        assertEquals(0, shadowOf(manager).size())
    }

    private fun installMemorebble() {
        check("[${releaseJson(github.file)}]")
        text(R.string.go_back).assertDoesNotExist()
        startInstall()
        tap(R.string.result_yes)
        checkNotNull(openedFile())
        github.file = bundle(OFFICIAL_TAG)
        github.official = "[${officialJson()}]"
    }

    @Test
    fun goesBackToTheOfficialFirmware() {
        installMemorebble()
        screenshot("12-installed")
        tap(R.string.go_back)
        text(R.string.go_back_text, OFFICIAL_TAG).assertExists()
        assertEquals("nothing is downloaded before the answer", 1, github.downloads)
        screenshot("13-go-back")
        tap(R.string.cancel)
        text(R.string.up_to_date).assertExists()

        tap(R.string.go_back)
        tap(R.string.confirm_yes)
        assertEquals("normal_obelix_pvt_v4.48.5.pbz", openedFile()?.data?.lastPathSegment)
        text(R.string.result_text, OFFICIAL_TAG).assertExists()
        screenshot("14-went-back")
        // The question is still there after a restart.
        compose.activityRule.scenario.recreate()
        text(R.string.result_text, OFFICIAL_TAG).assertExists()
        tap(R.string.result_no)
        assertEquals(SAMPLE_TAG, Settings(app).installedTag)

        openSettings()
        screenshot("15-settings-installed")
        tap(R.string.go_back)
        tap(R.string.confirm_yes)
        tap(R.string.result_yes)
        assertNull(Settings(app).installedTag)
        text(R.string.go_back).assertDoesNotExist()
        text(R.string.ready, SAMPLE_TAG).assertExists()
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        runWorker()
        assertEquals(0, shadowOf(app.getSystemService(NotificationManager::class.java)).size())
    }

    @Test
    fun explainsWhenTheOfficialFirmwareCantBeHad() {
        installMemorebble()
        github.official = "[]"
        tap(R.string.go_back)
        text(R.string.problem_answer).assertExists()
        github.error = IOException()
        tap(R.string.go_back)
        text(R.string.problem_offline).assertExists()
        github.error = null
        github.official = "[${officialJson()}]"
        github.file = bundle()
        tap(R.string.go_back)
        tap(R.string.confirm_yes)
        text(R.string.problem_file).assertExists()
        assertNull(openedFile())
        assertEquals(SAMPLE_TAG, Settings(app).installedTag)
    }

    private fun watch(memorebble: Boolean, live: Boolean) = compose.onNodeWithContentDescription(
        app.getString(
            if (live) R.string.live_preview else R.string.recorded_preview,
            app.getString(if (memorebble) R.string.memorebble else R.string.pebbleos),
        )
    )

    /** Lets a recording load and run for a while. */
    private fun play(ms: Long) = repeat(20) {
        Thread.sleep(20)
        compose.mainClock.advanceTimeBy(ms / 20)
    }


    private fun preview(): LivePreview {
        lateinit var found: LivePreview
        compose.activityRule.scenario.onActivity { found = ViewModelProvider(it)[LivePreview::class.java] }
        return found
    }

    @Test
    fun showsARecordingWhereTheWatchCantRun() {
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            preview().state.value.phase == PreviewState.Phase.Unavailable
        }
        watch(memorebble = true, live = false).assertExists()
        text(R.string.hint_recorded).assertExists()
        play(3_000)
        screenshot("7-recording")
        tap(R.string.pebbleos)
        watch(memorebble = false, live = false).assertExists()
        play(3_000)
        screenshot("8-recording-pebbleos")
    }

    @Test
    @Config(qualifiers = "+night")
    fun theSplashScreenIsDarkInTheDark() {
        val color = compose.activity.theme.obtainStyledAttributes(intArrayOf(android.R.attr.windowBackground))
            .use { it.getColor(0, 0) }
        assertEquals(0xFF141416.toInt(), color)
    }

    @Test
    fun recordingsAreWhole() {
        val colors = IntArray(Watch.PIXELS)
        for (memorebble in listOf(true, false)) {
            val durations = Clip(app.assets.open(Clip.file(memorebble))).use { clip ->
                generateSequence { clip.next(colors) }.toList()
            }
            assertTrue(durations.size > 50)
            assertTrue(durations.sum() in 15_000..30_000)
        }
    }

    @Test
    @Config(qualifiers = "w640dp-h320dp-land-night")
    fun staysUsableOnALowDarkScreen() {
        check("[${releaseJson(github.file)}]")
        screenshot("11-low-dark")
        startInstall()
        text(R.string.result_yes).assertExists()
    }

    @Test
    fun neverOpensABadFile() {
        check("[${releaseJson(github.file)}]")
        github.file = "damaged".toByteArray()
        startInstall()
        text(R.string.problem_file).assertExists()
        assertNull(openedFile())
        screenshot("5-bad-file")
    }

    @Test
    fun explainsWhenThePebbleAppIsMissing() {
        shadowOf(app.packageManager).removeActivity(ComponentName(PebbleApp.PACKAGE, "FileOpenActivity"))
        check("[${releaseJson(github.file)}]")
        startInstall()
        text(R.string.problem_no_app).assertExists()
        text(R.string.install).assertExists()
    }

    @Test
    fun explainsNetworkProblems() {
        settle()
        github.error = IOException()
        tap(R.string.check)
        text(R.string.problem_offline).assertExists()
        github.error = HttpException(403)
        tap(R.string.check)
        text(R.string.problem_busy).assertExists()
        github.error = null
        check("{}")
        text(R.string.problem_answer).assertExists()
    }

    @Test
    fun showsTestVersionsOnlyWhenAsked() {
        check("[${releaseJson(prerelease = true)}]")
        text(R.string.no_release).assertExists()
        openSettings()
        screenshot("9-settings")
        text(R.string.already_installed).assertDoesNotExist()
        tap(R.string.include_tests)
        screenshot("10-settings-tests")
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        text(R.string.test_version).assertExists()
        openSettings()
        tap(R.string.already_installed)
        text(R.string.up_to_date).assertExists()
    }

    @Test
    fun linksToThePrivacyPolicyAndTheSource() {
        settle()
        openSettings()
        shadowOf(app).clearNextStartedActivities()
        // Without a browser, a tap does nothing.
        text(R.string.privacy).performScrollTo().performClick()
        compose.waitForIdle()
        assertNull(shadowOf(app).nextStartedActivity)
        shadowOf(app).checkActivities(false)
        for ((title, link) in listOf(R.string.privacy to Source.PRIVACY, R.string.source to Source.CODE)) {
            text(title).performScrollTo().performClick()
            compose.waitForIdle()
            assertEquals(link, shadowOf(app).nextStartedActivity?.dataString)
        }
    }

    private fun runWorker(attempt: Int = 0): Result = runBlocking {
        TestListenableWorkerBuilder<CheckWorker>(app as Context)
            .setRunAttemptCount(attempt).build().doWork()
    }

    @Test
    fun announcesEachReleaseOnce() {
        val manager = app.getSystemService(NotificationManager::class.java)
        github.json = "[${releaseJson()}]"
        assertEquals(Result.success(), runWorker())
        assertEquals("not without permission", 0, shadowOf(manager).size())

        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        runWorker()
        assertEquals(1, shadowOf(manager).size())
        manager.cancelAll()
        runWorker()
        assertEquals(0, shadowOf(manager).size())
    }

    @Test
    fun dailyCheckSurvivesProblems() {
        github.error = IOException()
        assertEquals(Result.retry(), runWorker())
        assertEquals(Result.success(), runWorker(attempt = 3))
        github.error = null
        github.json = "nonsense"
        assertEquals(Result.success(), runWorker())
    }
}
