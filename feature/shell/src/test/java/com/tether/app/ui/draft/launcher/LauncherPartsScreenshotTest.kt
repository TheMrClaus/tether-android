package com.tether.app.ui.draft.launcher

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.tether.app.client.DraftSessionOptions
import com.tether.app.ui.theme.LocalReducedMotion
import com.tether.app.ui.theme.LocalTetherTokens
import com.tether.app.ui.theme.TetherSkin
import com.tether.app.ui.theme.TetherTheme
import com.tether.app.ui.theme.mode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

/** W10d-A P4 goldens: launcher-effort-* and launcher-grid-*, Studio light + dark, phone 412 (and 1.3x). */
enum class PartShot(val id: String) {
    Effort4("launcher-effort-4"),
    Effort6("launcher-effort-6"),
    Effort8("launcher-effort-8"),
    EffortNone("launcher-effort-none"),
    GridClaude("launcher-grid-claude"),
    GridOpencodeAuto("launcher-grid-opencode-auto"),
    GridReasonix("launcher-grid-reasonix"),
    GridGemini("launcher-grid-gemini"),
}

private val exact = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

@Composable
internal fun Part(shot: PartShot, effortValue: String = "ultra") {
    val panel = LocalTetherTokens.current.graphite
    Box(Modifier.fillMaxWidth().background(LocalTetherTokens.current.mineralDeep).padding(12.dp)) {
        Column(Modifier.fillMaxWidth().background(panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (shot) {
                PartShot.Effort4 -> SegmentedEffort(LauncherFixtures.effort(4), null, {})
                PartShot.Effort6 -> SegmentedEffort(LauncherFixtures.effort(6, "xhigh"), null, {})
                PartShot.Effort8 -> SegmentedEffort(LauncherFixtures.effort(8, effortValue), null, {})
                PartShot.EffortNone -> SegmentedEffort(null, "This model has no effort setting", {})
                PartShot.GridClaude -> grid(LauncherFixtures.claude("bypassPermissions"), name = "")
                PartShot.GridOpencodeAuto -> grid(LauncherFixtures.opencode(autoOn = true), name = "Sidebar rework", chip = true)
                PartShot.GridReasonix -> grid(LauncherFixtures.reasonix(), name = "")
                PartShot.GridGemini -> grid(LauncherFixtures.gemini(), name = "", worktree = true)
            }
        }
    }
}

@Composable
private fun grid(o: DraftSessionOptions, name: String, chip: Boolean = false, worktree: Boolean = false) = LauncherSettingsGrid(
    options = o,
    workspacePath = "~/git/tether/worktrees/feature/launcher-redesign-long-path",
    isolationLabel = if (worktree) "New worktree" else "Local checkout",
    name = name,
    onName = {},
    onOpen = {},
    autoChip = if (chip) { { androidx.compose.material3.Text("Auto: On", color = LocalTetherTokens.current.danger) } } else null,
    worktreeDetails = if (worktree) { { androidx.compose.material3.Text("Branch off origin/main", color = LocalTetherTokens.current.muted) } } else null,
)

fun ComposeContentTestRule.snapPart(shot: PartShot, skin: TetherSkin, name: String) {
    mainClock.autoAdvance = false
    setContent {
        TetherTheme(skin.mode) {
            CompositionLocalProvider(LocalReducedMotion provides true) { Part(shot) }
        }
    }
    mainClock.advanceTimeBy(300)
    waitForIdle()
    onRoot().captureRoboImage("src/test/screenshots/$name/${skin.id}-phone.png", roborazziOptions = exact)
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi")
class LauncherPartsPhoneScreenshotTest(private val shot: PartShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun part() = rule.snapPart(shot, skin, shot.id)

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = PartShot.entries.flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(qualifiers = "w412dp-h915dp-420dpi", fontScale = 1.3f)
class LauncherPartsFontScaleScreenshotTest(private val shot: PartShot, private val skin: TetherSkin) {
    @get:Rule val rule = createComposeRule()

    @Test fun part() = rule.snapPart(shot, skin, "${shot.id}-font-1.3x")

    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}")
        fun params(): List<Array<Any>> = listOf(PartShot.Effort8, PartShot.EffortNone, PartShot.GridClaude, PartShot.GridOpencodeAuto, PartShot.GridReasonix)
            .flatMap { s -> TetherSkin.entries.map { arrayOf<Any>(s, it) } }
    }
}
