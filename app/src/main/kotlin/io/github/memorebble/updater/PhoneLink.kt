package io.github.memorebble.updater

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32

/**
 * The part of the Pebble app that the previewed watch needs. Its messages share the watch's console
 * with text, in frames of ESC _ channel base64(number, content, CRC) ESC \.
 */
class PhoneLink(
    private val input: InputStream,
    private val output: OutputStream,
    /** Called with each app or watchface that starts. */
    private val onApp: (UUID) -> Unit,
) {
    private val acknowledged = LinkedBlockingQueue<Int>()
    private val opened = LinkedBlockingQueue<Unit>()
    private var number = 0
    private var lastReceived = 0
    private val messages = ByteArrayOutputStream()

    /** Reads until the link is [closed]. */
    fun read(closed: () -> Boolean) {
        val frame = ByteArrayOutputStream()
        var inFrame = false
        var escaped = false
        while (true) {
            val byte = input.read()
            if (byte < 0 || closed()) return
            when {
                escaped && byte == '_'.code -> { inFrame = true; frame.reset() }
                escaped && byte == '\\'.code && inFrame -> { inFrame = false; receive(frame.toByteArray()) }
                byte != ESC && inFrame -> if (frame.size() < MAX_FRAME) frame.write(byte) else inFrame = false
            }
            escaped = byte == ESC
        }
    }

    private fun receive(frame: ByteArray) {
        if (frame.isEmpty()) return
        val channel = frame[0].toInt().toChar()
        val body = try {
            Base64.getDecoder().decode(frame.copyOfRange(1, frame.size))
        } catch (_: IllegalArgumentException) {
            return
        }
        if (body.size < 5) return
        val content = body.copyOf(body.size - 4)
        val crc = ByteBuffer.wrap(body, body.size - 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt()
        if (crc != crc(channel, content)) return
        val received = content[0].toInt() and 0xFF
        if (channel == ACK) {
            if (content.size > 1) acknowledged.offer(content[1].toInt() and 0xFF)
            return
        }
        if (received != 0) {
            write(ACK, 0, byteArrayOf(received.toByte()))
            // A repeated frame is one whose acknowledgment got lost.
            if (received == lastReceived) return
            lastReceived = received
        }
        if (channel != PEBBLE || content.size < 2) return
        when (content[1].toInt()) {
            OPEN -> opened.offer(Unit)
            DATA -> {
                messages.write(content, 2, content.size - 2)
                handleMessages()
            }
        }
    }

    private fun handleMessages() {
        var rest = ByteBuffer.wrap(messages.toByteArray())
        while (rest.remaining() >= 4) {
            val size = rest.getShort(rest.position()).toInt() and 0xFFFF
            if (rest.remaining() < size + 4) break
            val endpoint = rest.getShort(rest.position() + 2).toInt() and 0xFFFF
            val start = rest.position() + 4
            if (endpoint == APP_RUN_STATE && size >= 17 && rest.get(start).toInt() == STARTED) {
                onApp(UUID(rest.getLong(start + 1), rest.getLong(start + 9)))
            }
            rest.position(start + size)
        }
        val left = ByteArray(rest.remaining()).also { rest.get(it) }
        messages.reset()
        messages.write(left)
    }

    /** Connects once the watch has started, or returns false if it ended. */
    fun open(timeoutMs: Long, alive: () -> Boolean): Boolean {
        val end = System.nanoTime() + timeoutMs * 1_000_000
        while (alive() && System.nanoTime() < end) {
            write(PEBBLE, 0, byteArrayOf(OPEN.toByte()))
            if (opened.poll(250, TimeUnit.MILLISECONDS) != null) {
                // An Android phone that supports everything, and a question for the running app.
                send(PHONE_VERSION, HELLO)
                send(APP_RUN_STATE, byteArrayOf(3) + ByteArray(16))
                return true
            }
        }
        return false
    }

    fun set(setting: String, value: Byte) =
        insert(SETTINGS, setting.toByteArray() + 0, byteArrayOf(value))

    /** Starts an app or watchface. A watchface also becomes the one the watch goes back to. */
    fun launch(app: UUID) = send(
        APP_RUN_STATE,
        ByteBuffer.allocate(17).put(START)
            .putLong(app.mostSignificantBits).putLong(app.leastSignificantBits).array(),
    )

    /** Gives the watch the phone's time, in its time zone. */
    fun setTime() {
        val now = System.currentTimeMillis()
        val zone = TimeZone.getDefault()
        val name = zone.id.toByteArray().let { it.copyOf(it.size.coerceAtMost(31)) }
        send(
            TIME,
            ByteBuffer.allocate(8 + name.size)
                .put(3).putInt((now / 1000).toInt())
                .putShort((zone.getOffset(now) / 60_000).toShort())
                .put(name.size.toByte()).put(name).array(),
        )
    }

    /** Puts an event of the calendar in the timeline. [start] is in seconds since 1970. */
    fun setEvent(id: Int, start: Long, minutes: Int, title: String, place: String?) {
        val attributes = listOfNotNull(TITLE to title, place?.let { LOCATION to it })
            .map { (attribute, text) -> attribute to text.toByteArray() }
        val size = attributes.sumOf { it.second.size + 3 }
        val key = ByteBuffer.allocate(16).putLong(EVENTS).putLong(id.toLong()).array()
        val event = ByteBuffer.allocate(46 + size).order(ByteOrder.LITTLE_ENDIAN)
            .put(key).put(CALENDAR)
            .putInt(start.toInt()).putShort(minutes.toShort())
            .put(2) // a pin
            .putShort(1) // visible
            .put(2) // with the layout of an event
            .putShort(size.toShort()).put(attributes.size.toByte()).put(0)
        for ((attribute, text) in attributes) {
            event.put(attribute).putShort(text.size.toShort()).put(text)
        }
        insert(PINS, key, event.array())
    }

    private fun insert(database: Int, key: ByteArray, value: ByteArray) = send(
        BLOB_DB,
        ByteBuffer.allocate(7 + key.size + value.size).order(ByteOrder.LITTLE_ENDIAN)
            .put(1).putShort(1).put(database.toByte())
            .put(key.size.toByte()).put(key)
            .putShort(value.size.toShort()).put(value).array(),
    )

    private fun send(endpoint: Int, content: ByteArray) {
        val message = ByteBuffer.allocate(4 + content.size)
            .putShort(content.size.toShort()).putShort(endpoint.toShort()).put(content).array()
        // Every message here fits in one frame.
        number = number % 255 + 1
        acknowledged.clear()
        repeat(5) {
            write(PEBBLE, number, byteArrayOf(DATA.toByte()) + message)
            while (true) {
                val answer = acknowledged.poll(1, TimeUnit.SECONDS) ?: break
                if (answer == number) return
            }
        }
        throw IOException("The watch doesn't answer")
    }

    private fun write(channel: Char, number: Int, content: ByteArray) {
        val body = byteArrayOf(number.toByte()) + content
        val crc = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(crc(channel, body))
        val frame = byteArrayOf(ESC.toByte(), '_'.code.toByte(), channel.code.toByte()) +
            Base64.getEncoder().encode(body + crc.array()) + byteArrayOf(ESC.toByte(), '\\'.code.toByte())
        synchronized(output) {
            output.write(frame)
            output.flush()
        }
    }

    private fun crc(channel: Char, body: ByteArray) =
        CRC32().apply { update(channel.code); update(body) }.value.toInt()

    private companion object {
        const val ESC = 0x1B
        const val MAX_FRAME = 1024
        const val PEBBLE = 'P'
        const val ACK = 'A'
        const val DATA = 1
        const val OPEN = 2

        const val TIME = 11
        const val PHONE_VERSION = 0x11
        const val APP_RUN_STATE = 0x34
        const val STARTED = 1
        const val START: Byte = 1
        const val BLOB_DB = 0xB1DB
        const val PINS = 1
        const val SETTINGS = 12

        const val TITLE: Byte = 1
        const val LOCATION: Byte = 11
        const val EVENTS = 0x4D656D6F72656262

        val HELLO = byteArrayOf(1, -1, -1, -1, -1, -128, 0, 0, 0, 0, 0, 0, 2, 2, 3, 0, 0) +
            ByteArray(8) { -1 }

        /** What the Pebble app gives as the source of events. */
        val CALENDAR: ByteArray = UUID.fromString("6c6c6fc2-1912-4d25-8396-3547d1dfac5b").let {
            ByteBuffer.allocate(16)
                .putLong(it.mostSignificantBits).putLong(it.leastSignificantBits).array()
        }
    }
}
