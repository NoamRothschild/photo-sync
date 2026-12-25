package dev.photosync

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URL

const val MAX_IMAGE_BYTES = 64L shl 20

/** The computer answered, and said no. */
class Refused(val problem: Problem) : IOException(problem.name)

/** The photo-sync service on a computer. Calls block, so keep them off the main thread. */
class Pc(host: String, port: Int) {
    constructor(computer: Computer) : this(computer.host, computer.port)

    private val base = "http://$host:$port"

    /** What is wrong with the connection, or null if it works. */
    fun check(): Problem? = try {
        val c = open("/health", readTimeout = 4_000)
        try {
            val body = if (c.responseCode == 200) c.inputStream.bufferedReader().readText() else ""
            when {
                !body.contains("photo-sync") -> Problem.UNREACHABLE
                body.contains("\"paused\":true") -> Problem.PAUSED
                else -> null
            }
        } finally {
            c.disconnect()
        }
    } catch (_: IOException) {
        if (tailscaleUp()) Problem.UNREACHABLE else Problem.TAILSCALE_OFF
    }

    /**
     * Throws [Refused], or another IOException if the computer didn't confirm the whole send.
     * [onProgress] gets the share uploaded; at 1 the computer may still be working on it.
     */
    fun send(id: String, images: List<File>, mode: Mode, onProgress: (Float) -> Unit = {}) {
        if (images.any { it.length() > MAX_IMAGE_BYTES }) throw Refused(Problem.TOO_LARGE)
        val boundary = "photo-sync-$id"
        val c = open("/v1/images?mode=${mode.name.lowercase()}", readTimeout = 90_000)
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setChunkedStreamingMode(0)
            c.setRequestProperty("X-Photo-Sync", "1")
            c.setRequestProperty("X-Send-Id", id)
            c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            c.outputStream.use { out ->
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
                val code = Regex("\"code\":\"([a-z_]+)\"").find(body)?.groupValues?.get(1)
                throw Refused(Problem.fromCode(code))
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
