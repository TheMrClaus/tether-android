package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.tether.app.ui.theme.TetherSkin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** tth-3cso: the web's rows (tests/markdown-link-targets.test.mjs), the same targets and the same files. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class RelativePicturesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val cwd = "/w/demo"

    private fun url(path: String) = FILES_ROUTE_PREFIX + encodeUriComponent(path)

    private fun nodes(text: String, folder: String? = cwd): List<MdInline> =
        (withRelativePictures(parseMarkdown(text), folder).single() as MdBlock.Paragraph).lines.single()

    @Test fun aRelativePictureIsReadFromTheChatsFolder() {
        val rows = listOf(
            "plans/a.png" to "/w/demo/plans/a.png",
            "./x.png" to "/w/demo/x.png",
            "a%20b.JPG" to "/w/demo/a b.JPG",
            "<plans/1440 overview.webp>" to "/w/demo/plans/1440 overview.webp",
            "shots/(g)/a.jpeg" to "/w/demo/shots/(g)/a.jpeg",
            "../other/a.gif" to "/w/other/a.gif",
            "../../../../etc/a.svg" to "/etc/a.svg",
            "%2e%2e/a.png" to "/w/a.png",
            "a.avif" to "/w/demo/a.avif",
            "a.bmp" to "/w/demo/a.bmp",
            "a.ico" to "/w/demo/a.ico",
        )
        for ((target, path) in rows) {
            val image = nodes("![shot]($target)").single() as MdInline.Image
            assertEquals(target, url(path), image.src)
            assertEquals("shot", image.alt)
            val link = nodes("[shot]($target)").single() as MdInline.FileLink
            assertEquals(target, path, link.target.path)
            assertTrue(link.checkExists)
        }
        assertEquals("a b.png", (nodes("![](plans/a%20b.png)").single() as MdInline.Image).alt)
    }

    @Test fun nothingElseGetsIn() {
        val rows = listOf(
            "data:image/png;base64,AA==.png", "javascript:a.png", "ftp://host/a.png", "foo:a.png", "C:/a.png",
            "//host/a.png", "%2F%2Fhost/a.png", "%2Fetc/a.png", "~/a.png", "%7E/a.png", "#a.png", "?a.png", "\\\\host\\a.png",
            "< https://host/a.png>", "%20https://host/a.png", "file%3Ax.png", "bad%E0%A4%A.png", "a.png?raw=1", "a.txt", "a%00.png",
            "a%0A.png", "a%0D.png",
            // Beyond the web's rows: any control character in the decoded path.
            "a%01.png", "a%09b.png", "a%1B.png", "a%7F.png", "a%C2%85.png",
        )
        for (target in rows) {
            for (text in listOf("![l]($target)", "[l]($target)")) {
                assertNull(text, relativePicturePath(target.removePrefix("<").removeSuffix(">"), cwd))
                assertTrue(text, nodes(text).none { it is MdInline.Image || (it is MdInline.FileLink && it.checkExists) })
            }
        }
    }

    @Test fun withoutAnAbsoluteFolderNothingChanges() {
        val parsed = parseMarkdown("![l](plans/a.png) [l](plans/a.png)")
        for (folder in listOf(null, "", "rel")) assertSame(parsed, withRelativePictures(parsed, folder))
    }

    @Test fun anAbsolutePathIsAsItWas() {
        val parsed = parseMarkdown("![l](/a.png) [l](/a.png) [w](https://x.test/a.png)")
        assertSame(parsed, withRelativePictures(parsed, cwd))
    }

    @Test fun insideListsTablesAndHeadingsTheSameAsTheAbsolutePath() {
        fun doc(t: String) = "# ![h]($t)\n\n- ![l]($t)\n\n| a |\n|---|\n| ![t]($t) |"
        fun sources(blocks: List<MdBlock>) = Regex("src=[^,]+").findAll(blocks.toString()).map { it.value }.toList()
        val relative = sources(withRelativePictures(parseMarkdown(doc("plans/a.png")), cwd))
        assertEquals(3, relative.size)
        assertEquals(sources(parseMarkdown(doc("/w/demo/plans/a.png"))), relative)
    }

    @Test fun findCountsWhatIsPainted() {
        val text = "[alpha](plans/alpha.png) ![alpha](alpha.png)"
        assertEquals(1, countMarkdownMatches(text, "alpha", cwd))
        assertEquals(4, countMarkdownMatches(text, "alpha"))
    }

    // ── drawn ──

    private fun show(text: String, loader: ToolMediaLoader, existence: MentionExistence? = null, opened: MutableList<String> = mutableListOf()) {
        rule.setContent {
            ChatHost(TetherSkin.StudioDark, wellHeight = 480.dp) {
                CompositionLocalProvider(
                    LocalToolMediaLoader provides loader,
                    LocalWorkspaceFileOpener provides WorkspaceFileLinks(cwd) { opened += it },
                    LocalMentionExistence provides existence,
                ) {
                    MarkdownBody(parseMarkdown(text), com.tether.app.ui.theme.LocalTetherTypography.current.chatBody, androidx.compose.ui.graphics.Color.White, fileLinks = true)
                }
            }
        }
        rule.waitForIdle()
    }

    @Test fun aPictureIsDrawnOverTheFileRoute() {
        val loader = ToolFixtures.FakeLoader(MediaImage.Ok(ToolFixtures.checker(40, 20)))
        show("![the shot](plans/a.png)", loader)
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag("md-image")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("/api/files?path=%2Fw%2Fdemo%2Fplans%2Fa.png"), loader.loads.distinct())
    }

    @Test fun aMissingPictureReadsAsItsOldText() {
        show("![the shot](plans/a.png)", ToolFixtures.FakeLoader(MediaImage.Failed))
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag("md-image-text")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("the shot (\u2066plans/a.png\u2069)").assertExists()
        rule.onAllNodesWithTag("md-image-missing").assertCountEquals(0)
    }

    @Test fun aLinkIsTextUntilTheServerSaysTheFileIsThere() {
        val existence = answeredExistence(FakeExistsFiles(setOf("/w/demo/there.png")), "/w/demo/there.png", "/w/demo/gone.png")
        show("[there](there.png) and [gone](gone.png)", ToolFixtures.FakeLoader(), existence)
        rule.waitUntil(10_000) { FileLinkFixtures.links(rule).isNotEmpty() }
        assertEquals(listOf("there"), FileLinkFixtures.links(rule).map { it.first })
        assertEquals("$FILE_LINK_TAG/w/demo/there.png", FileLinkFixtures.links(rule).single().second.tag)
        rule.onNodeWithText("gone (\u2066gone.png\u2069)", substring = true).assertExists()
    }

    @Test fun withNoCheckerALinkStaysText() {
        show("[there](there.png)", ToolFixtures.FakeLoader())
        assertTrue(FileLinkFixtures.links(rule).isEmpty())
        rule.onNodeWithText("there (\u2066there.png\u2069)").assertExists()
    }
}
