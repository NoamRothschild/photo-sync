package dev.photosync

import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import java.io.File
import java.io.IOException
import kotlin.math.max

/** Formats every computer can put on its clipboard. Others, such as HEIC, are converted first. */
fun pastesEverywhere(head: ByteArray): Boolean {
    fun has(at: Int, text: String) =
        head.size >= at + text.length && text.indices.all { head[at + it] == text[it].code.toByte() }
    return has(0, "\u00ff\u00d8\u00ff") || has(0, "\u0089PNG") || has(0, "GIF8") ||
        has(0, "RIFF") && has(8, "WEBP")
}

fun File.head(): ByteArray = inputStream().use { input ->
    val head = ByteArray(16)
    head.copyOf(input.read(head).coerceAtLeast(0))
}

/** Writes an upright JPEG no larger than computers keep on their clipboard. */
fun convertToJpeg(from: File, to: File) {
    val bitmap = try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(from)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            val long = max(info.size.width, info.size.height)
            if (long > 2500) decoder.setTargetSize(
                max(1, info.size.width * 2500 / long), max(1, info.size.height * 2500 / long),
            )
        }
    } catch (e: RuntimeException) {
        throw IOException("Can't decode the image", e)
    }
    try {
        to.outputStream().use {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it)) throw IOException("Can't convert the image")
        }
    } finally {
        bitmap.recycle()
    }
}
