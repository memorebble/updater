package io.github.memorebble.updater

import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteOrder
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.zip.GZIPInputStream
import kotlin.concurrent.thread

/**
 * An emulated Pebble Time 2 running the firmware: a program of its own, given files in [folder].
 * What it is told is done in order, off the calling thread.
 */
class Watch(
    program: File,
    private val folder: File,
    open: (String) -> InputStream,
    makePipe: (File) -> Unit,
) : Closeable {
    private val process: Process
    private val console: RandomAccessFile
    private val answers: RandomAccessFile
    private val screen: MappedByteBuffer
    private val link: PhoneLink
    private val work = Executors.newSingleThreadExecutor { thread(start = false, block = it::run) }
    private var seen = 0
    private var downAt = 0L

    @Volatile
    private var app: UUID? = null

    @Volatile
    private var closed = false

    /** Whether a watchface is showing, or null before the watch says so. */
    val atHome get() = app?.let { it in WATCHFACES }
    val alive get() = process.isAlive

    init {
        folder.deleteRecursively()
        if (!folder.mkdirs()) throw IOException("No room for the watch")
        for (name in listOf("firmware", "flash")) {
            GZIPInputStream(open("$name.z")).use { from ->
                File(folder, name).outputStream().use { from.copyTo(it, 1 shl 16) }
            }
        }
        val shared = RandomAccessFile(File(folder, "screen"), "rw")
        screen = shared.use {
            it.setLength(4L + PIXELS)
            it.channel.map(FileChannel.MapMode.READ_WRITE, 0, 4L + PIXELS)
        }
        screen.order(ByteOrder.LITTLE_ENDIAN)
        val pipes = listOf("console.in", "console.out").map { File(folder, it).also(makePipe) }
        // Opened for both, so that this doesn't wait for the other side.
        console = RandomAccessFile(pipes[0], "rw")
        answers = RandomAccessFile(pipes[1], "rw")
        process = ProcessBuilder(
            program.path,
            "-machine", "pebble,psram-size=0x1000000", "-cpu", "cortex-m33", "-m", "524288B",
            "-kernel", "firmware", "-drive", "if=mtd,format=raw,file=flash",
            "-display", "none", "-monitor", "none", "-qmp", "stdio",
            "-serial", "null", "-serial", "null",
            "-chardev", "pipe,id=console,path=console", "-serial", "chardev:console",
        ).directory(folder).redirectError(File(folder, "errors")).apply {
            environment()["PBL_SCREEN"] = "screen"
            environment()["TMPDIR"] = folder.path
        }.start()
        link = PhoneLink(
            FileInputStream(answers.fd).buffered(), FileOutputStream(console.fd),
        ) { app = it }
        background { answers.use { link.read { closed } } }
        // Its answers have to be read, or it stops at some point.
        background { process.inputStream.use { it.copyTo(NoOutput) } }
        control("""{"execute":"qmp_capabilities"}""")
    }

    private fun background(block: () -> Unit) = thread(isDaemon = true) {
        try {
            block()
        } catch (_: IOException) {
            // It was closed.
        }
    }

    /** Waits until the watch shows its watchface, or returns false. */
    fun waitUntilStarted(timeoutMs: Long): Boolean {
        val end = System.nanoTime() + timeoutMs * 1_000_000
        try {
            if (!link.open(timeoutMs) { alive }) return false
            link.setTime()
            // The watchface that opens next should already use it.
            Thread.sleep(300)
        } catch (_: IOException) {
            return false
        }
        while (atHome != true || screen.getInt(0) == 0) {
            if (!alive || System.nanoTime() > end) return false
            // A new watch starts in the menu.
            if (atHome == false) press(WatchButton.Back)
            Thread.sleep(500)
        }
        return true
    }

    private fun later(block: () -> Unit) = try {
        work.execute {
            try {
                block()
            } catch (_: IOException) {
                // It ended, which [alive] tells.
            } catch (_: InterruptedException) {
                // It is being closed.
            }
        }
    } catch (_: RejectedExecutionException) {
        // It was closed.
    }

    private fun control(command: String) {
        process.outputStream.write((command + "\n").toByteArray())
        process.outputStream.flush()
    }

    private fun send(vararg events: String) = control(
        """{"execute":"input-send-event","arguments":{"events":[${events.joinToString(",")}]}}"""
    )

    fun press(button: WatchButton) = later {
        fun key(down: Boolean) = send(
            """{"type":"key","data":{"down":$down,"key":{"type":"qcode","data":"${button.key}"}}}"""
        )
        key(true)
        Thread.sleep(60)
        key(false)
    }

    /** Moves the finger to a pixel of the watch, putting it [down] or lifting it when that is given. */
    fun touch(x: Float, y: Float, down: Boolean? = null) = later {
        fun axis(name: String, at: Float, size: Int): String {
            val value = ((at.coerceIn(0f, size - 1f) + .5f) * 0x7FFF / size).toInt()
            return """{"type":"abs","data":{"axis":"$name","value":$value}}"""
        }
        send(axis("x", x, WIDTH), axis("y", y, HEIGHT))
        if (down == true) downAt = System.nanoTime()
        // The watch looks for fingers now and then, and would miss a very short tap.
        if (down == false) Thread.sleep((50 - (System.nanoTime() - downAt) / 1_000_000).coerceAtLeast(0))
        if (down != null) send("""{"type":"btn","data":{"button":"left","down":$down}}""")
    }

    /** Shows Memorebble, or PebbleOS as it is without it. The watch has to be [atHome]. */
    fun setMemorebble(on: Boolean) = later {
        link.set("interface", if (on) 2 else 0)
        val watchface = if (on) OUTLINE else TICTOC
        if (app == watchface) return@later
        link.launch(watchface)
        val end = System.nanoTime() + 3_000_000_000
        while (app != watchface && alive && System.nanoTime() < end) Thread.sleep(20)
        // It takes over the screen.
        Thread.sleep(600)
    }

    /** Fills the timeline from now on. */
    fun setEvents(events: List<Event>) = later {
        val now = System.currentTimeMillis() / 1000
        events.forEachIndexed { index, event ->
            link.setEvent(index, now + event.inMinutes * 60, event.minutes, event.title, event.place)
        }
    }

    fun pause() = later { control("""{"execute":"stop"}""") }

    fun resume() = later {
        control("""{"execute":"cont"}""")
        // Its clock stood still too.
        link.setTime()
    }

    /** Copies the screen into [colors] if it changed since the last time. */
    fun readScreen(colors: IntArray): Boolean {
        val count = screen.getInt(0)
        // Odd while it is being drawn.
        if (count == seen || count and 1 != 0) return false
        val pixels = ByteArray(PIXELS)
        screen.duplicate().apply { position(4) }.get(pixels)
        if (screen.getInt(0) != count) return false
        seen = count
        for (i in 0 until PIXELS) colors[i] = COLORS[pixels[i].toInt() and 0x3F]
        return true
    }

    override fun close() {
        if (closed) return
        work.shutdownNow()
        process.destroyForcibly()
        console.close()
        closed = true
        // The reader waits for more, as this side has the pipe open too.
        answers.write(0)
    }

    class Event(val inMinutes: Int, val minutes: Int, val title: String, val place: String?)

    companion object {
        const val WIDTH = 200
        const val HEIGHT = 228
        const val PIXELS = WIDTH * HEIGHT

        /** The colours as the watch stores them, two bits for each part. */
        val COLORS = IntArray(64) {
            (0xFF shl 24) or (((it shr 4) and 3) * 85 shl 16) or (((it shr 2) and 3) * 85 shl 8) or
                ((it and 3) * 85)
        }

        /** The watchface that new watches start with, in Memorebble and in PebbleOS. */
        private val OUTLINE = UUID.fromString("edf2800d-7933-4a53-875b-eb453f948323")
        private val TICTOC = UUID.fromString("8f3c8686-31a1-4f5f-91f5-01600c9bdc59")
        private val KICKSTART = UUID.fromString("3af858c3-16cb-4561-91e7-f1ad2df8725f")

        /** The ones that come with the firmware. */
        private val WATCHFACES = setOf(OUTLINE, TICTOC, KICKSTART)
    }
}

private object NoOutput : OutputStream() {
    override fun write(byte: Int) = Unit
    override fun write(bytes: ByteArray, from: Int, size: Int) = Unit
}

enum class WatchButton(val key: String) { Back("left"), Up("up"), Select("right"), Down("down") }
