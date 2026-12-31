package io.github.memorebble.updater

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.InetAddress
import java.net.InetSocketAddress

class DownloadTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var server: HttpServer
    private var status = 200
    private var body = ByteArray(0)
    private val base get() = "http://127.0.0.1:${server.address.port}"

    @Before
    fun start() {
        server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        server.createContext("/") { exchange ->
            exchange.sendResponseHeaders(status, if (body.isEmpty()) -1 else body.size.toLong())
            exchange.responseBody.use { if (body.isNotEmpty()) it.write(body) }
        }
        server.start()
    }

    @After
    fun stop() = server.stop(0)

    private fun download(served: ByteArray, published: ByteArray = served): Boolean {
        body = served
        val target = folder.root.resolve("firmware.pbz")
        try {
            GitHub(base).download(release(published).copy(url = "$base/file"), target)
            assertArrayEquals(published, target.readBytes())
        } finally {
            assertFalse(folder.root.resolve("firmware.pbz.part").exists())
        }
        return target.exists()
    }

    private fun assertRejected(served: ByteArray, published: ByteArray = served) {
        assertThrows(BadFirmwareException::class.java) { download(served, published) }
        assertFalse(folder.root.resolve("firmware.pbz").exists())
    }

    @Test
    fun keepsAGoodFile() = assertTrue(download(bundle()))

    @Test
    fun rejectsDamagedFiles() {
        val good = bundle()
        assertRejected(good.copyOf(good.size - 1), good)
        assertRejected(good + 0, good)
        assertRejected(good.clone().also { it[40] = (it[40] + 1).toByte() }, good)
        assertRejected("not a zip".toByteArray())
    }

    @Test
    fun rejectsTheWrongFirmware() {
        assertRejected(bundle(hardware = "obelix_pvt2"))
        assertRejected(bundle(type = "recovery"))
        assertRejected(bundle(tag = "v4.48.4"))
        assertRejected(bundle(slots = listOf(0)))
        assertRejected(bundle(declaredSize = 6))
    }

    @Test
    fun readsReleasesAndReportsErrors() {
        body = "[${releaseJson()}]".toByteArray()
        assertEquals(SAMPLE_TAG, GitHub(base).releases().single().tag)
        status = 403
        assertEquals(403, assertThrows(HttpException::class.java) { GitHub(base).releases() }.status)
    }
}
