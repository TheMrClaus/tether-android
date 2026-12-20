package com.tether.app.protocol.office

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO

/** R9 (office-sprites.ts): load by manifest, the exact two-colour recolour (a pure IntArray swap, JVM only), the S14 failure state. */
class OfficeSpritesTest {
    private val dir = File(System.getProperty("office.assets")!!)
    private fun read(name: String) = File(dir, name).readBytes()

    private fun decode(bytes: ByteArray): SpritePixels {
        val img = ImageIO.read(bytes.inputStream())
        return SpritePixels(img.width, img.height, img.getRGB(0, 0, img.width, img.height, null, 0, img.width))
    }

    private fun loaded() = (loadOfficeSprites(::read, ::decode) as OfficeSpritesLoad.Ready).sprites
    private fun rgb(hex: String) = Integer.parseInt(hex.substring(1), 16)

    @Test fun loadsEverySheetByTheManifest() {
        val s = loaded()
        assertEquals(setOf("acp", "antigravity", "claude", "codex", "dsh", "fallback", "gemini", "opencode", "pi", "reasonix"), s.set.sheets.keys)
        assertEquals("fallback", s.set.fallbackSprite)
        assertFalse("fallback" in s.set.harnessIds)
        assertEquals(s.set.sheets.keys - "fallback", s.set.harnessIds.toSet())
        val claude = s.set.sheets.getValue("claude")
        assertEquals(listOf(16, 24), claude.frame)
        assertEquals("walk_down", claude.rows.first().name)
        assertEquals(claude.alpha!!.width * claude.alpha!!.height, claude.alpha!!.data.size)
        assertEquals("claude.bbec9036.png", s.file("chars/claude"))
        for (name in listOf("ground", "furniture", "icons", "wall-items")) assertTrue(name, s.image(name, null).width > 0)
    }

    /** The claude sheet recoloured to coral: key main/shade pixels become coral's, alpha is kept, every other pixel is untouched, and no key pixel is left. */
    @Test fun recolourSwapsExactlyTheTwoKeyColours() {
        val s = loaded()
        val base = s.image("chars/claude", null)
        val key = OfficeColour("#b8bcc6", "#8a8f9c")
        val coral = OFFICE_PALETTE_COLOURS.getValue("coral")
        val out = s.image("chars/claude", "coral")
        assertEquals(base.argb.size, out.argb.size)
        var mains = 0; var shades = 0; var other = 0
        for (i in base.argb.indices) {
            val b = base.argb[i]; val o = out.argb[i]
            val a = b ushr 24
            assertEquals("alpha kept at $i", a, o ushr 24)
            val c = b and 0xFFFFFF
            when {
                a != 0 && c == rgb(key.main) -> { mains++; assertEquals(rgb(coral.main), o and 0xFFFFFF) }
                a != 0 && c == rgb(key.shade) -> { shades++; assertEquals(rgb(coral.shade), o and 0xFFFFFF) }
                else -> { other++; assertEquals("untouched at $i", b, o) }
            }
        }
        assertTrue("claude uses the key main", mains > 0)
        assertTrue("claude uses the key shade", shades > 0)
        assertTrue(other > 0)
        assertEquals(0, out.argb.count { (it ushr 24) != 0 && (it and 0xFFFFFF) == rgb(key.main) })
        assertEquals(0, out.argb.count { (it ushr 24) != 0 && (it and 0xFFFFFF) == rgb(key.shade) })
    }

    @Test fun recolourToTheKeyItselfIsTheIdentityAndTheInputIsNeverChanged() {
        val s = loaded()
        val base = s.image("chars/claude", null)
        val copy = base.argb.copyOf()
        val same = recolourPixels(base.argb, OfficeColour("#b8bcc6", "#8a8f9c"), OfficeColour("#b8bcc6", "#8a8f9c"))
        assertTrue(same.contentEquals(base.argb))
        recolourPixels(base.argb, OfficeColour("#b8bcc6", "#8a8f9c"), OFFICE_PALETTE_COLOURS.getValue("teal"))
        assertTrue(copy.contentEquals(base.argb))
    }

    @Test fun aFullyTransparentPixelIsSkippedEvenWhenItsRgbIsAKey() {
        val key = OfficeColour("#b8bcc6", "#8a8f9c")
        val out = recolourPixels(intArrayOf(0x00B8BCC6, 0x808A8F9C.toInt(), 0xFF123456.toInt()), key, OfficeColour("#112233", "#445566"))
        assertEquals(0x00B8BCC6, out[0])
        assertEquals(0x80445566.toInt(), out[1])
        assertEquals(0xFF123456.toInt(), out[2])
    }

    @Test fun recolourIsCachedPerSheetAndColour() {
        val s = loaded()
        assertSame(s.image("chars/claude", "teal"), s.image("chars/claude", "teal"))
        assertFalse(s.image("chars/claude", "teal") === s.image("chars/claude", "coral"))
        assertSame(s.image("chars/claude", null), s.image("chars/claude", null))
    }

    @Test fun alphaPlaneIsTheAlphaByte() {
        val p = alphaPlane(SpritePixels(2, 1, intArrayOf(0x80112233.toInt(), 0x00FFFFFF)))
        assertEquals(listOf(0x80, 0), p.data.toList())
        assertEquals(2, p.width)
    }

    @Test fun anyFailureIsTheOneFailedState() {
        fun failed(r: OfficeSpritesLoad) = (r as OfficeSpritesLoad.Failed).message
        assertEquals("The office art could not be loaded.", failed(loadOfficeSprites({ if (it == "claude.bbec9036.png") throw java.io.FileNotFoundException(it) else read(it) }, ::decode)))
        assertEquals(OFFICE_ART_FAILED, failed(loadOfficeSprites({ if (it == "manifest.json") "{".toByteArray() else read(it) }, ::decode)))
        val badSidecar = String(read("claude.6f51ddb6.json")).replace("#b8bcc6", "b8bcc6").toByteArray()
        assertEquals(OFFICE_ART_FAILED, failed(loadOfficeSprites({ if (it == "claude.6f51ddb6.json") badSidecar else read(it) }, ::decode)))
        assertEquals(OFFICE_ART_FAILED, failed(loadOfficeSprites(::read) { error("decode failed") }))
    }
}
