package dev.photosync

import java.io.IOException
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URL

enum class Link { CHECKING, CONNECTED, TAILSCALE_OFF, PC_UNREACHABLE }

/** The photo-sync service. Calls block, so keep them off the main thread. */
class Pc(host: String, port: Int) {
    private val base = "http://$host:$port"

    fun check(): Link = when {
        healthy() -> Link.CONNECTED
        !tailscaleUp() -> Link.TAILSCALE_OFF
        else -> Link.PC_UNREACHABLE
    }

    private fun healthy(): Boolean = try {
        val c = open("/health", readTimeout = 4_000)
        try {
            c.responseCode == 200 && c.inputStream.bufferedReader().readText().contains("photo-sync")
        } finally {
            c.disconnect()
        }
    } catch (_: IOException) {
        false
    }

    /**
     * Throws IOException unless the PC confirms the whole batch. [onProgress] gets the share
     * uploaded; at 1 the PC may still be working on it.
     */
    fun send(batch: Batch, mode: Mode, onProgress: (Float) -> Unit = {}) {
        val boundary = "photo-sync-${batch.id}"
        val c = open("/v1/images?mode=${mode.name.lowercase()}", readTimeout = 90_000)
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setChunkedStreamingMode(0)
            c.setRequestProperty("X-Photo-Sync", "1")
            c.setRequestProperty("X-Send-Id", batch.id)
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            c.outputStream.use { out ->
                val images = batch.images
                val total = images.sumOf { it.length() }.coerceAtLeast(1)
                val buffer = ByteArray(64 * 1024)
                var sent = 0L
                for (image in images) {
                    out.write(
                        ("--$boundary\r\nContent-Disposition: form-data; name=\"image\"; " +
                            "filename=\"${image.name}\"\r\n\r\n").toByteArray()
                    )
                    image.inputStream().use { input ->
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            sent += n
                            onProgress(sent.toFloat() / total)
                        }
                    }
                    out.write("\r\n".toByteArray())
                }
                out.write("--$boundary--\r\n".toByteArray())
            }
            if (c.responseCode != 200) {
                val body = c.errorStream?.bufferedReader()?.readText().orEmpty()
                val reason = Regex("\"error\":\"([^\"]*)").find(body)?.groupValues?.get(1)
                throw IOException(reason ?: "PC answered ${c.responseCode}")
            }
        } finally {
            c.disconnect()
        }
    }

    private fun open(path: String, readTimeout: Int): HttpURLConnection =
        (URL(base + path).openConnection() as HttpURLConnection).also {
            it.connectTimeout = 4_000
            it.readTimeout = readTimeout
        }
}

private fun tailscaleUp(): Boolean = try {
    NetworkInterface.getNetworkInterfaces().asSequence()
        .filter { it.isUp && it.name.startsWith("tun") }
        .flatMap { it.inetAddresses.asSequence() }
        .any(::isTailscaleAddress)
} catch (_: IOException) {
    false
}

/** Tailscale gives devices IPv4 addresses in 100.64.0.0/10. */
fun isTailscaleAddress(address: InetAddress): Boolean {
    val b = address.address
    return address is Inet4Address && b[0].toInt() == 100 && (b[1].toInt() and 0xC0) == 64
}
