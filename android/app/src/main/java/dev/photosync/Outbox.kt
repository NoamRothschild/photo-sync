package dev.photosync

import java.io.File
import java.io.InputStream
import java.util.UUID

enum class Mode { CLIPBOARD, STORE }

/** Images waiting for the PC to confirm them. The folder name is the send ID, so retries reuse it. */
class Batch(val dir: File) {
    val id: String get() = dir.name
    val images: List<File>
        get() = dir.listFiles { f -> f.name.startsWith("image-") }.orEmpty().sortedBy { it.name }

    /** Null until the user has chosen what to do with several images. */
    var mode: Mode?
        get() = note("mode")?.let(Mode::valueOf)
        set(value) = File(dir, "mode").writeText(value!!.name)

    /** The ID of the computer this is for. Null if none had been added yet. */
    var computer: String?
        get() = note("computer")
        set(value) = File(dir, "computer").writeText(value!!)

    private fun note(name: String) = File(dir, name).takeIf { it.exists() }?.readText()
}

/** Sends survive the app being closed because they live on disk until confirmed or discarded. */
class Outbox(private val root: File) {
    /** Copies images in. A batch becomes visible only when every image has been copied. */
    fun add(images: List<() -> InputStream>): Batch {
        val tmp = File(root, "tmp-" + UUID.randomUUID())
        check(tmp.mkdirs()) { "Can't create the outbox" }
        try {
            images.forEachIndexed { i, open ->
                open().use { input ->
                    File(tmp, "image-%04d".format(i)).outputStream().use { input.copyTo(it) }
                }
            }
            val dir = File(root, UUID.randomUUID().toString())
            check(tmp.renameTo(dir)) { "Can't save to the outbox" }
            return Batch(dir)
        } catch (e: Exception) {
            tmp.deleteRecursively()
            throw e
        }
    }

    fun pending(): List<Batch> = root.listFiles { f -> f.isDirectory && !f.name.startsWith("tmp-") }
        .orEmpty().sortedBy { it.lastModified() }.map(::Batch)

    fun remove(batch: Batch) {
        batch.dir.deleteRecursively()
    }

    /** Removes copies cut short by the app being killed. */
    fun clean() {
        root.listFiles { f -> f.name.startsWith("tmp-") }?.forEach { it.deleteRecursively() }
    }
}
