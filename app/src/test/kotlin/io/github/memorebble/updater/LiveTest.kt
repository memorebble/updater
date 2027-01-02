package io.github.memorebble.updater

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Duration

/** The app with the real firmware running in it, when WATCH_EMULATOR names an emulator. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h860dp-xhdpi")
class LiveTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(object : ExternalResource() {
        val before = Triple(LivePreview.findProgram, LivePreview.makePipe, CheckWorker.github)

        override fun before() {
            assumeTrue(emulator != null)
            WorkManagerTestInitHelper.initializeTestWorkManager(app)
            LivePreview.findProgram = { emulator }
            LivePreview.makePipe = ::makePipe
            CheckWorker.github = object : GitHub() {
                override fun releases() = emptyList<Release>()
                override fun appReleases() = emptyList<Release>()
            }
        }

        override fun after() {
            LivePreview.findProgram = before.first
            LivePreview.makePipe = before.second
            CheckWorker.github = before.third
        }
    }).around(compose)

    private val preview: LivePreview by lazy {
        lateinit var found: LivePreview
        compose.activityRule.scenario.onActivity { found = ViewModelProvider(it)[LivePreview::class.java] }
        found
    }
    private val state get() = preview.state.value

    private fun run(ms: Long) = repeat((ms / 20).toInt()) {
        Thread.sleep(20)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
    }

    private fun runUntil(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 25_000
        while (!condition()) {
            assertTrue(what, System.currentTimeMillis() < end)
            run(20)
        }
    }

    private fun screenshot(name: String) {
        val folder = File("build/screenshots").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap()
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun watch() = compose.onNodeWithContentDescription(
        app.getString(
            R.string.live_preview,
            app.getString(if (state.memorebble) R.string.memorebble else R.string.pebbleos),
        )
    )

    private fun text(id: Int) = compose.onNodeWithText(app.getString(id))

    private fun shown(): Bitmap = state.frame!!.copy(Bitmap.Config.ARGB_8888, false)

    @Test
    fun theUserTakesOverTheDemo() {
        screenshot("20-starting")
        runUntil("the watch starts") { state.phase == PreviewState.Phase.Running }
        assertTrue(state.demo)
        text(R.string.hint_demo).assertExists()
        runUntil("the demo opens the menu") { !state.atHome }
        run(1_200)
        screenshot("21-demo")

        watch().performClick()
        assertFalse(state.demo)
        assertFalse("the first tap opens nothing", state.atHome)
        run(800)
        val menu = shown()
        run(3_000)
        assertTrue("the demo stays stopped", menu.sameAs(shown()))
        text(R.string.hint_app).assertExists()
        watch().performTouchInput { swipeUp(durationMillis = 160) }
        run(1_200)
        assertFalse("a swipe scrolls", menu.sameAs(shown()))
        screenshot("22-in-control")
        watch().performTouchInput { swipeRight(durationMillis = 160) }
        runUntil("a swipe goes back") { state.atHome }
        run(900)
        text(R.string.hint_home).assertExists()
        watch().performTouchInput { swipeUp(durationMillis = 160) }
        runUntil("a swipe opens the timeline") { !state.atHome }
        run(2_500)
        screenshot("23-timeline")

        text(R.string.pebbleos).performClick()
        run(3_500)
        assertFalse(state.memorebble)
        assertFalse("the switch shows the menu", state.atHome)
        assertFalse(state.demo)
        screenshot("24-pebbleos")

        run(20_500)
        assertTrue("left alone, the demo returns", state.demo)
        watch().performTouchInput { down(Offset(50f, 50f)) }
        watch().performTouchInput { up() }
        text(R.string.play_demo).performClick()
        assertTrue(state.demo)
    }

    @Test
    fun theButtonsWork() {
        fun button(name: Int) = compose.onNodeWithContentDescription(app.getString(name))
        runUntil("the watch starts") { state.phase == PreviewState.Phase.Running }
        run(300)
        assertTrue(state.demo && state.atHome)
        button(R.string.button_select).performTouchInput { down(center) }
        button(R.string.button_select).performTouchInput { up() }
        assertFalse(state.demo)
        runUntil("Select opens the menu") { !state.atHome }
        run(1_200)

        button(R.string.button_down).performTouchInput { down(center) }
        run(900)
        val scrolled = shown()
        screenshot("26-button")
        run(900)
        assertFalse("holding Down goes on", scrolled.sameAs(shown()))
        button(R.string.button_down).performTouchInput { up() }
        run(900)
        val stopped = shown()
        run(900)
        assertTrue("until it is let go", stopped.sameAs(shown()))

        button(R.string.button_back).performClick()
        runUntil("Back goes back") { state.atHome }
    }

    @Test
    @Config(qualifiers = "+night")
    fun theWatchIsDarkWhenTheAppIs() {
        fun waitForMenuOn(background: Long) = runUntil("the menu has the right background") {
            !state.atHome && state.frame?.getPixel(2, 150) == background.toInt()
        }
        runUntil("the watch starts") { state.phase == PreviewState.Phase.Running }
        waitForMenuOn(0xFF545454)
        run(600)
        screenshot("25-dark")

        // Android starts the screen again when the phone turns light, but the watch stays.
        RuntimeEnvironment.setQualifiers("+notnight")
        compose.activityRule.scenario.recreate()
        assertEquals(PreviewState.Phase.Running, state.phase)
        waitForMenuOn(0xFFABABAB)
    }

    @Test
    fun theWatchWaitsInTheBackground() {
        runUntil("the watch starts") { state.phase == PreviewState.Phase.Running }
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        run(300)
        val frame = state.frame
        run(3_000)
        assertTrue("it stands still", frame === state.frame)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        runUntil("the demo goes on") { !state.atHome }

        // As Android may do in the background.
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        ProcessHandle.current().children().forEach { it.destroyForcibly() }
        run(300)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        runUntil("a new watch starts") { state.phase == PreviewState.Phase.Starting }
        runUntil("and runs") { state.phase == PreviewState.Phase.Running }

        ProcessHandle.current().children().forEach { it.destroyForcibly() }
        runUntil("without it, the recording shows") { state.phase == PreviewState.Phase.Unavailable }
        text(R.string.hint_recorded).assertExists()
        assertEquals(null, state.frame)
    }
}
