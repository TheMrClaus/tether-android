package com.tether.app.ui.media

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** ta-7qtd: moving or still is read from the file's own bytes. */
class AnimatedPicturesTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    /** A 1x1 GIF with [frames] images, a 2-colour global table, and the looping extension a real one carries. */
    private fun gif(frames: Int): ByteArray = ByteArrayOutputStream().apply {
        write("GIF89a".toByteArray())
        write(bytes(1, 0, 1, 0, 0x80, 0, 0, 0, 0, 0, 0xFF, 0xFF, 0xFF))
        write(bytes(0x21, 0xFF, 11))
        write("NETSCAPE2.0".toByteArray())
        write(bytes(3, 1, 0, 0, 0))
        repeat(frames) {
            write(bytes(0x21, 0xF9, 4, 0, 25, 0, 0, 0))
            write(bytes(0x2C, 0, 0, 0, 0, 1, 0, 1, 0, 0))
            write(bytes(2, 2, 0x44, 1, 0))
        }
        write(0x3B)
    }.toByteArray()

    private fun webp(flags: Int) = "RIFF".toByteArray() + bytes(30, 0, 0, 0) + "WEBPVP8X".toByteArray() +
        bytes(10, 0, 0, 0, flags, 0, 0, 0, 0, 0, 0, 0, 0, 0)

    private fun animated(data: ByteArray) = AnimatedPictures.isAnimated(data.inputStream())

    @Test fun aGifMovesWithASecondFrameOnly() {
        assertTrue(animated(gif(2)))
        assertTrue(animated(gif(36)))
        assertFalse(animated(gif(1)))
    }

    @Test fun aWebpMovesWhenItsHeaderSaysSo() {
        assertTrue(animated(webp(0x02)))
        assertTrue(animated(webp(0x12)))
        assertFalse(animated(webp(0x10)))
    }

    @Test fun everythingElseIsStill() {
        assertFalse(animated(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))
        assertFalse(animated(gif(2).copyOf(40)))
        assertFalse(animated(ByteArray(0)))
    }

    @Test fun aHugeCanvasIsNotPlayed() {
        fun gif(width: Int, height: Int) = java.io.File.createTempFile("canvas", ".gif").apply {
            deleteOnExit()
            writeBytes("GIF89a".toByteArray() + byteArrayOf(width.toByte(), (width shr 8).toByte(), height.toByte(), (height shr 8).toByte()))
        }
        org.junit.Assert.assertTrue(AnimatedPictures.fitsToPlay(gif(640, 533)))
        org.junit.Assert.assertFalse(AnimatedPictures.fitsToPlay(gif(4000, 4000)))
    }
}
