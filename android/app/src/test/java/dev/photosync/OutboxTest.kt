package dev.photosync

import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OutboxTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun image(text: String): () -> InputStream = { text.byteInputStream() }

    @Test fun batchSurvivesRestartWithOrderIdAndMode() {
        val batch = Outbox(tmp.root).add(listOf(image("a"), image("b")))
        assertEquals(null, batch.mode)
        batch.mode = Mode.STORE
        batch.computer = "pc-1"
        val again = Outbox(tmp.root).pending().single()
        assertEquals(batch.id, again.id)
        assertEquals(Mode.STORE, again.mode)
        assertEquals("pc-1", again.computer)
        assertEquals(listOf("a", "b"), again.images.map { it.readText() })
    }

    @Test fun failedCopyLeavesNothing() {
        val outbox = Outbox(tmp.root)
        assertThrows(IOException::class.java) {
            outbox.add(listOf(image("a"), { throw IOException("gone") }))
        }
        assertEquals(0, tmp.root.list()!!.size)
    }

    @Test fun tailscaleRange() {
        fun check(ip: String) = isTailscaleAddress(InetAddress.getByName(ip))
        assertTrue(check("100.64.0.1"))
        assertTrue(check("100.127.255.254"))
        assertFalse(check("100.128.0.1"))
        assertFalse(check("100.63.0.1"))
        assertFalse(check("192.168.1.2"))
    }
}
