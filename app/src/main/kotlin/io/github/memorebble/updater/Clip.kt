package io.github.memorebble.updater

import java.io.Closeable
import java.io.DataInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

/** A recording of the demo, for phones that can't run the watch. */
class Clip(input: InputStream) : Closeable {
    private val input = DataInputStream(GZIPInputStream(input).buffered())
    private val frame = ByteArray(Watch.PIXELS)
    private val change = ByteArray(Watch.PIXELS)

    /** Copies the next frame into [colors] and returns how many ms it shows, or null at the end. */
    fun next(colors: IntArray): Long? {
        // Each frame is its duration and its difference from the frame before.
        val high = input.read()
        if (high < 0) return null
        val duration = (high shl 8) or input.readUnsignedByte()
        input.readFully(change)
        for (i in frame.indices) {
            frame[i] = (frame[i].toInt() xor change[i].toInt()).toByte()
            colors[i] = SCREEN_COLORS[frame[i].toInt() and 0x3F]
        }
        return duration.toLong()
    }

    override fun close() = input.close()

    companion object {
        fun file(memorebble: Boolean, dark: Boolean) =
            "clips/${if (memorebble) "memorebble" else "pebbleos"}${if (dark) "-dark" else ""}.clip"
    }
}
