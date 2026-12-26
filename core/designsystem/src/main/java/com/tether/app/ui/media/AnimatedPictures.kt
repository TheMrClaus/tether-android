package com.tether.app.ui.media

import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * ta-7qtd: whether a picture file holds more than one frame, read from its own bytes (never its
 * name or declared type): a GIF with a second image descriptor, or a WebP whose `VP8X` header sets
 * the animation flag. These are the two the platform's `ImageDecoder` animates; anything else,
 * a broken file included, is a still picture.
 */
object AnimatedPictures {
    /** A moving picture's frames are decoded at its own size, so a larger canvas than this stays a still. */
    const val MAX_PLAY_PIXELS: Long = 2048L * 2048L

    /** A larger moving file is not kept to be played (the file browser's download has no cap of its own). */
    const val MAX_PLAY_BYTES: Long = 32L * 1024L * 1024L

    /** Whether [file]'s header names a canvas small enough to play; an unreadable header does not object. */
    fun fitsToPlay(file: File): Boolean = try {
        val head = ByteArray(30)
        val read = file.inputStream().use { DataInputStream(it).readNBytesInto(head) }
        fun at(i: Int) = head[i].toLong() and 0xFF
        when {
            read >= 10 && head.startsWith("GIF8") -> (at(6) or (at(7) shl 8)) * (at(8) or (at(9) shl 8)) <= MAX_PLAY_PIXELS
            read >= 30 && head.startsWith("RIFF") && String(head, 12, 4, Charsets.ISO_8859_1) == "VP8X" -> {
                val width = 1 + (at(24) or (at(25) shl 8) or (at(26) shl 16))
                val height = 1 + (at(27) or (at(28) shl 8) or (at(29) shl 16))
                width * height <= MAX_PLAY_PIXELS
            }
            else -> true
        }
    } catch (_: IOException) {
        true
    }

    /** Fills [into] as far as the stream goes. */
    private fun InputStream.readNBytesInto(into: ByteArray): Int {
        var total = 0
        while (total < into.size) {
            val n = read(into, total, into.size - total)
            if (n == -1) break
            total += n
        }
        return total
    }

    fun isAnimated(file: File): Boolean = try {
        file.inputStream().buffered().use(::isAnimated)
    } catch (_: IOException) {
        false
    }

    fun isAnimated(input: InputStream): Boolean = try {
        val data = DataInputStream(input)
        val head = ByteArray(6).also(data::readFully)
        when (String(head, Charsets.ISO_8859_1)) {
            "GIF87a", "GIF89a" -> gif(data)
            else -> head.startsWith("RIFF") && webp(data)
        }
    } catch (_: IOException) {
        false
    }

    private fun ByteArray.startsWith(ascii: String) = String(this, 0, ascii.length, Charsets.ISO_8859_1) == ascii

    /** After the signature: the screen descriptor, then blocks until a second image or the trailer. */
    private fun gif(data: DataInputStream): Boolean {
        skip(data, 4) // logical screen width and height
        val screen = data.readUnsignedByte()
        skip(data, 2)
        skipColorTable(data, screen)
        var images = 0
        while (true) {
            when (data.readUnsignedByte()) {
                0x21 -> { // extension: its label, then sub-blocks
                    skip(data, 1)
                    skipSubBlocks(data)
                }
                0x2C -> { // image descriptor
                    if (++images > 1) return true
                    skip(data, 8)
                    skipColorTable(data, data.readUnsignedByte())
                    skip(data, 1) // LZW minimum code size
                    skipSubBlocks(data)
                }
                else -> return false // the trailer (0x3B), or not a GIF block at all
            }
        }
    }

    /** After `RIFF` and two size bytes: two more, `WEBP`, then the first chunk. */
    private fun webp(data: DataInputStream): Boolean {
        skip(data, 2)
        val rest = ByteArray(13).also(data::readFully) // "WEBPVP8X", the chunk size, the flags
        return String(rest, 0, 8, Charsets.ISO_8859_1) == "WEBPVP8X" && rest[12].toInt() and 0x02 != 0
    }

    private fun skipColorTable(data: DataInputStream, packed: Int) {
        if (packed and 0x80 != 0) skip(data, 3 * (2 shl (packed and 0x07)))
    }

    private fun skipSubBlocks(data: DataInputStream) {
        while (true) {
            val size = data.readUnsignedByte()
            if (size == 0) return
            skip(data, size)
        }
    }

    private fun skip(data: DataInputStream, count: Int) {
        data.readFully(ByteArray(count))
    }
}
