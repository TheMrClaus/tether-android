package com.tether.app.ui.shell

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.LinkAnnotation
import com.tether.app.ui.chat.LocalWorkspaceFileOpener
import com.tether.app.ui.chat.MarkdownBody
import com.tether.app.ui.chat.WorkspaceFileLinks
import com.tether.app.ui.chat.parseMarkdown
import com.tether.app.ui.files.AndroidBrowserPlatform
import com.tether.app.ui.files.FileViewerRequest
import com.tether.app.ui.files.FileViewerSheet
import com.tether.app.ui.files.FileViewerState
import com.tether.app.ui.files.FileViewerTags
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherTheme
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * tth-8vog: the acceptance matrix of Markdown file links, from the chat text to the viewer: the path that is opened, the
 * line, and what is shown (the viewer's path row; for a target that opens nothing, the chat's inert text).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w600dp-h1000dp-mdpi")
class FileLinkMatrixTest {
    @get:Rule val rule = createComposeRule()

    private data class Row(val target: String, val opened: String?, val shown: String, val line: Int? = null)

    private fun opens(target: String, path: String, shown: String = path, line: Int? = null) = Row(target, path, shown, line)

    private fun inert(target: String) = Row(target, null, "x ($target)")

    private val rows = listOf(
        opens("sandbox:/w/\uD83D\uDCC1%20Docs/a.md", "/w/\uD83D\uDCC1 Docs/a.md"),
        opens("sandbox:///w/a%2520b.png", "/w/a%20b.png"),
        opens("/w/a%20%zz", "/w/a%20%zz"),
        opens("/w/%FF", "/w/%FF"),
        opens("<sandbox:/w/A B.png>", "/w/A B.png"),
        opens("/w/A%E2%80%AFB.png", "/w/A\u202FB.png", shown = "/w/A⟨U+202F⟩B.png"),
        opens("/w/a%E2%80%AEfdp.sh", "/w/a\u202Efdp.sh", shown = "/w/a⟨U+202E⟩fdp.sh"),
        opens("/w/a.ts#L10", "/w/a.ts", line = 10),
        opens("/w/a%23L10", "/w/a#L10"),
        opens("/w/a(1).png", "/w/a(1).png"),
        opens("/../../w/a.md", "/w/a.md"),
        inert("a.md"),
        inert("~/a.md"),
        inert("sandbox://host/x"),
        inert("/w/%00"),
        // A bare space ends the target: the Markdown stays as written.
        Row("/w/A B.png", null, "[x](/w/A B.png)"),
    )

    private val files = ShellFileLinkTest.Files(com.tether.app.client.WorkspaceFileEntry("n", "/w/n", 1, 0.0, false))

    /** The drawn text without the invisible marks of a token or an isolate. */
    private fun SemanticsNode.drawn(): String =
        config.getOrElseNullable(SemanticsProperties.Text) { null }.orEmpty().joinToString("") { it.text }.filterNot { it in "\u2060\u200B\u2066\u2069" }

    private fun nodes(inViewer: Boolean): List<SemanticsNode> {
        val viewer = hasAnyAncestor(hasTestTag(FileViewerTags.Sheet))
        val chat = hasAnyAncestor(hasTestTag("chat"))
        return rule.onAllNodes(if (inViewer) viewer else chat, useUnmergedTree = true).fetchSemanticsNodes()
    }

    @Test fun theMatrix() {
        var row by mutableStateOf(rows.first())
        val viewer = FileViewerState(files, AndroidBrowserPlatform(ApplicationProvider.getApplicationContext()), CoroutineScope(Dispatchers.Unconfined))
        val opener = WorkspaceFileLinks("/w") { viewer.open(FileViewerRequest(it)) }.apply {
            openTarget = { viewer.open(FileViewerRequest(it.path, it.line, it.col, it.lineEnd, it.relative)) }
        }
        rule.setContent {
            TetherTheme {
                Column {
                    CompositionLocalProvider(LocalWorkspaceFileOpener provides opener) {
                        Column(Modifier.testTag("chat")) {
                            key(row) {
                                MarkdownBody(parseMarkdown("[x](${row.target})"), LocalTetherTypography.current.chatBody, LocalTetherTokens.current.ink, fileLinks = true)
                            }
                        }
                    }
                    if (viewer.isOpen) FileViewerSheet(viewer, onDownload = {}, onOpenPreview = {})
                }
            }
        }
        for (next in rows) {
            rule.runOnUiThread {
                viewer.close()
                files.calls.clear()
                row = next
            }
            rule.waitForIdle()
            val text = nodes(inViewer = false).single { it.drawn().isNotEmpty() }
            val annotated = text.config[SemanticsProperties.Text].single()
            val links = annotated.getLinkAnnotations(0, annotated.length)
            if (next.opened == null) {
                assertEquals(next.target, 0, links.size)
                assertEquals(next.target, next.shown, text.drawn())
                continue
            }
            assertEquals(next.target, "x", text.drawn())
            val link = links.single()
            assertEquals(next.target, "x", annotated.substring(link.start, link.end))
            val clickable = link.item as LinkAnnotation.Clickable
            rule.runOnUiThread { clickable.linkInteractionListener!!.onClick(clickable) }
            rule.waitForIdle()
            assertEquals(next.target, next.opened, viewer.request?.path)
            assertEquals(next.target, next.line, viewer.request?.line)
            assertEquals(next.target, listOf("range ${next.opened}"), files.calls)
            val shown = nodes(inViewer = true).map { it.drawn() }
            assertTrue("${next.target}: $shown", next.shown in shown)
        }
    }
}
