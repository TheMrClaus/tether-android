package com.tether.app.ui.chat

import com.tether.app.protocol.tree.JsCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v178 (chat-tool-render.tsx:58-82, globals.css:4691-4707): a stored picture's reserved frame, sized by its header or the 568x320 default. */
class ToolMediaFrameTest {
    private fun ref(extra: String) =
        toMediaItem(JsCodec.parse("""{"type":"media_ref","mediaKind":"image","mediaType":"image/png","url":"/api/tool-media/abc"$extra}"""))!!

    @Test fun aSizedPictureCarriesBothSidesAndAnUnsizedOrHalfSizedOneNeither() {
        val sized = ref(""","width":800,"height":400""")
        assertEquals(800, sized.width); assertEquals(400, sized.height)
        assertNull(ref("").width)
        val half = ref(""","width":800""")
        assertNull(half.width); assertNull(half.height)
        assertNull("fractions are not pixels", ref(""","width":8.5,"height":4""").width)
        assertTrue(sized.isFramedPicture)
    }

    @Test fun aLegacyInlinePictureAndAClipAreNotFramed() {
        assertFalse(ToolMediaItem("image", "image/png", "data:image/png;base64,AA").isFramedPicture)
        assertFalse(ToolMediaItem("video", "video/mp4", "/api/tool-media/v").isFramedPicture)
    }

    @Test fun anUnsizedPictureGetsTheDefaultFrame() {
        assertEquals(568f to 320f, pictureFrameDp(null, null, 1000f))
        assertEquals(300f to 320f, pictureFrameDp(null, null, 300f))
    }

    @Test fun aSizedPictureIsFittedToTheRowAndTheDefaultHeight() {
        // wide: capped by the row
        assertEquals(200f to 100f, pictureFrameDp(800, 400, 200f))
        // fits its own size (width <= row, height <= 320)
        assertEquals(96f to 60f, pictureFrameDp(96, 60, 500f))
        // tall: the 32 wide picture (320 high cap) is floored to the 44 touch target in width only; its height stays 320 (globals.css:4703-4704)
        val (w, h) = pictureFrameDp(100, 1000, 500f)
        assertEquals(44f, w, 0.01f); assertEquals(320f, h, 0.01f)
        // tiny: the 44 floor on both sides
        assertEquals(44f to 44f, pictureFrameDp(1, 1, 500f))
    }

    /** globals.css:4706 (`max-width/max-height: 100%` on the img, no width/height): natural size, only ever scaled DOWN into the frame. */
    @Test fun aSmallPictureKeepsItsNaturalSizeAndALargeOneIsScaledDown() {
        assertEquals(100f to 50f, pictureShownDp(100, 50, 568f, 320f))
        assertEquals(100f to 50f, pictureShownDp(100, 50, 300f, 300f))
        assertEquals(568f to 320f, pictureShownDp(1136, 640, 568f, 320f))
        val (w, h) = pictureShownDp(100, 400, 568f, 320f)
        assertEquals(80f, w, 0.01f); assertEquals(320f, h, 0.01f)
    }
}
