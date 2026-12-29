package com.tether.app.ui.chat

import androidx.compose.ui.test.junit4.createComposeRule
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.TetherTokens
import com.tether.app.ui.theme.TetherTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** tth-8vog: `sandbox:` paths, targets the app cannot open, `<...>` targets. The cases are the web's markdown-link-targets test. */
@RunWith(RobolectricTestRunner::class)
class MarkdownLinkTargetsTest {
    @get:Rule val rule = createComposeRule()

    private fun label(s: String = "l") = listOf(MdInline.Text(s))
    private fun inert(target: String, text: String = "l") = MdInline.Span(listOf(MdInline.Text(text), MdInline.Target(target, paren = true)))
    private fun filesUrl(path: String) = "/api/files?path=" + encodeUriComponent(path)
    private fun hrefs(text: String): List<String> = parseInline(text).mapNotNull {
        when (it) {
            is MdInline.Link -> it.href
            is MdInline.FileLink -> it.target.path
            is MdInline.Image -> it.src
            else -> null
        }
    }

    @Test fun sandboxIsTheAbsolutePathItNames() {
        val cases = listOf(
            "sandbox:/mnt/x/overview.png" to "/mnt/x/overview.png",
            "sandbox:///mnt/x/overview.png" to "/mnt/x/overview.png",
            "SANDBOX:/mnt/x/a.ts" to "/mnt/x/a.ts",
            "sandbox:/mnt/x/1440%20overview.png" to "/mnt/x/1440%20overview.png",
            "sandbox:/mnt/x/a.ts:10" to "/mnt/x/a.ts:10",
            "sandbox:/mnt/x/a.ts#L10-L20" to "/mnt/x/a.ts#L10-L20",
            "sandbox:/mnt/x/%2e%2e/%2e%2e/etc/passwd" to "/mnt/x/%2e%2e/%2e%2e/etc/passwd",
        )
        for ((target, plain) in cases) {
            val link = parseInline("[x]($target)").single() as MdInline.FileLink
            assertEquals(target, (parseInline("[x]($plain)").single() as MdInline.FileLink).target, link.target)
            assertEquals(target, target, link.href)
        }
    }

    @Test fun aSandboxImageIsTheSameFileRouteDecodedOnce() {
        assertEquals(filesUrl("/mnt/x/a.png"), resolveImageSrc("sandbox:/mnt/x/a.png"))
        assertEquals(filesUrl("/mnt/x/a b.png"), resolveImageSrc("sandbox:///mnt/x/a%20b.png"))
        assertEquals("a.png", (parseInline("![](sandbox:/mnt/x/a.png)").single() as MdInline.Image).alt)
        assertNull(resolveImageSrc("sandbox:/bad%E0%A4%A.png"))
    }

    @Test fun otherShapesAfterTheSchemeAreNotPaths() {
        val targets = listOf(
            "sandbox:/", "sandbox://host/x.png", "sandbox:////x.png", "sandbox:x.png", "sandbox:", "sandbox:%2Fetc%2Fpasswd",
            "xsandbox:/a/b.ts", "sandbox:javascript:alert", "sandbox:/%2F%2Fhost/x.png", "\u017Fandbox:/a/b.ts",
        )
        for (target in targets) {
            assertEquals(target, listOf(inert(target)), parseInline("[l]($target)"))
            // As on the web, a picture of the folder `/` is still asked of the file route; only the link refuses it.
            if (target != "sandbox:/") assertEquals(target, listOf(inert(target)), parseInline("![l]($target)"))
        }
        assertEquals(filesUrl("/"), resolveImageSrc("sandbox:/"))
    }

    private val nasty = listOf(
        "javascript:alert(1)", "JaVaScRiPt:alert(document.cookie)", "data:text/html;base64,PHNjcmlwdD4=", "vbscript:x",
        "foo:bar", "//evil.example/x", "docs/a.md", "./a.md", "../../etc/passwd", "#usage", "?q=1", "~/a.ts",
        "file://host/x", "ftp://host/x", "\"onmouseover=alert", "C:\\\\x\\\\y",
    )

    @Test fun aTargetTheAppCannotOpenStaysVisibleAndInert() {
        for (target in nasty) {
            assertEquals(
                target,
                listOf(MdInline.Text("see "), inert(target, "the label"), MdInline.Text(" end")),
                parseInline("see [the label]($target) end"),
            )
        }
    }

    @Test fun theSameLabelAndTargetShowsOnce() {
        for (text in listOf("[foo:bar](foo:bar)", "![foo:bar](foo:bar)")) {
            assertEquals(text, listOf(MdInline.Span(label("foo:bar"))), parseInline(text))
        }
        assertEquals(listOf(MdInline.Span(listOf(MdInline.Code("docs/a.md")))), parseInline("[`docs/a.md`](docs/a.md)"))
        assertEquals("rel/a.png", parseInline("![](rel/a.png)").plainText())
    }

