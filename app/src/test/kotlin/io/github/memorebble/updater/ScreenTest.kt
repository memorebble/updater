package io.github.memorebble.updater

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTest {
    @Test
    fun theWatchIsAboutAsLargeAsARealOne() {
        // Sharp where a whole number for each pixel is close to the real size
        assertEquals(400, screenWidthFor(890, 860, 2.625f))
        assertEquals(600, screenWidthFor(1_190, 1_250, 3.5f))
        // Otherwise that size
        assertEquals(320, screenWidthFor(656, 640, 2f))
        // Larger where there is a lot of room, but not very large
        assertEquals(600, screenWidthFor(2_000, 2_000, 2.2f))
        assertEquals(800, screenWidthFor(9_000, 9_000, 3f))
    }

    @Test
    fun theWatchNeverNeedsMoreRoomThanThereIs() {
        for (density in listOf(1.5f, 2f, 2.625f, 3f, 3.5f, 4f)) for (height in 250..3_000 step 50) {
            val width = screenWidthFor(1_000, height, density)
            assertTrue("$width in $height", width * BODY_HEIGHT <= height + 1 && width * BODY_WIDTH <= 1_000)
        }
    }

    @Test
    fun smoothingOnlyRoundsEdges() {
        val pixels = IntArray(Watch.PIXELS) { if (it % Watch.WIDTH > it / Watch.WIDTH) 1 else 2 }
        val large = IntArray(Watch.PIXELS * 4)
        smooth(pixels, large)
        // A pixel on a slope of steps gives the corner towards the other side to it.
        val at = (40 * Watch.WIDTH * 2) + 40
        val below = at + Watch.WIDTH * 2
        assertEquals(listOf(2, 1, 2, 2), listOf(large[at], large[at + 1], large[below], large[below + 1]))
        // Flat parts stay.
        assertEquals(1, large[Watch.WIDTH * 2 - 1])
        assertEquals(2, large[large.size - Watch.WIDTH * 2])
    }
}
