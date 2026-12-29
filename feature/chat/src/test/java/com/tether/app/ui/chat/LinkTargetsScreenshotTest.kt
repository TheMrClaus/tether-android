package com.tether.app.ui.chat

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.LocalTetherTypography
import com.tether.app.ui.theme.TetherSkin
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** tth-8vog: a `sandbox:` file link beside targets the app cannot open (quiet, inert, long ones cut). */
private val exact = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

private const val REPLY = "[Desktop overview](<sandbox:/mnt/x/1440 overview.png>) · [the notes](docs/a.md)\n\n" +
    "[a long one](data:text/html;base64,PHNjcmlwdD5hbGVydChkb2N1bWVudC5jb29raWUpPC9zY3JpcHQ+PHA+ZW5kPC9wPg==)"

private fun AndroidComposeTestRule<*, ComponentActivity>.snap(skin: TetherSkin) {
    setContent {
        ChatHost(skin, wellHeight = 260.dp) {
            CompositionLocalProvider(LocalWorkspaceFileOpener provides WorkspaceFileLinks("/w") {}) {
                Column(Modifier.padding(12.dp)) {
                    MarkdownBody(parseMarkdown(REPLY), LocalTetherTypography.current.chatBody, LocalTetherTokens.current.ink, fileLinks = true)
                }
            }
        }
    }
    waitForIdle()
    onNodeWithTag(WellTag).captureRoboImage("src/test/screenshots/link-targets/${skin.id}-phone.png", roborazziOptions = exact)
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LinkTargetsScreenshotTest(private val skin: TetherSkin) {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun inertAndFileLinks() = rule.snap(skin)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun params(): List<Array<Any>> = listOf(TetherSkin.Studio, TetherSkin.StudioDark).map { arrayOf<Any>(it) }
    }
}
