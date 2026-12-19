package com.tether.app.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.EditRoute
import com.tether.app.client.FilesResult
import com.tether.app.client.WorkspaceFileEntry
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale

/** The L7b parity shots on the web capture's fixture (the l0 listing, 390x844 @2x): each one is set beside its web capture. */
enum class L0Shot(val id: String) {
    List("list"), CrumbsExpanded("crumbs-expanded"), FilterNoMatch("filter-nomatch"), SortMenu("sort-menu"), Actions("actions"),
    PreviewHtml("preview-html"), PreviewMenu("preview-menu"), PreviewTs("preview-ts"), Uploading("uploading"),
}

private const val L0_DIR = "/var/tmp/andpar-l0/work/work/l0-plain"
private const val L0_MS = 1_797_587_520_000.0
private const val SAMPLE_TS = "export function main() {\n  console.log('hello, world');\n  return 1;\n}\n"
private const val SAMPLE_HTML = "<!doctype html><html><head><meta charset=\"utf-8\"><title>L0 page</title></head><body><h1>Hello from the l0 fixture</h1><p>Tether.</p></body></html>"

private fun l0(name: String, size: Long, dir: Boolean = false) = WorkspaceFileEntry(name, "$L0_DIR/$name", if (dir) 4096 else size, L0_MS, dir)

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi")
class FilesL0ScreenshotTest(private val shot: L0Shot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun shoot() {
        syntaxDispatcher = Dispatchers.Unconfined
        com.tether.app.ui.files.edit.editDebounceMs = 0
        val entries = listOf(l0("README.md", 53), l0("notes.txt", 14), l0("page.html", 230), l0("src", 0, dir = true))
        val ts = l0("main.ts", 70)
        val files = FakeFiles().apply {
            listings[L0_DIR] = FilesResult.Ok(FilesFixtures.listing(L0_DIR, if (shot == L0Shot.PreviewTs) entries + ts else entries))
            texts["$L0_DIR/page.html"] = FilesResult.Ok(SAMPLE_HTML)
            texts[ts.path] = FilesResult.Ok(SAMPLE_TS)
            texts["$L0_DIR/README.md"] = FilesResult.Ok("# l0-plain\n")
            editRouteAnswer = EditRoute.Present
            if (shot == L0Shot.Uploading) gates["upload"] = kotlinx.coroutines.CompletableDeferred()
        }
        val state = FileBrowserState(files, FakePlatform(), CoroutineScope(Dispatchers.Unconfined)).apply {
            cwd = L0_DIR
            open()
            when (shot) {
                L0Shot.CrumbsExpanded -> toggleCrumbs()
                L0Shot.FilterNoMatch -> updateFilter("zzz")
                L0Shot.PreviewHtml, L0Shot.PreviewMenu -> selectFile(entries[2])
                L0Shot.PreviewTs -> selectFile(ts)
                L0Shot.Uploading -> upload(listOf(PickedUpload("photo.png", bytesSource(byteArrayOf(1)))))
                else -> Unit
            }
        }
        val env = FileFormatEnv(Locale.US, ZoneOffset.UTC, now = Instant.ofEpochMilli(L0_MS.toLong()))
        rule.setContent {
            TetherTheme(skin.mode) {
                CompositionLocalProvider(LocalReducedMotion provides true) {
                    Box(Modifier.fillMaxSize().background(LocalTetherTokens.current.mineral).testTag("files-shot")) {
                        FileBrowserFrame(state, onClose = {}, onUpload = {}, env = env, handlers = FileActionHandlers({}, {}))
                    }
                }
            }
        }
        rule.waitForIdle()
        when (shot) {
            L0Shot.SortMenu -> rule.onNodeWithTag(PhoneFileTags.Sort).performClick()
            L0Shot.Actions -> rule.onNodeWithContentDescription("Actions for README.md").performClick()
            L0Shot.PreviewMenu -> rule.onNodeWithContentDescription("Actions for page.html").performClick()
            else -> Unit
        }
        rule.waitForIdle()
        rule.onNodeWithTag("files-shot").captureRoboImage(
            "src/test/screenshots/files-l0-${shot.id}/${skin.id}-390.png",
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f)),
        )
    }

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = L0Shot.entries.flatMap { s -> listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(s, it) } }
    }
}
