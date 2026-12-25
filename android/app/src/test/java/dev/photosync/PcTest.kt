package dev.photosync

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    private fun Pc.send(batch: Batch, onProgress: (Float) -> Unit = {}) =
        send(batch.id, batch.images, Mode.STORE, onProgress)

    @Test fun unreachableServerFails() {
        val pc = Pc("127.0.0.1", 1)
        assertNotNull(pc.check())
        assertThrows(IOException::class.java) { pc.send(batch(ByteArray(3))) }
    }

    @Test fun talksToRealServer() {
        val port = System.getenv("PHOTO_SYNC_TEST_PORT")?.toInt()
        assumeTrue(port != null)
        val pc = Pc("127.0.0.1", port!!)
        assertNull(pc.check())

        val jpeg = byteArrayOf(-1, -40, -1, -32) + ByteArray(3_000_000) { it.toByte() }
        val good = batch(jpeg, jpeg)
        val progress = mutableListOf<Float>()
        pc.send(good) { progress += it }
        assertEquals(progress.sorted(), progress)
        assertEquals(1f, progress.last())
        pc.send(good) // a retry must not store it again

        // Large enough that the server says no long before the phone has finished sending.
        val refused = assertThrows(Refused::class.java) { pc.send(batch(ByteArray(20_000_000))) }
        assertEquals(Problem.UNSUPPORTED, refused.problem)
    }
}