    @Test fun aLongTargetIsCutInTheMiddleByCodePoints() {
        val grin = "\uD83D\uDE00"
        val target = "data:text/plain," + grin.repeat(60) + "END"
        val short = shortTarget(target)
        assertEquals("data:text/plain," + grin.repeat(24) + "…" + grin.repeat(13) + "END", short)
        assertEquals("a".repeat(57), shortTarget("a".repeat(57)))
        assertEquals("a".repeat(40) + "…" + "a".repeat(16), shortTarget("a".repeat(58)))
        // Forty code points are eighty UTF-16 units: not over 57, so not cut.
        assertEquals(grin.repeat(40), shortTarget(grin.repeat(40)))
        assertEquals("l ($short)", parseInline("[l]($target)").plainText())
    }

    /** web tests/markdown-link-targets.test.mjs "a cut never splits a percent escape, at either end". */
    @Test fun aCutNeverSplitsAPercentEscapeAtEitherEnd() {
        for (pad in 0 until 10) {
            val short = shortTarget("data:" + "a".repeat(pad) + "\u202E".repeat(30) + "b".repeat(pad))
            val (head, tail) = short.split("…")
            for (part in listOf(head.substring(5 + pad), tail.substring(0, tail.length - pad))) {
                assertTrue("$pad: $short", Regex("(%E2%80%AE)*").matches(part))
            }
        }
    }

    @Test fun aBidiControlInATargetIsShownEncoded() {
        assertEquals("data:%E2%81%A9%E2%80%AEgnp.exe", shortTarget("data:\u2069\u202Egnp.exe"))
        assertEquals("%D8%9C%E2%80%8E%E2%80%8F", shortTarget("\u061C\u200E\u200F"))
    }

    @Test fun angleBracketsAllowSpacesForFilesSandboxAndImages() {
        for (target in listOf("</mnt/x/1440 overview.png>", "<sandbox:/mnt/x/1440 overview.png>")) {
            assertEquals(target, listOf("/mnt/x/1440 overview.png"), hrefs("[Desktop]($target)"))
            assertEquals(target, listOf(filesUrl("/mnt/x/1440 overview.png")), hrefs("![d]($target)"))
        }
    }

    @Test fun angleBracketsDoNotWidenTheSchemeAllowlist() {
        assertEquals(listOf("https://example.com/a"), hrefs("[a](<https://example.com/a>)"))
        for (target in listOf("<javascript:alert(1)>", "< javascript:alert(1)>", "< https://example.com>", "<data:,a b>")) {
            assertEquals(target, emptyList<String>(), hrefs("[a]($target)"))
        }
    }

    @Test fun balancedParenthesesBelongToTheTarget() {
        assertEquals(listOf("/app/(g)/p.ts"), hrefs("[a](/app/(g)/p.ts)"))
        assertEquals(listOf(inert("javascript:alert(1)", "a")), parseInline("[a](javascript:alert(1))"))
        assertEquals(listOf("https://example.com/a(b"), hrefs("[a](https://example.com/a(b) tail"))
        assertEquals(")", (parseInline("(see [a](/a/b.ts))").last() as MdInline.Text).text)
        // Spaces without angle brackets stay literal text.
        assertEquals(listOf(MdInline.Text("[a](sandbox:/x/1440 overview.png)")), parseInline("[a](sandbox:/x/1440 overview.png)"))
    }

    @Test fun aVeryLongTargetDoesNotOverflow() {
        val target = "(b)".repeat(6000)
        assertEquals(listOf(inert(target, "a")), parseInline("[a]($target)"))
    }

    @Test fun findCountsWhatIsPaintedLabelAndTarget() {
        assertEquals(4, countMarkdownMatches("[alpha](foo:alpha) ![alpha](rel/alpha.png) [x](sandbox:/a/alpha.ts)", "alpha"))
    }

    /** TalkBack announces a link from a link annotation: an inert target carries none, with or without a file opener. */
    @Test fun anInertTargetIsNotALinkAndIsNotParsedForPaths() {
        lateinit var t: TetherTokens
        lateinit var type: TetherTypography
        rule.setContent {
            TetherTheme(choiceFor(TetherSkin.StudioDark)) {
                t = LocalTetherTokens.current
                type = LocalTetherTypography.current
            }
        }
        rule.waitForIdle()
        val targets = nasty + "data:,/etc/hosts.conf" + "<foo: /etc/hosts.conf>"
        for (target in targets) {
            val line = parseInline("[`/abs/label.kt`]($target)")
            val drawn = inlineAnnotated(line, t, type, 400, {}, null, FileLinkDraw(WorkspaceFileLinks("/w") {}))
            assertEquals(target, 0, drawn.getLinkAnnotations(0, drawn.length).size)
            assertTrue(drawn.text, drawn.text.contains("\u2066") && drawn.text.endsWith("\u2069)"))
        }
    }
}
