package io.github.memorebble.updater

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.TimeZone
import java.util.zip.GZIPOutputStream
import javax.imageio.ImageIO

/** Runs the real firmware, when WATCH_EMULATOR names an emulator for this computer. */
class WatchTest {
    private lateinit var watch: Watch
    private val colors = IntArray(Watch.PIXELS)
    private val clips: String? = System.getenv("RECORD_CLIPS")

    @Before
    fun start() {
        assumeTrue(emulator != null)
        // Clips are recorded in the morning, so that all the events are today.
        val toMorning = 10 - (System.currentTimeMillis() / 3_600_000 % 24).toInt()
        val zone = if (clips == null) "Asia/Kolkata" else "GMT%+d".format(toMorning)
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
        val began = System.currentTimeMillis()
        watch = Watch(emulator!!, File("build/watch-test"), ::openWatchFile, ::makePipe)
        if (!watch.waitUntilStarted(20_000)) {
            watch.close()
            fail("it didn't start")
        }
        println("started in ${System.currentTimeMillis() - began} ms")
        settle()
    }

    @After
    fun stop() {
        TimeZone.setDefault(null)
        if (!::watch.isInitialized) return
        watch.close()
        waitFor("it ends") { !watch.alive }
    }

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 8_000
        while (!condition()) {
            assertTrue(what, System.currentTimeMillis() < end)
            Thread.sleep(20)
        }
    }

    /** Waits until the screen stands still, and returns how it looks. */
    private fun settle(name: String? = null): List<Int> {
        var last = System.currentTimeMillis()
        val end = last + 5_000
        while (System.currentTimeMillis().let { it - last < 500 && it < end }) {
            if (watch.readScreen(colors)) last = System.currentTimeMillis()
            Thread.sleep(10)
        }
        if (name != null) {
            val image = BufferedImage(Watch.WIDTH, Watch.HEIGHT, BufferedImage.TYPE_INT_RGB)
            image.setRGB(0, 0, Watch.WIDTH, Watch.HEIGHT, colors, 0, Watch.WIDTH)
            ImageIO.write(image, "png", File("build/screenshots").apply { mkdirs() }.resolve("watch-$name.png"))
        }
        return colors.toList()
    }

    private fun swipe(x: Int, y: Int, toX: Int, toY: Int) {
        watch.touch(x.toFloat(), y.toFloat(), true)
        for (i in 1..10) {
            Thread.sleep(16)
            watch.touch(x + (toX - x) * i / 10f, y + (toY - y) * i / 10f)
        }
        watch.touch(toX.toFloat(), toY.toFloat(), false)
    }

    private fun goHome() = waitFor("back at the watchface") {
        if (watch.atHome != true) watch.press(WatchButton.Back)
        settle()
        watch.atHome == true
    }

    @Test
    fun followsButtonsAndFingers() {
        settle("1-face")
        watch.press(WatchButton.Select)
        waitFor("the menu opens") { watch.atHome == false }
        val menu = settle("2-menu")
        swipe(100, 180, 100, 60)
        val scrolled = settle("3-swiped-up")
        assertFalse("a swipe scrolls", menu == scrolled)
        swipe(100, 60, 100, 180)
        assertEquals("and the other way returns", menu, settle("4-swiped-down"))
        swipe(170, 114, 30, 114)
        assertFalse("a swipe to the left opens", menu == settle("5-swiped-left"))
        swipe(30, 114, 170, 114)
        assertEquals("a swipe to the right goes back", menu, settle("6-swiped-right"))
        watch.touch(100f, 114f, true)
        watch.touch(100f, 114f, false)
        assertFalse("a tap opens", menu == settle("7-tap"))
        goHome()
        val face = settle("10-memorebble-face")
        watch.setMemorebble(false)
        // The watchface changes in the background.
        waitFor("PebbleOS has another watchface") { face != settle("11-pebbleos-face") && watch.atHome == true }
        watch.press(WatchButton.Select)
        waitFor("the menu opens") { watch.atHome == false }
        assertFalse("PebbleOS looks different", menu == settle("8-pebbleos"))
        goHome()
        watch.setMemorebble(true)
        watch.setEvents(LivePreview.EVENTS)
        watch.press(WatchButton.Down)
        waitFor("the timeline opens") { watch.atHome == false }
        settle("9-timeline")
    }

    @Test
    fun turnsDarkAndBack() {
        for (memorebble in listOf(true, false)) {
            val name = if (memorebble) "memorebble" else "pebbleos"
            watch.setMemorebble(memorebble)
            settle()
            watch.press(WatchButton.Select)
            waitFor("the menu opens") { watch.atHome == false }
            val menu = settle()
            watch.setDark(true)
            waitFor("the open menu turns dark") { menu != settle("12-dark-$name") }
            watch.setDark(false)
            waitFor("and light again") { menu == settle() }
            goHome()
        }
    }

    /** Writes the backup clips to the folder that RECORD_CLIPS names. */
    @Test
    fun recordsTheDemo() {
        assumeTrue(clips != null)
        val folder = File(clips!!).apply { mkdirs() }
        for ((memorebble, dark) in listOf(true to false, true to true, false to true, false to false)) {
            watch.setDark(dark)
            watch.setMemorebble(memorebble)
            watch.setEvents(LivePreview.EVENTS)
            settle()
            val times = mutableListOf(System.currentTimeMillis())
            val frames = mutableListOf(colors.copyOf())
            fun record(ms: Long) {
                val end = System.currentTimeMillis() + ms
                while (System.currentTimeMillis() < end) {
                    if (watch.readScreen(colors)) {
                        times += System.currentTimeMillis()
                        frames += colors.copyOf()
                    }
                    Thread.sleep(4)
                }
            }
            for ((pause, button) in LivePreview.DEMO) {
                record(pause)
                watch.press(button)
            }
            record(1_500)
            times += System.currentTimeMillis()
            val file = File(folder, Clip.file(memorebble, dark).substringAfter('/'))
            DataOutputStream(GZIPOutputStream(file.outputStream()).buffered()).use { out ->
                var last = ByteArray(Watch.PIXELS)
                frames.forEachIndexed { i, frame ->
                    val now = ByteArray(Watch.PIXELS) { SCREEN_COLORS.indexOf(frame[it]).toByte() }
                    out.writeShort((times[i + 1] - times[i]).toInt().coerceIn(1, 0xFFFF))
                    out.write(ByteArray(Watch.PIXELS) { (now[it].toInt() xor last[it].toInt()).toByte() })
                    last = now
                }
            }
            println("recorded ${frames.size} frames, ${file.length()} bytes")
        }
    }

    @Test
    fun missesNoTap() {
        watch.press(WatchButton.Select)
        waitFor("the menu opens") { watch.atHome == false }
        val menu = settle()
        repeat(12) {
            watch.touch(100f, 114f, true)
            watch.touch(100f, 114f, false)
            assertFalse("tap $it opens", menu == settle())
            watch.press(WatchButton.Back)
            assertEquals(menu, settle())
        }
    }

    @Test
    fun standsStillWhilePaused() {
        watch.pause()
        settle()
        Thread.sleep(700)
        assertFalse(watch.readScreen(colors))
        watch.resume()
        watch.press(WatchButton.Select)
        waitFor("it goes on") { watch.readScreen(colors) }
    }
}

val emulator = System.getenv("WATCH_EMULATOR")?.let(::File)

fun openWatchFile(name: String) = 
    FileInputStream("${System.getenv("WATCH_FILES") ?: "src/main/assets/watch"}/$name")

fun makePipe(file: File) {
    check(ProcessBuilder("mkfifo", file.path).start().waitFor() == 0)
}
