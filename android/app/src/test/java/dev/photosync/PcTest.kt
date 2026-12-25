package dev.photosync

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Runs against a real server when PHOTO_SYNC_TEST_PORT names one on localhost; see README. */
class PcTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun batch(vararg contents: ByteArray) =
        Outbox(tmp.root).add(contents.map { bytes -> { bytes.inputStream() } })

    @Test fun unreachableServerFails() {
        val pc = Pc("127.0.0.1", 1)
        assertNotEquals(Link.CONNECTED, pc.check())
        assertThrows(IOException::class.java) { pc.send(batch(ByteArray(3)), Mode.STORE) }
    }

    @Test fun talksToRealServer() {
        val port = System.getenv("PHOTO_SYNC_TEST_PORT")?.toInt()
        assumeTrue(port != null)
        val pc = Pc("127.0.0.1", port!!)
        assertEquals(Link.CONNECTED, pc.check())

        val jpeg = byteArrayOf(-1, -40, -1, -32) + ByteArray(3_000_000) { it.toByte() }
        val good = batch(jpeg, jpeg)
        val progress = mutableListOf<Float>()
        pc.send(good, Mode.STORE) { progress += it }
        assertEquals(progress.sorted(), progress)
        assertEquals(1f, progress.last())
        pc.send(good, Mode.STORE) // a retry must not store it again

        val refused = assertThrows(IOException::class.java) {
            pc.send(batch("not an image".toByteArray()), Mode.STORE)
        }
        assertEquals("not a supported image", refused.message)
    }
}
